package dev.nkanf.picostore.core.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import dev.nkanf.picostore.core.sdk.DualRegionClient
import dev.nkanf.picostore.core.sdk.DualRegionProtocol
import dev.nkanf.picostore.core.sdk.PicoAuth
import dev.nkanf.picostore.core.sdk.StoreConfig
import dev.nkanf.picostore.core.sdk.StoreRegion
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Isolated WebView Activity for official PICO SSO sign-in (especially CN region
 * with slider/CAPTCHA risk control). Captures official session cookies automatically,
 * verifies UID with PICO Passport, saves them into the active region's encrypted store,
 * and returns to the Spatial main window.
 */
class SsoWebLoginActivity : ComponentActivity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val capturing = AtomicBoolean(false)
    private var webView: WebView? = null
    private var statusView: TextView? = null
    private lateinit var region: StoreRegion
    private lateinit var config: StoreConfig
    private var cfSyncMode: Boolean = false
    private var cfSyncStartUrl: String? = null
    private var cfSyncRetryItemId: String? = null

    private val cookiePollTask = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            checkCapturedCookies()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        region = StoreRegion.fromWireName(intent.getStringExtra(EXTRA_REGION))
        config = StoreConfig.forRegion(region)
        cfSyncStartUrl = intent.getStringExtra(EXTRA_CF_SYNC_URL)
            ?.takeIf { DualRegionProtocol.isAllowedWebViewInitialUrl(it, requireCfMirrorHost = true) }
        cfSyncMode = cfSyncStartUrl != null
        cfSyncRetryItemId = intent.getStringExtra(EXTRA_CF_RETRY_ITEM_ID)

        val cookieManager = CookieManager.getInstance()
        if (!cfSyncMode) {
            val savedCf = DualRegionProtocol.parseCookieHeaderString(
                cookieManager.getCookie(DualRegionProtocol.WEB_MIRROR_HOST),
            )[DualRegionProtocol.CF_SESSION_COOKIE]
            cookieManager.removeAllCookies(null)
            if (!savedCf.isNullOrBlank()) {
                cookieManager.setCookie(
                    DualRegionProtocol.WEB_MIRROR_HOST,
                    "${DualRegionProtocol.CF_SESSION_COOKIE}=$savedCf; Path=/; Secure; HttpOnly",
                )
            }
            cookieManager.flush()
        }

        val dp = resources.displayMetrics.density
        fun dpPx(v: Int): Int = (v * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101113"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#15171A"))
            setPadding(dpPx(16), dpPx(9), dpPx(16), dpPx(9))
        }

        val textStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dpPx(12)
            }
        }

        val title = TextView(this).apply {
            text = when {
                cfSyncMode -> "pico.kanglives.top · CF 海外节点登录与领取"
                region == StoreRegion.CN -> "中国区 PICO 官方网页登录"
                else -> "全球区 PICO 官方网页登录"
            }
            setTextColor(Color.parseColor("#F0F2F5"))
            setTypeface(null, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val status = TextView(this).apply {
            text = "正在加载官方登录页..."
            setTextColor(Color.parseColor("#A0A5AE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dpPx(1), 0, 0)
        }
        statusView = status

        textStack.addView(title)
        textStack.addView(status)

        val cancelBtn = Button(this).apply {
            text = "取消返回"
            isAllCaps = false
            stateListAnimator = null
            elevation = 0f
            setTextColor(Color.parseColor("#F0F2F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            minHeight = dpPx(32)
            minimumHeight = dpPx(32)
            minWidth = 0
            minimumWidth = 0
            setPadding(dpPx(14), dpPx(4), dpPx(14), dpPx(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26292F"))
                cornerRadius = dpPx(8).toFloat()
            }
            setOnClickListener { finish() }
        }

        header.addView(textStack)
        header.addView(cancelBtn)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#2B2E35"))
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
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                private fun updateTitleForUrl(pageUrl: String?) {
                    val host = runCatching { Uri.parse(pageUrl.orEmpty()).host.orEmpty() }.getOrDefault("")
                    if (host.isBlank()) return
                    title.text = when {
                        DualRegionProtocol.isOfficialPicoHost(host) ->
                            "${if (region == StoreRegion.CN) "中国区" else "全球区"} PICO 官方网页登录 · $host"
                        host.equals("pico.kanglives.top", ignoreCase = true) ->
                            "pico.kanglives.top · CF 海外节点登录与领取"
                        else -> "第三方验证 / 登录页 · $host"
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                    return scheme != "https"
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    updateTitleForUrl(url)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    updateTitleForUrl(url)
                    status.text = if (cfSyncMode) {
                        "请在此登录全球邮箱，检测 CF 会话成功后将自动返回并重试下载"
                    } else {
                        "支持短信 / 密码 / 滑块验证，登录成功后自动保存并返回商店"
                    }
                    checkCapturedCookies()
                }
            }
        }
        webView = wv

        root.addView(header)
        root.addView(divider)
        root.addView(wv)
        setContentView(root)

        wv.loadUrl(cfSyncStartUrl ?: DualRegionProtocol.ssoLoginStartUrl(config))
        mainHandler.postDelayed(cookiePollTask, 1500L)
    }

    private fun checkCapturedCookies() {
        if (!capturing.compareAndSet(false, true)) return
        val cm = CookieManager.getInstance()
        if (cfSyncMode) {
            val cfCookies = DualRegionProtocol.parseCookieHeaderString(cm.getCookie(DualRegionProtocol.WEB_MIRROR_HOST))
            val pslSession = cfCookies[DualRegionProtocol.CF_SESSION_COOKIE].orEmpty()
            if (pslSession.isBlank()) {
                capturing.set(false)
                return
            }
            statusView?.text = "已捕获 CF 加速节点会话，正在验证..."
            worker.execute {
                val probe = PicoAuth(uid = "cf", region = StoreRegion.GLOBAL, cfSessionToken = pslSession)
                val verified = runCatching { DualRegionClient().verifyAccount(probe, config) }
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    verified.onSuccess { info ->
                        (application as? StoreControllerHost)?.storeController?.completeCfSessionSync(
                            cfSessionToken = pslSession,
                            displayLabel = info.displayName,
                            retryItemId = cfSyncRetryItemId,
                        )
                        finish()
                    }.onFailure {
                        capturing.set(false)
                    }
                }
            }
            return
        }
        // Read .picovr.com first and .picoxr.com last so .picoxr.com session cookies win on overlap.
        val domains = if (region == StoreRegion.CN) {
            listOf("https://matrix-cn.picovr.com", "https://appstore-cn.picoxr.com", "https://store.picoxr.com", "https://sso.picoxr.com")
        } else {
            listOf("https://matrix-us.picovr.com", "https://appstore-us.picoxr.com", "https://store-global.picoxr.com", "https://sso-global.picoxr.com")
        }
        val merged = linkedMapOf<String, String>()
        domains.forEach { domain ->
            merged.putAll(DualRegionProtocol.parseCookieHeaderString(cm.getCookie(domain)))
        }
        val persisted = DualRegionProtocol.extractPersistableCookies(merged)
        if (!DualRegionProtocol.hasSessionCookie(persisted)) {
            capturing.set(false)
            return
        }

        statusView?.text = "已捕获官方登录会话，正在验证账号信息..."
        worker.execute {
            val probe = PicoAuth(uid = "0", token = "", cookies = persisted, region = region)
            val verified = runCatching { DualRegionClient().verifyAccount(probe, config) }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                verified.onSuccess { info ->
                    val finalAuth = probe.copy(uid = info.uid, token = info.token)
                    (application as? StoreControllerHost)?.storeController?.completeWebSsoLogin(
                        region = region,
                        auth = finalAuth,
                        displayLabel = info.displayName,
                    )
                    finish()
                }.onFailure { err ->
                    statusView?.text = "会话校验中：${err.message ?: "等待官方登录跳转完成..."}"
                    capturing.set(false)
                }
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(cookiePollTask)
        worker.shutdownNow()
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_REGION = "extra_region"
        private const val EXTRA_CF_SYNC_URL = "extra_cf_sync_url"
        private const val EXTRA_CF_RETRY_ITEM_ID = "extra_cf_retry_item_id"

        fun createIntent(context: Context, region: StoreRegion): Intent =
            Intent(context, SsoWebLoginActivity::class.java)
                .putExtra(EXTRA_REGION, region.wireName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun createCfSyncIntent(context: Context, startUrl: String, retryItemId: String? = null): Intent =
            Intent(context, SsoWebLoginActivity::class.java)
                .putExtra(EXTRA_REGION, StoreRegion.GLOBAL.wireName)
                .putExtra(EXTRA_CF_SYNC_URL, startUrl)
                .apply { if (!retryItemId.isNullOrBlank()) putExtra(EXTRA_CF_RETRY_ITEM_ID, retryItemId) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
