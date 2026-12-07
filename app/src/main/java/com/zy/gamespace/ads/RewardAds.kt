package com.zy.gamespace.ads

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.zy.gamespace.BuildConfig
import com.zy.gamespace.core.Stamina
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Rewarded interstitial ads that refill stamina (+[Stamina.AD_REWARD] each).
 * Consent (UMP) is gathered first; ads are only requested when the user may be shown them.
 */
object RewardAds {
    enum class State { IDLE, LOADING, READY, FAILED }

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state

    private val sdkStarted = AtomicBoolean(false)
    private var ad: RewardedInterstitialAd? = null

    /** Gathers consent if needed, then starts the SDK and preloads one ad. Safe to call often. */
    fun prepare(activity: Activity) {
        if (ad != null || _state.value == State.LOADING) return
        val consent = UserMessagingPlatform.getConsentInformation(activity)
        consent.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    if (consent.canRequestAds()) start(activity.applicationContext)
                }
            },
            { if (consent.canRequestAds()) start(activity.applicationContext) },
        )
        if (consent.canRequestAds()) start(activity.applicationContext)
    }

    private fun start(ctx: Context) {
        if (sdkStarted.compareAndSet(false, true)) {
            CoroutineScope(Dispatchers.IO).launch {
                MobileAds.initialize(ctx) {}
                CoroutineScope(Dispatchers.Main).launch { load(ctx) }
            }
        } else load(ctx)
    }

    private fun load(ctx: Context) {
        if (ad != null || _state.value == State.LOADING) return
        _state.value = State.LOADING
        RewardedInterstitialAd.load(
            ctx, BuildConfig.ADMOB_REWARDED_ID, AdRequest.Builder().build(),
            object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(loaded: RewardedInterstitialAd) {
                    ad = loaded; _state.value = State.READY
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    ad = null; _state.value = State.FAILED
                }
            },
        )
    }

    /** Shows the ad; [onDone] gets true if the reward was earned. */
    fun show(activity: Activity, onDone: (Boolean) -> Unit) {
        val a = ad
        if (a == null) {
            prepare(activity); onDone(false); return
        }
        ad = null
        _state.value = State.IDLE
        var earned = false
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                onDone(earned); load(activity.applicationContext)
            }

            override fun onAdFailedToShowFullScreenContent(e: AdError) {
                onDone(false); load(activity.applicationContext)
            }
        }
        a.show(activity) {
            earned = true
            Stamina.add(Stamina.AD_REWARD)
        }
    }

    /** Lets the user review or change their ad consent (shown in Settings when required). */
    fun privacyOptionsRequired(ctx: Context): Boolean =
        UserMessagingPlatform.getConsentInformation(ctx).privacyOptionsRequirementStatus ==
            com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity) = UserMessagingPlatform.showPrivacyOptionsForm(activity) {}
}
