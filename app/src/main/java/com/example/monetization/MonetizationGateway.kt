package com.example.monetization

import android.app.Activity
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Local-first monetization abstraction for opt-in rewarded ads and Google Play Billing v7 products.
 */
interface MonetizationGateway {
    val state: StateFlow<MonetizationUiState>
    val grantedPurchases: SharedFlow<VerifiedPurchase>

    fun initialize()
    fun reconcilePurchases()
    fun preloadRewardedAd(placement: RewardedAdPlacement)
    suspend fun showRewardedAd(activity: Activity?, placement: RewardedAdPlacement): RewardedAdResult
    fun launchPurchase(activity: Activity?, product: ShopProduct)
    fun clearStatusMessage()
    fun release()
}
