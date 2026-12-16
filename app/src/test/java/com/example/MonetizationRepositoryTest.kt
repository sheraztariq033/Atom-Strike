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
import com.example.monetization.NetworkConnectivityChecker
import com.example.monetization.PlayPurchaseRecord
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
        val usedTokens = mutableMapOf<String, String>()
        val claimedDebriefRuns = mutableSetOf<String>()

        override suspend fun fetchWalletAndEntitlements(uid: String): CloudWalletSnapshot? = cloudWallets[uid]

        override suspend fun verifyPlayPurchase(
            uid: String,
            productId: String,
            purchaseToken: String,
            orderId: String?,
            isRestore: Boolean,
        ): PurchaseOutcome {
            val isConsumable = productId in DefaultShopCatalog.consumablePlayBillingProductIds
            val existingOwner = usedTokens[purchaseToken]
            if (existingOwner != null) {
                if (isRestore && existingOwner == uid) {
                    return PurchaseOutcome.Verified(
                        productId = productId,
                        message = "Purchase already verified and synced to your Pilot Account.",
                        updatedWallet = cloudWallets[uid],
                        consumable = isConsumable,
                    )
                }
                return PurchaseOutcome.Failed("Duplicate purchase token.", retryable = false)
            }
            usedTokens[purchaseToken] = uid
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
                            lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
                        )
                    }

                    DefaultShopCatalog.PRODUCT_STARTER_KIT -> {
                        current.copy(
                            atomCores = current.atomCores + 1200,
                            bonusDraftRerolls = current.bonusDraftRerolls + 3,
                            lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
                        )
                    }

                    DefaultShopCatalog.PRODUCT_CORES_1000 -> {
                        current.copy(
                            atomCores = current.atomCores + 1000,
                            lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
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
                consumable = isConsumable,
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
                    lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
                )
            cloudWallets[uid] = updated
            return PurchaseOutcome.Verified(skinId, "Skin unlocked.", updated)
        }

        override suspend fun consumeBonusDraftReroll(uid: String): PurchaseOutcome {
            val current =
                cloudWallets[uid]
                    ?: return PurchaseOutcome.Failed("Account not found.")
            if (current.bonusDraftRerolls <= 0) {
                return PurchaseOutcome.Failed("No Starter Kit draft rerolls remaining.", retryable = false)
            }
            val updated =
                current.copy(
                    bonusDraftRerolls = current.bonusDraftRerolls - 1,
                    lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
                )
            cloudWallets[uid] = updated
            return PurchaseOutcome.Verified(
                productId = DefaultShopCatalog.PRODUCT_STARTER_KIT,
                message = "Starter Kit draft reroll used.",
                updatedWallet = updated,
            )
        }

        override suspend fun claimRemoveAdsDebriefBonus(
            uid: String,
            runId: String,
            baseDebriefCores: Int,
        ): RewardOutcome {
            val current =
                cloudWallets[uid]
                    ?: return RewardOutcome.FailedClosed(RewardedPlacement.DOUBLE_DEBRIEF_CORES, "Account not found.")
            if (!current.removeAdsOwned) {
                return RewardOutcome.FailedClosed(
                    RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    "Remove Ads Pass entitlement required.",
                )
            }
            val claimKey = "$uid:$runId"
            if (!claimedDebriefRuns.add(claimKey)) {
                return RewardOutcome.FailedClosed(
                    RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    "2x debrief Atom Cores already claimed for this run.",
                )
            }
            val granted = baseDebriefCores.coerceIn(0, 2500)
            val updated =
                current.copy(
                    atomCores = current.atomCores + granted,
                    lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
                )
            cloudWallets[uid] = updated
            return RewardOutcome.Granted(
                placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                atomCoresAwarded = granted,
                instantClaim = true,
                message = "Remove Ads Pass active — +$granted Atom Cores credited.",
                updatedWallet = updated,
            )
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
    fun consumablePurchase_consumesTokenOnlyAfterServerVerification_andAllowsRepurchase() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            val consumedTokens = mutableListOf<String>()

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-consume-1", pilotDisplayName = "Striker", isSignedIn = true),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = backend,
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                    consumePlayPurchaseOverride = { token ->
                        consumedTokens += token
                        true
                    },
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            // First 1,000 Atom Cores purchase is verified and consumed
            val first = repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_CORES_1000, "tok_cores_1", "GPA.1")
            assertTrue(first is PurchaseOutcome.Verified)
            assertEquals(listOf("tok_cores_1"), consumedTokens)
            assertEquals(1000, repo.uiState.value.atomCores)
            assertFalse(repo.uiState.value.isBusy)

            // Replaying the same token without restore fails and must NOT re-consume
            val replay = repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_CORES_1000, "tok_cores_1", "GPA.1")
            assertTrue(replay is PurchaseOutcome.Failed)
            assertEquals(listOf("tok_cores_1"), consumedTokens)
            assertFalse(repo.uiState.value.isBusy)

            // Second 1,000 Atom Cores purchase with a new Play token succeeds and consumes
            val second = repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_CORES_1000, "tok_cores_2", "GPA.2")
            assertTrue(second is PurchaseOutcome.Verified)
            assertEquals(listOf("tok_cores_1", "tok_cores_2"), consumedTokens)
            assertEquals(2000, repo.uiState.value.atomCores)

            // Non-consumable bundle must NOT be consumed
            val bundle = repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE, "tok_bundle_1", "GPA.3")
            assertTrue(bundle is PurchaseOutcome.Verified)
            assertEquals(listOf("tok_cores_1", "tok_cores_2"), consumedTokens)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun guestCheckout_checksSignInBeforeIsBusy_andVerifyResetsIsBusyOnErrors() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var online = true
            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { online },
                    backend = FakeBackend(),
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            // Guest tapping a paid offer fails with sign-in prompt and leaves isBusy false
            val guestPurchase = repo.purchaseProduct(null, DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE)
            assertTrue(guestPurchase is PurchaseOutcome.Failed)
            assertFalse(repo.uiState.value.isBusy)
            assertTrue(
                repo.uiState.value.statusMessage
                    .orEmpty()
                    .contains("SIGN IN", ignoreCase = true),
            )

            // Blank uid in verifyPlayPurchaseToken leaves isBusy false
            val guestVerify = repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_CORES_1000, "tok_guest_1")
            assertTrue(guestVerify is PurchaseOutcome.Failed)
            assertFalse(repo.uiState.value.isBusy)

            // Offline verifyPlayPurchaseToken leaves isBusy false
            online = false
            val offlineVerify = repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_CORES_1000, "tok_offline_1")
            assertTrue(offlineVerify is PurchaseOutcome.Failed)
            assertFalse(repo.uiState.value.isBusy)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun restorePurchases_reconcilesAcknowledgedAndUnconsumedItems_andFailsClosedOffline() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var online = true
            val backend = FakeBackend()
            val consumedTokens = mutableListOf<String>()

            // Seed already-verified non-consumable + unconsumed consumable on backend
            backend.verifyPlayPurchase(
                uid = "pilot-restore-1",
                productId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
                purchaseToken = "tok_ack_bundle",
                orderId = "GPA.ACK1",
            )
            backend.verifyPlayPurchase(
                uid = "pilot-restore-1",
                productId = DefaultShopCatalog.PRODUCT_CORES_1000,
                purchaseToken = "tok_unconsumed_pack",
                orderId = "GPA.ACK2",
            )

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-restore-1", pilotDisplayName = "Ranger", isSignedIn = true),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { online },
                    backend = backend,
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                    queryPlayPurchasesOverride = {
                        listOf(
                            PlayPurchaseRecord(
                                productId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
                                purchaseToken = "tok_ack_bundle",
                                orderId = "GPA.ACK1",
                                isAcknowledged = true,
                            ),
                            PlayPurchaseRecord(
                                productId = DefaultShopCatalog.PRODUCT_CORES_1000,
                                purchaseToken = "tok_unconsumed_pack",
                                orderId = "GPA.ACK2",
                                isAcknowledged = true,
                            ),
                        )
                    },
                    consumePlayPurchaseOverride = { token ->
                        consumedTokens += token
                        true
                    },
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            val restored = repo.restorePurchases()
            assertTrue(restored)
            assertFalse(repo.uiState.value.isBusy)
            assertEquals(5000, repo.uiState.value.atomCores)
            assertTrue(repo.uiState.value.removeAdsOwned)
            // Unconsumed consumable was consumed during restore, non-consumable was not
            assertEquals(listOf("tok_unconsumed_pack"), consumedTokens)

            // Offline restore fails closed and keeps controls unlocked
            online = false
            val offlineRestore = repo.restorePurchases()
            assertFalse(offlineRestore)
            assertFalse(repo.uiState.value.isBusy)
            assertEquals(CloudSyncStatus.OFFLINE_CACHE, repo.uiState.value.syncStatus)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun starterKitBonusDraftRerolls_andRemoveAdsDebriefBonus_creditAndSyncServerState() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var online = true
            val backend = FakeBackend()

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-perks-1", pilotDisplayName = "Commander", isSignedIn = true),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { online },
                    backend = backend,
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                    consumePlayPurchaseOverride = { true },
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            // Buy Starter Kit (3 rerolls + 1200 cores) and Vanguard Bundle (Remove Ads + 4000 cores)
            repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_STARTER_KIT, "tok_sk_1")
            repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE, "tok_vb_1")
            assertEquals(3, repo.uiState.value.bonusDraftRerolls)
            assertEquals(5200, repo.uiState.value.atomCores)
            assertTrue(repo.uiState.value.removeAdsOwned)

            // Consume 1 Starter Kit reroll -> decrements in cloud, Room, and uiState
            assertTrue(repo.consumeBonusDraftReroll())
            assertEquals(2, repo.uiState.value.bonusDraftRerolls)
            assertEquals(2, db.monetizationCacheDao().getCacheOnce()?.bonusDraftRerolls)

            // Remove Ads Pass 2x debrief claim credits server wallet and survives syncCloudEntitlements()
            val debriefOutcome =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_debrief_1",
                    baseDebriefCores = 350,
                )
            assertTrue(debriefOutcome is RewardOutcome.Granted)
            assertEquals(350, (debriefOutcome as RewardOutcome.Granted).atomCoresAwarded)
            assertEquals(5550, repo.uiState.value.atomCores)

            // Syncing from cloud preserves the credited Atom Cores
            assertTrue(repo.syncCloudEntitlements())
            assertEquals(5550, repo.uiState.value.atomCores)
            assertEquals(5550, db.monetizationCacheDao().getCacheOnce()?.atomCores)

            // Offline Remove Ads 2x debrief fails closed
            online = false
            val offlineDebrief =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_debrief_2",
                    baseDebriefCores = 200,
                )
            assertTrue(offlineDebrief is RewardOutcome.FailedClosed)
            assertFalse(repo.uiState.value.isBusy)

            repo.release()
            testScheduler.advanceUntilIdle()
        }
}
