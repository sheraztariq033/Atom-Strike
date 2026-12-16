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
import com.example.monetization.PurchaseOutcome
import com.example.monetization.RewardOutcome
import com.example.monetization.RewardedAdGateway
import com.example.monetization.RewardedPlacement
import com.example.monetization.ServerWalletMutationResult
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
        val usedTokens = mutableSetOf<String>()
        val claimedDebriefRuns = mutableMapOf<String, Int>()
        val claimedDoubleRuns = mutableSetOf<String>()
        val consumedRerollSteps = mutableSetOf<String>()
        private var clockMs = 1000L

        private fun nextTimestamp(): Long {
            clockMs += 1000L
            return clockMs
        }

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
                            lastSyncedEpochMs = nextTimestamp(),
                        )
                    }

                    DefaultShopCatalog.PRODUCT_CORES_1000 -> {
                        current.copy(
                            atomCores = current.atomCores + 1000,
                            lastSyncedEpochMs = nextTimestamp(),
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

        override suspend fun claimRunDebriefCores(
            uid: String,
            runId: String,
            wave: Int,
            kills: Int,
            bossesDefeated: Int,
        ): ServerWalletMutationResult {
            val key = "$uid:$runId"
            if (claimedDebriefRuns.containsKey(key)) {
                return ServerWalletMutationResult.Failure(
                    reason = "Debrief Atom Cores already credited for this run.",
                    code = "DUPLICATE_RUN_REWARD",
                    retryable = false,
                )
            }
            val cores = (wave * 25 + kills * 2 + bossesDefeated * 60).coerceIn(25, 2500)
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
            val updated = current.copy(atomCores = current.atomCores + cores, lastSyncedEpochMs = nextTimestamp())
            cloudWallets[uid] = updated
            claimedDebriefRuns[key] = cores
            return ServerWalletMutationResult.Success(
                code = "DEBRIEF_CORES_CREDITED",
                message = "Credited +$cores debrief Atom Cores.",
                coresAwarded = cores,
                updatedWallet = updated,
            )
        }

        override suspend fun claimRemoveAdsDoubleCores(
            uid: String,
            runId: String,
            baseDebriefCores: Int,
        ): ServerWalletMutationResult {
            val current =
                cloudWallets[uid]
                    ?: return ServerWalletMutationResult.Failure("Account not found.", code = "NOT_FOUND", retryable = false)
            if (!current.removeAdsOwned) {
                return ServerWalletMutationResult.Failure(
                    reason = "Remove Ads Pass is required.",
                    code = "REMOVE_ADS_NOT_OWNED",
                    retryable = false,
                )
            }
            val key = "$uid:$runId"
            if (!claimedDoubleRuns.add(key)) {
                return ServerWalletMutationResult.Failure(
                    reason = "2x debrief Atom Cores already claimed for this run.",
                    code = "DUPLICATE_DOUBLE_CLAIM",
                    retryable = false,
                )
            }
            val cores = (claimedDebriefRuns[key] ?: baseDebriefCores).coerceIn(0, 2500)
            val updated = current.copy(atomCores = current.atomCores + cores, lastSyncedEpochMs = nextTimestamp())
            cloudWallets[uid] = updated
            return ServerWalletMutationResult.Success(
                code = "DOUBLE_CORES_CREDITED",
                message = "Remove Ads Pass active — +$cores bonus Atom Cores credited.",
                coresAwarded = cores,
                updatedWallet = updated,
            )
        }

        override suspend fun consumeBonusDraftReroll(
            uid: String,
            runId: String,
            draftStep: Int,
        ): ServerWalletMutationResult {
            val current =
                cloudWallets[uid]
                    ?: return ServerWalletMutationResult.Failure("Account not found.", code = "NOT_FOUND", retryable = false)
            val key = "$uid:$runId:$draftStep"
            if (consumedRerollSteps.contains(key)) {
                return ServerWalletMutationResult.Success(
                    code = "ALREADY_CONSUMED",
                    message = "Bonus draft reroll already applied.",
                    updatedWallet = current,
                )
            }
            if (current.bonusDraftRerolls < 1) {
                return ServerWalletMutationResult.Failure(
                    reason = "No Starter Kit bonus draft rerolls remaining.",
                    code = "INSUFFICIENT_REROLLS",
                    retryable = false,
                )
            }
            val updated =
                current.copy(
                    bonusDraftRerolls = current.bonusDraftRerolls - 1,
                    lastSyncedEpochMs = nextTimestamp(),
                )
            consumedRerollSteps.add(key)
            cloudWallets[uid] = updated
            return ServerWalletMutationResult.Success(
                code = "REROLL_CONSUMED",
                message = "Starter Kit reroll used (${updated.bonusDraftRerolls} left).",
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
    fun serverBackedPerks_creditDebriefCores_doubleWithRemoveAds_andConsumeStarterKitRerolls() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var online = true
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-perks-1", pilotDisplayName = "Commander", isSignedIn = true),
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

            // Grant Vanguard Bundle (Remove Ads + 4,000 cores) and Starter Kit (+1,200 cores, +3 bonus rerolls)
            assertTrue(
                repo.verifyPlayPurchaseToken(
                    productId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
                    purchaseToken = "tok_vanguard_perks",
                ) is PurchaseOutcome.Verified,
            )
            assertTrue(
                repo.verifyPlayPurchaseToken(
                    productId = DefaultShopCatalog.PRODUCT_STARTER_KIT,
                    purchaseToken = "tok_starter_perks",
                ) is PurchaseOutcome.Verified,
            )
            assertEquals(5200, repo.uiState.value.atomCores)
            assertEquals(3, repo.uiState.value.bonusDraftRerolls)

            // 1. Base debrief cores: wave=4 (100) + kills=30 (60) + bosses=1 (60) = 220
            val debrief = repo.claimRunDebriefCores(runId = "run_perks_1", wave = 4, kills = 30, bossesDefeated = 1)
            assertTrue(debrief is ServerWalletMutationResult.Success)
            assertEquals(5420, repo.uiState.value.atomCores)
            assertEquals(5420, db.monetizationCacheDao().getCacheOnce()?.atomCores)

            // Duplicate debrief claim for same runId is rejected
            val dupDebrief = repo.claimRunDebriefCores(runId = "run_perks_1", wave = 4, kills = 30, bossesDefeated = 1)
            assertTrue(dupDebrief is ServerWalletMutationResult.Failure)
            assertEquals(5420, repo.uiState.value.atomCores)

            // 2. Remove Ads Pass 2x debrief cores persists to cloud & Room and rejects duplicates
            val doubleClaim =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_perks_1",
                    baseDebriefCores = 220,
                )
            assertTrue(doubleClaim is RewardOutcome.Granted)
            assertEquals(220, (doubleClaim as RewardOutcome.Granted).atomCoresAwarded)
            assertEquals(5640, repo.uiState.value.atomCores)
            assertEquals(5640, db.monetizationCacheDao().getCacheOnce()?.atomCores)
            assertEquals(0, ads.showCount)

            val dupDouble =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_perks_1",
                    baseDebriefCores = 220,
                )
            assertTrue(dupDouble is RewardOutcome.FailedClosed)
            assertEquals(5640, repo.uiState.value.atomCores)

            // 3. Starter Kit bonus draft reroll decrements count in UI state and Room
            val reroll = repo.consumeBonusDraftReroll(runId = "run_perks_1", draftStep = 1)
            assertTrue(reroll is RewardOutcome.Granted)
            assertEquals(2, repo.uiState.value.bonusDraftRerolls)
            assertEquals(2, db.monetizationCacheDao().getCacheOnce()?.bonusDraftRerolls)

            // 4. Offline fail-closed for Remove Ads 2x cores and Starter Kit rerolls
            online = false
            val offlineDouble =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_perks_2",
                    baseDebriefCores = 150,
                )
            assertTrue(offlineDouble is RewardOutcome.FailedClosed)
            val offlineReroll = repo.consumeBonusDraftReroll(runId = "run_perks_2", draftStep = 1)
            assertTrue(offlineReroll is RewardOutcome.FailedClosed)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun releaseConfigGuards_rejectPlaceholderWebClientId_andResolveBuildConfigAdUnits() {
        val repo =
            CloudMonetizationRepository(
                context = context,
                cacheDao = db.monetizationCacheDao(),
                connectivityChecker = NetworkConnectivityChecker { true },
                backend = FakeBackend(),
                rewardedAdGateway = FakeRewardedAdGateway(),
            )
        // Debug mode falls back to dev client ID, release mode must fail on placeholder
        assertTrue(repo.resolveWebClientId(isDebug = true).isNotBlank())
        val releaseFailure = runCatching { repo.resolveWebClientId(isDebug = false) }.exceptionOrNull()
        assertTrue(releaseFailure is IllegalStateException)

        // Debug mode uses adUnitIdDebug; release mode reads BuildConfig
        assertEquals(
            RewardedPlacement.SECOND_WIND_REVIVE.adUnitIdDebug,
            RewardedPlacement.SECOND_WIND_REVIVE.resolveAdUnitId(isDebug = true),
        )
        assertEquals(
            BuildConfig.ADMOB_REWARDED_REVIVE_AD_UNIT_ID,
            RewardedPlacement.SECOND_WIND_REVIVE.resolveAdUnitId(isDebug = false),
        )
        assertEquals(
            BuildConfig.ADMOB_REWARDED_DOUBLE_CORES_AD_UNIT_ID,
            RewardedPlacement.DOUBLE_DEBRIEF_CORES.resolveAdUnitId(isDebug = false),
        )
        assertEquals(
            BuildConfig.ADMOB_REWARDED_REROLL_AD_UNIT_ID,
            RewardedPlacement.BONUS_DRAFT_REROLL.resolveAdUnitId(isDebug = false),
        )
        repo.release()
    }
}
