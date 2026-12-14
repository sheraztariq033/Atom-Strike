package com.example.monetization

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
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
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Production implementation backed by Google AdMob rewarded video ads and Google Play Billing v7.
 * Strictly user-initiated rewarded ads only; never loads or displays banners or interstitials.
 */
class PlayMonetizationGateway(
    private val context: Context
) : MonetizationGateway, PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initializedFlag = AtomicBoolean(false)
    private val releasedFlag = AtomicBoolean(false)

    private val _state = MutableStateFlow(
        MonetizationUiState(
            isOnline = checkNetworkOnline()
        )
    )
    override val state: StateFlow<MonetizationUiState> = _state.asStateFlow()

    private val _grantedPurchases = MutableSharedFlow<VerifiedPurchase>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val grantedPurchases: SharedFlow<VerifiedPurchase> = _grantedPurchases.asSharedFlow()

    private val loadedAds = ConcurrentHashMap<RewardedAdPlacement, RewardedAd>()
    private val loadingAds = ConcurrentHashMap<RewardedAdPlacement, Boolean>()
    private val productDetailsCache = ConcurrentHashMap<String, ProductDetails>()

    @Volatile
    private var billingClient: BillingClient? = null

    override fun initialize() {
        if (releasedFlag.get() || !initializedFlag.compareAndSet(false, true)) return
        val online = checkNetworkOnline()
        _state.update { it.copy(initialized = true, isOnline = online) }

        mainHandler.post {
            if (releasedFlag.get()) return@post
            try {
                MobileAds.initialize(appContext) {
                    if (!releasedFlag.get() && checkNetworkOnline()) {
                        RewardedAdPlacement.entries.forEach { preloadRewardedAd(it) }
                    }
                }
            } catch (_: Throwable) {
                // Gracefully degrade when Play Services / AdMob is unavailable (e.g. headless/offline)
            }
            connectBillingClient()
        }
    }

    private fun connectBillingClient() {
        if (releasedFlag.get()) return
        try {
            val client = BillingClient.newBuilder(appContext)
                .setListener(this)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build()
                )
                .build()
            billingClient = client
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (releasedFlag.get()) return
                    val ready = billingResult.responseCode == BillingClient.BillingResponseCode.OK
                    _state.update {
                        it.copy(
                            billingReady = ready,
                            isOnline = checkNetworkOnline()
                        )
                    }
                    if (ready) {
                        queryCatalogDetails()
                        reconcilePurchases()
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (releasedFlag.get()) return
                    _state.update { it.copy(billingReady = false) }
                }
            })
        } catch (_: Throwable) {
            _state.update { it.copy(billingReady = false) }
        }
    }

    private fun queryCatalogDetails() {
        val client = billingClient ?: return
        if (!client.isReady) return
        val productList = ShopProduct.entries.map { product ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(product.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (releasedFlag.get()) return@queryProductDetailsAsync
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val updatedMap = _state.value.skuListings.toMutableMap()
                for (details in productDetailsList) {
                    productDetailsCache[details.productId] = details
                    val product = ShopProduct.fromProductId(details.productId) ?: continue
                    val price = details.oneTimePurchaseOfferDetails?.formattedPrice ?: product.fallbackPrice
                    updatedMap[product] = SkuListing(
                        product = product,
                        formattedPrice = price,
                        isAvailable = true
                    )
                }
                _state.update { it.copy(skuListings = updatedMap) }
            }
        }
    }

    override fun reconcilePurchases() {
        val online = checkNetworkOnline()
        _state.update { it.copy(isOnline = online) }
        val client = billingClient
        if (client == null || !client.isReady) {
            if (initializedFlag.get() && online && !releasedFlag.get()) {
                mainHandler.post { connectBillingClient() }
            }
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (releasedFlag.get()) return@queryPurchasesAsync
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                if (purchases.isEmpty()) {
                    return@queryPurchasesAsync
                }
                purchases.forEach { purchase ->
                    handlePurchase(purchase, isRestored = true)
                }
            }
        }
    }

    override fun preloadRewardedAd(placement: RewardedAdPlacement) {
        if (releasedFlag.get()) return
        val online = checkNetworkOnline()
        _state.update { it.copy(isOnline = online) }
        if (!online) return
        if (loadedAds.containsKey(placement)) return
        if (loadingAds.putIfAbsent(placement, true) != null) return

        val adUnitId = adUnitIdFor(placement)
        mainHandler.post {
            if (releasedFlag.get()) {
                loadingAds.remove(placement)
                return@post
            }
            try {
                RewardedAd.load(
                    appContext,
                    adUnitId,
                    AdRequest.Builder().build(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            loadingAds.remove(placement)
                            if (releasedFlag.get()) return
                            loadedAds[placement] = ad
                            updateAdReadyState(placement, true)
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            loadingAds.remove(placement)
                            loadedAds.remove(placement)
                            updateAdReadyState(placement, false)
                        }
                    }
                )
            } catch (_: Throwable) {
                loadingAds.remove(placement)
                updateAdReadyState(placement, false)
            }
        }
    }

    override suspend fun showRewardedAd(
        activity: Activity?,
        placement: RewardedAdPlacement
    ): RewardedAdResult {
        if (releasedFlag.get()) return RewardedAdResult.Unavailable("Gateway released")
        val online = checkNetworkOnline()
        _state.update { it.copy(isOnline = online) }
        if (!online) {
            return RewardedAdResult.Unavailable("Offline — rewarded ads require an internet connection")
        }
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            return RewardedAdResult.Unavailable("Activity unavailable")
        }
        val ad = loadedAds.remove(placement)
        updateAdReadyState(placement, false)
        if (ad == null) {
            preloadRewardedAd(placement)
            return RewardedAdResult.Unavailable("Ad is loading — please try again shortly")
        }

        return suspendCancellableCoroutine { continuation ->
            mainHandler.post {
                val earned = AtomicBoolean(false)
                val completed = AtomicBoolean(false)

                fun finish(result: RewardedAdResult) {
                    if (completed.compareAndSet(false, true)) {
                        _state.update { it.copy(isExternalOverlayActive = false) }
                        preloadRewardedAd(placement)
                        if (continuation.isActive) {
                            continuation.resume(result)
                        }
                    }
                }

                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdShowedFullScreenContent() {
                        _state.update { it.copy(isExternalOverlayActive = true) }
                    }

                    override fun onAdDismissedFullScreenContent() {
                        finish(
                            if (earned.get()) RewardedAdResult.RewardEarned
                            else RewardedAdResult.DismissedWithoutReward
                        )
                    }

                    override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                        finish(RewardedAdResult.Unavailable(adError.message))
                    }
                }

                try {
                    _state.update { it.copy(isExternalOverlayActive = true) }
                    ad.show(activity) {
                        earned.set(true)
                    }
                } catch (t: Throwable) {
                    finish(RewardedAdResult.Unavailable(t.message ?: "Unable to show ad"))
                }
            }
        }
    }

    override fun launchPurchase(activity: Activity?, product: ShopProduct) {
        if (releasedFlag.get()) return
        val online = checkNetworkOnline()
        _state.update { it.copy(isOnline = online) }
        if (!online) {
            _state.update { it.copy(statusMessage = "Offline — reconnect to purchase ${product.title}") }
            return
        }
        val client = billingClient
        if (activity == null || client == null || !client.isReady) {
            _state.update { it.copy(statusMessage = "Google Play Billing unavailable") }
            return
        }
        val details = productDetailsCache[product.productId]
        if (details == null) {
            queryCatalogDetails()
            _state.update { it.copy(statusMessage = "Loading store catalog — try again shortly") }
            return
        }

        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()

        _state.update { it.copy(isExternalOverlayActive = true, statusMessage = null) }
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _state.update {
                it.copy(
                    isExternalOverlayActive = false,
                    statusMessage = "Checkout could not start (${result.debugMessage.ifBlank { "code ${result.responseCode}" }})"
                )
            }
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        _state.update { it.copy(isExternalOverlayActive = false) }
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { purchase ->
                    handlePurchase(purchase, isRestored = false)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _state.update { it.copy(statusMessage = "Purchase canceled") }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                reconcilePurchases()
                _state.update { it.copy(statusMessage = "Item already owned — restoring entitlements") }
            }
            else -> {
                _state.update {
                    it.copy(statusMessage = "Billing error (${billingResult.responseCode})")
                }
            }
        }
    }

    private fun handlePurchase(purchase: Purchase, isRestored: Boolean) {
        val client = billingClient ?: return
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PENDING -> {
                _state.update {
                    it.copy(statusMessage = "Purchase pending confirmation from Google Play")
                }
            }
            Purchase.PurchaseState.PURCHASED -> {
                val productIds = purchase.products
                val isConsumable = productIds.any { id ->
                    ShopProduct.fromProductId(id)?.type == ShopProductType.CONSUMABLE_CORES
                }
                if (isConsumable) {
                    val consumeParams = ConsumeParams.newBuilder()
                        .setPurchaseToken(purchase.purchaseToken)
                        .build()
                    client.consumeAsync(consumeParams) { result, _ ->
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            emitVerifiedPurchase(purchase, isRestored)
                        }
                    }
                } else {
                    if (purchase.isAcknowledged) {
                        emitVerifiedPurchase(purchase, isRestored)
                    } else {
                        val ackParams = AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken)
                            .build()
                        client.acknowledgePurchase(ackParams) { result ->
                            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                                emitVerifiedPurchase(purchase, isRestored)
                            }
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    private fun emitVerifiedPurchase(purchase: Purchase, isRestored: Boolean) {
        val orderId = purchase.orderId ?: "order_${purchase.purchaseToken.take(12)}"
        purchase.products.forEach { productId ->
            _grantedPurchases.tryEmit(
                VerifiedPurchase(
                    purchaseToken = purchase.purchaseToken,
                    productId = productId,
                    orderId = orderId,
                    isRestored = isRestored
                )
            )
        }
    }

    override fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    override fun release() {
        if (!releasedFlag.compareAndSet(false, true)) return
        loadedAds.clear()
        loadingAds.clear()
        try {
            billingClient?.endConnection()
        } catch (_: Throwable) {
        }
        billingClient = null
    }

    private fun updateAdReadyState(placement: RewardedAdPlacement, ready: Boolean) {
        _state.update { current ->
            current.copy(rewardedAdReady = current.rewardedAdReady + (placement to ready))
        }
    }

    private fun adUnitIdFor(placement: RewardedAdPlacement): String {
        if (BuildConfig.DEBUG) return TEST_REWARDED_AD_UNIT_ID
        val configured = when (placement) {
            RewardedAdPlacement.SECOND_WIND -> BuildConfig.ADMOB_REWARDED_REVIVE_AD_UNIT_ID
            RewardedAdPlacement.DOUBLE_CORES -> BuildConfig.ADMOB_REWARDED_DOUBLE_CORES_AD_UNIT_ID
            RewardedAdPlacement.DRAFT_REROLL -> BuildConfig.ADMOB_REWARDED_REROLL_AD_UNIT_ID
        }
        return configured.ifBlank { TEST_REWARDED_AD_UNIT_ID }
    }

    private fun checkNetworkOnline(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            true
        }
    }

    companion object {
        const val TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
    }
}
