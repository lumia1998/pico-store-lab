package dev.nkanf.picostore.spatial.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import dev.nkanf.picostore.spatial.sdk.DualRegionProtocol
import dev.nkanf.picostore.spatial.sdk.StoreRegion
import dev.nkanf.picostore.spatial.sdk.StoreTarget
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Built-in web store purchase window.
 *
 * Pre-injects the user's already-signed-in cookies for the app's region so they can
 * browse/purchase on store.picoxr.com or store-global.picoxr.com without re-entering
 * credentials, provides an explicit "Open in system browser" button that avoids native
 * PICO store App-Link hijacking, and automatically refreshes app entitlement on return.
 */
class StoreWebPurchaseActivity : ComponentActivity() {
    private var webView: WebView? = null
    private val notifiedReturn = AtomicBoolean(false)
    private lateinit var region: StoreRegion
    private lateinit var url: String
    private var target: StoreTarget? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        region = StoreRegion.fromWireName(intent.getStringExtra(EXTRA_REGION))
        url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty()
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty()
        target = runCatching { StoreTarget(itemId, packageName, appName.ifBlank { packageName }) }.getOrNull()

        if (!DualRegionProtocol.isAllowedWebViewInitialUrl(url)) {
            finish()
            return
        }

        val controller = (application as? SpatialApplication)?.storeController
        val account = controller?.accountFor(region)

        val cookieManager = CookieManager.getInstance()
        val preservedCfSession = DualRegionProtocol.parseCookieHeaderString(
            cookieManager.getCookie(DualRegionProtocol.WEB_MIRROR_HOST),
        )[DualRegionProtocol.CF_SESSION_COOKIE]
            ?.takeIf { it.isNotBlank() }
            ?: controller?.accountFor(StoreRegion.GLOBAL)?.auth?.cfSessionToken?.takeIf { it.isNotBlank() }
        cookieManager.removeAllCookies(null)
        cookieManager.setAcceptCookie(true)
        if (!preservedCfSession.isNullOrBlank()) {
            cookieManager.setCookie(
                DualRegionProtocol.WEB_MIRROR_HOST,
                "${DualRegionProtocol.CF_SESSION_COOKIE}=$preservedCfSession; Path=/; Secure; HttpOnly",
            )
        }
        if (account != null && account.auth.cookies.isNotEmpty()) {
            val domains = if (region == StoreRegion.CN) {
                listOf("https://store.picoxr.com", "https://sso.picoxr.com")
            } else {
                listOf("https://store-global.picoxr.com", "https://sso-global.picoxr.com")
            }
            domains.forEach { domain ->
                account.auth.cookies.forEach { (k, v) ->
                    cookieManager.setCookie(domain, "$k=$v; Path=/; Secure; HttpOnly")
                }
            }
        }
        cookieManager.flush()

