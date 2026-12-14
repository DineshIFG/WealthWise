package app.wealthwise.ads

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.wealthwise.BuildConfig
import app.wealthwise.ui.MainActivity
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/** The ad unit IDs for this build: Google's test units in debug builds, the real ones from admob.properties in release. */
object AdUnits {
    val homeBanner: String = BuildConfig.AD_HOME_BANNER
    val budgetsBanner: String = BuildConfig.AD_BUDGETS_BANNER
    val summaryBanner: String = BuildConfig.AD_SUMMARY_BANNER
    val spendingNative: String = BuildConfig.AD_SPENDING_NATIVE
    val appOpen: String = BuildConfig.AD_APP_OPEN
    val rewardedAdFree: String = BuildConfig.AD_REWARDED_AD_FREE
}

/** Places where a full-screen (interstitial) ad may be shown, each with its own ad unit for reporting. */
enum class Interstitial(val unitId: String) {
    /** After a NEW monthly budget is saved and its dialog has closed. */
    BUDGET_SAVED(BuildConfig.AD_BUDGET_SAVED_INTERSTITIAL),

    /** After a cash payment or cash top-up is saved (every 2nd one). */
    PAYMENT_SAVED(BuildConfig.AD_PAYMENT_SAVED_INTERSTITIAL),

    /** When the user opens the Summary tab (at most once every 10 minutes). */
    SUMMARY_OPEN(BuildConfig.AD_SUMMARY_OPEN_INTERSTITIAL),
}

/**
 * Everything about ads in one place: consent (UMP), SDK start, frequency caps and full-screen ads.
 *
 * Privacy rule for this whole package: ad requests are always a plain `AdRequest.Builder().build()`.
 * Never add keywords, content URLs, extras or anything else taken from the user's emails,
 * transactions, budgets or categories. Gmail data must never reach the ads SDK
 * (Google API Services User Data Policy, Limited Use).
 */
