package com.example.monetization

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.android.billingclient.api.BillingClient
import com.google.android.gms.ads.AdRequest
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.functions.FirebaseFunctionsException

/**
 * Centralized mapper that converts Play Billing, Firebase, Credential Manager, and AdMob
 * failures into plain-language player feedback with typed recovery actions.
 *
 * Raw SDK exception messages, billing debug strings, internal SKU IDs, and AdMob SSV
 * terminology must never be returned by this mapper.
 */
object MonetizationErrorMapper {
    fun mapBillingResponse(
        responseCode: Int,
        productId: String? = null,
    ): MonetizationFeedback =
        when (responseCode) {
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                MonetizationFeedback(
                    message = "Purchase canceled.",
                    isError = false,
                    recoveryAction = FeedbackRecoveryAction.NONE,
                )
            }

            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                MonetizationFeedback(
                    message = "You already own this item. Tap Restore to sync your purchases.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.RESTORE,
                )
            }

            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> {
                MonetizationFeedback(
                    message = "Google Play Billing is currently unavailable. Check Play Store and try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.RETRY,
                    retryProductId = productId,
                )
            }

            BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> {
                MonetizationFeedback(
                    message = "This offer is temporarily unavailable. Please try again later.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.RETRY,
                    retryProductId = productId,
                )
            }

            BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
            BillingClient.BillingResponseCode.NETWORK_ERROR,
            -> {
                MonetizationFeedback(
                    message = "Purchase could not be completed. Check your connection and try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.RETRY,
                    retryProductId = productId,
                )
            }

            else -> {
                MonetizationFeedback(
                    message = "Purchase could not be completed. Please try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.RETRY,
                    retryProductId = productId,
                )
            }
        }

    fun mapBillingCatalogUnavailable(productId: String? = null): MonetizationFeedback =
        MonetizationFeedback(
            message = "Store catalog is currently unavailable. Check your connection and try again.",
            isError = true,
            recoveryAction = FeedbackRecoveryAction.RETRY,
            retryProductId = productId,
        )

    fun mapOfflinePurchaseError(productId: String? = null): MonetizationFeedback =
        MonetizationFeedback(
            message = "You are offline. Reconnect to the internet and try again.",
            isError = true,
            recoveryAction = FeedbackRecoveryAction.RETRY,
            retryProductId = productId,
        )

    fun mapOfflineSignInError(): MonetizationFeedback =
        MonetizationFeedback(
            message = "Cloud sign-in requires an internet connection. Reconnect and try again.",
            isError = true,
            recoveryAction = FeedbackRecoveryAction.SIGN_IN,
        )

    fun mapOfflineRestoreError(): MonetizationFeedback =
        MonetizationFeedback(
            message = "Restoring purchases requires an internet connection. Reconnect and try again.",
            isError = true,
            recoveryAction = FeedbackRecoveryAction.RESTORE,
        )

    fun mapSignInRequired(message: String = "Sign in to sync and verify purchases on your account."): MonetizationFeedback =
        MonetizationFeedback(
            message = message,
            isError = true,
            recoveryAction = FeedbackRecoveryAction.SIGN_IN,
        )

    fun mapSignInError(error: Throwable): MonetizationFeedback =
        when (error) {
            is GetCredentialCancellationException -> {
                MonetizationFeedback(
                    message = "Sign-in canceled.",
                    isError = false,
                    recoveryAction = FeedbackRecoveryAction.NONE,
                )
            }

            is NoCredentialException -> {
                MonetizationFeedback(
                    message = "No Google account found on this device. Add an account and try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.SIGN_IN,
                )
            }

            is FirebaseNetworkException -> {
                MonetizationFeedback(
                    message = "Could not sign in. Check your connection and try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.SIGN_IN,
                )
            }

            else -> {
                MonetizationFeedback(
                    message = "Could not sign in right now. Check your connection and try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.SIGN_IN,
                )
            }
        }

    fun mapCloudVerificationError(
        error: Throwable,
        productId: String? = null,
    ): MonetizationFeedback =
        when (error) {
            is FirebaseFunctionsException -> {
                when (error.code) {
                    FirebaseFunctionsException.Code.UNAUTHENTICATED -> {
                        mapSignInRequired("Your session expired. Sign in to verify your purchase.")
                    }

                    FirebaseFunctionsException.Code.FAILED_PRECONDITION,
                    FirebaseFunctionsException.Code.INVALID_ARGUMENT,
                    -> {
                        MonetizationFeedback(
                            message = "This purchase could not be verified. Tap Restore to refresh your items.",
                            isError = true,
                            recoveryAction = FeedbackRecoveryAction.RESTORE,
                        )
                    }

                    FirebaseFunctionsException.Code.ALREADY_EXISTS -> {
                        MonetizationFeedback(
                            message = "This item is already owned. Tap Restore to sync your account.",
                            isError = true,
                            recoveryAction = FeedbackRecoveryAction.RESTORE,
                        )
                    }

                    else -> {
                        MonetizationFeedback(
                            message = "Could not verify your purchase right now. Check your connection and try again.",
                            isError = true,
                            recoveryAction = FeedbackRecoveryAction.RETRY,
                            retryProductId = productId,
                        )
                    }
                }
            }

            is FirebaseNetworkException -> {
                MonetizationFeedback(
                    message = "Connection lost while verifying your purchase. Please try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.RETRY,
                    retryProductId = productId,
                )
            }

            else -> {
                MonetizationFeedback(
                    message = "Could not verify your purchase right now. Check your connection and try again.",
                    isError = true,
                    recoveryAction = FeedbackRecoveryAction.RETRY,
                    retryProductId = productId,
                )
            }
        }

    fun mapServerRejection(
        isSkinPurchase: Boolean,
        retryable: Boolean,
        productId: String? = null,
    ): MonetizationFeedback =
        if (isSkinPurchase) {
            MonetizationFeedback(
                message = "Unable to unlock this skin. Check your Atom Cores balance or restore purchases.",
                isError = true,
                recoveryAction = if (retryable) FeedbackRecoveryAction.RETRY else FeedbackRecoveryAction.NONE,
                retryProductId = if (retryable) productId else null,
            )
        } else {
            MonetizationFeedback(
                message = "Purchase could not be confirmed. Tap Restore to sync any completed orders.",
                isError = true,
                recoveryAction = if (retryable) FeedbackRecoveryAction.RETRY else FeedbackRecoveryAction.RESTORE,
                retryProductId = if (retryable) productId else null,
            )
        }

    fun mapAdError(
        errorCode: Int,
        placement: RewardedPlacement,
    ): MonetizationFeedback {
        val message =
            when (errorCode) {
                AdRequest.ERROR_CODE_NETWORK_ERROR -> {
                    "Could not load a reward video. Check your connection and try again."
                }

                AdRequest.ERROR_CODE_NO_FILL -> {
                    "No reward video is ready right now. Please try again in a moment."
                }

                else -> {
                    "Reward video could not be played. Please try again."
                }
            }
        return MonetizationFeedback(
            message = message,
            isError = true,
            recoveryAction = FeedbackRecoveryAction.RETRY,
            retryPlacement = placement,
        )
    }

    fun mapAdUnavailable(placement: RewardedPlacement): MonetizationFeedback =
        MonetizationFeedback(
            message = "No reward video is ready right now. Check your connection and try again.",
            isError = true,
            recoveryAction = FeedbackRecoveryAction.RETRY,
            retryPlacement = placement,
        )

    fun mapOfflineRewardError(placement: RewardedPlacement): MonetizationFeedback =
        MonetizationFeedback(
            message = "Connect to the internet to claim ${placement.displayTitle} and try again.",
            isError = true,
            recoveryAction = FeedbackRecoveryAction.RETRY,
            retryPlacement = placement,
        )

    fun mapIncompleteRewardVideo(placement: RewardedPlacement): MonetizationFeedback =
        MonetizationFeedback(
            message = "Watch the full video to claim ${placement.displayTitle}.",
            isError = true,
            recoveryAction = FeedbackRecoveryAction.RETRY,
            retryPlacement = placement,
        )

    fun rewardGrantedMessage(
        placement: RewardedPlacement,
        instantClaim: Boolean = false,
    ): String =
        if (instantClaim) {
            "Remove Ads Pass active — ${placement.displayTitle} claimed instantly."
        } else {
            "${placement.displayTitle} unlocked."
        }
}