        val dp = resources.displayMetrics.density
        fun dpPx(v: Int): Int = (v * dp).toInt()
        fun pillButton(label: String, bgHex: String, fgHex: String, marginEndDp: Int = 0, onClick: () -> Unit): Button =
            Button(this).apply {
                text = label
                isAllCaps = false
                stateListAnimator = null
                elevation = 0f
                setTextColor(Color.parseColor(fgHex))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(null, Typeface.BOLD)
                minHeight = dpPx(36)
                minimumHeight = dpPx(36)
                minWidth = 0
                minimumWidth = 0
                setPadding(dpPx(16), dpPx(6), dpPx(16), dpPx(6))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    cornerRadius = dpPx(999).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginEnd = dpPx(marginEndDp)
                }
                setOnClickListener { onClick() }
            }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F4F5F7"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#F4F5F7"))
            setPadding(dpPx(20), dpPx(12), dpPx(20), dpPx(12))
        }

        val textStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dpPx(14)
            }
        }

        val title = TextView(this).apply {
            text = "${region.shortLabel}网页商店 · ${appName.ifBlank { "购买应用" }}"
            setTextColor(Color.parseColor("#181A1F"))
            setTypeface(null, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val hint = TextView(this).apply {
            text = "完成购买后点击「完成并返回刷新」即可自动同步权益并下载；如需外部支付可点「系统浏览器打开」"
            setTextColor(Color.parseColor("#6B707A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dpPx(2), 0, 0)
        }

        textStack.addView(title)
        textStack.addView(hint)

        val browserBtn = pillButton("系统浏览器打开", "#E4E6EB", "#181A1F", marginEndDp = 8) {
            openUrlInBrowserOnly(this@StoreWebPurchaseActivity, url)
        }
        val doneBtn = pillButton("完成并返回刷新", "#202329", "#FFFFFF") {
            notifyControllerAndFinish()
        }

        header.addView(textStack)
        header.addView(browserBtn)
        header.addView(doneBtn)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#E0E2E6"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpPx(1).coerceAtLeast(1))
        }

        val wv = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            cookieManager.setAcceptThirdPartyCookies(this, true)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                private fun updateTitleForUrl(pageUrl: String?) {
                    val host = runCatching { Uri.parse(pageUrl.orEmpty()).host.orEmpty() }.getOrDefault("")
                    if (host.isBlank()) return
                    title.text = when {
                        DualRegionProtocol.isOfficialPicoHost(host) ->
                            "${region.shortLabel}网页商店 · ${appName.ifBlank { "购买应用" }} ($host)"
                        host.equals("pico.kanglives.top", ignoreCase = true) ->
                            "pico.kanglives.top · ${appName.ifBlank { "镜像商店" }}"
                        else -> "外部支付 / 第三方页 · $host"
                    }
                }

                override fun onPageStarted(view: WebView?, pageUrl: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, pageUrl, favicon)
                    updateTitleForUrl(pageUrl)
                }

                override fun onPageFinished(view: WebView?, pageUrl: String?) {
                    super.onPageFinished(view, pageUrl)
                    updateTitleForUrl(pageUrl)
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val reqUri = request?.url ?: return true
                    val scheme = reqUri.scheme?.lowercase().orEmpty()
                    if (scheme == "https") return false
                    if (DualRegionProtocol.isAllowedPaymentScheme(scheme)) {
                        runCatching {
                            startActivity(
                                Intent(Intent.ACTION_VIEW, reqUri)
                                    .addCategory(Intent.CATEGORY_BROWSABLE)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                    // Block cleartext http://, intent://, file://, javascript:, and unknown schemes.
                    return true
                }
            }
        }
        webView = wv

        root.addView(header)
        root.addView(divider)
        root.addView(wv)
        setContentView(root)

        wv.loadUrl(url)
    }

    private fun notifyControllerAndFinish() {
        notifyControllerOnce()
        finish()
    }

    private fun notifyControllerOnce() {
        if (!notifiedReturn.compareAndSet(false, true)) return
        val t = target ?: return
        (application as? SpatialApplication)?.storeController?.onPurchaseWindowClosed(t, region)
    }

    override fun onDestroy() {
        notifyControllerOnce()
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_REGION = "extra_region"
        private const val EXTRA_ITEM_ID = "extra_item_id"
        private const val EXTRA_PACKAGE_NAME = "extra_package_name"
        private const val EXTRA_APP_NAME = "extra_app_name"

        fun createIntent(context: Context, url: String, region: StoreRegion, target: StoreTarget): Intent =
            Intent(context, StoreWebPurchaseActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_REGION, region.wireName)
                .putExtra(EXTRA_ITEM_ID, target.itemId)
                .putExtra(EXTRA_PACKAGE_NAME, target.packageName)
                .putExtra(EXTRA_APP_NAME, target.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /**
         * Resolves a real web browser (avoiding native PICO Store App-Link hijacking on CN ROMs)
         * by querying handlers for a neutral HTTPS browser probe URL first.
         */
        fun openUrlInBrowserOnly(context: Context, url: String): Boolean {
            val uri = Uri.parse(url)
            val pm = context.packageManager
            val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            val browserPackage = pm.queryIntentActivities(probeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .firstOrNull { pkg ->
                    pkg != context.packageName &&
                        !pkg.contains("appstore", ignoreCase = true) &&
                        !pkg.contains("picostore", ignoreCase = true)
                }

            val launchIntent = Intent(Intent.ACTION_VIEW, uri)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (browserPackage != null) {
                launchIntent.setPackage(browserPackage)
            }
            return runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrElse {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    true
                }.getOrDefault(false)
            }
        }
    }
}
