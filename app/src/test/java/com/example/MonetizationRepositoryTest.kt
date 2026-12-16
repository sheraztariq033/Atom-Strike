package com.example

import android.app.Activity
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AtomStrikeDatabase
import com.example.data.MonetizationCacheEntity
import com.example.data.SiloSkin
import com.example.monetization.BonusRerollOutcome
import com.example.monetization.CloudMonetizationBackend
import com.example.monetization.CloudMonetizationRepository
import com.example.monetization.CloudSyncStatus
import com.example.monetization.CloudWalletSnapshot
import com.example.monetization.DefaultShopCatalog
import com.example.monetization.NetworkConnectivityChecker
import com.example.monetization.PurchaseOutcome
import com.example.monetization.RewardOutcome
import com.example.monetization.RewardedAdGateway
import com.example.monetization.RewardedPlacement
import com.example.monetization.ShopCatalogConfig
import com.example.monetization.parseHeroOfferConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val consumedRerollKeys = mutableSetOf<String>()
        val claimedDebriefRuns = mutableSetOf<String>()
        var debriefBonusCallCount = 0
        var bonusRerollCallCount = 0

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

                    DefaultShopCatalog.PRODUCT_STARTER_KIT -> {
                        current.copy(
                            atomCores = current.atomCores + 1200,
                            bonusDraftRerolls = current.bonusDraftRerolls + 3,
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

        override suspend fun consumeBonusDraftReroll(
            uid: String,
            runId: String,
            wave: Int,
        ): BonusRerollOutcome {
            bonusRerollCallCount += 1
            val current =
                cloudWallets[uid]
                    ?: return BonusRerollOutcome.FailedClosed("Account not found.")
            val key = "$uid:${runId}_w$wave"
            if (!consumedRerollKeys.add(key)) {
                return BonusRerollOutcome.Consumed(
                    remainingRerolls = current.bonusDraftRerolls,
                    message = "Starter Kit reroll already redeemed for this wave.",
                    updatedWallet = current,
                )
            }
            if (current.bonusDraftRerolls <= 0) {
                return BonusRerollOutcome.FailedClosed("No Starter Kit draft rerolls remaining.")
            }
            val updated =
                current.copy(
                    bonusDraftRerolls = current.bonusDraftRerolls - 1,
                    lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
                )
            cloudWallets[uid] = updated
            return BonusRerollOutcome.Consumed(
                remainingRerolls = updated.bonusDraftRerolls,
                message = "Starter Kit draft reroll verified and applied.",
                updatedWallet = updated,
            )
        }

        override suspend fun claimRemoveAdsDebriefBonus(
            uid: String,
            runId: String,
            baseDebriefCores: Int,
        ): RewardOutcome {
            debriefBonusCallCount += 1
            val current =
                cloudWallets[uid]
                    ?: return RewardOutcome.FailedClosed(
                        RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                        "Account not found.",
                    )
            if (!current.removeAdsOwned) {
                return RewardOutcome.FailedClosed(
                    RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    "Remove Ads Pass is required for ad-free 2x debrief bonus.",
                )
            }
            val key = "$uid:$runId"
            if (!claimedDebriefRuns.add(key)) {
                return RewardOutcome.Granted(
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    atomCoresAwarded = 0,
                    instantClaim = true,
                    message = "2x debrief Atom Cores already claimed for this run.",
                    updatedWallet = current,
                )
            }
            val capped = baseDebriefCores.coerceIn(0, 2500)
            val updated =
                current.copy(
                    atomCores = current.atomCores + capped,
                    lastSyncedEpochMs = current.lastSyncedEpochMs + 1000L,
                )
            cloudWallets[uid] = updated
            return RewardOutcome.Granted(
                placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                atomCoresAwarded = capped,
                instantClaim = true,
                message = "Remove Ads Pass verified — +$capped Atom Cores credited.",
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
    fun parseHeroOfferConfig_parsesOptionalExpiresAtEpochMsAndDefaultsNull() {
        val fallback = DefaultShopCatalog.config.heroOffer
        assertNull(fallback.expiresAtEpochMs)
        assertEquals("FEATURED BUNDLE", fallback.badgeText)

        val withExpiry =
            parseHeroOfferConfig(
                """{"title":"FLASH PACK","expiresAtEpochMs":1900000000000}""",
                fallback,
            )
        assertEquals("FLASH PACK", withExpiry.title)
        assertEquals(1900000000000L, withExpiry.expiresAtEpochMs)

        val withoutExpiry =
            parseHeroOfferConfig(
                """{"title":"STATIC PACK"}""",
                fallback,
            )
        assertEquals("STATIC PACK", withoutExpiry.title)
        assertNull(withoutExpiry.expiresAtEpochMs)
    }

    @Test
    fun starterKitReroll_andRemoveAdsDebriefBonus_verifyOnServerAndFailClosedOffline() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var online = true
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-ent-1", pilotDisplayName = "Vanguard", isSignedIn = true),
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

            // Buy Starter Kit (1200 cores + 3 rerolls) and Vanguard Bundle (4000 cores + Remove Ads + Arctic Aegis)
            repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_STARTER_KIT, "tok_sk_1")
            repo.verifyPlayPurchaseToken(DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE, "tok_vb_1")
            assertEquals(3, repo.uiState.value.bonusDraftRerolls)
            assertEquals(5200, repo.uiState.value.atomCores)
            assertTrue(repo.uiState.value.removeAdsOwned)

            // Online Starter Kit reroll decrements server balance and updates UI + Room
            val rerollOutcome = repo.consumeBonusDraftReroll(runId = "run_99", wave = 2)
            assertTrue(rerollOutcome is BonusRerollOutcome.Consumed)
            assertEquals(2, repo.uiState.value.bonusDraftRerolls)
            assertEquals(1, backend.bonusRerollCallCount)

            // Online Remove Ads 2x debrief bonus calls server, credits cores, and updates wallet
            val debriefOutcome =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_99",
                    baseDebriefCores = 350,
                )
            assertTrue(debriefOutcome is RewardOutcome.Granted)
            assertEquals(5550, repo.uiState.value.atomCores)
            assertEquals(1, backend.debriefBonusCallCount)

            // Replaying same runId is idempotent and does not grant extra cores
            val replayOutcome =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_99",
                    baseDebriefCores = 350,
                )
            assertTrue(replayOutcome is RewardOutcome.Granted)
            assertEquals(5550, repo.uiState.value.atomCores)

            // Going offline must fail closed for both Starter Kit rerolls and Remove Ads 2x debrief claims
            online = false
            val offlineReroll = repo.consumeBonusDraftReroll(runId = "run_99", wave = 3)
            assertTrue(offlineReroll is BonusRerollOutcome.FailedClosed)
            assertEquals(2, repo.uiState.value.bonusDraftRerolls)

            val offlineDebrief =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_100",
                    baseDebriefCores = 400,
                )
            assertTrue(offlineDebrief is RewardOutcome.FailedClosed)
            assertEquals(5550, repo.uiState.value.atomCores)

            repo.release()
            testScheduler.advanceUntilIdle()
        }
}
