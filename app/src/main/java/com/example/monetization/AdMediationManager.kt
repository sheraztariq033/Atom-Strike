package com.example.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

interface RewardedAdGateway {
    suspend fun initialize(): List<String>

    suspend fun showRewardedAd(
        activity: Activity?,
        placement: RewardedPlacement,
        userId: String,
        runId: String,
    ): RewardOutcome
}

internal fun buildSsvCustomDataJson(
    placement: RewardedPlacement,
    runId: String,
): String =
    JSONObject()
        .put("placement", placement.id)
        .put("runId", runId)
        .toString()

/**
 * Manages AdMob multi-network mediation initialization (AdMob + AppLovin + Unity adapters)
 * and Server-Side Verification (SSV) rewarded video placements.
 */
class AdMediationManager(
    private val context: Context,
) : RewardedAdGateway {
    private val cachedAds = ConcurrentHashMap<RewardedPlacement, RewardedAd>()

    @Volatile
    private var initialized = false

    override suspend fun initialize(): List<String> =
        withContext(Dispatchers.Main) {
            if (initialized) return@withContext emptyList()
            runCatching {
                val adapters =
                    suspendCancellableCoroutine { cont ->
                        MobileAds.initialize(context) { initStatus ->
                            val activeAdapters =
                                initStatus.adapterStatusMap
                                    .filterValues { status ->
                                        status.initializationState.name == "READY"
                                    }.keys
                                    .sorted()
                            if (cont.isActive) cont.resume(activeAdapters)
                        }
                    }
                initialized = true
                preloadPlacement(RewardedPlacement.BONUS_DRAFT_REROLL)
                preloadPlacement(RewardedPlacement.SECOND_WIND_REVIVE)
                adapters
            }.getOrDefault(emptyList())
        }

    private fun preloadPlacement(placement: RewardedPlacement) {
        runCatching {
            val request = AdRequest.Builder().build()
            RewardedAd.load(
                context,
                placement.resolveAdUnitId(),
                request,
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        cachedAds[placement] = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.w(TAG, "Failed to preload rewarded ad ${placement.id} (code=${error.code}): ${error.message}")
                        cachedAds.remove(placement)
                    }
                },
            )
        }
    }

    override suspend fun showRewardedAd(
        activity: Activity?,
        placement: RewardedPlacement,
        userId: String,
        runId: String,
    ): RewardOutcome {
        if (activity == null) {
            return RewardOutcome.FailedClosed(
                placement = placement,
                reason = MonetizationErrorMapper.mapAdUnavailable(placement).message,
            )
        }

        val ad = cachedAds.remove(placement) ?: loadAdOnDemand(placement)
        if (ad == null) {
            return RewardOutcome.FailedClosed(
                placement = placement,
                reason = MonetizationErrorMapper.mapAdUnavailable(placement).message,
            )
        }

        val customDataJson = buildSsvCustomDataJson(placement = placement, runId = runId)

        return withContext(Dispatchers.Main) {
            val ssvOptions =
                ServerSideVerificationOptions
                    .Builder()
                    .setUserId(userId)
                    .setCustomData(customDataJson)
                    .build()
            ad.setServerSideVerificationOptions(ssvOptions)

            val resultDeferred = CompletableDeferred<RewardOutcome>()
            var earnedReward = false

            ad.fullScreenContentCallback =
                object : FullScreenContentCallback() {
                    override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                        Log.w(TAG, "Failed to show rewarded ad ${placement.id} (code=${adError.code}): ${adError.message}")
                        if (!resultDeferred.isCompleted) {
                            resultDeferred.complete(
                                RewardOutcome.FailedClosed(
                                    placement = placement,
                                    reason = MonetizationErrorMapper.mapAdError(adError.code, placement).message,
                                ),
                            )
                        }
                        preloadPlacement(placement)
                    }

                    override fun onAdDismissedFullScreenContent() {
                        if (!resultDeferred.isCompleted) {
                            if (earnedReward) {
                                resultDeferred.complete(
                                    RewardOutcome.Granted(
                                        placement = placement,
                                        atomCoresAwarded = 0,
                                        instantClaim = false,
                                        message =
                                            if (placement == RewardedPlacement.DOUBLE_DEBRIEF_CORES) {
                                                "${placement.displayTitle} verified via AdMob SSV — syncing wallet from server."
                                            } else {
                                                MonetizationErrorMapper.rewardGrantedMessage(placement)
                                            },
                                    ),
                                )
                            } else {
                                resultDeferred.complete(
                                    RewardOutcome.FailedClosed(
                                        placement = placement,
                                        reason = MonetizationErrorMapper.mapIncompleteRewardVideo(placement).message,
                                    ),
                                )
                            }
                        }
                        preloadPlacement(placement)
                    }
                }

            ad.show(activity) {
                earnedReward = true
            }

            resultDeferred.await()
        }
    }

    private suspend fun loadAdOnDemand(placement: RewardedPlacement): RewardedAd? =
        withContext(Dispatchers.Main) {
            runCatching {
                suspendCancellableCoroutine<RewardedAd?> { cont ->
                    val request = AdRequest.Builder().build()
                    RewardedAd.load(
                        context,
                        placement.resolveAdUnitId(),
                        request,
                        object : RewardedAdLoadCallback() {
                            override fun onAdLoaded(ad: RewardedAd) {
                                if (cont.isActive) cont.resume(ad)
                            }

                            override fun onAdFailedToLoad(error: LoadAdError) {
                                Log.w(TAG, "On-demand load failed for ${placement.id} (code=${error.code}): ${error.message}")
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                }
            }.getOrNull()
        }

    companion object {
        private const val TAG = "AdMediationManager"
    }
}