class Ads(private val app: Application) : DefaultLifecycleObserver, Application.ActivityLifecycleCallbacks {
    private val prefs = app.getSharedPreferences("ads", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val sdkStarted = AtomicBoolean(false)

    /** False in a release build without an AdMob App ID: no ad code runs at all. */
    val enabled: Boolean = BuildConfig.ADS_ENABLED

    private val _ready = MutableStateFlow(false)
    /** Consent gathered (where needed) and SDK started: ads may be requested. */
    val ready: StateFlow<Boolean> = _ready

    private val _adFreeUntil = MutableStateFlow(prefs.getLong(K_AD_FREE_UNTIL, 0L))
    /** End of the ad-free time the user earned by watching a rewarded ad (epoch millis). */
    val adFreeUntil: StateFlow<Long> = _adFreeUntil

    private val _privacyOptionsRequired = MutableStateFlow(false)
    /** True where the law requires a way to change ad consent later (EEA, UK, ...): show "Ad privacy choices" in Settings. */
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired

    private val _rewardedReady = MutableStateFlow(false)
    val rewardedReady: StateFlow<Boolean> = _rewardedReady

    /** The bottom-bar tab on screen, set by MainActivity. No app open ad while on Settings (Gmail sign-in, file pickers). */
    @Volatile var currentScreen: String = ""

    private val interstitials = mutableMapOf<Interstitial, Pair<InterstitialAd, Long>>()
    private val loadingInterstitials = mutableSetOf<Interstitial>()
    private var appOpenAd: Pair<AppOpenAd, Long>? = null
    private var appOpenLoading = false
    private var rewardedAd: RewardedAd? = null
    private var rewardedLoading = false
    private var showingFullScreen = false
    private var currentActivity: Activity? = null
    private var backgroundSince = 0L
    private var returningFromAdClick = false

    init {
        if (prefs.getLong(K_FIRST_SEEN, 0L) == 0L) prefs.edit().putLong(K_FIRST_SEEN, now()).apply()
        if (enabled) {
            app.registerActivityLifecycleCallbacks(this)
            ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        }
    }

    // ---------------------------------------------------------------- consent + SDK start

    /**
     * Call from MainActivity.onCreate. Asks Google's UMP for the consent status and shows the consent
     * form where it is required (EEA, UK, Switzerland, some US states). Ads start only when allowed.
     */
    fun gatherConsent(activity: Activity) {
        if (!enabled) return
        val info = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder().build()
        info.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form: ${error.message}")
                    afterConsent(info)
                }
            },
            { error ->
                Log.w(TAG, "Consent info update failed: ${error.message}")
                afterConsent(info)
            },
        )
        // Consent from an earlier session is still valid: start right away, don't wait for the network.
        if (info.canRequestAds()) startSdk()
    }

    private fun afterConsent(info: ConsentInformation) {
        _privacyOptionsRequired.value =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (info.canRequestAds()) startSdk()
    }

    /** "Ad privacy choices" in Settings: lets the user change or withdraw consent. */
    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Privacy options: ${error.message}")
        }
    }

    private fun startSdk() {
        if (!sdkStarted.compareAndSet(false, true)) return
        val testDevices = BuildConfig.AD_TEST_DEVICE_IDS.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        MobileAds.setRequestConfiguration(
            RequestConfiguration.Builder()
                .setTestDeviceIds(testDevices)
                // A budgeting app for adults: keep ads general-audience to teen.
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T)
                .build(),
        )
        scope.launch {
            // Google recommends initializing off the main thread.
            withContext(Dispatchers.IO) { MobileAds.initialize(app) {} }
            _ready.value = true
            loadRewarded()
            if (fullScreenGraceOver()) {
                Interstitial.entries.forEach { loadInterstitial(it) }
                loadAppOpen()
            }
        }
    }

    // ---------------------------------------------------------------- ad-free (rewarded)

    fun isAdFree(): Boolean = now() < _adFreeUntil.value

    /** Inline ads (banners, native) are shown only when ready and not in ad-free time. */
    fun inlineAdsAllowed(): Boolean = enabled && _ready.value && !isAdFree()

    private fun loadRewarded() {
        if (!_ready.value || rewardedLoading || rewardedAd != null || AdUnits.rewardedAdFree.isEmpty()) return
        rewardedLoading = true
        RewardedAd.load(app, AdUnits.rewardedAdFree, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                rewardedAd = ad; rewardedLoading = false; _rewardedReady.value = true
            }
            override fun onAdFailedToLoad(error: LoadAdError) {
                rewardedLoading = false; _rewardedReady.value = false
                Log.i(TAG, "Rewarded not loaded: ${error.message}")
            }
        })
    }

    /** "Watch a short video, no ads for 24 hours". Only ever started by the user tapping the button. */
    fun showRewarded(activity: Activity, onRewarded: () -> Unit) {
        val ad = rewardedAd ?: return loadRewarded()
        rewardedAd = null
        _rewardedReady.value = false
        ad.fullScreenContentCallback = fullScreenCallback { loadRewarded() }
        showingFullScreen = true
        ad.show(activity) {
            val until = maxOf(now(), _adFreeUntil.value) + AD_FREE_MILLIS
            prefs.edit().putLong(K_AD_FREE_UNTIL, until).apply()
            _adFreeUntil.value = until
            onRewarded()
        }
    }

    // ---------------------------------------------------------------- interstitials

    private fun loadInterstitial(p: Interstitial) {
        if (!_ready.value || p.unitId.isEmpty() || p in loadingInterstitials) return
        val cached = interstitials[p]
        if (cached != null && now() - cached.second < INTERSTITIAL_TTL) return
        loadingInterstitials += p
        InterstitialAd.load(app, p.unitId, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) {
                loadingInterstitials -= p
                interstitials[p] = ad to now()
            }
            override fun onAdFailedToLoad(error: LoadAdError) {
                loadingInterstitials -= p
                Log.i(TAG, "Interstitial $p not loaded: ${error.message}")
            }
        })
    }

    /**
     * Shows the interstitial for [p] if every cap allows it, otherwise does nothing (and preloads one
     * for next time). Call only AFTER the user's action has finished (dialog closed, data saved),
     * never before or in the middle of it.
     */
    fun maybeShowInterstitial(activity: Activity?, p: Interstitial) {
        if (activity == null || !fullScreenAllowed()) return
        when (p) {
            Interstitial.PAYMENT_SAVED -> {
                val n = prefs.getInt(K_PAYMENT_COUNT, 0) + 1
                prefs.edit().putInt(K_PAYMENT_COUNT, n).apply()
                if (n % PAYMENT_EVERY_N != 0) return loadInterstitial(p)
            }
            Interstitial.SUMMARY_OPEN -> {
                if (now() - prefs.getLong(K_LAST_SUMMARY, 0L) < SUMMARY_GAP) return
            }
            Interstitial.BUDGET_SAVED -> Unit
        }
        val cached = interstitials.remove(p)
        if (cached == null || now() - cached.second >= INTERSTITIAL_TTL) return loadInterstitial(p)
        val ad = cached.first
        ad.fullScreenContentCallback = fullScreenCallback { loadInterstitial(p) }
        recordFullScreenShown()
        if (p == Interstitial.SUMMARY_OPEN) prefs.edit().putLong(K_LAST_SUMMARY, now()).apply()
        showingFullScreen = true
        ad.show(activity)
    }

    // ---------------------------------------------------------------- app open

    private fun loadAppOpen() {
        if (!_ready.value || appOpenLoading || AdUnits.appOpen.isEmpty()) return
        val cached = appOpenAd
        if (cached != null && now() - cached.second < APP_OPEN_TTL) return
        appOpenLoading = true
        AppOpenAd.load(app, AdUnits.appOpen, AdRequest.Builder().build(), object : AppOpenAd.AppOpenAdLoadCallback() {
            override fun onAdLoaded(ad: AppOpenAd) {
                appOpenLoading = false
                appOpenAd = ad to now()
            }
            override fun onAdFailedToLoad(error: LoadAdError) {
                appOpenLoading = false
                Log.i(TAG, "App open not loaded: ${error.message}")
            }
        })
    }

    /** The app came back to the foreground. */
    override fun onStart(owner: LifecycleOwner) {
        val away = if (backgroundSince > 0) now() - backgroundSince else 0L
        val fromAdClick = returningFromAdClick
        returningFromAdClick = false
        backgroundSince = 0L
        // Only a warm return after a real break, never at first launch, never straight after the user
        // tapped an ad, never on the Settings tab (Gmail sign-in / file pickers come back there).
        if (away < APP_OPEN_MIN_AWAY || fromAdClick || currentScreen == "Settings") return
        if (!fullScreenAllowed() || now() - prefs.getLong(K_LAST_APP_OPEN, 0L) < APP_OPEN_GAP) return
        val activity = currentActivity as? MainActivity ?: return
        val cached = appOpenAd
        if (cached == null || now() - cached.second >= APP_OPEN_TTL) return loadAppOpen()
        appOpenAd = null
        cached.first.fullScreenContentCallback = fullScreenCallback { loadAppOpen() }
        recordFullScreenShown()
        prefs.edit().putLong(K_LAST_APP_OPEN, now()).apply()
        showingFullScreen = true
        cached.first.show(activity)
    }

    override fun onStop(owner: LifecycleOwner) {
        backgroundSince = now()
    }

    // ---------------------------------------------------------------- caps shared by all full-screen ads

    private fun fullScreenGraceOver(): Boolean = now() - prefs.getLong(K_FIRST_SEEN, now()) >= INSTALL_GRACE

    private fun fullScreenAllowed(): Boolean {
        if (!enabled || !_ready.value || showingFullScreen || isAdFree()) return false
        if (!fullScreenGraceOver()) return false
        if (now() - prefs.getLong(K_LAST_FULL_SCREEN, 0L) < FULL_SCREEN_GAP) return false
        val today = LocalDate.now().toEpochDay()
        val count = if (prefs.getLong(K_DAY, -1L) == today) prefs.getInt(K_DAY_COUNT, 0) else 0
        return count < MAX_FULL_SCREEN_PER_DAY
    }

    private fun recordFullScreenShown() {
        val today = LocalDate.now().toEpochDay()
        val count = if (prefs.getLong(K_DAY, -1L) == today) prefs.getInt(K_DAY_COUNT, 0) else 0
        prefs.edit()
            .putLong(K_LAST_FULL_SCREEN, now())
            .putLong(K_DAY, today)
            .putInt(K_DAY_COUNT, count + 1)
            .apply()
    }

    private fun fullScreenCallback(reload: () -> Unit) = object : FullScreenContentCallback() {
        override fun onAdDismissedFullScreenContent() {
            showingFullScreen = false
            // The full-screen ad was closed: restart the "time away" clock so no app open ad follows it.
            backgroundSince = 0L
            reload()
        }
        override fun onAdFailedToShowFullScreenContent(error: AdError) {
            showingFullScreen = false
            reload()
        }
        override fun onAdClicked() {
            returningFromAdClick = true
        }
    }

    /** For banners and native ads: remember a click so coming back from the advertiser's page shows no app open ad. */
    val clickListener: AdListener = object : AdListener() {
        override fun onAdClicked() {
            returningFromAdClick = true
        }
    }

    // ---------------------------------------------------------------- activity tracking

    override fun onActivityStarted(activity: Activity) {
        currentActivity = activity
    }
    override fun onActivityDestroyed(activity: Activity) {
        if (currentActivity === activity) currentActivity = null
    }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    private fun now() = System.currentTimeMillis()

    companion object {
        private const val TAG = "WealthWiseAds"
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE

        /** No full-screen ads (interstitial / app open) in the first 24 hours after install. */
        const val INSTALL_GRACE = 24 * HOUR
        /** At least 3 minutes between any two full-screen ads. */
        const val FULL_SCREEN_GAP = 3 * MINUTE
        /** At most 8 full-screen ads a day (interstitials + app open together). */
        const val MAX_FULL_SCREEN_PER_DAY = 8
        /** Payment-saved interstitial on every 2nd saved payment. */
        const val PAYMENT_EVERY_N = 2
        /** Summary-open interstitial at most every 10 minutes. */
        const val SUMMARY_GAP = 10 * MINUTE
        /** App open ad only after 30+ seconds away, and at most once an hour. */
        const val APP_OPEN_MIN_AWAY = 30_000L
        const val APP_OPEN_GAP = HOUR
        /** Rewarded ad = 24 hours without ads. */
        const val AD_FREE_MILLIS = 24 * HOUR
        /** Loaded ads expire: interstitial after 1 hour, app open after 4 hours (Google's limits). */
        private const val INTERSTITIAL_TTL = 55 * MINUTE
        private const val APP_OPEN_TTL = 4 * HOUR - 5 * MINUTE

        private const val K_FIRST_SEEN = "first_seen"
        private const val K_AD_FREE_UNTIL = "ad_free_until"
        private const val K_LAST_FULL_SCREEN = "last_full_screen"
        private const val K_LAST_APP_OPEN = "last_app_open"
        private const val K_LAST_SUMMARY = "last_summary_interstitial"
        private const val K_PAYMENT_COUNT = "payment_count"
        private const val K_DAY = "full_screen_day"
        private const val K_DAY_COUNT = "full_screen_day_count"
    }
}
