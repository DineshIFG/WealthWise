package app.wealthwise.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.WealthWiseApp
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView

@Composable
fun rememberAds(): Ads = (LocalContext.current.applicationContext as WealthWiseApp).container.ads

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** True when inline ads (banner / native) may be shown now: SDK ready, consent ok, not ad-free. */
@Composable
private fun inlineAdsAllowed(ads: Ads): Boolean {
    val ready by ads.ready.collectAsStateWithLifecycle()
    val adFreeUntil by ads.adFreeUntil.collectAsStateWithLifecycle()
    return ads.enabled && ready && System.currentTimeMillis() >= adFreeUntil
}

/**
 * Creates and loads an inline adaptive banner once per screen and keeps it while the screen is shown,
 * so scrolling the list does not reload it. Call at the top of the screen, outside LazyColumn items,
 * and place the result with [BannerSlot]. Returns null when no ad should be shown.
 */
@Composable
fun rememberBanner(unitId: String): AdView? {
    val ads = rememberAds()
    if (unitId.isEmpty() || !inlineAdsAllowed(ads)) return null
    val context = LocalContext.current
    val widthDp = LocalConfiguration.current.screenWidthDp - 32
    val view = remember(unitId) {
        AdView(context).apply {
            adUnitId = unitId
            // Inline adaptive: Google picks the best-paying size that fits, up to 250dp tall.
            setAdSize(AdSize.getInlineAdaptiveBannerAdSize(widthDp, 250))
            adListener = ads.clickListener
            loadAd(AdRequest.Builder().build()) // plain request: no app or Gmail data
        }
    }
    DisposableEffect(view) { onDispose { view.destroy() } }
    return view
}

/** A banner from [rememberBanner], with an "Ad" label and space around it so it can't be mis-tapped. */
@Composable
fun BannerSlot(view: AdView, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        AdLabel()
        AndroidView(
            factory = { (view.parent as? ViewGroup)?.removeView(view); view },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

@Composable
private fun AdLabel() {
    Text("Ad", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Loads one native ad for a screen and destroys it when the screen goes away. */
@Composable
fun rememberNativeAd(unitId: String): NativeAd? {
    val ads = rememberAds()
    val allowed = unitId.isNotEmpty() && inlineAdsAllowed(ads)
    val context = LocalContext.current
    val state = remember { mutableStateOf<NativeAd?>(null) }
    val disposed = remember { booleanArrayOf(false) }
    LaunchedEffect(allowed, unitId) {
        if (!allowed || state.value != null) return@LaunchedEffect
        AdLoader.Builder(context, unitId)
            .forNativeAd { ad -> if (disposed[0]) ad.destroy() else state.value = ad }
            .withAdListener(ads.clickListener)
            .withNativeAdOptions(NativeAdOptions.Builder().setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT).build())
            .build()
            .loadAd(AdRequest.Builder().build()) // plain request: no app or Gmail data
    }
    DisposableEffect(Unit) {
        onDispose { disposed[0] = true; state.value?.destroy(); state.value = null }
    }
    return if (allowed) state.value else null
}

/** A native ad styled like the app's cards, clearly marked "Ad", for the Spending list. */
@Composable
fun NativeAdCard(ad: NativeAd, modifier: Modifier = Modifier) {
    val onSurface = MaterialTheme.colorScheme.onSurface.toArgb()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val onPrimary = MaterialTheme.colorScheme.onPrimary.toArgb()
    Card(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        AndroidView(
            factory = { c -> NativeAdHolder(c, onSurface, muted, primary, onPrimary).root },
            update = { v -> (v.tag as NativeAdHolder).bind(ad) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Plain Android views for the native ad (NativeAdView needs real views for click tracking). */
private class NativeAdHolder(c: Context, onSurface: Int, muted: Int, primary: Int, onPrimary: Int) {
    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), root.resources.displayMetrics).toInt()

    val root = NativeAdView(c)
    private val icon = ImageView(c)
    private val headline = TextView(c).apply { setTextColor(onSurface); setTypeface(typeface, Typeface.BOLD); maxLines = 2 }
    private val badge = TextView(c).apply {
        text = "Ad"
        setTextColor(onPrimary)
        setBackgroundColor(primary)
        textSize = 11f
    }
    private val advertiser = TextView(c).apply { setTextColor(muted); textSize = 12f; maxLines = 1 }
    private val body = TextView(c).apply { setTextColor(muted); textSize = 13f; maxLines = 3 }
    private val media = MediaView(c)
    private val cta = Button(c)

    init {
        root.tag = this
        badge.setPadding(dp(4), dp(1), dp(4), dp(1))
        val column = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        val titles = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(headline)
        val line = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        line.addView(badge)
        line.addView(advertiser, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) })
        titles.addView(line)
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        column.addView(top)
        column.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        column.addView(media, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160)).apply { topMargin = dp(8) })
        column.addView(cta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); gravity = Gravity.END
        })
        root.addView(column)
    }

    private var bound: NativeAd? = null

    fun bind(ad: NativeAd) {
        if (bound === ad) return
        bound = ad
        headline.text = ad.headline
        root.headlineView = headline
        body.text = ad.body
        body.visibility = if (ad.body.isNullOrBlank()) View.GONE else View.VISIBLE
        root.bodyView = body
        advertiser.text = ad.advertiser
        root.advertiserView = advertiser
        icon.setImageDrawable(ad.icon?.drawable)
        icon.visibility = if (ad.icon == null) View.GONE else View.VISIBLE
        root.iconView = icon
        val mc = ad.mediaContent
        if (mc != null) media.mediaContent = mc
        media.visibility = if (mc == null) View.GONE else View.VISIBLE
        root.mediaView = media
        cta.text = ad.callToAction
        cta.visibility = if (ad.callToAction.isNullOrBlank()) View.GONE else View.VISIBLE
        root.callToActionView = cta
        root.setNativeAd(ad)
    }
}
