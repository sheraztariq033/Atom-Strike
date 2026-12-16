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
import com.example.monetization.FirebaseCloudMonetizationBackend
import com.example.monetization.NetworkConnectivityChecker
import com.example.monetization.PurchaseOutcome
import com.example.monetization.RewardOutcome
import com.example.monetization.RewardedAdGateway
import com.example.monetization.RewardedPlacement
import com.example.monetization.ShopCatalogConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
        val usedTokens = mutableSetOf<String>()
        var remoteCatalogFetchCount: Int = 0
        var walletFetchCount: Int = 0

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
        ): PurchaseOutcome {
            verifyHandler?.let { return it(uid, productId, purchaseToken, orderId) }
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

            // Overlapping AdMob (300ms), Wallet sync (400ms), and Remote Config (500ms) takes max(300, 400, 500) = 500ms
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
    fun initializePostFirstFrame_fetchesRemoteCatalogConfigOnlyOnceForSignedInOnlineUser() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = FakeBackend()
            backend.cloudWallets["pilot-once-1"] =
                CloudWalletSnapshot(
                    uid = "pilot-once-1",
                    pilotDisplayName = "Orion",
                    atomCores = 1500,
                    removeAdsOwned = false,
                    ownedSkins = emptySet(),
                    bonusDraftRerolls = 1,
                    lastSyncedEpochMs = 4000L,
                )
            val ads = FakeRewardedAdGateway()

            db.monetizationCacheDao().upsertCache(
                MonetizationCacheEntity(
                    uid = "pilot-once-1",
                    pilotDisplayName = "Orion",
                    isSignedIn = true,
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

            repo.initializePostFirstFrame()
            testScheduler.advanceUntilIdle()

            assertEquals(1, backend.remoteCatalogFetchCount)
            assertEquals(1, backend.walletFetchCount)
            assertEquals(1500, repo.uiState.value.atomCores)
            assertEquals(CloudSyncStatus.CLOUD_SYNCED, repo.uiState.value.syncStatus)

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

            // Missing wallet/entitlements maps trigger clean fallback to fetchWalletAndEntitlements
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

            // Intentionally configure delays so an older timestamp (1000L) returns AFTER a newer timestamp (6000L)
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
