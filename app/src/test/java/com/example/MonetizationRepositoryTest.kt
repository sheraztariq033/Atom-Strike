package com.example

import android.app.Activity
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AtomStrikeDatabase
import com.example.data.MonetizationCacheEntity
import com.example.data.SiloSkin
import com.example.monetization.CloudMonetizationBackend
import com.example.monetization.CloudMonetizationRepository
import com.example.monetization.CloudSyncStatus
import com.example.monetization.CloudWalletSnapshot
import com.example.monetization.DefaultShopCatalog
import com.example.monetization.FeedbackRecoveryAction
import com.example.monetization.MonetizationFeedbackChannel
import com.example.monetization.NetworkConnectivityChecker
import com.example.monetization.PlayBillingPurchaseRecord
import com.example.monetization.PurchaseOutcome
import com.example.monetization.RewardOutcome
import com.example.monetization.RewardedAdGateway
import com.example.monetization.RewardedPlacement
import com.example.monetization.ShopCatalogConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MonetizationRepositoryTest {
    private lateinit var db: AtomStrikeDatabase
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db =
            Room
                .inMemoryDatabaseBuilder(context, AtomStrikeDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private class FakeBackend : CloudMonetizationBackend {
        val cloudWallets = mutableMapOf<String, CloudWalletSnapshot>()
        val usedTokens = mutableSetOf<String>()

        override suspend fun fetchWalletAndEntitlements(uid: String): CloudWalletSnapshot? = cloudWallets[uid]

        override suspend fun verifyPlayPurchase(
            uid: String,
            productId: String,
            purchaseToken: String,
            orderId: String?,
        ): PurchaseOutcome {
            if (!usedTokens.add(purchaseToken)) {
                return PurchaseOutcome.Failed("Duplicate purchase token.", retryable = false)
            }
            val current =
                cloudWallets[uid] ?: CloudWalletSnapshot(
                    uid = uid,
                    pilotDisplayName = "PILOT ACCOUNT",
                    atomCores = 0,
                    removeAdsOwned = false,
                    ownedSkins = emptySet(),
                    bonusDraftRerolls = 0,
                    lastSyncedEpochMs = 1000L,
                )
            val updated =
                when (productId) {
                    DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE -> {
                        current.copy(
                            atomCores = current.atomCores + 4000,
                            removeAdsOwned = true,
                            ownedSkins = current.ownedSkins + SiloSkin.ARCTIC_AEGIS.name,
                            lastSyncedEpochMs = 2000L,
                        )
                    }

                    DefaultShopCatalog.PRODUCT_CORES_1000 -> {
                        current.copy(
                            atomCores = current.atomCores + 1000,
                            lastSyncedEpochMs = 2000L,
                        )
                    }

                    else -> {
                        current
                    }
                }
            cloudWallets[uid] = updated
            return PurchaseOutcome.Verified(
                productId = productId,
                message = "Purchase verified on server.",
                updatedWallet = updated,
            )
        }

        override suspend fun spendAtomCoresForSkin(
            uid: String,
            skinId: String,
            coreCost: Int,
        ): PurchaseOutcome {
            val current =
                cloudWallets[uid]
                    ?: return PurchaseOutcome.Failed("Account not found.")
            if (current.atomCores < coreCost) {
                return PurchaseOutcome.Failed("Insufficient Atom Cores.", retryable = false)
            }
            val updated =
                current.copy(
                    atomCores = current.atomCores - coreCost,
                    ownedSkins = current.ownedSkins + skinId,
                    lastSyncedEpochMs = 3000L,
                )
            cloudWallets[uid] = updated
            return PurchaseOutcome.Verified(skinId, "Skin unlocked.", updated)
        }

        override suspend fun fetchRemoteCatalogConfig(currentCatalog: ShopCatalogConfig): ShopCatalogConfig =
            currentCatalog.copy(remoteConfigVersion = "remote-test-v2")
    }

    private class FakeRewardedAdGateway(
        var shouldGrant: Boolean = true,
    ) : RewardedAdGateway {
        var showCount: Int = 0

        override suspend fun initialize(): List<String> = listOf("AdMob", "AppLovin", "Unity")

        override suspend fun showRewardedAd(
            activity: Activity?,
            placement: RewardedPlacement,
            userId: String,
            runId: String,
            baseDebriefCores: Int,
        ): RewardOutcome {
            showCount += 1
            return if (shouldGrant) {
                RewardOutcome.Granted(
                    placement = placement,
                    atomCoresAwarded = if (placement == RewardedPlacement.DOUBLE_DEBRIEF_CORES) baseDebriefCores else 0,
                    instantClaim = false,
                    message = "Verified via SSV",
                )
            } else {
                RewardOutcome.FailedClosed(placement, "Ad fill unavailable. Tap to retry.")
            }
        }
    }

    @Test
    fun offlineMode_readsCachedEntitlementsFromRoomAndFailsClosedForNewPurchasesAndAds() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var online = false
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()

            // Seed Room cache as if player previously synced online
            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(
                    uid = "pilot-offline-1",
                    pilotDisplayName = "Vanguard",
                    isSignedIn = true,
                    atomCores = 2400,
                    removeAdsOwned = false,
                    ownedSkinsCsv = SiloSkin.OBSIDIAN_STEALTH.name,
                    lastSyncedEpochMs = 1700000000000L,
                ),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { online },
                    backend = backend,
                    rewardedAdGateway = ads,
                    ioDispatcher = dispatcher,
                )

            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            val state = repo.uiState.value
            assertEquals(CloudSyncStatus.OFFLINE_CACHE, state.syncStatus)
            assertEquals(2400, state.atomCores)
            assertEquals(setOf(SiloSkin.OBSIDIAN_STEALTH.name), state.ownedSkins)
            assertFalse(state.isOnline)

            // New purchases fail closed when offline
            val purchaseOutcome = repo.purchaseProduct(null, DefaultShopCatalog.PRODUCT_STARTER_KIT)
            assertTrue(purchaseOutcome is PurchaseOutcome.Failed)

            // Rewarded ads fail closed with retry message when offline
            val adOutcome = repo.requestRewardedPlacement(null, RewardedPlacement.SECOND_WIND_REVIVE, "run_1")
            assertTrue(adOutcome is RewardOutcome.FailedClosed)
            assertEquals(0, ads.showCount)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun verifiedPurchase_updatesRoomCache_andRestoresEntitlementsAfterReinstall() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-cloud-1", pilotDisplayName = "Ace", isSignedIn = true),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = backend,
                    rewardedAdGateway = ads,
                    ioDispatcher = dispatcher,
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            val outcome =
                repo.verifyPlayPurchaseToken(
                    productId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
                    purchaseToken = "play_tok_vanguard_1",
                    orderId = "GPA.1234",
                )
            assertTrue(outcome is PurchaseOutcome.Verified)
            assertEquals(4000, repo.uiState.value.atomCores)
            assertTrue(repo.uiState.value.removeAdsOwned)
            assertTrue(SiloSkin.ARCTIC_AEGIS.name in repo.uiState.value.ownedSkins)

            // Remove Ads Pass enables instant ad-free claim without playing an ad
            val rewardOutcome = repo.requestRewardedPlacement(null, RewardedPlacement.BONUS_DRAFT_REROLL, "run_2")
            assertTrue(rewardOutcome is RewardOutcome.Granted)
            assertTrue((rewardOutcome as RewardOutcome.Granted).instantClaim)
            assertEquals(0, ads.showCount)

            repo.release()
            testScheduler.advanceUntilIdle()

            // Simulate app reinstall by wiping local Room cache and restoring from cloud
            db.monetizationCacheDao().clearCache()
            val freshRepo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = backend,
                    rewardedAdGateway = ads,
                    ioDispatcher = dispatcher,
                )
            val restored = freshRepo.syncCloudEntitlementsForUid("pilot-cloud-1", "Ace")
            assertTrue(restored)
            assertEquals(4000, freshRepo.uiState.value.atomCores)
            assertTrue(freshRepo.uiState.value.removeAdsOwned)
            assertTrue(SiloSkin.ARCTIC_AEGIS.name in freshRepo.uiState.value.ownedSkins)

            val cachedAfterRestore = db.monetizationCacheDao().getCacheOnce()
            assertEquals(4000, cachedAfterRestore?.atomCores)
            assertEquals(true, cachedAfterRestore?.removeAdsOwned)

            freshRepo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun billingDisconnect_reconnectsWithExponentialBackoff_andResetsAfterSetupSucceeds() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val reconnectTimes = mutableListOf<Long>()
            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = FakeBackend(),
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                    billingReconnectBaseDelayMs = 1_000L,
                    billingReconnectMaxDelayMs = 32_000L,
                    billingReconnectMaxAttempts = 4,
                    onBillingReconnectRequested = {
                        reconnectTimes.add(testScheduler.currentTime)
                    },
                )

            // Trigger 4 consecutive disconnects: 1s, 2s, 4s, 8s
            repo.onBillingServiceDisconnectedInternal()
            testScheduler.advanceTimeBy(999L)
            testScheduler.runCurrent()
            assertEquals(0, reconnectTimes.size)
            testScheduler.advanceTimeBy(1L)
            testScheduler.runCurrent()
            assertEquals(listOf(1_000L), reconnectTimes)

            repo.onBillingServiceDisconnectedInternal()
            testScheduler.advanceTimeBy(2_000L)
            testScheduler.runCurrent()
            assertEquals(listOf(1_000L, 3_000L), reconnectTimes)

            repo.onBillingServiceDisconnectedInternal()
            testScheduler.advanceTimeBy(4_000L)
            testScheduler.runCurrent()
            assertEquals(listOf(1_000L, 3_000L, 7_000L), reconnectTimes)

            repo.onBillingServiceDisconnectedInternal()
            testScheduler.advanceTimeBy(8_000L)
            testScheduler.runCurrent()
            assertEquals(listOf(1_000L, 3_000L, 7_000L, 15_000L), reconnectTimes)

            // 5th disconnect exceeds maxAttempts=4 and does not schedule another attempt
            repo.onBillingServiceDisconnectedInternal()
            testScheduler.advanceTimeBy(60_000L)
            testScheduler.runCurrent()
            assertEquals(4, reconnectTimes.size)

            // Successful setup resets the backoff counter back to 1s
            repo.onBillingSetupSucceededInternal()
            val timeBeforeResetDisconnect = testScheduler.currentTime
            repo.onBillingServiceDisconnectedInternal()
            testScheduler.advanceTimeBy(1_000L)
            testScheduler.runCurrent()
            assertEquals(5, reconnectTimes.size)
            assertEquals(timeBeforeResetDisconnect + 1_000L, reconnectTimes.last())

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun restorePurchases_reconcilesPlayPurchasesAndSyncsCloudEntitlements() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-restore-1", pilotDisplayName = "Valkyrie", isSignedIn = true),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = backend,
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                    playPurchaseQuerier = {
                        listOf(
                            PlayBillingPurchaseRecord(
                                productId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
                                purchaseToken = "restore_tok_1",
                                orderId = "GPA.RESTORE.1",
                            ),
                        )
                    },
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            val restored = repo.restorePurchases()
            assertTrue(restored)
            assertEquals(4000, repo.uiState.value.atomCores)
            assertTrue(repo.uiState.value.removeAdsOwned)
            assertTrue(SiloSkin.ARCTIC_AEGIS.name in repo.uiState.value.ownedSkins)
            assertFalse(repo.uiState.value.isBusy)
            val feedback = repo.uiState.value.shopFeedback
            assertNotNull(feedback)
            assertFalse(feedback!!.isError)
            assertEquals(FeedbackRecoveryAction.NONE, feedback.recoveryAction)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun feedbackChannels_remainIsolatedAcrossShopDraftAndDebrief_andClearIndependently() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val ads = FakeRewardedAdGateway(shouldGrant = false)
            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { false },
                    backend = FakeBackend(),
                    rewardedAdGateway = ads,
                    ioDispatcher = dispatcher,
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            // Trigger offline shop failure -> populates shopFeedback only
            repo.purchaseProduct(null, DefaultShopCatalog.PRODUCT_STARTER_KIT)
            assertNotNull(repo.uiState.value.shopFeedback)
            assertEquals(
                FeedbackRecoveryAction.RETRY,
                repo.uiState.value.shopFeedback
                    ?.recoveryAction,
            )
            assertNull(repo.uiState.value.draftRewardFeedback)
            assertNull(repo.uiState.value.debriefRewardFeedback)

            // Trigger offline draft reward failure -> populates draftRewardFeedback only
            repo.requestRewardedPlacement(null, RewardedPlacement.BONUS_DRAFT_REROLL, "run-draft")
            assertNotNull(repo.uiState.value.shopFeedback)
            assertNotNull(repo.uiState.value.draftRewardFeedback)
            assertNull(repo.uiState.value.debriefRewardFeedback)

            // Trigger offline debrief reward failure -> populates debriefRewardFeedback only
            repo.requestRewardedPlacement(null, RewardedPlacement.DOUBLE_DEBRIEF_CORES, "run-debrief")
            assertNotNull(repo.uiState.value.shopFeedback)
            assertNotNull(repo.uiState.value.draftRewardFeedback)
            assertNotNull(repo.uiState.value.debriefRewardFeedback)

            // Clearing SHOP leaves draft & debrief intact
            repo.clearFeedback(MonetizationFeedbackChannel.SHOP)
            assertNull(repo.uiState.value.shopFeedback)
            assertNotNull(repo.uiState.value.draftRewardFeedback)
            assertNotNull(repo.uiState.value.debriefRewardFeedback)

            // Clearing DRAFT_REWARD leaves debrief intact
            repo.clearFeedback(MonetizationFeedbackChannel.DRAFT_REWARD)
            assertNull(repo.uiState.value.draftRewardFeedback)
            assertNotNull(repo.uiState.value.debriefRewardFeedback)

            // Clearing DEBRIEF_REWARD clears the remaining channel
            repo.clearFeedback(MonetizationFeedbackChannel.DEBRIEF_REWARD)
            assertNull(repo.uiState.value.debriefRewardFeedback)

            repo.release()
            testScheduler.advanceUntilIdle()
        }
}
