package dev.nkanf.picostore.spatial.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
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

        if (!url.startsWith("https://")) {
            finish()
            return
        }

        val controller = (application as? SpatialApplication)?.storeController
        val account = controller?.accountFor(region)

        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies(null)
        cookieManager.setAcceptCookie(true)
        if (account != null && account.auth.cookies.isNotEmpty()) {
            val domains = if (region == StoreRegion.CN) {
                listOf("https://store.picoxr.com", "https://sso.picoxr.com", "https://picoxr.com")
            } else {
                listOf("https://store-global.picoxr.com", "https://sso-global.picoxr.com", "https://picoxr.com")
            }
            domains.forEach { domain ->
                account.auth.cookies.forEach { (k, v) ->
                    cookieManager.setCookie(domain, "$k=$v; Path=/; Secure")
                }
            }
        }
        cookieManager.flush()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#14171D"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1D222C"))
            setPadding(28, 18, 28, 18)
        }

        val title = TextView(this).apply {
            text = "${region.shortLabel}网页商店 · ${appName.ifBlank { "购买应用" }}"
            setTextColor(Color.WHITE)
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val browserBtn = Button(this).apply {
            text = "系统浏览器打开"
            setOnClickListener { openUrlInBrowserOnly(this@StoreWebPurchaseActivity, url) }
        }

        val doneBtn = Button(this).apply {
            text = "完成并返回刷新"
            setOnClickListener {
                notifyControllerAndFinish()
            }
        }

        header.addView(title)
        header.addView(browserBtn)
        header.addView(doneBtn)

        val hint = TextView(this).apply {
            text = "在下方 PICO 官方网页完成购买后，点击右上角「完成并返回刷新」即可自动检测权益并下载安装；如支付需跳转外部应用可点「系统浏览器打开」。"
            setTextColor(Color.parseColor("#B5C2D6"))
            textSize = 12.5f
            setPadding(28, 10, 28, 10)
            setBackgroundColor(Color.parseColor("#171B23"))
        }

        val wv = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            cookieManager.setAcceptThirdPartyCookies(this, true)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val reqUri = request?.url ?: return false
                    val scheme = reqUri.scheme?.lowercase().orEmpty()
                    if (scheme == "http" || scheme == "https") return false
                    // Allow payment app deep links (e.g., Alipay / WeChat) if installed.
                    return runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, reqUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }.getOrDefault(true)
                }
            }
        }
        webView = wv

        root.addView(header)
        root.addView(hint)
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
