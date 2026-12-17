package com.example.monetization

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction over network connectivity so offline caching and fail-closed gating
 * can be deterministically verified in unit tests.
 */
fun interface NetworkConnectivityChecker {
    fun isOnline(): Boolean
}

class AndroidNetworkConnectivityChecker(
    private val context: Context,
) : NetworkConnectivityChecker {
    override fun isOnline(): Boolean {
        val cm =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
        val active = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(active) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

/**
 * Primary monetization gateway abstracting Firebase Auth/Firestore/Remote Config/Functions,
 * Google Play Billing v7, AdMob SSV mediation, and local Room entitlement caching.
 */
interface MonetizationGateway {
    val uiState: StateFlow<MonetizationUiState>

    /**
     * Initializes Firebase App Check, Auth, Firestore listeners, Remote Config,
     * Play Billing v7, and AdMob mediation. Must be called after startup frame commit.
     */
    suspend fun initializePostFirstFrame()

    /**
     * Signs in with Google via Credential Manager (or refreshes cloud state if already signed in)
     * and restores wallet & entitlements from Firestore into the local Room cache.
     */
    suspend fun signInOrSyncWithGoogle(activity: Activity?): Boolean

    /**
     * Refreshes wallet, entitlements, Remote Config offers, and live Play Billing product prices.
     */
    suspend fun syncCloudEntitlements(): Boolean

    /**
     * Reconnects Play Billing if disconnected, reconciles active Play purchases (including
     * acknowledged non-consumables and unconsumed consumables), and syncs cloud entitlements.
     */
    suspend fun restorePurchases(): Boolean

    /**
     * Launches a Play Billing v7 purchase flow for an IAP bundle/pack or spends Atom Cores
     * server-side for a Silo Skin. Fails closed when offline or signed out.
     */
    suspend fun purchaseProduct(
        activity: Activity?,
        productId: String,
    ): PurchaseOutcome

    /**
     * Sends a Play Billing purchase token to the Firebase Cloud Function (`verifyPlayPurchase`)
     * for Google Play Developer API verification, server-side acknowledgement, and Firestore update.
     */
    suspend fun verifyPlayPurchaseToken(
        productId: String,
        purchaseToken: String,
        orderId: String? = null,
        isRestore: Boolean = false,
    ): PurchaseOutcome

    /**
     * Shows a mediated rewarded ad with AdMob SSV metadata, or verifies a server-side claim
     * when the player owns Remove Ads Pass. Fails closed with a retry message when offline.
     */
    suspend fun requestRewardedPlacement(
        activity: Activity?,
        placement: RewardedPlacement,
        runId: String,
        baseDebriefCores: Int = 0,
    ): RewardOutcome

    /**
     * Credits base debrief Atom Cores for a completed run via the server-authoritative
     * `claimRunDebriefCores` Cloud Function and persists the updated wallet to Room.
     */
    suspend fun claimRunDebriefCores(
        runId: String,
        wave: Int,
        kills: Int,
        bossesDefeated: Int,
    ): ServerWalletMutationResult

    /**
     * Credits 2x debrief Atom Cores for Remove Ads Pass owners via the server-authoritative
     * `claimRemoveAdsDoubleCores` Cloud Function and persists the updated wallet to Room.
     */
    suspend fun claimRemoveAdsDoubleCores(
        runId: String,
        baseDebriefCores: Int,
    ): RewardOutcome

    /**
     * Atomically consumes one Starter Kit bonus draft reroll via the server-verified
     * `consumeBonusDraftReroll` callable function. Fails closed when offline or unauthenticated.
     */
    suspend fun consumeBonusDraftReroll(
        runId: String,
        wave: Int,
    ): BonusRerollOutcome

    fun clearFeedback(channel: MonetizationFeedbackChannel? = null)

    fun clearStatusMessage() = clearFeedback(null)

    fun release()
}
