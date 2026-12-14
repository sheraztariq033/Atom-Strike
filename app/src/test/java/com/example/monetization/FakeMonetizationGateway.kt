package com.example.monetization

import android.app.Activity
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deterministic in-memory MonetizationGateway fake for unit and Robolectric tests.
 */
class FakeMonetizationGateway(
    initialOnline: Boolean = true,
    initialAdsReady: Boolean = true
) : MonetizationGateway {

    private val tokenCounter = AtomicInteger(1)

    private val _state = MutableStateFlow(
        MonetizationUiState(
            initialized = false,
            isOnline = initialOnline,
            billingReady = initialOnline,
            rewardedAdReady = RewardedAdPlacement.entries.associateWith { initialOnline && initialAdsReady },
            skuListings = MonetizationUiState.defaultSkuListings()
        )
    )
    override val state: StateFlow<MonetizationUiState> = _state.asStateFlow()

    private val _grantedPurchases = MutableSharedFlow<VerifiedPurchase>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val grantedPurchases: SharedFlow<VerifiedPurchase> = _grantedPurchases.asSharedFlow()

    var nextRewardedResult: RewardedAdResult = RewardedAdResult.RewardEarned
    var initializeCallCount: Int = 0
        private set
    var reconcileCallCount: Int = 0
        private set
    val shownAdPlacements = mutableListOf<RewardedAdPlacement>()
    val launchedProducts = mutableListOf<ShopProduct>()
    private val restorablePurchases = mutableListOf<VerifiedPurchase>()

    override fun initialize() {
        initializeCallCount++
        _state.update { it.copy(initialized = true) }
    }

    override fun reconcilePurchases() {
        reconcileCallCount++
        if (!_state.value.isOnline) return
        restorablePurchases.forEach { purchase ->
            _grantedPurchases.tryEmit(purchase.copy(isRestored = true))
        }
    }

    override fun preloadRewardedAd(placement: RewardedAdPlacement) {
        if (!_state.value.isOnline) return
        _state.update { current ->
            current.copy(rewardedAdReady = current.rewardedAdReady + (placement to true))
        }
    }

    override suspend fun showRewardedAd(
        activity: Activity?,
        placement: RewardedAdPlacement
    ): RewardedAdResult {
        if (!_state.value.isOnline) {
            return RewardedAdResult.Unavailable("Offline")
        }
        shownAdPlacements.add(placement)
        _state.update { it.copy(isExternalOverlayActive = true) }
        val result = nextRewardedResult
        _state.update { it.copy(isExternalOverlayActive = false) }
        return result
    }

    override fun launchPurchase(activity: Activity?, product: ShopProduct) {
        launchedProducts.add(product)
        if (!_state.value.isOnline) {
            _state.update { it.copy(statusMessage = "Offline — reconnect to purchase ${product.title}") }
            return
        }
        val seq = tokenCounter.getAndIncrement()
        val purchase = VerifiedPurchase(
            purchaseToken = "fake_token_${product.productId}_$seq",
            productId = product.productId,
            orderId = "GPA.FAKE-$seq",
            isRestored = false
        )
        if (product.type != ShopProductType.CONSUMABLE_CORES) {
            restorablePurchases.add(purchase)
        }
        _grantedPurchases.tryEmit(purchase)
    }

    override fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    override fun release() {
        // No-op in fake
    }

    fun setOnline(online: Boolean) {
        _state.update {
            it.copy(
                isOnline = online,
                billingReady = online,
                rewardedAdReady = RewardedAdPlacement.entries.associateWith { placement ->
                    online && (it.rewardedAdReady[placement] == true)
                }
            )
        }
    }

    fun setAdReady(placement: RewardedAdPlacement, ready: Boolean) {
        _state.update { current ->
            current.copy(rewardedAdReady = current.rewardedAdReady + (placement to ready))
        }
    }

    fun setSkuPrice(product: ShopProduct, formattedPrice: String) {
        _state.update { current ->
            current.copy(
                skuListings = current.skuListings + (product to SkuListing(product, formattedPrice, true))
            )
        }
    }

    fun seedRestorablePurchase(purchase: VerifiedPurchase) {
        restorablePurchases.add(purchase)
    }
}
