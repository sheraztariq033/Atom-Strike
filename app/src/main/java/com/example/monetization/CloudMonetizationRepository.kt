package com.example.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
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

    suspend fun spendAtomCoresForItem(
        uid: String,
        itemId: String,
        coreCost: Int,
    ): PurchaseOutcome = spendAtomCores(uid, itemId, coreCost)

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

class FirebaseCloudMonetizationBackend internal constructor(
    private val context: Context,
    private val isFirebaseReadyProvider: () -> Boolean = {
        runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    },
    private val currentDisplayNameProvider: () -> String = {
        runCatching {
            FirebaseAuth
                .getInstance()
                .currentUser
                ?.displayName
                .orEmpty()
        }.getOrDefault("")
    },
    private val callHttpsFunction: suspend (String, Map<String, Any?>) -> Map<String, Any?> = { functionName, payload ->
        val result =
            FirebaseFunctions
                .getInstance()
                .getHttpsCallable(functionName)
                .call(payload)
                .await()

        @Suppress("UNCHECKED_CAST")
        result.getData() as? Map<String, Any?> ?: emptyMap()
    },
    private val walletFetcherOverride: (suspend (String) -> CloudWalletSnapshot?)? = null,
) : CloudMonetizationBackend {
    constructor(context: Context) : this(context = context, walletFetcherOverride = null)

    private fun isFirebaseReady(): Boolean = isFirebaseReadyProvider()

    override suspend fun fetchWalletAndEntitlements(uid: String): CloudWalletSnapshot? {
        if (walletFetcherOverride != null) {
            return walletFetcherOverride.invoke(uid)
        }
        if (!isFirebaseReady() || uid.isBlank()) return null
        return runCatching {
            val firestore = FirebaseFirestore.getInstance()
            val monetizationCol =
                firestore
                    .collection("users")
                    .document(uid)
                    .collection("monetization")
            val (walletDoc, entitlementsDoc) =
                coroutineScope {
                    val walletDeferred = async { monetizationCol.document("wallet").get().await() }
                    val entitlementsDeferred = async { monetizationCol.document("entitlements").get().await() }
                    walletDeferred.await() to entitlementsDeferred.await()
                }

            val cores = (walletDoc.getLong("atomCores") ?: 0L).toInt().coerceAtLeast(0)
            val bonusRerolls = (walletDoc.getLong("bonusDraftRerolls") ?: 0L).toInt().coerceAtLeast(0)
            val removeAds = entitlementsDoc.getBoolean("removeAdsOwned") ?: false
            val ownedSkins =
                (entitlementsDoc.get("ownedSkins") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.toSet()
                    ?: emptySet()
            val displayName = currentDisplayNameProvider()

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

    internal fun parseWalletSnapshotFromFunctionResponse(
        uid: String,
        data: Map<String, Any?>,
    ): CloudWalletSnapshot? {
        val walletMap = data["wallet"] as? Map<*, *> ?: return null
        val entitlementsMap = data["entitlements"] as? Map<*, *> ?: return null

        val cores = (walletMap["atomCores"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val bonusRerolls = (walletMap["bonusDraftRerolls"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val removeAds = entitlementsMap["removeAdsOwned"] as? Boolean ?: false
        val ownedSkins =
            (entitlementsMap["ownedSkins"] as? Iterable<*>)
                ?.mapNotNull { it as? String }
                ?.toSet()
                ?: emptySet()
        val walletUpdatedAtMs = (walletMap["updatedAtMs"] as? Number)?.toLong() ?: 0L
        val entitlementsUpdatedAtMs = (entitlementsMap["updatedAtMs"] as? Number)?.toLong() ?: 0L
        val lastSyncedEpochMs = maxOf(walletUpdatedAtMs, entitlementsUpdatedAtMs).takeIf { it > 0L } ?: System.currentTimeMillis()
        val displayName = currentDisplayNameProvider()

        return CloudWalletSnapshot(
            uid = uid,
            pilotDisplayName = displayName.ifBlank { "PILOT ACCOUNT" },
            atomCores = cores,
            removeAdsOwned = removeAds,
            ownedSkins = ownedSkins,
            bonusDraftRerolls = bonusRerolls,
            lastSyncedEpochMs = lastSyncedEpochMs,
        )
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
                hashMapOf<String, Any?>(
                    "productId" to productId,
                    "purchaseToken" to purchaseToken,
                    "packageName" to context.packageName,
                    "isRestore" to isRestore,
                ).apply {
                    if (!orderId.isNullOrBlank()) put("orderId", orderId)
                }
            val data = callHttpsFunction("verifyPlayPurchase", payload)
            val verified = data["verified"] as? Boolean ?: false
            val consumable =
                data["consumable"] as? Boolean
                    ?: (productId in DefaultShopCatalog.consumablePlayBillingProductIds)
            if (!verified) {
                val rawReason = data["reason"] as? String
                Log.w(TAG, "verifyPlayPurchase rejected by server: $rawReason")
                val feedback = MonetizationErrorMapper.mapServerRejection(isSkinPurchase = false, retryable = false)
                PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = false,
                    recoveryAction = feedback.recoveryAction,
                )
            } else {
                val refreshed = parseWalletSnapshotFromFunctionResponse(uid, data) ?: fetchWalletAndEntitlements(uid)
                PurchaseOutcome.Verified(
                    productId = productId,
                    message = data["message"] as? String ?: "Purchase verified and synced to cloud.",
                    updatedWallet = refreshed,
                    consumable = consumable,
                )
            }
        }.getOrElse { error ->
            Log.w(TAG, "verifyPlayPurchase failed", error)
            val feedback = MonetizationErrorMapper.mapCloudVerificationError(error, productId)
            PurchaseOutcome.Failed(
                reason = feedback.message,
                retryable = feedback.recoveryAction == FeedbackRecoveryAction.RETRY,
                recoveryAction = feedback.recoveryAction,
            )
        }
    }

    override suspend fun spendAtomCoresForSkin(
        uid: String,
        skinId: String,
        coreCost: Int,
    ): PurchaseOutcome = spendAtomCores(uid, skinId, coreCost)

    override suspend fun spendAtomCoresForItem(
        uid: String,
        itemId: String,
        coreCost: Int,
    ): PurchaseOutcome = spendAtomCores(uid, itemId, coreCost)

    override suspend fun spendAtomCores(
        uid: String,
        itemId: String,
        coreCost: Int,
    ): PurchaseOutcome {
        if (!isFirebaseReady()) {
            val feedback = MonetizationErrorMapper.mapBillingCatalogUnavailable(itemId)
            return PurchaseOutcome.Failed(
                reason = feedback.message,
                retryable = true,
                recoveryAction = feedback.recoveryAction,
            )
        }
        return runCatching {
            val payload =
                hashMapOf<String, Any?>(
                    "itemId" to itemId,
                    "skinId" to itemId,
                    "coreCost" to coreCost,
                )
            val data = callHttpsFunction("spendAtomCores", payload)
            val verified = data["verified"] as? Boolean ?: false
            if (!verified) {
                val rawReason = data["reason"] as? String
                Log.w(TAG, "spendAtomCores rejected by server: $rawReason")
                val feedback = MonetizationErrorMapper.mapServerRejection(isSkinPurchase = true, retryable = false)
                PurchaseOutcome.Failed(
                    reason = rawReason ?: feedback.message,
                    retryable = false,
                    recoveryAction = feedback.recoveryAction,
                )
            } else {
                val refreshed = parseWalletSnapshotFromFunctionResponse(uid, data) ?: fetchWalletAndEntitlements(uid)
                val alloyGranted = (data["alloyGranted"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
                val rerollsGranted =
                    (
                        (data["bonusDraftRerollsGranted"] as? Number)
                            ?: (data["bonusRerollsGranted"] as? Number)
                    )?.toInt()?.coerceAtLeast(0) ?: 0
                val message =
                    data["message"] as? String
                        ?: when {
                            alloyGranted > 0 -> "Pack fulfilled: +$alloyGranted Hangar Alloy added."
                            rerollsGranted > 0 -> "+$rerollsGranted Draft Rerolls synced to your cloud wallet."
                            else -> "Item unlocked and synced across devices."
                        }
                PurchaseOutcome.Verified(
                    productId = itemId,
                    message = message,
                    updatedWallet = refreshed,
                    alloyGranted = alloyGranted,
                    bonusRerollsGranted = rerollsGranted,
                )
            }
        }.getOrElse { error ->
            Log.w(TAG, "spendAtomCores failed", error)
            val feedback = MonetizationErrorMapper.mapCloudVerificationError(error, itemId)
            PurchaseOutcome.Failed(
                reason = feedback.message,
                retryable = feedback.recoveryAction == FeedbackRecoveryAction.RETRY,
                recoveryAction = feedback.recoveryAction,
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

    companion object {
        private const val TAG = "FirebaseMonetization"
    }
}

typealias PlayBillingPurchaseRecord = PlayPurchaseRecord

/**
 * Server-verified cloud monetization repository backed by Firebase Auth + Credential Manager,
 * App Check, Firestore, Remote Config, Cloud Functions, Play Billing v7, AdMob mediation,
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
    private val billingReconnectBaseDelayMs: Long = 1_000L,
    private val billingReconnectMaxDelayMs: Long = 32_000L,
    private val billingReconnectMaxAttempts: Int = 5,
    private val playPurchaseQuerier: (suspend () -> List<PlayBillingPurchaseRecord>)? = null,
    private val onBillingReconnectRequested: (() -> Unit)? = null,
    private val appCheckInstaller: AppCheckProviderInstaller = DefaultAppCheckProviderInstaller,
) : MonetizationGateway,
    PurchasesUpdatedListener {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _uiState = MutableStateFlow(MonetizationUiState())
    override val uiState: StateFlow<MonetizationUiState> = _uiState.asStateFlow()

    private var billingClient: BillingClient? = null
    private var billingReconnectJob: Job? = null
    private var billingReconnectAttempt: Int = 0
    private var lastAttemptedProductId: String? = null
    private val liveProductDetails = ConcurrentHashMap<String, ProductDetails>()
    private val roomWriteMutex = Mutex()
    private val activeVerifications = AtomicInteger(0)
    private var walletListener: ListenerRegistration? = null
    private var entitlementsListener: ListenerRegistration? = null
    private val enablePlatformSdks: Boolean = backend is FirebaseCloudMonetizationBackend

    internal data class PendingPlayPurchase(
        val productId: String,
        val purchaseToken: String,
        val orderId: String?,
        val isRestore: Boolean = false,
    )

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

            // 2. Initialize Firebase App Check cleanly off-frame before any Firebase network calls
            if (enablePlatformSdks || appCheckInstaller !== DefaultAppCheckProviderInstaller) {
                initializeFirebaseAppCheck()
            }

            // 3. Start Google Play Billing v7 connection immediately after App Check
            if (enablePlatformSdks) {
                initializePlayBilling()
            }

            val currentUid = (if (enablePlatformSdks) resolveCurrentFirebaseUid() else null) ?: cached?.uid.orEmpty()
            val shouldSyncCloud = currentUid.isNotBlank() && online

            if (!online) {
                _uiState.update {
                    it.copy(
                        initialized = true,
                        isOnline = false,
                        activeMediationAdapters = emptyList(),
                    )
                }
                return@withContext
            }

            if (shouldSyncCloud) {
                if (enablePlatformSdks) {
                    attachFirestoreRealtimeListeners(currentUid)
                }
                _uiState.update { it.copy(syncStatus = CloudSyncStatus.SYNCING) }
            }

            // 4. Fan out AdMob mediation init, Remote Config fetch, and signed-in cloud sync concurrently
            val initialCatalog = _uiState.value.catalog
            val (adapters, remoteCatalog, snapshot) =
                coroutineScope {
                    val adaptersDeferred = async { rewardedAdGateway.initialize() }
                    val catalogDeferred = async { backend.fetchRemoteCatalogConfig(initialCatalog) }
                    val snapshotDeferred =
                        if (shouldSyncCloud) {
                            async { backend.fetchWalletAndEntitlements(currentUid) }
                        } else {
                            null
                        }
                    Triple(
                        adaptersDeferred.await(),
                        catalogDeferred.await(),
                        snapshotDeferred?.await(),
                    )
                }

            val fallbackPilotName = _uiState.value.pilotDisplayName.ifBlank { "PILOT ACCOUNT" }
            val normalizedSnapshot =
                snapshot?.copy(
                    pilotDisplayName = snapshot.pilotDisplayName.ifBlank { fallbackPilotName },
                )
            if (normalizedSnapshot != null) {
                persistSnapshotToRoom(normalizedSnapshot)
            }

            _uiState.update { current ->
                val mergedCatalog = mergeRemoteCatalogPreservingLivePrices(current.catalog, remoteCatalog)
                val base =
                    current.copy(
                        initialized = true,
                        isOnline = true,
                        catalog = mergedCatalog,
                        activeMediationAdapters = adapters,
                    )
                when {
                    !shouldSyncCloud -> {
                        base
                    }

                    normalizedSnapshot != null -> {
                        applySnapshotToUiState(base, normalizedSnapshot)
                    }

                    else -> {
                        base.copy(
                            syncStatus =
                                if (connectivityChecker.isOnline()) {
                                    CloudSyncStatus.GUEST_LOCAL
                                } else {
                                    CloudSyncStatus.OFFLINE_CACHE
                                },
                        )
                    }
                }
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
            appCheckInstaller.install(context)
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
        client: BillingClient? = billingClient,
        onConnected: ((Boolean) -> Unit)? = null,
    ) {
        val activeClient = client ?: return
        runCatching {
            activeClient.startConnection(
                object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            onBillingSetupSucceededInternal()
                            onConnected?.invoke(true)
                            scope.launch { queryLivePlayProducts() }
                            scope.launch { reconcileUnverifiedPlayPurchases(includeAcknowledged = false) }
                        } else {
                            Log.w(
                                TAG,
                                "Play Billing setup failed (code=${result.responseCode}): ${result.debugMessage}",
                            )
                            onConnected?.invoke(false)
                            onBillingServiceDisconnectedInternal()
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        onBillingServiceDisconnectedInternal()
                    }
                },
            )
        }.onFailure {
            onConnected?.invoke(false)
            onBillingServiceDisconnectedInternal()
        }
    }

    internal fun onBillingSetupSucceededInternal() {
        billingReconnectAttempt = 0
        billingReconnectJob?.cancel()
        billingReconnectJob = null
    }

    internal fun onBillingServiceDisconnectedInternal() {
        billingReconnectJob?.cancel()
        if (billingReconnectAttempt >= billingReconnectMaxAttempts) {
            Log.w(TAG, "Play Billing reconnection reached max attempts ($billingReconnectMaxAttempts).")
            return
        }
        val attempt = billingReconnectAttempt
        billingReconnectAttempt += 1
        val delayMs = (billingReconnectBaseDelayMs * (1L shl attempt)).coerceAtMost(billingReconnectMaxDelayMs)
        Log.w(TAG, "Play Billing disconnected; scheduling reconnect attempt ${attempt + 1} in ${delayMs}ms.")
        billingReconnectJob =
            scope.launch {
                delay(delayMs)
                val hook = onBillingReconnectRequested
                if (hook != null) {
                    hook.invoke()
                } else {
                    val client = billingClient
                    if (client != null && !client.isReady) {
                        startBillingConnection(client)
                    }
                }
            }
    }

    private suspend fun ensureBillingReady(): Boolean {
        if (queryPlayPurchasesOverride != null || playPurchaseQuerier != null) return true
        if (!enablePlatformSdks) return false
        var client = billingClient
        if (client == null) {
            initializePlayBilling()
            client = billingClient ?: return false
        }
        if (client.isReady) return true
        billingReconnectAttempt = 0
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

    private fun mergeRemoteCatalogPreservingLivePrices(
        currentCatalog: ShopCatalogConfig,
        remoteCatalog: ShopCatalogConfig,
    ): ShopCatalogConfig {
        val livePrices =
            liveProductDetails
                .mapNotNull { (productId, details) ->
                    val price = details.oneTimePurchaseOfferDetails?.formattedPrice ?: return@mapNotNull null
                    productId to price
                }.toMap()
        return mergeRemoteCatalog(currentCatalog, remoteCatalog, livePrices)
    }

    internal fun mergeRemoteCatalog(
        currentCatalog: ShopCatalogConfig,
        remoteCatalog: ShopCatalogConfig,
        livePricesByProductId: Map<String, String> = emptyMap(),
    ): ShopCatalogConfig {
        val liveHeroPrice = livePricesByProductId[remoteCatalog.heroOffer.productId]
        val preservedHeroPrice =
            when {
                liveHeroPrice != null -> {
                    liveHeroPrice
                }

                remoteCatalog.heroOffer.productId == currentCatalog.heroOffer.productId &&
                    currentCatalog.heroOffer.displayPrice != DefaultShopCatalog.config.heroOffer.displayPrice -> {
                    currentCatalog.heroOffer.displayPrice
                }

                else -> {
                    remoteCatalog.heroOffer.displayPrice
                }
            }
        val mergedHero = remoteCatalog.heroOffer.copy(displayPrice = preservedHeroPrice)
        val currentItemsByProductId = currentCatalog.items.associateBy { it.productId }
        val mergedItems =
            remoteCatalog.items.map { remoteItem ->
                val livePrice = livePricesByProductId[remoteItem.productId]
                val currentItem = currentItemsByProductId[remoteItem.productId]
                val resolvedPrice =
                    when {
                        livePrice != null -> {
                            livePrice
                        }

                        currentItem != null && currentItem.displayPrice != remoteItem.displayPrice -> {
                            currentItem.displayPrice
                        }

                        else -> {
                            remoteItem.displayPrice
                        }
                    }
                if (resolvedPrice != remoteItem.displayPrice) {
                    remoteItem.copy(displayPrice = resolvedPrice)
                } else {
                    remoteItem
                }
            }
        return currentCatalog.copy(
            heroOffer = mergedHero,
            items = mergedItems,
            remoteConfigVersion = remoteCatalog.remoteConfigVersion,
        )
    }

    private suspend fun queryActivePlayPurchases(): List<PlayPurchaseRecord> {
        queryPlayPurchasesOverride?.let { return it() }
        playPurchaseQuerier?.let { return it.invoke() }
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
                            Log.w(TAG, "queryPurchasesAsync failed (code=${result.responseCode}): ${result.debugMessage}")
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
        if (queryPlayPurchasesOverride == null && playPurchaseQuerier == null) {
            val client = billingClient ?: return 0
            if (!client.isReady) return 0
        }
        val purchases = queryActivePlayPurchases()
        val pending =
            purchases.mapNotNull { purchase ->
                val isConsumable = purchase.productId in DefaultShopCatalog.consumablePlayBillingProductIds
                if (!purchase.isAcknowledged || includeAcknowledged || isConsumable) {
                    PendingPlayPurchase(
                        productId = purchase.productId,
                        purchaseToken = purchase.purchaseToken,
                        orderId = purchase.orderId,
                        isRestore = includeAcknowledged || purchase.isAcknowledged,
                    )
                } else {
                    null
                }
            }
        return reconcilePendingPlayPurchases(pending)
    }

    internal suspend fun reconcilePendingPlayPurchases(purchases: List<PendingPlayPurchase>): Int {
        if (purchases.isEmpty() || !connectivityChecker.isOnline()) return 0
        val semaphore = Semaphore(MAX_CONCURRENT_PURCHASE_VERIFICATIONS)
        val reconciledCount = AtomicInteger(0)
        coroutineScope {
            purchases.forEach { purchase ->
                launch {
                    semaphore.withPermit {
                        val outcome =
                            verifyPlayPurchaseToken(
                                productId = purchase.productId,
                                purchaseToken = purchase.purchaseToken,
                                orderId = purchase.orderId,
                                isRestore = purchase.isRestore,
                            )
                        if (outcome is PurchaseOutcome.Verified) {
                            reconciledCount.incrementAndGet()
                        }
                    }
                }
            }
        }
        return reconciledCount.get()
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
                                shopFeedback =
                                    MonetizationFeedback(
                                        message = "Purchase pending payment confirmation.",
                                        isError = false,
                                    ),
                            )
                        }
                    }
                }
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        shopFeedback = MonetizationErrorMapper.mapBillingResponse(billingResult.responseCode),
                    )
                }
            }

            else -> {
                Log.w(
                    TAG,
                    "onPurchasesUpdated failed (code=${billingResult.responseCode}): ${billingResult.debugMessage}",
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        shopFeedback =
                            MonetizationErrorMapper.mapBillingResponse(
                                responseCode = billingResult.responseCode,
                                productId = lastAttemptedProductId,
                            ),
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
                        shopFeedback = MonetizationErrorMapper.mapOfflineSignInError(),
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
                        shopFeedback =
                            MonetizationFeedback(
                                message = "Could not open sign-in right now. Please try again.",
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.SIGN_IN,
                            ),
                    )
                }
                return@withContext false
            }

            _uiState.update { it.copy(isBusy = true, syncStatus = CloudSyncStatus.SYNCING) }
            return@withContext runCatching {
                val webClientId =
                    resolveWebClientId()
                        ?: throw IllegalStateException("Missing default_web_client_id string resource.")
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
                        shopFeedback =
                            if (synced) {
                                MonetizationFeedback(
                                    message = "Cloud account synced.",
                                    isError = false,
                                )
                            } else {
                                MonetizationFeedback(
                                    message = "Signed in, but cloud sync could not complete. Try again.",
                                    isError = true,
                                    recoveryAction = FeedbackRecoveryAction.RETRY,
                                )
                            },
                    )
                }
                synced
            }.getOrElse { err ->
                Log.w(TAG, "Google Sign-In failed", err)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        syncStatus = CloudSyncStatus.GUEST_LOCAL,
                        shopFeedback = MonetizationErrorMapper.mapSignInError(err),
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
        val configured = if (resId != 0) context.getString(resId).trim() else ""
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
                        shopFeedback =
                            MonetizationFeedback(
                                message = "Offline — using cached entitlements from this device.",
                                isError = false,
                            ),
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
                        shopFeedback = MonetizationErrorMapper.mapOfflineRestoreError(),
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
                        shopFeedback =
                            MonetizationErrorMapper.mapSignInRequired(
                                "Sign in with Google (tap SIGN IN / SYNC) first to restore purchases.",
                            ),
                    )
                }
                return@withContext false
            }

            _uiState.update {
                it.copy(
                    isBusy = true,
                    syncStatus = CloudSyncStatus.SYNCING,
                    shopFeedback =
                        MonetizationFeedback(
                            message = "Restoring purchases...",
                            isError = false,
                        ),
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
                val success = synced || reconciledCount > 0
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        shopFeedback =
                            if (success) {
                                MonetizationFeedback(
                                    message =
                                        if (reconciledCount > 0) {
                                            "Purchases restored ($reconciledCount verified) and synced to your Pilot Account."
                                        } else {
                                            "Cloud entitlements synced. All verified purchases are up to date."
                                        },
                                    isError = false,
                                    recoveryAction = FeedbackRecoveryAction.NONE,
                                )
                            } else {
                                MonetizationFeedback(
                                    message = "Could not restore purchases right now. Check your connection and try again.",
                                    isError = true,
                                    recoveryAction = FeedbackRecoveryAction.RESTORE,
                                )
                            },
                    )
                }
                success
            } catch (err: Throwable) {
                Log.w(TAG, "restorePurchases failed", err)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        shopFeedback =
                            MonetizationFeedback(
                                message = "Failed to restore purchases. Check your connection and try again.",
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.RESTORE,
                            ),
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
        val initialCatalog = _uiState.value.catalog
        val (snapshot, remoteCatalog) =
            coroutineScope {
                val snapshotDeferred = async { backend.fetchWalletAndEntitlements(uid) }
                val catalogDeferred = async { backend.fetchRemoteCatalogConfig(initialCatalog) }
                snapshotDeferred.await() to catalogDeferred.await()
            }
        if (snapshot == null) {
            _uiState.update { current ->
                current.copy(
                    catalog = mergeRemoteCatalogPreservingLivePrices(current.catalog, remoteCatalog),
                    syncStatus = if (connectivityChecker.isOnline()) CloudSyncStatus.GUEST_LOCAL else CloudSyncStatus.OFFLINE_CACHE,
                )
            }
            return false
        }
        val normalizedSnapshot = snapshot.copy(pilotDisplayName = snapshot.pilotDisplayName.ifBlank { pilotName })
        persistSnapshotToRoom(normalizedSnapshot)
        _uiState.update { current ->
            val mergedCatalog = mergeRemoteCatalogPreservingLivePrices(current.catalog, remoteCatalog)
            applySnapshotToUiState(
                current = current.copy(isOnline = true, catalog = mergedCatalog),
                snapshot = normalizedSnapshot,
            )
        }
        return true
    }

    private fun applySnapshotToUiState(
        current: MonetizationUiState,
        snapshot: CloudWalletSnapshot,
    ): MonetizationUiState {
        if (snapshot.uid == current.uid && snapshot.lastSyncedEpochMs < current.lastSyncedEpochMs) {
            return current.copy(syncStatus = CloudSyncStatus.CLOUD_SYNCED)
        }
        return current.copy(
            isOnline = true,
            isSignedIn = snapshot.uid.isNotBlank(),
            uid = snapshot.uid,
            pilotDisplayName = snapshot.pilotDisplayName.ifBlank { current.pilotDisplayName },
            syncStatus = CloudSyncStatus.CLOUD_SYNCED,
            atomCores = snapshot.atomCores,
            removeAdsOwned = snapshot.removeAdsOwned,
            ownedSkins = snapshot.ownedSkins,
            bonusDraftRerolls = snapshot.bonusDraftRerolls,
            lastSyncedEpochMs = snapshot.lastSyncedEpochMs,
        )
    }

    private suspend fun persistSnapshotToRoom(snapshot: CloudWalletSnapshot): Boolean =
        roomWriteMutex.withLock {
            val existing = cacheDao.getCacheOnce()
            if (existing != null && existing.uid == snapshot.uid && snapshot.lastSyncedEpochMs < existing.lastSyncedEpochMs) {
                return@withLock false
            }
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
            true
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
            lastAttemptedProductId = productId
            if (!connectivityChecker.isOnline()) {
                val feedback = MonetizationErrorMapper.mapOfflinePurchaseError(productId)
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        shopFeedback = feedback,
                    )
                }
                return@withContext PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = true,
                    recoveryAction = feedback.recoveryAction,
                )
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
                val feedback =
                    MonetizationErrorMapper.mapSignInRequired(
                        "Sign in with Google (tap SIGN IN / SYNC) first so your purchase attaches to your Pilot Account.",
                    )
                _uiState.update { it.copy(isBusy = false, shopFeedback = feedback) }
                return@withContext PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = true,
                    recoveryAction = feedback.recoveryAction,
                )
            }

            val details = liveProductDetails[productId]
            val client = billingClient
            if (activity == null || client == null || !client.isReady || details == null) {
                Log.w(
                    TAG,
                    "Play Billing catalog unavailable for sku=$productId (ready=${client?.isReady}, hasDetails=${details != null})",
                )
                if (client != null && !client.isReady) {
                    billingReconnectAttempt = 0
                    startBillingConnection(client)
                }
                val feedback = MonetizationErrorMapper.mapBillingCatalogUnavailable(productId)
                _uiState.update { it.copy(isBusy = false, shopFeedback = feedback) }
                return@withContext PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = true,
                    recoveryAction = feedback.recoveryAction,
                )
            }

            _uiState.update {
                it.copy(
                    isBusy = true,
                    shopFeedback =
                        MonetizationFeedback(
                            message = "Opening Google Play checkout...",
                            isError = false,
                        ),
                )
            }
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
                Log.w(
                    TAG,
                    "launchBillingFlow failed for sku=$productId (code=${launchResult.responseCode}): ${launchResult.debugMessage}",
                )
                val feedback = MonetizationErrorMapper.mapBillingResponse(launchResult.responseCode, productId)
                _uiState.update { it.copy(isBusy = false, shopFeedback = feedback) }
                PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = feedback.recoveryAction == FeedbackRecoveryAction.RETRY,
                    recoveryAction = feedback.recoveryAction,
                )
            }
        }

    private suspend fun purchaseItemWithAtomCores(item: ShopOfferItem): PurchaseOutcome {
        val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
        if (uid.isBlank()) {
            val feedback =
                MonetizationErrorMapper.mapSignInRequired(
                    "Sign in to your Pilot Account to spend Atom Cores.",
                )
            _uiState.update { it.copy(shopFeedback = feedback) }
            return PurchaseOutcome.Failed(
                reason = feedback.message,
                retryable = false,
                recoveryAction = feedback.recoveryAction,
            )
        }
        if (_uiState.value.atomCores < item.coreCost) {
            val feedback =
                MonetizationFeedback(
                    message = "Insufficient Atom Cores (need ${item.coreCost}, have ${_uiState.value.atomCores}).",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.NONE,
                )
            _uiState.update { it.copy(shopFeedback = feedback) }
            return PurchaseOutcome.Failed(
                reason = feedback.message,
                retryable = false,
                recoveryAction = FeedbackRecoveryAction.NONE,
            )
        }

        _uiState.update {
            it.copy(
                isBusy = true,
                shopFeedback =
                    MonetizationFeedback(
                        message = "Verifying Atom Core purchase with server...",
                        isError = false,
                    ),
            )
        }
        val outcome = backend.spendAtomCores(uid, item.skinIdGranted ?: item.productId, item.coreCost)
        handlePurchaseOutcome(outcome, item.productId)
        return outcome
    }

    override suspend fun verifyPlayPurchaseToken(
        productId: String,
        purchaseToken: String,
        orderId: String?,
        isRestore: Boolean,
    ): PurchaseOutcome =
        withContext(ioDispatcher) {
            lastAttemptedProductId = productId
            if (!connectivityChecker.isOnline()) {
                val feedback = MonetizationErrorMapper.mapOfflinePurchaseError(productId)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isOnline = false,
                        syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        shopFeedback = feedback,
                    )
                }
                return@withContext PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = true,
                    recoveryAction = feedback.recoveryAction,
                )
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val feedback =
                    MonetizationErrorMapper.mapSignInRequired(
                        "Sign in with Google to verify and attach purchases to your Pilot Account.",
                    )
                _uiState.update { it.copy(isBusy = false, shopFeedback = feedback) }
                return@withContext PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = false,
                    recoveryAction = feedback.recoveryAction,
                )
            }

            activeVerifications.incrementAndGet()
            _uiState.update {
                it.copy(
                    isBusy = true,
                    shopFeedback =
                        MonetizationFeedback(
                            message = "Verifying your purchase...",
                            isError = false,
                        ),
                )
            }
            return@withContext try {
                val outcome =
                    try {
                        backend.verifyPlayPurchase(uid, productId, purchaseToken, orderId, isRestore)
                    } finally {
                        activeVerifications.decrementAndGet()
                    }
                if (outcome is PurchaseOutcome.Verified) {
                    val shouldConsume =
                        outcome.consumable ||
                            productId in DefaultShopCatalog.consumablePlayBillingProductIds
                    if (shouldConsume) {
                        consumePlayPurchase(purchaseToken)
                    }
                }
                handlePurchaseOutcome(outcome, productId)
                outcome
            } catch (err: Throwable) {
                Log.w(TAG, "verifyPlayPurchaseToken failed", err)
                val feedback = MonetizationErrorMapper.mapCloudVerificationError(err, productId)
                _uiState.update { it.copy(isBusy = activeVerifications.get() > 0, shopFeedback = feedback) }
                PurchaseOutcome.Failed(
                    reason = feedback.message,
                    retryable = feedback.recoveryAction == FeedbackRecoveryAction.RETRY,
                    recoveryAction = feedback.recoveryAction,
                )
            }
        }

    private suspend fun handlePurchaseOutcome(
        outcome: PurchaseOutcome,
        productId: String? = null,
    ) {
        val stillBusy = activeVerifications.get() > 0
        when (outcome) {
            is PurchaseOutcome.Verified -> {
                outcome.updatedWallet?.let { persistSnapshotToRoom(it) }
                if (outcome.alloyGranted > 0) {
                    onAlloyGranted?.invoke(outcome.alloyGranted)
                }
                _uiState.update { current ->
                    val w = outcome.updatedWallet
                    val base =
                        if (w != null && (w.uid != current.uid || w.lastSyncedEpochMs >= current.lastSyncedEpochMs)) {
                            current.copy(
                                atomCores = w.atomCores,
                                removeAdsOwned = w.removeAdsOwned,
                                ownedSkins = w.ownedSkins,
                                bonusDraftRerolls = w.bonusDraftRerolls,
                                lastSyncedEpochMs = w.lastSyncedEpochMs,
                            )
                        } else {
                            current
                        }
                    base.copy(
                        isBusy = stillBusy,
                        syncStatus = CloudSyncStatus.CLOUD_SYNCED,
                        shopFeedback =
                            MonetizationFeedback(
                                message = outcome.message,
                                isError = false,
                            ),
                    )
                }
            }

            is PurchaseOutcome.Pending -> {
                _uiState.update {
                    it.copy(
                        isBusy = stillBusy,
                        shopFeedback =
                            MonetizationFeedback(
                                message = outcome.message,
                                isError = false,
                            ),
                    )
                }
            }

            is PurchaseOutcome.Failed -> {
                _uiState.update {
                    it.copy(
                        isBusy = stillBusy,
                        shopFeedback =
                            MonetizationFeedback(
                                message = outcome.reason,
                                isError = true,
                                recoveryAction = outcome.recoveryAction,
                                retryProductId = if (outcome.recoveryAction == FeedbackRecoveryAction.RETRY) productId else null,
                            ),
                    )
                }
            }
        }
    }

    private fun updateRewardFeedback(
        placement: RewardedPlacement,
        feedback: MonetizationFeedback,
        isOnline: Boolean? = null,
        syncStatus: CloudSyncStatus? = null,
    ) {
        _uiState.update { current ->
            val base =
                current.copy(
                    isOnline = isOnline ?: current.isOnline,
                    syncStatus = syncStatus ?: current.syncStatus,
                )
            when (placement) {
                RewardedPlacement.BONUS_DRAFT_REROLL -> base.copy(draftRewardFeedback = feedback)

                RewardedPlacement.SECOND_WIND_REVIVE,
                RewardedPlacement.DOUBLE_DEBRIEF_CORES,
                -> base.copy(debriefRewardFeedback = feedback)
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
                        val feedback = MonetizationErrorMapper.mapOfflineRewardError(placement)
                        updateRewardFeedback(
                            placement = placement,
                            feedback = feedback,
                            isOnline = false,
                            syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                        )
                        _uiState.update { it.copy(isBusy = false) }
                        return@withContext RewardOutcome.FailedClosed(placement, feedback.message)
                    }
                    val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
                    if (uid.isBlank()) {
                        val feedback =
                            MonetizationErrorMapper.mapSignInRequired(
                                "Sign in to your Pilot Account to claim server-verified 2x Atom Cores.",
                            )
                        updateRewardFeedback(placement = placement, feedback = feedback)
                        _uiState.update { it.copy(isBusy = false) }
                        return@withContext RewardOutcome.FailedClosed(placement, feedback.message)
                    }

                    _uiState.update {
                        it.copy(
                            isBusy = true,
                            debriefRewardFeedback =
                                MonetizationFeedback(
                                    message = "Verifying 2x Atom Cores with server...",
                                    isError = false,
                                ),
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
                                    debriefRewardFeedback =
                                        MonetizationFeedback(
                                            message = outcome.message,
                                            isError = false,
                                        ),
                                )
                            }
                        }

                        is RewardOutcome.FailedClosed -> {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    debriefRewardFeedback =
                                        MonetizationFeedback(
                                            message = outcome.reason,
                                            isError = true,
                                            recoveryAction = FeedbackRecoveryAction.RETRY,
                                            retryPlacement = placement,
                                        ),
                                )
                            }
                        }
                    }
                    return@withContext outcome
                }
                // Non-currency placements (Second Wind Revive / ad-free draft reroll) remain instant
                val message = MonetizationErrorMapper.rewardGrantedMessage(placement, instantClaim = true)
                val outcome =
                    RewardOutcome.Granted(
                        placement = placement,
                        atomCoresAwarded = 0,
                        instantClaim = true,
                        message = message,
                    )
                updateRewardFeedback(
                    placement = placement,
                    feedback = MonetizationFeedback(message = message, isError = false),
                )
                return@withContext outcome
            }

            // Fail closed when offline so rewards cannot be spoofed locally
            if (!connectivityChecker.isOnline()) {
                val feedback = MonetizationErrorMapper.mapOfflineRewardError(placement)
                updateRewardFeedback(
                    placement = placement,
                    feedback = feedback,
                    isOnline = false,
                    syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                )
                return@withContext RewardOutcome.FailedClosed(placement, feedback.message)
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid.ifBlank { "guest" }
            val outcome =
                rewardedAdGateway.showRewardedAd(
                    activity = activity,
                    placement = placement,
                    userId = uid,
                    runId = runId,
                )
            when (outcome) {
                is RewardOutcome.Granted -> {
                    val syncedOutcome =
                        if (placement == RewardedPlacement.DOUBLE_DEBRIEF_CORES) {
                            val coresBeforeSync = _uiState.value.atomCores
                            syncCloudEntitlements()
                            val serverAwardedCores = (_uiState.value.atomCores - coresBeforeSync).coerceAtLeast(0)
                            outcome.copy(
                                atomCoresAwarded = serverAwardedCores,
                                message =
                                    if (serverAwardedCores > 0) {
                                        "${placement.displayTitle} synced from server (+$serverAwardedCores Atom Cores)."
                                    } else {
                                        "${placement.displayTitle} verified — wallet syncs from server."
                                    },
                            )
                        } else {
                            outcome.copy(atomCoresAwarded = 0)
                        }
                    updateRewardFeedback(
                        placement = placement,
                        feedback =
                            MonetizationFeedback(
                                message = syncedOutcome.message,
                                isError = false,
                            ),
                    )
                    return@withContext syncedOutcome
                }

                is RewardOutcome.FailedClosed -> {
                    updateRewardFeedback(
                        placement = placement,
                        feedback =
                            MonetizationFeedback(
                                message = outcome.reason,
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.RETRY,
                                retryPlacement = placement,
                            ),
                    )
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
                applyServerWalletSnapshot(result.updatedWallet, debriefFeedback = null)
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
                val feedback = MonetizationErrorMapper.mapOfflineRewardError(placement)
                updateRewardFeedback(
                    placement = placement,
                    feedback = feedback,
                    isOnline = false,
                    syncStatus = CloudSyncStatus.OFFLINE_CACHE,
                )
                return@withContext RewardOutcome.FailedClosed(placement, feedback.message)
            }
            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val feedback =
                    MonetizationErrorMapper.mapSignInRequired(
                        "Sign in to your Pilot Account to claim Remove Ads Pass 2x Atom Cores.",
                    )
                updateRewardFeedback(placement = placement, feedback = feedback)
                return@withContext RewardOutcome.FailedClosed(placement, feedback.message)
            }

            when (val result = backend.claimRemoveAdsDoubleCores(uid, runId, baseDebriefCores)) {
                is ServerWalletMutationResult.Success -> {
                    applyServerWalletSnapshot(
                        result.updatedWallet,
                        debriefFeedback = MonetizationFeedback(message = result.message, isError = false),
                    )
                    RewardOutcome.Granted(
                        placement = placement,
                        atomCoresAwarded = result.coresAwarded,
                        instantClaim = true,
                        message = result.message,
                    )
                }

                is ServerWalletMutationResult.Failure -> {
                    updateRewardFeedback(
                        placement = placement,
                        feedback =
                            MonetizationFeedback(
                                message = result.reason,
                                isError = true,
                                recoveryAction =
                                    if (result.retryable) FeedbackRecoveryAction.RETRY else FeedbackRecoveryAction.NONE,
                                retryPlacement = if (result.retryable) placement else null,
                            ),
                    )
                    RewardOutcome.FailedClosed(placement, result.reason)
                }
            }
        }

    private suspend fun applyServerWalletSnapshot(
        snapshot: CloudWalletSnapshot?,
        debriefFeedback: MonetizationFeedback?,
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
                debriefRewardFeedback = debriefFeedback ?: current.debriefRewardFeedback,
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
                        draftRewardFeedback =
                            MonetizationFeedback(
                                message = reason,
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.RETRY,
                            ),
                    )
                }
                return@withContext BonusRerollOutcome.FailedClosed(reason)
            }

            val uid = resolveCurrentFirebaseUid() ?: _uiState.value.uid
            if (uid.isBlank()) {
                val feedback =
                    MonetizationErrorMapper.mapSignInRequired(
                        "Sign in to your Pilot Account to use Starter Kit rerolls.",
                    )
                _uiState.update { it.copy(draftRewardFeedback = feedback) }
                return@withContext BonusRerollOutcome.FailedClosed(feedback.message)
            }

            if (_uiState.value.bonusDraftRerolls <= 0) {
                val reason = "No Starter Kit draft rerolls remaining."
                _uiState.update {
                    it.copy(
                        draftRewardFeedback =
                            MonetizationFeedback(
                                message = reason,
                                isError = true,
                                recoveryAction = FeedbackRecoveryAction.NONE,
                            ),
                    )
                }
                return@withContext BonusRerollOutcome.FailedClosed(reason)
            }

            _uiState.update {
                it.copy(
                    isBusy = true,
                    draftRewardFeedback =
                        MonetizationFeedback(
                            message = "Verifying Starter Kit reroll with server...",
                            isError = false,
                        ),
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
                            draftRewardFeedback =
                                MonetizationFeedback(
                                    message = outcome.message,
                                    isError = false,
                                ),
                        )
                    }
                }

                is BonusRerollOutcome.FailedClosed -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            draftRewardFeedback =
                                MonetizationFeedback(
                                    message = outcome.reason,
                                    isError = true,
                                    recoveryAction = FeedbackRecoveryAction.RETRY,
                                ),
                        )
                    }
                }
            }
            outcome
        }

    override fun clearFeedback(channel: MonetizationFeedbackChannel?) {
        _uiState.update { current ->
            when (channel) {
                null -> {
                    current.copy(
                        shopFeedback = null,
                        draftRewardFeedback = null,
                        debriefRewardFeedback = null,
                    )
                }

                MonetizationFeedbackChannel.SHOP -> {
                    current.copy(shopFeedback = null)
                }

                MonetizationFeedbackChannel.DRAFT_REWARD -> {
                    current.copy(draftRewardFeedback = null)
                }

                MonetizationFeedbackChannel.DEBRIEF_REWARD -> {
                    current.copy(debriefRewardFeedback = null)
                }
            }
        }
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

    companion object {
        private const val TAG = "CloudMonetizationRepo"
        private const val BILLING_RECONNECT_TIMEOUT_MS = 5_000L
        internal const val MAX_CONCURRENT_PURCHASE_VERIFICATIONS = 3
    }
}
