package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AtomStrikeDatabase
import com.example.data.MonetizationCacheEntity
import com.example.data.SiloSkin
import com.example.monetization.AndroidNetworkConnectivityChecker
import com.example.monetization.AppCheckProviderInstaller
import com.example.monetization.BonusRerollOutcome
import com.example.monetization.CloudMonetizationBackend
import com.example.monetization.CloudMonetizationRepository
import com.example.monetization.CloudSyncStatus
import com.example.monetization.CloudWalletSnapshot
import com.example.monetization.DefaultShopCatalog
import com.example.monetization.FeedbackRecoveryAction
import com.example.monetization.FirebaseCloudMonetizationBackend
import com.example.monetization.MonetizationFeedbackChannel
import com.example.monetization.NetworkConnectivityChecker
import com.example.monetization.PlayBillingPurchaseRecord
import com.example.monetization.PlayPurchaseRecord
import com.example.monetization.PurchaseOutcome
import com.example.monetization.RewardOutcome
import com.example.monetization.RewardedAdGateway
import com.example.monetization.RewardedPlacement
import com.example.monetization.ServerWalletMutationResult
import com.example.monetization.ShopCatalogConfig
import com.example.monetization.buildSsvCustomDataJson
import com.example.monetization.parseHeroOfferConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.util.concurrent.atomic.AtomicInteger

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

    private class FakeBackend(
        private val fetchWalletDelayMs: Long = 0L,
        private val fetchCatalogDelayMs: Long = 0L,
        private val verifyHandler: (suspend (String, String, String, String?) -> PurchaseOutcome)? = null,
    ) : CloudMonetizationBackend {
        val cloudWallets = mutableMapOf<String, CloudWalletSnapshot>()
        val usedTokens = mutableMapOf<String, String>()
        val claimedDebriefRuns = mutableMapOf<String, Int>()
        val claimedDoubleRuns = mutableSetOf<String>()
        val consumedRerollKeys = mutableSetOf<String>()
        val claimedDebriefBonusRuns = mutableSetOf<String>()
        var debriefBonusCallCount = 0
        var bonusRerollCallCount = 0
        var remoteCatalogFetchCount = 0
        var walletFetchCount = 0
        private var clockMs = 1000L

        private fun nextTimestamp(): Long {
            clockMs += 1000L
            return clockMs
        }

        override suspend fun fetchWalletAndEntitlements(uid: String): CloudWalletSnapshot? {
            walletFetchCount += 1
            if (fetchWalletDelayMs > 0L) delay(fetchWalletDelayMs)
            return cloudWallets[uid]
        }

        override suspend fun verifyPlayPurchase(
            uid: String,
            productId: String,
            purchaseToken: String,
            orderId: String?,
            isRestore: Boolean,
        ): PurchaseOutcome {
            verifyHandler?.let { return it(uid, productId, purchaseToken, orderId) }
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
                consumable = isConsumable,
            )
        }

        override suspend fun spendAtomCores(
            uid: String,
            itemId: String,
            coreCost: Int,
        ): PurchaseOutcome {
            val current =
                cloudWallets[uid]
                    ?: return PurchaseOutcome.Failed("Account not found.")
            if (current.atomCores < coreCost) {
                return PurchaseOutcome.Failed("Insufficient Atom Cores.", retryable = false)
            }
            return when (itemId) {
                DefaultShopCatalog.PRODUCT_PACK_DRAFT_REROLLS -> {
                    val updated =
                        current.copy(
                            atomCores = current.atomCores - coreCost,
                            bonusDraftRerolls = current.bonusDraftRerolls + 5,
                            lastSyncedEpochMs = 3000L,
                        )
                    cloudWallets[uid] = updated
                    PurchaseOutcome.Verified(itemId, "5 Draft Rerolls added.", updated)
                }

                DefaultShopCatalog.PRODUCT_PACK_ALLOY_RESERVE -> {
                    val updated =
                        current.copy(
                            atomCores = current.atomCores - coreCost,
                            lastSyncedEpochMs = 3000L,
                        )
                    cloudWallets[uid] = updated
                    PurchaseOutcome.Verified(itemId, "1,500 Alloy granted.", updated, alloyGranted = 1500)
                }

                else -> {
                    spendAtomCoresForSkin(uid, itemId, coreCost)
                }
            }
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
                    lastSyncedEpochMs = nextTimestamp(),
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
            if (!claimedDebriefBonusRuns.add(key)) {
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
                    lastSyncedEpochMs = nextTimestamp(),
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

        override suspend fun fetchRemoteCatalogConfig(currentCatalog: ShopCatalogConfig): ShopCatalogConfig {
            remoteCatalogFetchCount += 1
            if (fetchCatalogDelayMs > 0L) delay(fetchCatalogDelayMs)
            return currentCatalog.copy(remoteConfigVersion = "remote-test-v2")
        }
    }

    private class FakeRewardedAdGateway(
        var shouldGrant: Boolean = true,
        private val initDelayMs: Long = 0L,
    ) : RewardedAdGateway {
        var showCount: Int = 0

        override suspend fun initialize(): List<String> {
            if (initDelayMs > 0L) delay(initDelayMs)
            return listOf("AdMob", "AppLovin", "Unity")
        }

        override suspend fun showRewardedAd(
            activity: Activity?,
            placement: RewardedPlacement,
            userId: String,
            runId: String,
        ): RewardOutcome {
            showCount += 1
            return if (shouldGrant) {
                RewardOutcome.Granted(
                    placement = placement,
                    atomCoresAwarded = 0,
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
    fun androidNetworkConnectivityChecker_resolvesTypedConnectivityManager_andChecksValidatedInternet() {
        val requestedClasses = mutableListOf<Class<*>>()
        val trackingContext =
            object : ContextWrapper(context) {
                override fun getSystemServiceName(serviceClass: Class<*>): String? {
                    requestedClasses.add(serviceClass)
                    return super.getSystemServiceName(serviceClass)
                }
            }
        val cm = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
        val activeNetwork = requireNotNull(cm.activeNetwork)
        val shadowCm = shadowOf(cm)

        val validatedCapabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(validatedCapabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(validatedCapabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowCm.setNetworkCapabilities(activeNetwork, validatedCapabilities)

        val checker = AndroidNetworkConnectivityChecker(trackingContext)
        assertTrue(checker.isOnline())
        assertEquals(listOf(ConnectivityManager::class.java), requestedClasses)

        val unvalidatedCapabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(unvalidatedCapabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCm.setNetworkCapabilities(activeNetwork, unvalidatedCapabilities)
        assertFalse(checker.isOnline())

        shadowCm.setNetworkCapabilities(activeNetwork, null)
        assertFalse(checker.isOnline())
    }

    @Test
    fun androidNetworkConnectivityChecker_returnsFalseWhenSystemServiceIsNull() {
        val nullServiceContext =
            object : ContextWrapper(context) {
                override fun getSystemService(name: String): Any? = null
            }

        val checker = AndroidNetworkConnectivityChecker(nullServiceContext)
        assertFalse(checker.isOnline())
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
    fun spendAtomCores_forAlloyReserveAndExclusiveSkin_verifiesOnServerAndGrantsAlloy() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var online = true
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()
            var totalAlloyGranted = 0

            backend.cloudWallets["pilot-cores-1"] =
                CloudWalletSnapshot(
                    uid = "pilot-cores-1",
                    pilotDisplayName = "Vanguard",
                    atomCores = 3000,
                    removeAdsOwned = false,
                    ownedSkins = emptySet(),
                    bonusDraftRerolls = 0,
                    lastSyncedEpochMs = 1000L,
                )
            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(
                    uid = "pilot-cores-1",
                    pilotDisplayName = "Vanguard",
                    isSignedIn = true,
                    atomCores = 3000,
                ),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { online },
                    backend = backend,
                    rewardedAdGateway = ads,
                    onAlloyGranted = { amount -> totalAlloyGranted += amount },
                    ioDispatcher = dispatcher,
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            // Spend 600 Atom Cores on Alloy Reserve Pack -> grants 1,500 Alloy
            val alloyOutcome = repo.purchaseProduct(null, DefaultShopCatalog.PRODUCT_PACK_ALLOY_RESERVE)
            assertTrue(alloyOutcome is PurchaseOutcome.Verified)
            assertEquals(2400, repo.uiState.value.atomCores)
            assertEquals(1500, totalAlloyGranted)

            // Spend 2,200 Atom Cores on shop-exclusive Emerald Vector skin
            val skinOutcome = repo.purchaseProduct(null, SiloSkin.EMERALD_VECTOR.name)
            assertTrue(skinOutcome is PurchaseOutcome.Verified)
            assertEquals(200, repo.uiState.value.atomCores)
            assertTrue(SiloSkin.EMERALD_VECTOR.name in repo.uiState.value.ownedSkins)

            // Offline spend must fail closed without deducting cores
            online = false
            val offlineOutcome = repo.purchaseProduct(null, DefaultShopCatalog.PRODUCT_PACK_DRAFT_REROLLS)
            assertTrue(offlineOutcome is PurchaseOutcome.Failed)
            assertEquals(200, repo.uiState.value.atomCores)

            repo.release()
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
    fun restorePurchases_reconcilesPlayPurchasesAndSyncsCloudEntitlements() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(uid = "pilot-restore-2", pilotDisplayName = "Valkyrie", isSignedIn = true),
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
                    consumePlayPurchaseOverride = { true },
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
                repo.claimRemoveAdsDoubleCores(
                    runId = "run_perks_1",
                    baseDebriefCores = 220,
                )
            assertTrue(doubleClaim is RewardOutcome.Granted)
            assertEquals(220, (doubleClaim as RewardOutcome.Granted).atomCoresAwarded)
            assertEquals(5640, repo.uiState.value.atomCores)
            assertEquals(5640, db.monetizationCacheDao().getCacheOnce()?.atomCores)
            assertEquals(0, ads.showCount)

            val dupDouble =
                repo.claimRemoveAdsDoubleCores(
                    runId = "run_perks_1",
                    baseDebriefCores = 220,
                )
            assertTrue(dupDouble is RewardOutcome.FailedClosed)
            assertEquals(5640, repo.uiState.value.atomCores)

            // 3. Starter Kit bonus draft reroll decrements count in UI state and Room
            val reroll = repo.consumeBonusDraftReroll(runId = "run_perks_1", wave = 1)
            assertTrue(reroll is BonusRerollOutcome.Consumed)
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
            val offlineReroll = repo.consumeBonusDraftReroll(runId = "run_perks_2", wave = 1)
            assertTrue(offlineReroll is BonusRerollOutcome.FailedClosed)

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
                    consumePlayPurchaseOverride = { true },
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
            assertEquals(2, db.monetizationCacheDao().getCacheOnce()?.bonusDraftRerolls)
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
            assertEquals(350, (debriefOutcome as RewardOutcome.Granted).atomCoresAwarded)
            assertEquals(5550, repo.uiState.value.atomCores)
            assertEquals(1, backend.debriefBonusCallCount)

            // Syncing from cloud preserves the credited Atom Cores
            assertTrue(repo.syncCloudEntitlements())
            assertEquals(5550, repo.uiState.value.atomCores)
            assertEquals(5550, db.monetizationCacheDao().getCacheOnce()?.atomCores)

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
            assertFalse(repo.uiState.value.isBusy)
            assertEquals(5550, repo.uiState.value.atomCores)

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

    @Test
    fun ssvCustomDataPayload_containsOnlyPlacementAndRunId() {
        val json =
            JSONObject(
                buildSsvCustomDataJson(
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_77",
                ),
            )
        assertEquals("double_debrief_cores", json.getString("placement"))
        assertEquals("run_77", json.getString("runId"))
        assertFalse(json.has("baseDebriefCores"))
        assertEquals(2, json.length())
    }

    @Test
    fun doubleDebriefCores_ignoresLocalBaseDebriefCoresAndReflectsServerSyncedWallet() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(
                    uid = "pilot-ssv-1",
                    pilotDisplayName = "Hawk",
                    isSignedIn = true,
                    atomCores = 500,
                ),
            )
            // Server-side SSV callback credited +120 authoritative cores (ignoring client's local 2500 figure)
            backend.cloudWallets["pilot-ssv-1"] =
                CloudWalletSnapshot(
                    uid = "pilot-ssv-1",
                    pilotDisplayName = "Hawk",
                    atomCores = 620,
                    removeAdsOwned = false,
                    ownedSkins = emptySet(),
                    bonusDraftRerolls = 0,
                    lastSyncedEpochMs = 4000L,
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

            backend.cloudWallets["pilot-ssv-1"] = backend.cloudWallets["pilot-ssv-1"]!!.copy(atomCores = 740, lastSyncedEpochMs = 5000L)

            val outcome =
                repo.requestRewardedPlacement(
                    activity = null,
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    runId = "run_ssv_1",
                    baseDebriefCores = 2500,
                )
            assertTrue(outcome is RewardOutcome.Granted)
            val granted = outcome as RewardOutcome.Granted
            assertEquals(120, granted.atomCoresAwarded)
            assertEquals(740, repo.uiState.value.atomCores)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun initializePostFirstFrame_delegatesAppCheckSetupToInjectedInstaller() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()
            var installCount = 0
            var installedContext: Context? = null
            val installer =
                AppCheckProviderInstaller { ctx ->
                    installCount += 1
                    installedContext = ctx
                }

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { false },
                    backend = backend,
                    rewardedAdGateway = ads,
                    ioDispatcher = dispatcher,
                    appCheckInstaller = installer,
                )

            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            assertEquals(1, installCount)
            assertEquals(context, installedContext)
            assertTrue(repo.uiState.value.initialized)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun initializePostFirstFrame_hydratesRoomCacheEvenWhenAppCheckInstallerThrows() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            val ads = FakeRewardedAdGateway()
            var installAttempts = 0
            val failingInstaller =
                AppCheckProviderInstaller {
                    installAttempts += 1
                    throw IllegalStateException("Play Integrity unavailable")
                }

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(
                    uid = "pilot-non-play-1",
                    pilotDisplayName = "OfflinePilot",
                    isSignedIn = true,
                    atomCores = 900,
                    removeAdsOwned = true,
                    ownedSkinsCsv = SiloSkin.ARCTIC_AEGIS.name,
                    lastSyncedEpochMs = 1700000000000L,
                ),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { false },
                    backend = backend,
                    rewardedAdGateway = ads,
                    ioDispatcher = dispatcher,
                    appCheckInstaller = failingInstaller,
                )

            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            assertEquals(1, installAttempts)
            assertTrue(repo.uiState.value.initialized)
            assertEquals(900, repo.uiState.value.atomCores)
            assertTrue(repo.uiState.value.removeAdsOwned)
            assertEquals(setOf(SiloSkin.ARCTIC_AEGIS.name), repo.uiState.value.ownedSkins)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun initializePostFirstFrame_overlapsAdMobRemoteConfigAndCloudSyncInVirtualTime() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend =
                FakeBackend(
                    fetchWalletDelayMs = 400L,
                    fetchCatalogDelayMs = 500L,
                )
            backend.cloudWallets["pilot-parallel-1"] =
                CloudWalletSnapshot(
                    uid = "pilot-parallel-1",
                    pilotDisplayName = "Valkyrie",
                    atomCores = 3200,
                    removeAdsOwned = true,
                    ownedSkins = setOf(SiloSkin.SOLAR_TITAN.name),
                    bonusDraftRerolls = 2,
                    lastSyncedEpochMs = 5000L,
                )
            val ads = FakeRewardedAdGateway(initDelayMs = 300L)

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(
                    uid = "pilot-parallel-1",
                    pilotDisplayName = "Valkyrie",
                    isSignedIn = true,
                    atomCores = 100,
                    lastSyncedEpochMs = 1000L,
                ),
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

            val startTime = testScheduler.currentTime
            repo.initializePostFirstFrame()
            val elapsedMs = testScheduler.currentTime - startTime

            assertEquals(500L, elapsedMs)
            assertEquals(1, backend.walletFetchCount)
            assertEquals(1, backend.remoteCatalogFetchCount)
            assertTrue(repo.uiState.value.initialized)
            assertEquals(3200, repo.uiState.value.atomCores)
            assertTrue(repo.uiState.value.removeAdsOwned)
            assertEquals(setOf(SiloSkin.SOLAR_TITAN.name), repo.uiState.value.ownedSkins)
            assertEquals("remote-test-v2", repo.uiState.value.catalog.remoteConfigVersion)
            assertEquals(listOf("AdMob", "AppLovin", "Unity"), repo.uiState.value.activeMediationAdapters)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun syncCloudEntitlementsForUid_runsWalletFetchAndRemoteCatalogConcurrently() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend =
                FakeBackend(
                    fetchWalletDelayMs = 350L,
                    fetchCatalogDelayMs = 250L,
                )
            backend.cloudWallets["pilot-sync-1"] =
                CloudWalletSnapshot(
                    uid = "pilot-sync-1",
                    pilotDisplayName = "Nova",
                    atomCores = 2800,
                    removeAdsOwned = false,
                    ownedSkins = setOf(SiloSkin.ARCTIC_AEGIS.name),
                    bonusDraftRerolls = 4,
                    lastSyncedEpochMs = 7000L,
                )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = backend,
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                )

            val startTime = testScheduler.currentTime
            val synced = repo.syncCloudEntitlementsForUid("pilot-sync-1", "Nova")
            val elapsedMs = testScheduler.currentTime - startTime

            assertTrue(synced)
            assertEquals(350L, elapsedMs)
            assertEquals(2800, repo.uiState.value.atomCores)
            assertEquals("remote-test-v2", repo.uiState.value.catalog.remoteConfigVersion)

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun mergeRemoteCatalog_preservesLivePlayBillingDisplayPricesWhileUpdatingRemoteHeroFields() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = FakeBackend(),
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                )

            val currentCatalogWithLivePrices =
                DefaultShopCatalog.config.copy(
                    heroOffer = DefaultShopCatalog.config.heroOffer.copy(displayPrice = "€4.99"),
                    items =
                        DefaultShopCatalog.config.items.map { item ->
                            if (item.productId == DefaultShopCatalog.PRODUCT_STARTER_KIT) {
                                item.copy(displayPrice = "€1.99")
                            } else {
                                item
                            }
                        },
                )
            val remoteCatalog =
                DefaultShopCatalog.config.copy(
                    heroOffer =
                        DefaultShopCatalog.config.heroOffer.copy(
                            badgeText = "FLASH SALE · 2H LEFT",
                            title = "COMMANDER ELITE PACK",
                            displayPrice = "$4.99",
                        ),
                    remoteConfigVersion = "remote-v9",
                )

            val merged =
                repo.mergeRemoteCatalog(
                    currentCatalog = currentCatalogWithLivePrices,
                    remoteCatalog = remoteCatalog,
                    livePricesByProductId =
                        mapOf(
                            DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE to "€4.99",
                            DefaultShopCatalog.PRODUCT_STARTER_KIT to "€1.99",
                        ),
                )

            assertEquals("remote-v9", merged.remoteConfigVersion)
            assertEquals("FLASH SALE · 2H LEFT", merged.heroOffer.badgeText)
            assertEquals("COMMANDER ELITE PACK", merged.heroOffer.title)
            assertEquals("€4.99", merged.heroOffer.displayPrice)
            assertEquals(
                "€1.99",
                merged.items.first { it.productId == DefaultShopCatalog.PRODUCT_STARTER_KIT }.displayPrice,
            )

            repo.release()
            testScheduler.advanceUntilIdle()
        }

    @Test
    fun firebaseBackend_reusesFunctionWalletAndEntitlementsPayloadAndFallsBackWhenMissing() =
        runTest {
            var fallbackFetchCount = 0
            val fallbackSnapshot =
                CloudWalletSnapshot(
                    uid = "pilot-fn-1",
                    pilotDisplayName = "Commander",
                    atomCores = 999,
                    removeAdsOwned = false,
                    ownedSkins = setOf(SiloSkin.OBSIDIAN_STEALTH.name),
                    bonusDraftRerolls = 1,
                    lastSyncedEpochMs = 8888L,
                )

            var nextFunctionResponse: Map<String, Any?> =
                mapOf(
                    "verified" to true,
                    "message" to "Purchase verified on server, acknowledged, and synced.",
                    "wallet" to
                        mapOf(
                            "atomCores" to 4200,
                            "bonusDraftRerolls" to 3,
                            "updatedAtMs" to 123456L,
                        ),
                    "entitlements" to
                        mapOf(
                            "removeAdsOwned" to true,
                            "ownedSkins" to listOf(SiloSkin.ARCTIC_AEGIS.name),
                            "updatedAtMs" to 123456L,
                        ),
                )

            val backend =
                FirebaseCloudMonetizationBackend(
                    context = context,
                    isFirebaseReadyProvider = { true },
                    currentDisplayNameProvider = { "Commander" },
                    callHttpsFunction = { _, _ -> nextFunctionResponse },
                    walletFetcherOverride = { _ ->
                        fallbackFetchCount += 1
                        fallbackSnapshot
                    },
                )

            val verifyOutcome =
                backend.verifyPlayPurchase(
                    uid = "pilot-fn-1",
                    productId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
                    purchaseToken = "tok-fn-1",
                    orderId = "GPA.999",
                )
            assertTrue(verifyOutcome is PurchaseOutcome.Verified)
            val verifiedWallet = (verifyOutcome as PurchaseOutcome.Verified).updatedWallet
            assertEquals(0, fallbackFetchCount)
            assertEquals(4200, verifiedWallet?.atomCores)
            assertEquals(3, verifiedWallet?.bonusDraftRerolls)
            assertEquals(true, verifiedWallet?.removeAdsOwned)
            assertEquals(setOf(SiloSkin.ARCTIC_AEGIS.name), verifiedWallet?.ownedSkins)
            assertEquals(123456L, verifiedWallet?.lastSyncedEpochMs)
            assertEquals("Commander", verifiedWallet?.pilotDisplayName)

            nextFunctionResponse =
                mapOf(
                    "verified" to true,
                    "code" to "UNLOCKED",
                    "wallet" to
                        mapOf(
                            "atomCores" to 2400,
                            "bonusDraftRerolls" to 3,
                            "updatedAtMs" to 223456L,
                        ),
                    "entitlements" to
                        mapOf(
                            "removeAdsOwned" to true,
                            "ownedSkins" to listOf(SiloSkin.ARCTIC_AEGIS.name, SiloSkin.SOLAR_TITAN.name),
                            "updatedAtMs" to 223456L,
                        ),
                )

            val spendOutcome = backend.spendAtomCoresForSkin("pilot-fn-1", SiloSkin.SOLAR_TITAN.name, 1800)
            assertTrue(spendOutcome is PurchaseOutcome.Verified)
            val spendWallet = (spendOutcome as PurchaseOutcome.Verified).updatedWallet
            assertEquals(0, fallbackFetchCount)
            assertEquals(2400, spendWallet?.atomCores)
            assertEquals(setOf(SiloSkin.ARCTIC_AEGIS.name, SiloSkin.SOLAR_TITAN.name), spendWallet?.ownedSkins)
            assertEquals(223456L, spendWallet?.lastSyncedEpochMs)

            nextFunctionResponse = mapOf("verified" to true, "message" to "Verified without payload.")
            val fallbackOutcome =
                backend.verifyPlayPurchase(
                    uid = "pilot-fn-1",
                    productId = DefaultShopCatalog.PRODUCT_CORES_1000,
                    purchaseToken = "tok-fn-2",
                    orderId = null,
                )
            assertTrue(fallbackOutcome is PurchaseOutcome.Verified)
            assertEquals(1, fallbackFetchCount)
            assertEquals(fallbackSnapshot, (fallbackOutcome as PurchaseOutcome.Verified).updatedWallet)
        }

    @Test
    fun reconcilePendingPlayPurchases_limitsInFlightToThreeAndKeepsNewestSnapshotOnOutOfOrderResponses() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val inFlight = AtomicInteger(0)
            val maxInFlight = AtomicInteger(0)

            val responsePlan =
                mapOf(
                    "tok-1" to Triple(400L, 1000, 1000L),
                    "tok-2" to Triple(100L, 2000, 2000L),
                    "tok-3" to Triple(200L, 3000, 3000L),
                    "tok-4" to Triple(150L, 6000, 6000L),
                    "tok-5" to Triple(350L, 4000, 4000L),
                    "tok-6" to Triple(300L, 5000, 5000L),
                )

            val backend =
                FakeBackend(
                    verifyHandler = { uid, productId, token, _ ->
                        val active = inFlight.incrementAndGet()
                        maxInFlight.accumulateAndGet(active, ::maxOf)
                        try {
                            val (delayMs, cores, epochMs) = responsePlan.getValue(token)
                            delay(delayMs)
                            PurchaseOutcome.Verified(
                                productId = productId,
                                message = "Verified $token",
                                updatedWallet =
                                    CloudWalletSnapshot(
                                        uid = uid,
                                        pilotDisplayName = "Reconciler",
                                        atomCores = cores,
                                        removeAdsOwned = false,
                                        ownedSkins = emptySet(),
                                        bonusDraftRerolls = 0,
                                        lastSyncedEpochMs = epochMs,
                                    ),
                            )
                        } finally {
                            inFlight.decrementAndGet()
                        }
                    },
                )

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(
                    uid = "pilot-reconcile-1",
                    pilotDisplayName = "Reconciler",
                    isSignedIn = true,
                    atomCores = 500,
                    lastSyncedEpochMs = 500L,
                ),
            )

            val repo =
                CloudMonetizationRepository(
                    context = context,
                    cacheDao = db.monetizationCacheDao(),
                    connectivityChecker = NetworkConnectivityChecker { true },
                    backend = backend,
                    rewardedAdGateway = FakeRewardedAdGateway(),
                    ioDispatcher = dispatcher,
                )
            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            val pendingPurchases =
                responsePlan.keys.map { token ->
                    CloudMonetizationRepository.PendingPlayPurchase(
                        productId = DefaultShopCatalog.PRODUCT_CORES_1000,
                        purchaseToken = token,
                        orderId = "GPA.$token",
                    )
                }

            repo.reconcilePendingPlayPurchases(pendingPurchases)
            testScheduler.advanceUntilIdle()

            assertEquals(CloudMonetizationRepository.MAX_CONCURRENT_PURCHASE_VERIFICATIONS, maxInFlight.get())
            assertEquals(6000, repo.uiState.value.atomCores)
            assertEquals(6000L, repo.uiState.value.lastSyncedEpochMs)
            assertFalse(repo.uiState.value.isBusy)

            val cached = db.monetizationCacheDao().getCacheOnce()
            assertEquals(6000, cached?.atomCores)
            assertEquals(6000L, cached?.lastSyncedEpochMs)

            repo.release()
            testScheduler.advanceUntilIdle()
        }
}
