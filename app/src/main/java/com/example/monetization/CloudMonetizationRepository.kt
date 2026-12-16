package com.example.monetization

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.example.BuildConfig
import com.example.data.MonetizationCacheDao
import com.example.data.MonetizationCacheEntity
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Lightweight representation of an active Google Play Billing purchase for reconciliation and testing.
 */
data class PlayPurchaseRecord(
    val productId: String,
    val purchaseToken: String,
    val orderId: String? = null,
    val isAcknowledged: Boolean = false,
)

/**
 * Abstraction over Firebase Cloud Functions & Firestore cloud operations so
 * [CloudMonetizationRepository] can be tested deterministically without live network access.
 */
interface CloudMonetizationBackend {
    suspend fun fetchWalletAndEntitlements(uid: String): CloudWalletSnapshot?

    suspend fun verifyPlayPurchase(
        uid: String,
        productId: String,
        purchaseToken: String,
        orderId: String?,
        isRestore: Boolean = false,
    ): PurchaseOutcome

    suspend fun spendAtomCoresForSkin(
        uid: String,
        skinId: String,
        coreCost: Int,
    ): PurchaseOutcome

    suspend fun claimRunDebriefCores(
        uid: String,
        runId: String,
        wave: Int,
        kills: Int,
        bossesDefeated: Int,
    ): ServerWalletMutationResult

    suspend fun claimRemoveAdsDoubleCores(
        uid: String,
        runId: String,
        baseDebriefCores: Int,
    ): ServerWalletMutationResult

    suspend fun consumeBonusDraftReroll(
        uid: String,
        runId: String,
        wave: Int,
    ): BonusRerollOutcome

    suspend fun claimRemoveAdsDebriefBonus(
        uid: String,
        runId: String,
        baseDebriefCores: Int,
    ): RewardOutcome

    suspend fun spendAtomCores(
        uid: String,
        itemId: String,
        coreCost: Int,
    ): PurchaseOutcome = spendAtomCoresForSkin(uid, itemId, coreCost)
    suspend fun fetchRemoteCatalogConfig(currentCatalog: ShopCatalogConfig): ShopCatalogConfig
}

internal fun parseHeroOfferConfig(
    jsonStr: String,
    fallback: HeroOfferConfig,
): HeroOfferConfig {
    if (jsonStr.isBlank()) return fallback
    return runCatching {
        val json = JSONObject(jsonStr)
        val rawExpiry =
            if (json.has("expiresAtEpochMs") && !json.isNull("expiresAtEpochMs")) {
                json.optLong("expiresAtEpochMs", 0L).takeIf { it > 0L }
            } else {
                null
            }
        fallback.copy(
            productId = json.optString("productId", fallback.productId).ifBlank { fallback.productId },
            badgeText = json.optString("badgeText", fallback.badgeText).ifBlank { fallback.badgeText },
            title = json.optString("title", fallback.title).ifBlank { fallback.title },
            description = json.optString("description", fallback.description).ifBlank { fallback.description },
            originalPriceLabel = json.optString("originalPriceLabel", fallback.originalPriceLabel),
            displayPrice = json.optString("displayPrice", fallback.displayPrice).ifBlank { fallback.displayPrice },
            expiresAtEpochMs = rawExpiry,
        )
    }.getOrDefault(fallback)
}

