package com.example

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.android.billingclient.api.BillingClient
import com.example.monetization.DefaultShopCatalog
import com.example.monetization.FeedbackRecoveryAction
import com.example.monetization.MonetizationErrorMapper
import com.example.monetization.ReleaseCredentialValidator
import com.example.monetization.RewardedPlacement
import com.google.android.gms.ads.AdRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MonetizationErrorAndCredentialTest {
    @Test
    fun releaseCredentialValidator_flagsPlaceholderGoogleServicesAndTestAdMobIds() {
        val repoGoogleServices =
            listOf(
                File("src/debug/google-services.json"),
                File("app/src/debug/google-services.json"),
                File("google-services.json"),
                File("app/google-services.json"),
            ).firstOrNull { it.exists() }
                ?: File("app/src/debug/google-services.json")
        val rawJson = repoGoogleServices.readText()
        val testAdMob =
            mapOf(
                "ADMOB_APP_ID" to "ca-app-pub-3940256099942544~3347511713",
                "ADMOB_REWARDED_REVIVE_AD_UNIT_ID" to "ca-app-pub-3940256099942544/5224354917",
                "ADMOB_REWARDED_DOUBLE_CORES_AD_UNIT_ID" to "ca-app-pub-3940256099942544/5224354917",
                "ADMOB_REWARDED_REROLL_AD_UNIT_ID" to "ca-app-pub-3940256099942544/5224354917",
            )

        val violations = ReleaseCredentialValidator.validate(rawJson, testAdMob)

        assertTrue(violations.any { it.contains("project_id") })
        assertTrue(violations.any { it.contains("project_number") })
        assertTrue(violations.any { it.contains("ADMOB_APP_ID") })
        assertTrue(violations.any { it.contains("ADMOB_REWARDED_REVIVE_AD_UNIT_ID") })
    }

    @Test
    fun releaseCredentialValidator_acceptsProductionFirebaseAndAdMobConfig() {
        val prodJson =
            """
            {
              "project_info": {
                "project_number": "987654321012",
                "project_id": "atom-strike-prod",
                "storage_bucket": "atom-strike-prod.firebasestorage.app"
              },
              "client": [
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:987654321012:android:abcdef1234567890abcdef",
                    "android_client_info": {
                      "package_name": "com.aistudio.atomstrike.xrqvkn"
                    }
                  },
                  "oauth_client": [
                    {
                      "client_id": "987654321012-prodclient12345.apps.googleusercontent.com",
                      "client_type": 3
                    }
                  ],
                  "api_key": [
                    {
                      "current_key": "AIzaSyProdRealKeyExample1234567890"
                    }
                  ]
                }
              ],
              "configuration_version": "1"
            }
            """.trimIndent()
        val prodAdMob =
            mapOf(
                "ADMOB_APP_ID" to "ca-app-pub-1234567890123456~1111111111",
                "ADMOB_REWARDED_REVIVE_AD_UNIT_ID" to "ca-app-pub-1234567890123456/2222222222",
                "ADMOB_REWARDED_DOUBLE_CORES_AD_UNIT_ID" to "ca-app-pub-1234567890123456/3333333333",
                "ADMOB_REWARDED_REROLL_AD_UNIT_ID" to "ca-app-pub-1234567890123456/4444444444",
            )

        val violations = ReleaseCredentialValidator.validate(prodJson, prodAdMob)
        assertTrue("Expected zero violations for prod config, got: $violations", violations.isEmpty())
    }

    @Test
    fun rewardedPlacements_resolveBuildConfigAdUnitIds() {
        assertEquals(BuildConfig.ADMOB_REWARDED_REVIVE_AD_UNIT_ID, RewardedPlacement.SECOND_WIND_REVIVE.adUnitId)
        assertEquals(BuildConfig.ADMOB_REWARDED_DOUBLE_CORES_AD_UNIT_ID, RewardedPlacement.DOUBLE_DEBRIEF_CORES.adUnitId)
        assertEquals(BuildConfig.ADMOB_REWARDED_REROLL_AD_UNIT_ID, RewardedPlacement.BONUS_DRAFT_REROLL.adUnitId)
    }

    @Test
    fun errorMapper_mapsBillingSignInCloudAndAdErrorsWithoutRawJargonOrSkuIds() {
        val canceled = MonetizationErrorMapper.mapBillingResponse(BillingClient.BillingResponseCode.USER_CANCELED)
        assertFalse(canceled.isError)
        assertEquals(FeedbackRecoveryAction.NONE, canceled.recoveryAction)

        val owned = MonetizationErrorMapper.mapBillingResponse(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED)
        assertTrue(owned.isError)
        assertEquals(FeedbackRecoveryAction.RESTORE, owned.recoveryAction)

        val netErr =
            MonetizationErrorMapper.mapBillingResponse(
                BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
                productId = DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE,
            )
        assertTrue(netErr.isError)
        assertEquals(FeedbackRecoveryAction.RETRY, netErr.recoveryAction)
        assertEquals(DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE, netErr.retryProductId)
        assertFalse(netErr.message.contains(DefaultShopCatalog.PRODUCT_VANGUARD_BUNDLE))

        val catalogErr = MonetizationErrorMapper.mapBillingCatalogUnavailable(DefaultShopCatalog.PRODUCT_STARTER_KIT)
        assertEquals(FeedbackRecoveryAction.RETRY, catalogErr.recoveryAction)
        assertFalse(catalogErr.message.contains(DefaultShopCatalog.PRODUCT_STARTER_KIT))

        val signInCanceled = MonetizationErrorMapper.mapSignInError(GetCredentialCancellationException("raw_cancel_token"))
        assertFalse(signInCanceled.isError)
        assertEquals(FeedbackRecoveryAction.NONE, signInCanceled.recoveryAction)
        assertFalse(signInCanceled.message.contains("raw_cancel_token"))

        val noCred = MonetizationErrorMapper.mapSignInError(NoCredentialException("raw_no_cred"))
        assertTrue(noCred.isError)
        assertEquals(FeedbackRecoveryAction.SIGN_IN, noCred.recoveryAction)
        assertFalse(noCred.message.contains("raw_no_cred"))

        val cloudErr =
            MonetizationErrorMapper.mapCloudVerificationError(
                RuntimeException("INTERNAL_GRPC_FAILURE_503_STACK"),
                productId = DefaultShopCatalog.PRODUCT_REMOVE_ADS,
            )
        assertTrue(cloudErr.isError)
        assertEquals(FeedbackRecoveryAction.RETRY, cloudErr.recoveryAction)
        assertFalse(cloudErr.message.contains("INTERNAL_GRPC_FAILURE_503_STACK"))
        assertFalse(cloudErr.message.contains(DefaultShopCatalog.PRODUCT_REMOVE_ADS))

        val adErr = MonetizationErrorMapper.mapAdError(AdRequest.ERROR_CODE_NETWORK_ERROR, RewardedPlacement.BONUS_DRAFT_REROLL)
        assertTrue(adErr.isError)
        assertEquals(FeedbackRecoveryAction.RETRY, adErr.recoveryAction)
        assertEquals(RewardedPlacement.BONUS_DRAFT_REROLL, adErr.retryPlacement)
        assertFalse(adErr.message.contains("SSV", ignoreCase = true))

        val grantedMsg = MonetizationErrorMapper.rewardGrantedMessage(RewardedPlacement.SECOND_WIND_REVIVE)
        assertFalse(grantedMsg.contains("AdMob", ignoreCase = true))
        assertFalse(grantedMsg.contains("SSV", ignoreCase = true))
    }
}