class FirebaseCloudMonetizationBackend(
    private val context: Context,
) : CloudMonetizationBackend {
    private fun isFirebaseReady(): Boolean = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    override suspend fun fetchWalletAndEntitlements(uid: String): CloudWalletSnapshot? {
        if (!isFirebaseReady() || uid.isBlank()) return null
        return runCatching {
            val firestore = FirebaseFirestore.getInstance()
            val walletDoc =
                firestore
                    .collection("users")
                    .document(uid)
                    .collection("monetization")
                    .document("wallet")
                    .get()
                    .await()
            val entitlementsDoc =
                firestore
                    .collection("users")
                    .document(uid)
                    .collection("monetization")
                    .document("entitlements")
                    .get()
                    .await()

            val cores = (walletDoc.getLong("atomCores") ?: 0L).toInt().coerceAtLeast(0)
            val bonusRerolls = (walletDoc.getLong("bonusDraftRerolls") ?: 0L).toInt().coerceAtLeast(0)
            val removeAds = entitlementsDoc.getBoolean("removeAdsOwned") ?: false
            val ownedSkins =
                (entitlementsDoc.get("ownedSkins") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.toSet()
                    ?: emptySet()
            val displayName =
                FirebaseAuth
                    .getInstance()
                    .currentUser
                    ?.displayName
                    .orEmpty()

            CloudWalletSnapshot(
                uid = uid,
                pilotDisplayName = displayName.ifBlank { "PILOT ACCOUNT" },
                atomCores = cores,
                removeAdsOwned = removeAds,
                ownedSkins = ownedSkins,
                bonusDraftRerolls = bonusRerolls,
                lastSyncedEpochMs = System.currentTimeMillis(),
            )
        }.getOrNull()
    }

    override suspend fun verifyPlayPurchase(
        uid: String,
        productId: String,
        purchaseToken: String,
        orderId: String?,
        isRestore: Boolean,
    ): PurchaseOutcome {
        if (!isFirebaseReady()) {
            return PurchaseOutcome.Failed("Cloud verification service not initialized.")
        }
        return runCatching {
            val payload =
                hashMapOf<String, Any>(
                    "productId" to productId,
                    "purchaseToken" to purchaseToken,
                    "packageName" to context.packageName,
                    "isRestore" to isRestore,
                ).apply {
                    if (!orderId.isNullOrBlank()) put("orderId", orderId)
                }
            val result =
                FirebaseFunctions
                    .getInstance()
                    .getHttpsCallable("verifyPlayPurchase")
                    .call(payload)
                    .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.getData() as? Map<String, Any?> ?: emptyMap()
            val verified = data["verified"] as? Boolean ?: false
            val consumable =
                data["consumable"] as? Boolean
                    ?: (productId in DefaultShopCatalog.consumablePlayBillingProductIds)
            if (!verified) {
                val reason = data["reason"] as? String ?: "Receipt verification rejected."
                PurchaseOutcome.Failed(reason, retryable = false)
            } else {
                val refreshed = fetchWalletAndEntitlements(uid)
                PurchaseOutcome.Verified(
                    productId = productId,
                    message = data["message"] as? String ?: "Purchase verified and synced to cloud.",
                    updatedWallet = refreshed,
                    consumable = consumable,
                )
            }
        }.getOrElse { error ->
            PurchaseOutcome.Failed(
                reason = error.localizedMessage ?: "Failed to verify purchase with server. Please retry.",
                retryable = true,
            )
        }
    }

    override suspend fun spendAtomCoresForSkin(
        uid: String,
        skinId: String,
        coreCost: Int,
    ): PurchaseOutcome = spendAtomCores(uid, skinId, coreCost)

    override suspend fun spendAtomCores(
        uid: String,
        itemId: String,
        coreCost: Int,
    ): PurchaseOutcome {
        if (!isFirebaseReady()) {
            return PurchaseOutcome.Failed("Cloud verification service not initialized.")
        }
        return runCatching {
            val payload =
                hashMapOf(
                    "itemId" to itemId,
                    "skinId" to itemId,
                    "coreCost" to coreCost,
                )
            val result =
                FirebaseFunctions
                    .getInstance()
                    .getHttpsCallable("spendAtomCores")
                    .call(payload)
                    .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.getData() as? Map<String, Any?> ?: emptyMap()
            val verified = data["verified"] as? Boolean ?: false
            if (!verified) {
                PurchaseOutcome.Failed(
                    reason = data["reason"] as? String ?: "Insufficient Atom Cores or item unavailable.",
                    retryable = false,
                )
            } else {
                val refreshed = fetchWalletAndEntitlements(uid)
                val alloyGranted = (data["alloyGranted"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
                val message =
                    data["message"] as? String
                        ?: if (alloyGranted > 0) {
                            "Pack fulfilled: +$alloyGranted Hangar Alloy added."
                        } else {
                            "Item unlocked and synced across devices."
                        }
                PurchaseOutcome.Verified(
                    productId = itemId,
                    message = message,
                    updatedWallet = refreshed,
                    alloyGranted = alloyGranted,
                )
            }
        }.getOrElse { error ->
            PurchaseOutcome.Failed(
                reason = error.localizedMessage ?: "Unable to verify Atom Core purchase. Please retry.",
                retryable = true,
            )
        }
    }

    override suspend fun claimRunDebriefCores(
        uid: String,
        runId: String,
        wave: Int,
        kills: Int,
        bossesDefeated: Int,
    ): ServerWalletMutationResult =
        invokeWalletMutationCallable(
            uid = uid,
            functionName = "claimRunDebriefCores",
            payload =
                hashMapOf(
                    "runId" to runId,
                    "wave" to wave,
                    "kills" to kills,
                    "bossesDefeated" to bossesDefeated,
                ),
            defaultSuccessMessage = "Debrief Atom Cores credited to cloud wallet.",
            defaultFailureMessage = "Unable to credit debrief Atom Cores. Please retry.",
        )

    override suspend fun claimRemoveAdsDoubleCores(
        uid: String,
        runId: String,
        baseDebriefCores: Int,
    ): ServerWalletMutationResult =
        invokeWalletMutationCallable(
            uid = uid,
            functionName = "claimRemoveAdsDoubleCores",
            payload =
                hashMapOf(
                    "runId" to runId,
                    "baseDebriefCores" to baseDebriefCores,
                ),
            defaultSuccessMessage = "Remove Ads Pass active — 2x debrief Atom Cores credited.",
            defaultFailureMessage = "Unable to verify Remove Ads 2x cores claim. Please retry.",
        )

    private suspend fun invokeWalletMutationCallable(
        uid: String,
        functionName: String,
        payload: HashMap<String, Any>,
        defaultSuccessMessage: String,
        defaultFailureMessage: String,
    ): ServerWalletMutationResult {
        if (!isFirebaseReady()) {
            return ServerWalletMutationResult.Failure(
                reason = "Cloud verification service not initialized. Reconnect and retry.",
                code = "FIREBASE_NOT_READY",
                retryable = true,
            )
        }
        return runCatching {
            val result =
                FirebaseFunctions
                    .getInstance()
                    .getHttpsCallable(functionName)
                    .call(payload)
                    .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.getData() as? Map<String, Any?> ?: emptyMap()
            val verified = data["verified"] as? Boolean ?: false
            val code = data["code"] as? String ?: if (verified) "OK" else "REJECTED"
            if (!verified) {
                ServerWalletMutationResult.Failure(
                    reason = data["reason"] as? String ?: defaultFailureMessage,
                    code = code,
                    retryable = false,
                )
            } else {
                val parsedWallet = parseWalletSnapshot(uid, data) ?: fetchWalletAndEntitlements(uid)
                val coresAwarded = (data["coresAwarded"] as? Number)?.toInt() ?: 0
                ServerWalletMutationResult.Success(
                    code = code,
                    message = data["message"] as? String ?: defaultSuccessMessage,
                    coresAwarded = coresAwarded,
                    updatedWallet = parsedWallet,
                )
            }
        }.getOrElse { error ->
            ServerWalletMutationResult.Failure(
                reason = error.localizedMessage ?: defaultFailureMessage,
                code = "NETWORK_OR_SERVER_ERROR",
                retryable = true,
            )
        }
    }

    private fun parseWalletSnapshot(
        uid: String,
        data: Map<String, Any?>,
    ): CloudWalletSnapshot? {
        @Suppress("UNCHECKED_CAST")
        val walletMap = data["wallet"] as? Map<String, Any?> ?: return null

        @Suppress("UNCHECKED_CAST")
        val entMap = data["entitlements"] as? Map<String, Any?>
        val cores = (walletMap["atomCores"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val bonusRerolls = (walletMap["bonusDraftRerolls"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val removeAds = entMap?.get("removeAdsOwned") as? Boolean ?: false
        val ownedSkins =
            (entMap?.get("ownedSkins") as? List<*>)
                ?.mapNotNull { it as? String }
                ?.toSet()
                ?: emptySet()
        val displayName =
            runCatching {
                FirebaseAuth
                    .getInstance()
                    .currentUser
                    ?.displayName
                    .orEmpty()
            }.getOrDefault("")
        val syncedMs = (walletMap["updatedAtMs"] as? Number)?.toLong() ?: System.currentTimeMillis()
        return CloudWalletSnapshot(
            uid = uid,
            pilotDisplayName = displayName.ifBlank { "PILOT ACCOUNT" },
            atomCores = cores,
            removeAdsOwned = removeAds,
            ownedSkins = ownedSkins,
            bonusDraftRerolls = bonusRerolls,
            lastSyncedEpochMs = syncedMs,
        )
    }

    override suspend fun consumeBonusDraftReroll(
        uid: String,
        runId: String,
        wave: Int,
    ): BonusRerollOutcome {
        if (!isFirebaseReady()) {
            return BonusRerollOutcome.FailedClosed("Cloud verification service not initialized. Please retry.")
        }
        return runCatching {
            val payload =
                hashMapOf<String, Any>(
                    "runId" to runId,
                    "wave" to wave,
                )
            val result =
                FirebaseFunctions
                    .getInstance()
                    .getHttpsCallable("consumeBonusDraftReroll")
                    .call(payload)
                    .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.getData() as? Map<String, Any?> ?: emptyMap()
            val verified = data["verified"] as? Boolean ?: false
            if (!verified) {
                val reason = data["reason"] as? String ?: "Unable to redeem Starter Kit reroll. Please retry."
                BonusRerollOutcome.FailedClosed(reason)
            } else {
                val refreshed = fetchWalletAndEntitlements(uid)

                @Suppress("UNCHECKED_CAST")
                val walletMap = data["wallet"] as? Map<String, Any?>
                val remaining =
                    refreshed?.bonusDraftRerolls
                        ?: (walletMap?.get("bonusDraftRerolls") as? Number)?.toInt()?.coerceAtLeast(0)
                        ?: 0
                BonusRerollOutcome.Consumed(
                    remainingRerolls = remaining,
                    message = data["message"] as? String ?: "Starter Kit draft reroll verified and applied.",
                    updatedWallet = refreshed,
                )
            }
        }.getOrElse { error ->
            BonusRerollOutcome.FailedClosed(
                reason = error.localizedMessage ?: "Unable to verify Starter Kit reroll. Reconnect and retry.",
            )
        }
    }

    override suspend fun claimRemoveAdsDebriefBonus(
        uid: String,
        runId: String,
        baseDebriefCores: Int,
    ): RewardOutcome {
        if (!isFirebaseReady()) {
            return RewardOutcome.FailedClosed(
                placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                reason = "Cloud verification service not initialized. Please retry.",
            )
        }
        return runCatching {
            val payload =
                hashMapOf<String, Any>(
                    "runId" to runId,
                    "baseDebriefCores" to baseDebriefCores,
                )
            val result =
                FirebaseFunctions
                    .getInstance()
                    .getHttpsCallable("claimRemoveAdsDebriefBonus")
                    .call(payload)
                    .await()

            @Suppress("UNCHECKED_CAST")
            val data = result.getData() as? Map<String, Any?> ?: emptyMap()
            val verified = data["verified"] as? Boolean ?: false
            if (!verified) {
                RewardOutcome.FailedClosed(
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    reason = data["reason"] as? String ?: "Unable to verify 2x debrief bonus. Please retry.",
                )
            } else {
                val refreshed = fetchWalletAndEntitlements(uid)
                val awarded = (data["coresAwarded"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
                RewardOutcome.Granted(
                    placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                    atomCoresAwarded = awarded,
                    instantClaim = true,
                    message = data["message"] as? String ?: "2x Atom Cores verified and credited.",
                    updatedWallet = refreshed,
                )
            }
        }.getOrElse { error ->
            RewardOutcome.FailedClosed(
                placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                reason = error.localizedMessage ?: "Unable to verify 2x debrief bonus. Reconnect and retry.",
            )
        }
    }

    override suspend fun fetchRemoteCatalogConfig(currentCatalog: ShopCatalogConfig): ShopCatalogConfig {
        if (!isFirebaseReady()) return currentCatalog
        return runCatching {
            val remoteConfig = FirebaseRemoteConfig.getInstance()
            val settings =
                FirebaseRemoteConfigSettings
                    .Builder()
                    .setMinimumFetchIntervalInSeconds(if (BuildConfig.DEBUG) 60L else 3600L)
                    .build()
            remoteConfig.setConfigSettingsAsync(settings).await()
            remoteConfig.fetchAndActivate().await()

            val heroJsonStr = remoteConfig.getString("shop_hero_offer_json")
            val version = remoteConfig.getString("shop_catalog_version").ifBlank { "remote-v1" }
            val updatedHero = parseHeroOfferConfig(heroJsonStr, currentCatalog.heroOffer)
            currentCatalog.copy(heroOffer = updatedHero, remoteConfigVersion = version)
        }.getOrDefault(currentCatalog)
    }
}

/**
 * Server-verified cloud monetization repository backed by Firebase Auth + Credential Manager,
 * App Check, Firestore, Remote Config, Cloud Functions, Play Billing v7, AdMob SSV mediation,
 * and local Room cache ([MonetizationCacheDao]) for offline resilience.
 */
class CloudMonetizationRepository(
    private val context: Context,
    private val cacheDao: MonetizationCacheDao,
    private val connectivityChecker: NetworkConnectivityChecker = AndroidNetworkConnectivityChecker(context),
    private val backend: CloudMonetizationBackend = FirebaseCloudMonetizationBackend(context),
    private val rewardedAdGateway: RewardedAdGateway = AdMediationManager(context),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onAlloyGranted: (suspend (Int) -> Unit)? = null,
    private val queryPlayPurchasesOverride: (suspend () -> List<PlayPurchaseRecord>)? = null,
    private val consumePlayPurchaseOverride: (suspend (String) -> Boolean)? = null,
) : MonetizationGateway,
    PurchasesUpdatedListener {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _uiState = MutableStateFlow(MonetizationUiState())
    override val uiState: StateFlow<MonetizationUiState> = _uiState.asStateFlow()

    private var billingClient: BillingClient? = null
    private var billingReconnectAttempts = 0
    private var billingReconnectJob: Job? = null
    private val liveProductDetails = ConcurrentHashMap<String, ProductDetails>()
    private var walletListener: ListenerRegistration? = null
    private var entitlementsListener: ListenerRegistration? = null
    private val enablePlatformSdks: Boolean = backend is FirebaseCloudMonetizationBackend

    override suspend fun initializePostFirstFrame() =
        withContext(ioDispatcher) {
            // 1. Hydrate immediately from local Room cache so offline play has entitlements ready
            val cached = cacheDao.getCacheOnce()
            val online = connectivityChecker.isOnline()
            applyCachedEntity(cached, online)

            // Observe Room cache continuously
            scope.launch {
                cacheDao.observeCache().collect { entity ->
                    applyCachedEntity(entity, connectivityChecker.isOnline())
                }
            }

            // 2. Initialize Firebase App Check cleanly off-frame
            if (enablePlatformSdks) {
                initializeFirebaseAppCheck()
            }

            // 3. Initialize AdMob mediation adapters off-frame
            val adapters = if (online) rewardedAdGateway.initialize() else emptyList()

            // 4. Initialize Google Play Billing v7 client
            if (enablePlatformSdks) {
                initializePlayBilling()
            }

            // 5. Fetch Remote Config offers & sync cloud entitlements if signed in & online
            val updatedCatalog =
                if (online) {
                    backend.fetchRemoteCatalogConfig(_uiState.value.catalog)
                } else {
                    _uiState.value.catalog
                }

            _uiState.update {
                it.copy(
                    initialized = true,
                    isOnline = online,
                    catalog = updatedCatalog,
                    activeMediationAdapters = adapters,
                )
            }

            val currentUid = (if (enablePlatformSdks) resolveCurrentFirebaseUid() else null) ?: cached?.uid.orEmpty()
            if (currentUid.isNotBlank() && online) {
                if (enablePlatformSdks) {
                    attachFirestoreRealtimeListeners(currentUid)
                }
                syncCloudEntitlements()
            }
        }

    private fun applyCachedEntity(
        entity: MonetizationCacheEntity?,
        online: Boolean,
    ) {
        if (entity == null) {
            _uiState.update {
                it.copy(
                    isOnline = online,
                    syncStatus = if (online) CloudSyncStatus.GUEST_LOCAL else CloudSyncStatus.OFFLINE_CACHE,
                )
            }
            return
        }
        val status =
            when {
                !online -> CloudSyncStatus.OFFLINE_CACHE
                entity.isSignedIn && entity.uid.isNotBlank() -> CloudSyncStatus.CLOUD_SYNCED
                else -> CloudSyncStatus.GUEST_LOCAL
            }
        _uiState.update { current ->
            if (entity.uid == current.uid && entity.lastSyncedEpochMs < current.lastSyncedEpochMs) {
                current.copy(isOnline = online)
            } else {
                current.copy(
                    isOnline = online,
                    isSignedIn = entity.isSignedIn,
                    uid = entity.uid,
                    pilotDisplayName = entity.pilotDisplayName,
                    syncStatus = status,
                    atomCores = entity.atomCores,
                    removeAdsOwned = entity.removeAdsOwned,
                    ownedSkins = entity.ownedSkinsSet(),
                    bonusDraftRerolls = entity.bonusDraftRerolls,
                    lastSyncedEpochMs = entity.lastSyncedEpochMs,
                )
            }
        }
    }

    private fun initializeFirebaseAppCheck() {
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                val appCheck = FirebaseAppCheck.getInstance()
                if (BuildConfig.DEBUG) {
                    appCheck.installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance(),
                    )
                } else {
                    val siteKeyResId =
                        context.resources.getIdentifier(
                            "firebase_appcheck_recaptcha_site_key",
                            "string",
                            context.packageName,
                        )
                    val siteKey = if (siteKeyResId != 0) context.getString(siteKeyResId) else ""
                    if (siteKey.isNotBlank()) {
                        appCheck.installAppCheckProviderFactory(
                            RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                        )
                    } else {
                        appCheck.installAppCheckProviderFactory(
                            PlayIntegrityAppCheckProviderFactory.getInstance(),
                        )
                    }
                }
            }
        }
    }

    private fun resolveCurrentFirebaseUid(): String? =
        runCatching {
            if (!enablePlatformSdks || FirebaseApp.getApps(context).isEmpty()) {
                null
            } else {
                FirebaseAuth.getInstance().currentUser?.uid
            }
        }.getOrNull()

    private fun initializePlayBilling() {
        runCatching {
            val client =
                BillingClient
                    .newBuilder(context)
                    .setListener(this)
                    .enablePendingPurchases(
                        PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
                    ).build()
            billingClient = client
            startBillingConnection(client)
        }
    }

    private fun startBillingConnection(
        client: BillingClient,
        onConnected: ((Boolean) -> Unit)? = null,
    ) {
        runCatching {
            client.startConnection(
                object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            billingReconnectAttempts = 0
                            billingReconnectJob?.cancel()
                            billingReconnectJob = null
                            onConnected?.invoke(true)
                            scope.launch {
                                queryLivePlayProducts()
                                reconcileUnverifiedPlayPurchases(includeAcknowledged = false)
                            }
                        } else {
                            onConnected?.invoke(false)
                            scheduleBillingReconnect()
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        scheduleBillingReconnect()
                    }
                },
            )
        }.onFailure {
            onConnected?.invoke(false)
            scheduleBillingReconnect()
        }
    }

    private fun scheduleBillingReconnect() {
        val client = billingClient ?: return
        if (billingReconnectAttempts >= MAX_BILLING_RECONNECT_ATTEMPTS) return
        if (billingReconnectJob?.isActive == true) return
        val delayMs = (INITIAL_BILLING_RECONNECT_DELAY_MS shl billingReconnectAttempts).coerceAtMost(MAX_BILLING_RECONNECT_DELAY_MS)
        billingReconnectAttempts += 1
        billingReconnectJob =
            scope.launch {
                delay(delayMs)
                if (billingClient === client && !client.isReady) {
                    startBillingConnection(client)
                }
            }
    }

    private suspend fun ensureBillingReady(): Boolean {
        if (queryPlayPurchasesOverride != null) return true
        if (!enablePlatformSdks) return false
        var client = billingClient
        if (client == null) {
            initializePlayBilling()
            client = billingClient ?: return false
        }
        if (client.isReady) return true
        billingReconnectAttempts = 0
        billingReconnectJob?.cancel()
        billingReconnectJob = null
        return withTimeoutOrNull(BILLING_RECONNECT_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                startBillingConnection(client) { connected ->
                    if (cont.isActive) cont.resume(connected)
                }
            }
        } ?: false
    }

    private suspend fun queryLivePlayProducts() {
        val client = billingClient ?: return
        if (!client.isReady) return
        val productList =
            DefaultShopCatalog.allPlayBillingProductIds.map { sku ->
                QueryProductDetailsParams.Product
                    .newBuilder()
                    .setProductId(sku)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            }
        val params =
            QueryProductDetailsParams
                .newBuilder()
                .setProductList(productList)
                .build()

        val details =
            suspendCancellableCoroutine<List<ProductDetails>> { cont ->
                client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
                    if (cont.isActive) {
                        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            cont.resume(productDetailsList)
                        } else {
                            cont.resume(emptyList())
                        }
                    }
                }
            }
        if (details.isEmpty()) return

        details.forEach { liveProductDetails[it.productId] = it }
        _uiState.update { state ->
            val heroPrice =
                liveProductDetails[state.catalog.heroOffer.productId]
                    ?.oneTimePurchaseOfferDetails
                    ?.formattedPrice
                    ?: state.catalog.heroOffer.displayPrice
            val updatedItems =
                state.catalog.items.map { item ->
                    val livePrice =
                        liveProductDetails[item.productId]
                            ?.oneTimePurchaseOfferDetails
                            ?.formattedPrice
                    if (livePrice != null) item.copy(displayPrice = livePrice) else item
                }
            state.copy(
                catalog =
                    state.catalog.copy(
                        heroOffer = state.catalog.heroOffer.copy(displayPrice = heroPrice),
                        items = updatedItems,
                    ),
            )
        }
    }

    private suspend fun queryActivePlayPurchases(): List<PlayPurchaseRecord> {
        queryPlayPurchasesOverride?.let { return it() }
        val client = billingClient ?: return emptyList()
        if (!client.isReady) return emptyList()
        val params =
            QueryPurchasesParams
                .newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        val purchases =
            suspendCancellableCoroutine<List<Purchase>> { cont ->
                client.queryPurchasesAsync(params) { result, list ->
                    if (cont.isActive) {
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            cont.resume(list)
                        } else {
                            cont.resume(emptyList())
                        }
                    }
                }
            }
        return purchases.mapNotNull { purchase ->
            if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return@mapNotNull null
            val productId = purchase.products.firstOrNull() ?: return@mapNotNull null
            PlayPurchaseRecord(
                productId = productId,
                purchaseToken = purchase.purchaseToken,
                orderId = purchase.orderId,
                isAcknowledged = purchase.isAcknowledged,
            )
        }
    }

    private suspend fun consumePlayPurchase(purchaseToken: String): Boolean {
        consumePlayPurchaseOverride?.let { return it(purchaseToken) }
        val client = billingClient ?: return false
        if (!client.isReady) return false
        val params =
            ConsumeParams
                .newBuilder()
                .setPurchaseToken(purchaseToken)
                .build()
        return suspendCancellableCoroutine { cont ->
            client.consumeAsync(params) { result, _ ->
                if (cont.isActive) {
                    cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }
            }
        }
    }

    private suspend fun reconcileUnverifiedPlayPurchases(includeAcknowledged: Boolean = false): Int {
        if (!connectivityChecker.isOnline()) return 0
        if (queryPlayPurchasesOverride == null) {
            val client = billingClient ?: return 0
            if (!client.isReady) return 0
        }
        val purchases = queryActivePlayPurchases()
        var reconciledCount = 0
        for (purchase in purchases) {
            val isConsumable = purchase.productId in DefaultShopCatalog.consumablePlayBillingProductIds
            if (!purchase.isAcknowledged || includeAcknowledged || isConsumable) {
                val outcome =
                    verifyPlayPurchaseToken(
                        productId = purchase.productId,
                        purchaseToken = purchase.purchaseToken,
                        orderId = purchase.orderId,
                        isRestore = includeAcknowledged || purchase.isAcknowledged,
                    )
                if (outcome is PurchaseOutcome.Verified) {
                    reconciledCount += 1
                }
            }
        }
        return reconciledCount
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?,
    ) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases.orEmpty().forEach { purchase ->
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        val productId = purchase.products.firstOrNull() ?: return@forEach
                        scope.launch {
                            verifyPlayPurchaseToken(productId, purchase.purchaseToken, purchase.orderId)
                        }
                    } else if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                statusMessage = "Purchase pending payment confirmation.",
                                isErrorMessage = false,
                            )
                        }
                    }
                }
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Purchase cancelled.",
                        isErrorMessage = false,
                    )
                }
            }

            else -> {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Play Billing error (${billingResult.debugMessage}). Tap to retry.",
                        isErrorMessage = true,
                    )
                }
            }
        }
    }

    override suspend fun signInOrSyncWithGoogle(activity: Activity?): Boolean =
        withContext(ioDispatcher) {
            if (!connectivityChecker.isOnline()) {
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = "Offline mode — cloud sign-in requires network connectivity.",
                        isErrorMessage = true,
                    )
                }
                return@withContext false
            }

            val existingUid = resolveCurrentFirebaseUid()
            if (!existingUid.isNullOrBlank()) {
                return@withContext syncCloudEntitlements()
            }

            if (activity == null) {
                _uiState.update {
                    it.copy(
                        statusMessage = "Sign-in requires an active window. Please retry.",
                        isErrorMessage = true,
                    )
                }
                return@withContext false
            }

            _uiState.update { it.copy(isBusy = true, syncStatus = CloudSyncStatus.SYNCING) }
            return@withContext runCatching {
                val webClientId = resolveWebClientId()
                val googleIdOption =
                    GetGoogleIdOption
                        .Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(webClientId)
                        .setAutoSelectEnabled(true)
                        .build()
                val request =
                    GetCredentialRequest
                        .Builder()
                        .addCredentialOption(googleIdOption)
                        .build()
                val credentialManager = CredentialManager.create(activity)
                val result =
                    withContext(Dispatchers.Main) {
                        credentialManager.getCredential(activity, request)
                    }
                val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = FirebaseAuth.getInstance().signInWithCredential(firebaseCred).await()
                val user =
                    authResult.user
                        ?: throw IllegalStateException("Firebase Auth returned no user.")

                attachFirestoreRealtimeListeners(user.uid)
                val synced = syncCloudEntitlementsForUid(user.uid, user.displayName ?: "PILOT ACCOUNT")
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = if (synced) "Cloud account synced." else "Signed in. Cloud sync pending.",
                        isErrorMessage = !synced,
                    )
                }
                synced
            }.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        syncStatus = CloudSyncStatus.GUEST_LOCAL,
                        statusMessage = err.localizedMessage ?: "Google Sign-In failed. Please retry.",
                        isErrorMessage = true,
                    )
                }
                false
            }
        }

    internal fun resolveWebClientId(isDebug: Boolean = BuildConfig.DEBUG): String {
        val resId =
            context.resources.getIdentifier(
                "default_web_client_id",
                "string",
                context.packageName,
            )
        val configured = if (resId != 0) context.getString(resId) else ""
        if (configured.isNotBlank()) {
            if (!isDebug && configured.contains("atomstrikewebclientplaceholder", ignoreCase = true)) {
                throw IllegalStateException(
                    "Release Google Sign-In web client ID is a placeholder. Provide a production release google-services.json.",
                )
            }
            return configured
        }
        if (isDebug) {
            return "100000000000-atomstrikewebclientplaceholder.apps.googleusercontent.com"
        }
        throw IllegalStateException(
            "Missing default_web_client_id for release build. Provide a production app/src/release/google-services.json.",
        )
    }

    override suspend fun syncCloudEntitlements(): Boolean =
        withContext(ioDispatcher) {
            if (!connectivityChecker.isOnline()) {
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = "Offline — using cached entitlements from device.",
                        isErrorMessage = false,
                    )
                }
                return@withContext false
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                _uiState.update {
                    it.copy(
                        isOnline = true,
                        syncStatus = CloudSyncStatus.GUEST_LOCAL,
                    )
                }
                return@withContext false
            }

            val pilotName = _uiState.value.pilotDisplayName.ifBlank { "PILOT ACCOUNT" }
            syncCloudEntitlementsForUid(uid, pilotName)
        }

    override suspend fun restorePurchases(): Boolean =
        withContext(ioDispatcher) {
            if (!connectivityChecker.isOnline()) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = "Offline — reconnect to the internet to restore purchases.",
                        isErrorMessage = true,
                    )
                }
                return@withContext false
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isOnline = true,
                        syncStatus = CloudSyncStatus.GUEST_LOCAL,
                        statusMessage = "Sign in with Google (tap SIGN IN / SYNC) first to restore purchases.",
                        isErrorMessage = true,
                    )
                }
                return@withContext false
            }

            _uiState.update {
                it.copy(
                    isBusy = true,
                    syncStatus = CloudSyncStatus.SYNCING,
                    statusMessage = "Restoring purchases...",
                    isErrorMessage = false,
                )
            }
            return@withContext try {
                val billingReady = ensureBillingReady()
                val reconciledCount =
                    if (billingReady) {
                        reconcileUnverifiedPlayPurchases(includeAcknowledged = true)
                    } else {
                        0
                    }
                val pilotName = _uiState.value.pilotDisplayName.ifBlank { "PILOT ACCOUNT" }
                val synced = syncCloudEntitlementsForUid(uid, pilotName)
                val statusMsg =
                    when {
                        synced && reconciledCount > 0 -> {
                            "Purchases restored ($reconciledCount verified) and synced to your Pilot Account."
                        }

                        synced -> {
                            "Cloud entitlements synced. All verified purchases are up to date."
                        }

                        else -> {
                            "Unable to restore purchases right now. Please retry."
                        }
                    }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = statusMsg,
                        isErrorMessage = !synced,
                    )
                }
                synced
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = err.localizedMessage ?: "Failed to restore purchases. Please retry.",
                        isErrorMessage = true,
                    )
                }
                false
            }
        }

    internal suspend fun syncCloudEntitlementsForUid(
        uid: String,
        pilotName: String,
    ): Boolean {
        _uiState.update { it.copy(syncStatus = CloudSyncStatus.SYNCING) }
        val snapshot = backend.fetchWalletAndEntitlements(uid)
        val updatedCatalog = backend.fetchRemoteCatalogConfig(_uiState.value.catalog)
        if (snapshot == null) {
            _uiState.update {
                it.copy(
                    catalog = updatedCatalog,
                    syncStatus = if (connectivityChecker.isOnline()) CloudSyncStatus.GUEST_LOCAL else CloudSyncStatus.OFFLINE_CACHE,
                )
            }
            return false
        }
        persistSnapshotToRoom(snapshot.copy(pilotDisplayName = snapshot.pilotDisplayName.ifBlank { pilotName }))
        _uiState.update {
            it.copy(
                isOnline = true,
                isSignedIn = true,
                uid = snapshot.uid,
                pilotDisplayName = snapshot.pilotDisplayName.ifBlank { pilotName },
                syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                atomCores = snapshot.atomCores,
                removeAdsOwned = snapshot.removeAdsOwned,
                ownedSkins = snapshot.ownedSkins,
                bonusDraftRerolls = snapshot.bonusDraftRerolls,
                lastSyncedEpochMs = snapshot.lastSyncedEpochMs,
                catalog = updatedCatalog,
            )
        }
        return true
    }

    private suspend fun persistSnapshotToRoom(snapshot: CloudWalletSnapshot) {
        cacheDao.upsertCache(
            MonetizationCacheEntity(
                id = 1,
                uid = snapshot.uid,
                pilotDisplayName = snapshot.pilotDisplayName,
                isSignedIn = snapshot.uid.isNotBlank(),
                atomCores = snapshot.atomCores,
                removeAdsOwned = snapshot.removeAdsOwned,
                ownedSkinsCsv = MonetizationCacheEntity.encodeSkins(snapshot.ownedSkins),
                bonusDraftRerolls = snapshot.bonusDraftRerolls,
                lastSyncedEpochMs = snapshot.lastSyncedEpochMs,
            ),
        )
    }

    private fun attachFirestoreRealtimeListeners(uid: String) {
        if (!enablePlatformSdks) return
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) return
            walletListener?.remove()
            entitlementsListener?.remove()
            val firestore = FirebaseFirestore.getInstance()
            val monetizationCol = firestore.collection("users").document(uid).collection("monetization")

            walletListener =
                monetizationCol.document("wallet").addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        val cores = (snap.getLong("atomCores") ?: 0L).toInt().coerceAtLeast(0)
                        val rerolls = (snap.getLong("bonusDraftRerolls") ?: 0L).toInt().coerceAtLeast(0)
                        scope.launch {
                            val current = cacheDao.getCacheOnce() ?: MonetizationCacheEntity(uid = uid, isSignedIn = true)
                            cacheDao.upsertCache(
                                current.copy(
                                    uid = uid,
                                    isSignedIn = true,
                                    atomCores = cores,
                                    bonusDraftRerolls = rerolls,
                                    lastSyncedEpochMs = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }

            entitlementsListener =
                monetizationCol.document("entitlements").addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        val removeAds = snap.getBoolean("removeAdsOwned") ?: false
                        val skins =
                            (snap.get("ownedSkins") as? List<*>)
                                ?.mapNotNull { it as? String }
                                ?: emptyList()
                        scope.launch {
                            val current = cacheDao.getCacheOnce() ?: MonetizationCacheEntity(uid = uid, isSignedIn = true)
                            cacheDao.upsertCache(
                                current.copy(
                                    uid = uid,
                                    isSignedIn = true,
                                    removeAdsOwned = removeAds,
                                    ownedSkinsCsv = MonetizationCacheEntity.encodeSkins(skins),
                                    lastSyncedEpochMs = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }
        }
    }

    override suspend fun purchaseProduct(
        activity: Activity?,
        productId: String,
    ): PurchaseOutcome =
        withContext(ioDispatcher) {
            if (!connectivityChecker.isOnline()) {
                val msg = "Network required to verify purchases. Reconnect and retry."
                _uiState.update {
                    it.copy(isOnline = false, syncStatus = CloudSyncStatus.OFFLINE_CACHE, statusMessage = msg, isErrorMessage = true)
                }
                return@withContext PurchaseOutcome.Failed(msg, retryable = true)
            }

            val coreOffer =
                _uiState.value.catalog.items.firstOrNull {
                    it.productId == productId && it.currency == ShopPurchaseCurrency.ATOM_CORES
                }
            if (coreOffer != null) {
                return@withContext purchaseItemWithAtomCores(coreOffer)
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val msg = "Sign in with Google (tap SIGN IN / SYNC) first so your purchase attaches to your Pilot Account."
                _uiState.update { it.copy(isBusy = false, statusMessage = msg, isErrorMessage = true) }
                return@withContext PurchaseOutcome.Failed(msg, retryable = true)
            }

            val details = liveProductDetails[productId]
            val client = billingClient
            if (activity == null || client == null || !client.isReady || details == null) {
                val msg = "Google Play Billing catalog unavailable for $productId. Sign in to Play Store and retry."
                _uiState.update { it.copy(isBusy = false, statusMessage = msg, isErrorMessage = true) }
                return@withContext PurchaseOutcome.Failed(msg, retryable = true)
            }

            _uiState.update { it.copy(isBusy = true, statusMessage = "Opening Google Play checkout...", isErrorMessage = false) }
            val flowParams =
                BillingFlowParams
                    .newBuilder()
                    .setProductDetailsParamsList(
                        listOf(
                            BillingFlowParams.ProductDetailsParams
                                .newBuilder()
                                .setProductDetails(details)
                                .build(),
                        ),
                    ).build()

            val launchResult =
                withContext(Dispatchers.Main) {
                    client.launchBillingFlow(activity, flowParams)
                }
            if (launchResult.responseCode == BillingClient.BillingResponseCode.OK) {
                PurchaseOutcome.Pending(productId, "Awaiting Google Play purchase confirmation...")
            } else {
                val msg = "Could not start purchase (${launchResult.debugMessage}). Please retry."
                _uiState.update { it.copy(isBusy = false, statusMessage = msg, isErrorMessage = true) }
                PurchaseOutcome.Failed(msg, retryable = true)
            }
        }

    private suspend fun purchaseItemWithAtomCores(item: ShopOfferItem): PurchaseOutcome {
        val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
        if (uid.isBlank()) {
            val msg = "Sign in to your Pilot Account to spend Atom Cores."
            _uiState.update { it.copy(statusMessage = msg, isErrorMessage = true) }
            return PurchaseOutcome.Failed(msg, retryable = true)
        }
        if (_uiState.value.atomCores < item.coreCost) {
            val msg = "Insufficient Atom Cores (need ${item.coreCost}, have ${_uiState.value.atomCores})."
            _uiState.update { it.copy(statusMessage = msg, isErrorMessage = true) }
            return PurchaseOutcome.Failed(msg, retryable = false)
        }

        _uiState.update { it.copy(isBusy = true, statusMessage = "Verifying Atom Core purchase with server...", isErrorMessage = false) }
        val outcome = backend.spendAtomCores(uid, item.skinIdGranted ?: item.productId, item.coreCost)
        handlePurchaseOutcome(outcome)
        return outcome
    }

    override suspend fun verifyPlayPurchaseToken(
        productId: String,
        purchaseToken: String,
        orderId: String?,
        isRestore: Boolean,
    ): PurchaseOutcome =
        withContext(ioDispatcher) {
            if (!connectivityChecker.isOnline()) {
                val msg = "Offline — purchase token queued until network connectivity returns."
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = msg,
                        isErrorMessage = true,
                    )
                }
                return@withContext PurchaseOutcome.Failed(msg, retryable = true)
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val msg = "Sign in with Google to verify and attach purchases to your Pilot Account."
                _uiState.update { it.copy(isBusy = false, statusMessage = msg, isErrorMessage = true) }
                return@withContext PurchaseOutcome.Failed(msg, retryable = true)
            }

            _uiState.update { it.copy(isBusy = true, statusMessage = "Verifying Play receipt on server...", isErrorMessage = false) }
            try {
                val outcome = backend.verifyPlayPurchase(uid, productId, purchaseToken, orderId, isRestore)
                if (outcome is PurchaseOutcome.Verified) {
                    val shouldConsume =
                        outcome.consumable ||
                            productId in DefaultShopCatalog.consumablePlayBillingProductIds
                    if (shouldConsume) {
                        consumePlayPurchase(purchaseToken)
                    }
                }
                handlePurchaseOutcome(outcome)
                outcome
            } catch (err: Throwable) {
                val msg = err.localizedMessage ?: "Failed to verify purchase with server. Please retry."
                _uiState.update { it.copy(isBusy = false, statusMessage = msg, isErrorMessage = true) }
                PurchaseOutcome.Failed(msg, retryable = true)
            }
        }

    override suspend fun consumeBonusDraftReroll(): Boolean =
        withContext(ioDispatcher) {
            if (_uiState.value.bonusDraftRerolls <= 0) return@withContext false
            if (!connectivityChecker.isOnline()) {
                val msg = "Offline — connect to the internet to use Starter Kit rerolls."
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = msg,
                        isErrorMessage = true,
                    )
                }
                return@withContext false
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val msg = "Sign in with Google to use cloud-synced Starter Kit rerolls."
                _uiState.update { it.copy(isBusy = false, statusMessage = msg, isErrorMessage = true) }
                return@withContext false
            }

            _uiState.update { it.copy(isBusy = true, statusMessage = null, isErrorMessage = false) }
            try {
                val outcome = backend.consumeBonusDraftReroll(uid)
                handlePurchaseOutcome(outcome)
                outcome is PurchaseOutcome.Verified
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = err.localizedMessage ?: "Unable to consume Starter Kit reroll. Please retry.",
                        isErrorMessage = true,
                    )
                }
                false
            }
        }

    private suspend fun handlePurchaseOutcome(outcome: PurchaseOutcome) {
        when (outcome) {
            is PurchaseOutcome.Verified -> {
                outcome.updatedWallet?.let { persistSnapshotToRoom(it) }
                if (outcome.alloyGranted > 0) {
                    onAlloyGranted?.invoke(outcome.alloyGranted)
                }
                _uiState.update { current ->
                    val w = outcome.updatedWallet
                    current.copy(
                        isBusy = false,
                        atomCores = w?.atomCores ?: current.atomCores,
                        removeAdsOwned = w?.removeAdsOwned ?: current.removeAdsOwned,
                        ownedSkins = w?.ownedSkins ?: current.ownedSkins,
                        bonusDraftRerolls = w?.bonusDraftRerolls ?: current.bonusDraftRerolls,
                        lastSyncedEpochMs = w?.lastSyncedEpochMs ?: current.lastSyncedEpochMs,
                        syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                        statusMessage = outcome.message,
                        isErrorMessage = false,
                    )
                }
            }

            is PurchaseOutcome.Pending -> {
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = outcome.message, isErrorMessage = false)
                }
            }

            is PurchaseOutcome.Failed -> {
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = outcome.reason, isErrorMessage = true)
                }
            }
        }
    }

    override suspend fun requestRewardedPlacement(
        activity: Activity?,
        placement: RewardedPlacement,
        runId: String,
        baseDebriefCores: Int,
    ): RewardOutcome =
        withContext(ioDispatcher) {
            // Remove Ads Pass owners claim 2x debrief Atom Cores via server-verified Cloud Function
            if (_uiState.value.removeAdsOwned) {
                if (placement == RewardedPlacement.DOUBLE_DEBRIEF_CORES) {
                    if (!connectivityChecker.isOnline()) {
                        val reason = "Offline — reconnect to verify 2x Debrief Atom Cores and retry."
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                isOnline = false,
                                syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                                statusMessage = reason,
                                isErrorMessage = true,
                            )
                        }
                        return@withContext RewardOutcome.FailedClosed(placement, reason)
                    }
                    val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
                    if (uid.isBlank()) {
                        val reason = "Sign in to your Pilot Account to claim server-verified 2x Atom Cores."
                        _uiState.update { it.copy(isBusy = false, statusMessage = reason, isErrorMessage = true) }
                        return@withContext RewardOutcome.FailedClosed(placement, reason)
                    }

                    _uiState.update {
                        it.copy(
                            isBusy = true,
                            statusMessage = "Verifying 2x Atom Cores with server...",
                            isErrorMessage = false,
                        )
                    }
                    val outcome = backend.claimRemoveAdsDebriefBonus(uid, runId, baseDebriefCores)
                    when (outcome) {
                        is RewardOutcome.Granted -> {
                            outcome.updatedWallet?.let { persistSnapshotToRoom(it) }
                            _uiState.update { current ->
                                val w = outcome.updatedWallet
                                current.copy(
                                    isBusy = false,
                                    atomCores = w?.atomCores ?: current.atomCores,
                                    removeAdsOwned = w?.removeAdsOwned ?: current.removeAdsOwned,
                                    ownedSkins = w?.ownedSkins ?: current.ownedSkins,
                                    bonusDraftRerolls = w?.bonusDraftRerolls ?: current.bonusDraftRerolls,
                                    lastSyncedEpochMs = w?.lastSyncedEpochMs ?: current.lastSyncedEpochMs,
                                    syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                                    statusMessage = outcome.message,
                                    isErrorMessage = false,
                                )
                            }
                        }

                        is RewardOutcome.FailedClosed -> {
                            _uiState.update {
                                it.copy(isBusy = false, statusMessage = outcome.reason, isErrorMessage = true)
                            }
                        }
                    }
                    return@withContext outcome
                }
                // Non-currency placements (Second Wind Revive / ad-free draft reroll) remain instant
                val outcome =
                    RewardOutcome.Granted(
                        placement = placement,
                        atomCoresAwarded = 0,
                        instantClaim = true,
                        message = "Remove Ads Pass active — ${placement.displayTitle} claimed instantly.",
                    )
                _uiState.update { it.copy(statusMessage = outcome.message, isErrorMessage = false) }
                return@withContext outcome
            }

            // Fail closed when offline so SSV rewards cannot be spoofed locally
            if (!connectivityChecker.isOnline()) {
                val reason = "Offline — connect to the internet to verify ${placement.displayTitle} and retry."
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = reason,
                        isErrorMessage = true,
                    )
                }
                return@withContext RewardOutcome.FailedClosed(placement, reason)
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid.ifBlank { "guest" }
            val outcome =
                rewardedAdGateway.showRewardedAd(
                    activity = activity,
                    placement = placement,
                    userId = uid,
                    runId = runId,
                    baseDebriefCores = baseDebriefCores,
                )
            when (outcome) {
                is RewardOutcome.Granted -> {
                    _uiState.update { it.copy(statusMessage = outcome.message, isErrorMessage = false) }
                }

                is RewardOutcome.FailedClosed -> {
                    _uiState.update { it.copy(statusMessage = outcome.reason, isErrorMessage = true) }
                }
            }
            outcome
        }

    override suspend fun claimRunDebriefCores(
        runId: String,
        wave: Int,
        kills: Int,
        bossesDefeated: Int,
    ): ServerWalletMutationResult =
        withContext(ioDispatcher) {
            if (!connectivityChecker.isOnline()) {
                val reason = "Offline — reconnect to sync debrief Atom Cores to your cloud wallet."
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                    )
                }
                return@withContext ServerWalletMutationResult.Failure(reason = reason, code = "OFFLINE", retryable = true)
            }
            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                return@withContext ServerWalletMutationResult.Failure(
                    reason = "Sign in to your Pilot Account to credit debrief Atom Cores.",
                    code = "UNAUTHENTICATED",
                    retryable = true,
                )
            }

            val result =
                backend.claimRunDebriefCores(
                    uid = uid,
                    runId = runId,
                    wave = wave,
                    kills = kills,
                    bossesDefeated = bossesDefeated,
                )
            if (result is ServerWalletMutationResult.Success) {
                applyServerWalletSnapshot(result.updatedWallet, statusMessage = null, isError = false)
            }
            result
        }

    override suspend fun claimRemoveAdsDoubleCores(
        runId: String,
        baseDebriefCores: Int,
    ): RewardOutcome =
        withContext(ioDispatcher) {
            val placement = RewardedPlacement.DOUBLE_DEBRIEF_CORES
            if (!connectivityChecker.isOnline()) {
                val reason = "Offline — connect to the internet to claim 2x Debrief Atom Cores and retry."
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = reason,
                        isErrorMessage = true,
                    )
                }
                return@withContext RewardOutcome.FailedClosed(placement, reason)
            }
            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val reason = "Sign in to your Pilot Account to claim Remove Ads Pass 2x Atom Cores."
                _uiState.update { it.copy(statusMessage = reason, isErrorMessage = true) }
                return@withContext RewardOutcome.FailedClosed(placement, reason)
            }

            when (val result = backend.claimRemoveAdsDoubleCores(uid, runId, baseDebriefCores)) {
                is ServerWalletMutationResult.Success -> {
                    applyServerWalletSnapshot(result.updatedWallet, statusMessage = result.message, isError = false)
                    RewardOutcome.Granted(
                        placement = placement,
                        atomCoresAwarded = result.coresAwarded,
                        instantClaim = true,
                        message = result.message,
                    )
                }

                is ServerWalletMutationResult.Failure -> {
                    _uiState.update { it.copy(statusMessage = result.reason, isErrorMessage = true) }
                    RewardOutcome.FailedClosed(placement, result.reason)
                }
            }
        }

    private suspend fun applyServerWalletSnapshot(
        snapshot: CloudWalletSnapshot?,
        statusMessage: String?,
        isError: Boolean,
    ) {
        snapshot?.let { persistSnapshotToRoom(it) }
        _uiState.update { current ->
            current.copy(
                isOnline = true,
                atomCores = snapshot?.atomCores ?: current.atomCores,
                removeAdsOwned = snapshot?.removeAdsOwned ?: current.removeAdsOwned,
                ownedSkins = snapshot?.ownedSkins ?: current.ownedSkins,
                bonusDraftRerolls = snapshot?.bonusDraftRerolls ?: current.bonusDraftRerolls,
                lastSyncedEpochMs = snapshot?.lastSyncedEpochMs ?: current.lastSyncedEpochMs,
                syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                statusMessage = statusMessage ?: current.statusMessage,
                isErrorMessage = if (statusMessage != null) isError else current.isErrorMessage,
            )
        }
    }

    override suspend fun consumeBonusDraftReroll(
        runId: String,
        wave: Int,
    ): BonusRerollOutcome =
        withContext(ioDispatcher) {
            if (!connectivityChecker.isOnline()) {
                val reason = "Offline — reconnect to redeem your Starter Kit reroll and retry."
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        statusMessage = reason,
                        isErrorMessage = true,
                    )
                }
                return@withContext BonusRerollOutcome.FailedClosed(reason)
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val reason = "Sign in to your Pilot Account to use Starter Kit rerolls."
                _uiState.update { it.copy(statusMessage = reason, isErrorMessage = true) }
                return@withContext BonusRerollOutcome.FailedClosed(reason)
            }

            if (_uiState.value.bonusDraftRerolls <= 0) {
                val reason = "No Starter Kit draft rerolls remaining."
                _uiState.update { it.copy(statusMessage = reason, isErrorMessage = true) }
                return@withContext BonusRerollOutcome.FailedClosed(reason)
            }

            _uiState.update {
                it.copy(
                    isBusy = true,
                    statusMessage = "Verifying Starter Kit reroll with server...",
                    isErrorMessage = false,
                )
            }
            val outcome = backend.consumeBonusDraftReroll(uid, runId, wave)
            when (outcome) {
                is BonusRerollOutcome.Consumed -> {
                    outcome.updatedWallet?.let { persistSnapshotToRoom(it) }
                    _uiState.update { current ->
                        val w = outcome.updatedWallet
                        current.copy(
                            isBusy = false,
                            atomCores = w?.atomCores ?: current.atomCores,
                            removeAdsOwned = w?.removeAdsOwned ?: current.removeAdsOwned,
                            ownedSkins = w?.ownedSkins ?: current.ownedSkins,
                            bonusDraftRerolls = w?.bonusDraftRerolls ?: outcome.remainingRerolls,
                            lastSyncedEpochMs = w?.lastSyncedEpochMs ?: current.lastSyncedEpochMs,
                            syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                            statusMessage = outcome.message,
                            isErrorMessage = false,
                        )
                    }
                }

                is BonusRerollOutcome.FailedClosed -> {
                    _uiState.update {
                        it.copy(isBusy = false, statusMessage = outcome.reason, isErrorMessage = true)
                    }
                }
            }
            outcome
        }
    override fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null, isErrorMessage = false) }
    }

    override fun release() {
        billingReconnectJob?.cancel()
        billingReconnectJob = null
        walletListener?.remove()
        entitlementsListener?.remove()
        billingClient?.endConnection()
        billingClient = null
        scope.cancel()
    }

    private companion object {
        const val MAX_BILLING_RECONNECT_ATTEMPTS = 5
        const val INITIAL_BILLING_RECONNECT_DELAY_MS = 1_000L
        const val MAX_BILLING_RECONNECT_DELAY_MS = 32_000L
        const val BILLING_RECONNECT_TIMEOUT_MS = 5_000L
    }
}
