package dev.nkanf.picostore.core.state

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nkanf.picostore.core.data.AppSelfUpdater
import dev.nkanf.picostore.core.data.ApkDownloadException
import dev.nkanf.picostore.core.data.downloadWithRecovery
import dev.nkanf.picostore.core.sdk.asPublicItem
import dev.nkanf.picostore.core.sdk.PurchaseRequiredException
import dev.nkanf.picostore.core.sdk.StoreApiException
import dev.nkanf.picostore.core.sdk.UnavailableItemException
import dev.nkanf.picostore.core.data.AppUpdateCandidate
import dev.nkanf.picostore.core.data.CrossRegionUpdateChecker
import dev.nkanf.picostore.core.data.DualAccountStore
import dev.nkanf.picostore.core.data.InstalledAppInfo
import dev.nkanf.picostore.core.data.LocalAppScanner
import dev.nkanf.picostore.core.data.LoginMethod
import dev.nkanf.picostore.core.data.SelfUpdateCheckResult
import dev.nkanf.picostore.core.data.SignedInAccount
import dev.nkanf.picostore.core.data.SpatialInstaller
import dev.nkanf.picostore.core.data.StoreImageLoader
import dev.nkanf.picostore.core.data.TrackedAppsStore
import dev.nkanf.picostore.core.data.UpdateMirrorMode
import java.io.File
import dev.nkanf.picostore.core.platform.DownloadKeepAliveService
import dev.nkanf.picostore.core.platform.SsoWebLoginActivity
import dev.nkanf.picostore.core.platform.StoreWebPurchaseActivity
import dev.nkanf.picostore.core.sdk.CnSmsTicket
import dev.nkanf.picostore.core.sdk.DualRegionClient
import dev.nkanf.picostore.core.sdk.DualRegionProtocol
import dev.nkanf.picostore.core.sdk.GlobalEmailTicket
import dev.nkanf.picostore.core.sdk.PicoAuth
import dev.nkanf.picostore.core.sdk.PicoDevice
import dev.nkanf.picostore.core.sdk.PublicItem
import dev.nkanf.picostore.core.sdk.RegionOfferRestrictedException
import dev.nkanf.picostore.core.sdk.RiskControlException
import dev.nkanf.picostore.core.sdk.StoreAppSummary
import dev.nkanf.picostore.core.sdk.StoreConfig
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.sdk.StoreTarget
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.Future

@Stable
class SpatialStoreController(
    context: Context,
    edition: StoreEditionConfig,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val catalogWorker = Executors.newSingleThreadExecutor()
    private val ownershipWorker = Executors.newSingleThreadExecutor()
    private val authWorker = Executors.newSingleThreadExecutor()
    private val downloadWorker = Executors.newSingleThreadExecutor()
    private val updateWorker = Executors.newSingleThreadExecutor()
    private val scanWorker = Executors.newSingleThreadExecutor()
    private val packageWorker = Executors.newSingleThreadExecutor()

    private val prefs = appContext.getSharedPreferences(edition.prefsName, Context.MODE_PRIVATE)
    private val client = DualRegionClient()
    private val accountStore = DualAccountStore(appContext)
    private val trackedApps = TrackedAppsStore(appContext, edition.trackedAppsPrefsName)
    private val scanner = LocalAppScanner(appContext, trackedApps)
    private val updateChecker = CrossRegionUpdateChecker(
        client, historyPrefs = appContext.getSharedPreferences("${edition.prefsName}_scan_routes", Context.MODE_PRIVATE),
    )
    private val selfUpdater = AppSelfUpdater(
        directory = File(
            appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.filesDir,
            "pico-store-self-updates",
        ),
        editionKey = edition.editionKey,
        assetPrefix = edition.assetPrefix,
    )
    val imageLoader = StoreImageLoader(appContext)
    val appVersionName: String = edition.versionName
    val appVersionCode: Int = edition.versionCode
    val appEditionLabel: String = edition.editionLabel

    @Volatile
    private var lastDownloadedForInstall: PendingConflictInstall? = null
    @Volatile private var downloadId = 0L
    @Volatile
    private var pendingCfRetryItem: PublicItem? = null
    @Volatile
    private var activeDownloadFuture: Future<*>? = null

    private val installer = SpatialInstaller(
        context = appContext,
        onInstalled = { pkg ->
            postMain {
                if (downloadTask?.packageName == pkg) downloadTask = null
                val recent = lastDownloadedForInstall?.takeIf { it.packageName == pkg }
                if (recent != null) recordInstalled(recent)
                if (pendingConflictInstall?.packageName == pkg) dismissConflictInstallDialog()
                reconcileInstalledState(changedPackage = pkg)
                showBanner("${recent?.appName ?: pkg} 安装成功")
            }
        },
        onStatus = { text, isErr ->
            postMain {
                if (isErr || text == "已取消安装") downloadTask = null
                showBanner(text, isError = isErr)
            }
        },
        onConflict = { pkg, statusMsg ->
            val recent = lastDownloadedForInstall
            if (recent != null && recent.packageName == pkg) {
                downloadWorker.execute {
                    if (hasConflict(recent)) {
                        postMain {
                            if (lastDownloadedForInstall === recent && downloadTask == null) {
                                pendingConflictInstall = recent.copy(detailMessage = statusMsg)
                                prefs.edit().putBoolean("conflict", true).apply()
                            }
                        }
                    }
                }
            }
        },
    )

    val supportsGitHubUpdates = installer.selfSignerDigests == setOf(AppSelfUpdater.GITHUB_SIGNER_SHA256)

    // Navigation & region/device settings
    var activeDestination by mutableStateOf(NavDestination.DISCOVER)
        private set
    var activeRegion by mutableStateOf(StoreRegion.fromWireName(prefs.getString("region", StoreRegion.CN.wireName)))
        private set
    var activeDevice by mutableStateOf(
        prefs.getString("device", null)?.let { PicoDevice.fromCode(it) } ?: PicoDevice.detectCurrent(),
    )
        private set

    // Simultaneous dual-region accounts
    var cnAccount by mutableStateOf<SignedInAccount?>(null)
        private set
    var globalAccount by mutableStateOf<SignedInAccount?>(null)
        private set

    // Auth modal / form state
    var loginDialogRegion by mutableStateOf<StoreRegion?>(null)
        private set
    var authBusy by mutableStateOf(false)
        private set
    var cnSmsTicket by mutableStateOf<CnSmsTicket?>(null)
        private set
    var cnRiskControlHint by mutableStateOf<String?>(null)
        private set
    var globalCodeSent by mutableStateOf(false)
        private set
    var globalEmailTicket by mutableStateOf<GlobalEmailTicket?>(null)
        private set
    var globalRiskControlHint by mutableStateOf<String?>(null)
        private set

    // Catalog & search state
    var searchQuery by mutableStateOf("")
    var submittedSearch by mutableStateOf("")
        private set
    var useGlobalSearchMirror by mutableStateOf(prefs.getBoolean("use_global_search_mirror", true))
        private set
    private var searchNextId: Int? = null
    var priceFilter by mutableStateOf(PriceFilter.ALL)
        private set
    var catalogLoading by mutableStateOf(false)
        private set
    var catalogApps by mutableStateOf<List<StoreAppSummary>>(emptyList())
        private set
    var catalogBatchId by mutableStateOf(0L)
        private set
    var catalogPage by mutableStateOf(1)
        private set
    var catalogHasMore by mutableStateOf(false)
        private set
    var catalogRevision by mutableStateOf(0)
        private set
    var catalogError by mutableStateOf<String?>(null)
        private set

    // Favorites (keyed by "region:itemId")
    var favoriteKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    private val favoriteCache = linkedMapOf<String, StoreAppSummary>()

    // Detail state
    var selectedDetail by mutableStateOf<PublicItem?>(null)
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var selectedDetailInstalled by mutableStateOf<InstalledAppInfo?>(null)
        private set

    // Installed apps & cross-region updates
    var installedByPackage by mutableStateOf<Map<String, InstalledAppInfo>>(emptyMap())
        private set
    var availableUpdates by mutableStateOf<List<AppUpdateCandidate>>(emptyList())
        private set
    var upToDateApps by mutableStateOf<List<AppUpdateCandidate>>(emptyList())
        private set
    var unmatchedInstalledApps by mutableStateOf<List<InstalledAppInfo>>(emptyList())
        private set
    var incompleteApps by mutableStateOf<List<InstalledAppInfo>>(emptyList())
        private set
    private var scanRevision = 0
    private var scanJob: Future<*>? = null
    private var lastScanAt = 0L
    private var matches = emptyMap<String, AppUpdateCandidate>()
    private var unmatched = emptySet<String>()
    private var incomplete = emptySet<String>()
    private val changedDuringScan = mutableSetOf<String>()
    private val packageEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_PACKAGE_REMOVED && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val pkg = intent.data?.schemeSpecificPart ?: return
            if (pkg != appContext.packageName) reconcileInstalledState(pkg)
        }
    }
    var checkingUpdates by mutableStateOf(false)
        private set
    var backgroundChecking by mutableStateOf(false)
        private set
    var updateScanProgress by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var hasScannedUpdates by mutableStateOf(false)
        private set

    // Built-in client self-update state (China accelerated mirrors + GitHub direct)
    var selfUpdateMirrorMode by mutableStateOf(
        UpdateMirrorMode.fromWireName(prefs.getString("self_update_mirror_mode", UpdateMirrorMode.CHINA_MIRROR_FIRST.wireName)),
    )
        private set
    var selfUpdateChecking by mutableStateOf(false)
        private set
    var selfUpdateResult by mutableStateOf<SelfUpdateCheckResult?>(null)
        private set
    var selfUpdateError by mutableStateOf<String?>(null)
        private set
    var showSelfUpdateDialog by mutableStateOf(false)
        private set

    // Download & install state
    var downloadTask by mutableStateOf<DownloadTaskState?>(null)
        private set
    var showInstallPermissionDialog by mutableStateOf(false)
        private set
    var pendingConflictInstall by mutableStateOf<PendingConflictInstall?>(null)
        private set
    var regionRestrictedPrompt by mutableStateOf<RegionRestrictedPrompt?>(null)
        private set
    var cacheSizeBytes by mutableStateOf(0L)
        private set
    var statusBanner by mutableStateOf<StatusBanner?>(null)
        private set

    // Cache per (region, device) to make region switching instantaneous
    private data class CatalogBatch(
        val items: List<StoreAppSummary>, val page: Int, val next: Int?, val mirror: Boolean,
        val mirrorNextId: Int? = null,
        val time: Long = android.os.SystemClock.elapsedRealtime(),
    )
    private val regionCatalogCache = mutableMapOf<Pair<StoreRegion, PicoDevice>, CatalogBatch>()
    private var usingMirrorPage = false
    private var mirrorSearchNextId: Int? = null
    private var catalogRequest = 0L
    private var detailRequest = 0L
    private val knownPackages by lazy { CatalogSeedLoader.knownPackages(appContext) }

    init {
        restoreSessions()
        restoreFavorites()
        restoreInstall()
        ContextCompat.registerReceiver(appContext, packageEvents, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshInstalledSnapshot()
        refreshCacheSize()
        loadActiveRegionCatalog(forceRefresh = false)
        checkAppSelfUpdate(silent = true)
    }

    fun refreshCacheSize() {
        updateWorker.execute {
            val total = installer.cacheSizeBytes() + selfUpdater.cacheSizeBytes() + imageLoader.diskCacheSizeBytes()
            postMain { cacheSizeBytes = total }
        }
    }

    val canClearCaches: Boolean get() = downloadTask == null && pendingConflictInstall == null

    fun clearAppCaches(apksOnly: Boolean = false) {
        if (!canClearCaches) {
            showBanner("请在安装任务结束后清理")
            return
        }
        downloadWorker.execute {
            if (!canClearCaches) return@execute
            val freed = installer.clearCache() + selfUpdater.clearCache() + if (apksOnly) 0L else imageLoader.clearDiskCache()
            val remaining = installer.cacheSizeBytes() + selfUpdater.cacheSizeBytes() + imageLoader.diskCacheSizeBytes()
            postMain {
                cacheSizeBytes = remaining
                val freedMb = String.format(java.util.Locale.US, "%.1f MB", freed / (1024.0 * 1024.0))
                showBanner(
                    if (freed > 0L) "已清理缓存，释放 $freedMb 空间" else "当前暂无可清理的缓存文件",
                    isError = false,
                )
            }
        }
    }

    fun cancelActiveDownload() {
        if (downloadTask?.cancellable != true) return
        downloadId++
        val future = activeDownloadFuture
        activeDownloadFuture = null
        future?.cancel(true)
        DownloadKeepAliveService.stop(appContext)
        downloadTask = null
        refreshCacheSize()
        showBanner("已取消当前下载任务", isError = false)
    }

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    fun showBanner(message: String, isError: Boolean = false) {
        statusBanner = StatusBanner(message, isError)
    }

    fun dismissBanner() {
        statusBanner = null
    }

    fun accountFor(region: StoreRegion): SignedInAccount? =
        if (region == StoreRegion.CN) cnAccount else globalAccount

    fun currentConfig(region: StoreRegion = activeRegion): StoreConfig =
        StoreConfig.forRegion(region, activeDevice)

    fun navigateTo(destination: NavDestination) {
        activeDestination = destination
        if (destination != NavDestination.DISCOVER) {
            closeDetail()
        }
        if (destination == NavDestination.UPDATES) {
            refreshCacheSize()
            if ((!hasScannedUpdates || android.os.SystemClock.elapsedRealtime() - lastScanAt > 300_000) &&
                !checkingUpdates && !backgroundChecking) {
                checkPackages(null)
            }
        }
    }

    fun switchRegion(region: StoreRegion) {
        if (activeRegion == region) return
        activeRegion = region
        closeDetail()
        invalidateUpdates(clearHistory = false)
        prefs.edit().putString("region", region.wireName).apply()
        submittedSearch = ""
        searchQuery = ""
        searchNextId = null
        loadActiveRegionCatalog(forceRefresh = false)
    }

    fun selectDevice(device: PicoDevice) {
        if (activeDevice == device) return
        activeDevice = device
        closeDetail()
        invalidateUpdates(clearHistory = false)
        prefs.edit().putString("device", device.code).apply()
        if (submittedSearch.isNotBlank()) {
            submitSearch(submittedSearch)
        } else {
            loadActiveRegionCatalog(forceRefresh = true)
        }
    }

    fun toggleGlobalSearchMirror() {
        useGlobalSearchMirror = !useGlobalSearchMirror
        invalidateUpdates()
        prefs.edit().putBoolean("use_global_search_mirror", useGlobalSearchMirror).apply()
        val label = if (useGlobalSearchMirror) {
            "全球区搜索将同时查询官方商店和镜像"
        } else {
            "已切换为全球直连模式（依赖当前网络/账号地区）"
        }
        showBanner(label, isError = false)
        if (activeRegion == StoreRegion.GLOBAL) {
            if (submittedSearch.isNotBlank()) submitSearch(submittedSearch) else loadActiveRegionCatalog(true)
        }
    }

    fun selectSelfUpdateMirrorMode(mode: UpdateMirrorMode) {
        if (selfUpdateMirrorMode == mode) return
        selfUpdateMirrorMode = mode
        prefs.edit().putString("self_update_mirror_mode", mode.wireName).apply()
        showBanner("客户端更新线路已切换为：${mode.labelZh}", isError = false)
    }

    fun checkAppSelfUpdate(silent: Boolean = false) {
        if (!supportsGitHubUpdates || selfUpdateChecking) return
        selfUpdateChecking = true
        selfUpdateError = null
        val mode = selfUpdateMirrorMode
        updateWorker.execute {
            val result = runCatching {
                selfUpdater.checkForUpdate(
                    currentVersionName = appVersionName,
                    currentVersionCode = appVersionCode,
                    mirrorMode = mode,
                    highestName = prefs.getString("highest_release_name", null) ?: appVersionName,
                    highestCode = prefs.getInt("highest_release_code", appVersionCode),
                ).also { check ->
                    prefs.edit().putString("highest_release_name", check.latest.versionName)
                        .putInt("highest_release_code", check.latest.versionCode).apply()
                }
            }
            postMain {
                selfUpdateChecking = false
                result.onSuccess { check ->
                    selfUpdateResult = check
                    selfUpdateError = null
                    if (check.hasUpdate) {
                        showSelfUpdateDialog = true
                        showBanner(
                            "发现客户端新版本 v${check.latest.versionName}（来源：${check.latest.sourceLabel}），建议先更新客户端本体",
                            isError = false,
                        )
                    } else if (!silent) {
                        showBanner(
                            "当前已是最新版本 v$appVersionName（已通过 ${check.latest.sourceLabel} 校验）",
                            isError = false,
                        )
                    }
                }.onFailure { err ->
                    selfUpdateResult = null
                    showSelfUpdateDialog = false
                    selfUpdateError = err.message ?: "检查更新失败"
                    if (!silent) {
                        showBanner("检查客户端更新失败：${err.message ?: "请检查网络"}", isError = true)
                    }
                }
            }
        }
    }

    fun dismissSelfUpdateDialog() {
        showSelfUpdateDialog = false
    }

    fun downloadAndInstallSelfUpdate() {
        if (!supportsGitHubUpdates) return
        val release = selfUpdateResult?.latest
        if (release == null) {
            checkAppSelfUpdate(silent = false)
            return
        }
        if (!installer.canInstallPackages()) {
            showInstallPermissionDialog = true
            return
        }
        if (downloadTask != null || pendingConflictInstall != null) {
            showBanner("当前已有正在进行的下载任务，请稍候", isError = false)
            return
        }
        showSelfUpdateDialog = false
        val mode = selfUpdateMirrorMode
        val id = ++downloadId
        downloadTask = DownloadTaskState(
            appName = "$appEditionLabel v${release.versionName}",
            packageName = appContext.packageName,
            region = activeRegion,
            phaseLabel = "正在连接${mode.labelZh}下载客户端更新...",
            receivedBytes = 0L,
            totalBytes = release.sizeBytes.takeIf { it > 0L },
        )
        activeDownloadFuture = downloadWorker.submit {
            val speedMeter = TransferSpeedMeter()
            DownloadKeepAliveService.start(appContext, "正在更新 $appEditionLabel", "下载 v${release.versionName}...")
            try {
                val apkFile = selfUpdater.downloadUpdateApk(release, mode) { mirrorLabel, received, total ->
                    val speed = speedMeter.sample(received)
                    val targetTotal = total ?: release.sizeBytes.takeIf { it > 0L }
                    val pct = targetTotal?.takeIf { it > 0L }?.let { ((received * 100L) / it).toInt().coerceIn(0, 100) }
                    DownloadKeepAliveService.updateProgress(appContext, "正在更新 $appEditionLabel", "通过 $mirrorLabel 下载中...", pct)
                    postMain {
                        if (downloadId != id) return@postMain
                        downloadTask = downloadTask?.copy(
                            phaseLabel = "正在通过 $mirrorLabel 下载并校验 SHA-256...",
                            receivedBytes = received,
                            totalBytes = targetTotal,
                            speedBytesPerSec = speed,
                        )
                    }
                }
                val finalSize = apkFile.length().takeIf { it > 0L } ?: release.sizeBytes
                if (downloadId != id || Thread.currentThread().isInterrupted) return@submit
                postMain {
                    if (downloadId != id) return@postMain
                    downloadTask = downloadTask?.copy(
                        cancellable = false,
                        phaseLabel = "校验通过，正在调起系统安装器升级客户端...",
                        receivedBytes = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                    )
                }
                prefs.edit().putString("self_install_version", release.versionName).commit()
                installer.installApk(apkFile, appContext.packageName, requireMatchingSelfSignature = true,
                    expectedVersion = release.versionCode.toLong().takeIf { it > 0L })
            } catch (error: Exception) {
                postMain {
                    if (downloadId != id) return@postMain
                    downloadTask = null
                    refreshCacheSize()
                    if (error.message != "已取消下载更新") {
                        showBanner("客户端更新失败：${error.message ?: "请稍后重试"}", isError = true)
                    }
                }
            } finally {
                DownloadKeepAliveService.stop(appContext)
                postMain { if (downloadId == id) activeDownloadFuture = null }
            }
        }
    }

    fun selectPriceFilter(filter: PriceFilter) {
        priceFilter = filter
    }

    fun visibleCatalogApps(): List<StoreAppSummary> = catalogApps.filter { app ->
        when (priceFilter) {
            PriceFilter.ALL -> true
            PriceFilter.FREE -> app.isFree
            PriceFilter.PAID -> !app.isFree
        }
    }

    fun favoriteAppsList(): List<StoreAppSummary> =
        favoriteKeys.mapNotNull { key -> favoriteCache[key] }

    fun favoriteKey(region: StoreRegion, itemId: String): String = "${region.wireName}:$itemId"

    fun isFavorite(region: StoreRegion, itemId: String): Boolean =
        favoriteKey(region, itemId) in favoriteKeys

    fun toggleFavorite(summary: StoreAppSummary) {
        val key = favoriteKey(summary.region, summary.itemId)
        val next = if (key in favoriteKeys) {
            favoriteCache.remove(key)
            favoriteKeys - key
        } else {
            favoriteCache[key] = summary
            favoriteKeys + key
        }
        favoriteKeys = next
        persistFavorites()
    }

    fun toggleFavorite(detail: PublicItem) {
        toggleFavorite(
            StoreAppSummary(
                itemId = detail.itemId,
                packageName = detail.packageName,
                name = detail.name,
                versionCode = detail.versionCode,
                appVersion = detail.appVersion,
                price = detail.price,
                currency = detail.currency,
                iconUrl = detail.iconUrl,
                coverUrl = detail.coverUrl,
                summary = detail.summary,
                publisher = detail.publisher,
                genres = detail.genres,
                score = detail.score,
                region = detail.region,
            ),
        )
    }

    fun loadActiveRegionCatalog(forceRefresh: Boolean = false) {
        submittedSearch = ""
        loadCatalog(reset = true, useCache = !forceRefresh)
    }

    private var failedReset = false
    private val seenCursors = mutableSetOf<Triple<Int, Boolean, Int?>>()

    fun retryCatalog() {
        if (failedReset) loadCatalog(reset = true) else loadMoreCatalog()
    }

    fun loadMoreCatalog() {
        if (!catalogLoading && catalogHasMore) loadCatalog(reset = false)
    }

    fun submitSearch(rawQuery: String) {
        searchQuery = rawQuery.trim()
        submittedSearch = searchQuery
        closeDetail()
        loadCatalog(reset = true, useCache = searchQuery.isEmpty())
    }

    private fun loadCatalog(reset: Boolean, useCache: Boolean = false) {
        val request = ++catalogRequest
        val region = activeRegion
        val key = region to activeDevice
        val cfg = currentConfig()
        val auth = accountFor(region)?.auth
        val query = submittedSearch
        val useMirror = useGlobalSearchMirror
        val start = if (reset) 1 else searchNextId ?: return
        val fromMirror = !reset && usingMirrorPage
        val extraCursor = if (reset) null else mirrorSearchNextId
        fun display(batch: CatalogBatch) {
            catalogApps = when {
                reset -> batch.items
                query.isBlank() -> mergeUnique(catalogApps, batch.items)
                else -> mergeUnique(catalogApps, batch.items).distinctBy { it.packageName }
            }
            catalogPage = batch.page
            catalogBatchId++
            searchNextId = batch.next
            if (reset) seenCursors.clear()
            seenCursors.add(Triple(start, fromMirror, extraCursor))
            catalogHasMore = batch.next != null && Triple(batch.next, batch.mirror, batch.mirrorNextId) !in seenCursors
            usingMirrorPage = batch.mirror
            mirrorSearchNextId = batch.mirrorNextId
            if (reset) catalogRevision++
        }
        catalogError = null
        if (reset) {
            val cached = regionCatalogCache[key]?.takeIf { query.isEmpty() }
            if (cached != null) {
                display(cached)
                if (useCache && android.os.SystemClock.elapsedRealtime() - cached.time < 300_000) {
                    catalogLoading = false
                    return
                }
            } else {
                catalogApps = emptyList()
                catalogHasMore = false
            }
        }
        catalogLoading = true
        catalogWorker.execute {
            val result = runCatching {
                var cursor = start
                var mirror = fromMirror
                var extra = extraCursor
                var skipped = 0
                var batch: CatalogBatch
                do {
                    batch = if (query.isBlank()) {
                        val page = client.browseCatalog(cfg, cursor, 36, auth, useMirror, mirror)
                        CatalogBatch(page.items, cursor, (cursor + 1).takeIf { page.hasMore && cursor < 100 }, page.fromMirror)
                    } else {
                        val page = client.search(query, cfg, cursor, auth = auth, useGlobalWebMirror = useMirror,
                            continueMirror = mirror, mirrorNextId = extra)
                        CatalogBatch(page.items, cursor, page.nextId, page.fromMirror, page.mirrorNextId)
                    }
                    cursor = batch.next ?: break
                    mirror = batch.mirror
                    extra = batch.mirrorNextId
                } while (batch.items.isEmpty() && ++skipped < 4)
                batch
            }
            postMain {
                if (request != catalogRequest) return@postMain
                catalogLoading = false
                result.onSuccess {
                    if (reset && query.isEmpty()) regionCatalogCache[key] = it
                    display(it)
                }.onFailure {
                    failedReset = reset
                    catalogError = it.message ?: "商店加载失败"
                    if (catalogApps.isNotEmpty()) showBanner(if (reset) "刷新失败，已保留上次结果" else "加载下一页失败", true)
                }
            }
        }
    }

    fun openDetail(target: StoreTarget, region: StoreRegion = activeRegion) {
        val request = ++detailRequest
        activeDestination = NavDestination.DISCOVER
        detailLoading = true
        selectedDetailInstalled = scanner.readInstalled(target.packageName)
        val device = activeDevice
        val auth = accountFor(region)?.auth
        val useMirror = useGlobalSearchMirror
        catalogWorker.execute {
            val result = runCatching {
                val cfg = StoreConfig.forRegion(region, device)
                client.item(target, cfg, auth, useGlobalWebMirror = useMirror)
            }
            postMain {
                if (request != detailRequest) return@postMain
                detailLoading = false
                result.onSuccess { detail ->
                    selectedDetail = detail
                    selectedDetailInstalled = scanner.readInstalled(detail.packageName)
                    if (detail.entitlementStatus == null && auth != null && auth.hasDirectCredentials) {
                        ownershipWorker.execute {
                            val owned = runCatching { client.downloadInfo(target, auth, StoreConfig.forRegion(region, device)) }.isSuccess
                            if (owned) postMain {
                                if (request == detailRequest && accountFor(region)?.auth == auth && selectedDetail == detail) {
                                    selectedDetail = detail.copy(entitlementStatus = 1)
                                }
                            }
                        }
                    }
                }.onFailure { err ->
                    showBanner("加载应用详情失败：${err.message ?: "网络异常"}", isError = true)
                }
            }
        }
    }

    fun openDetailFromCandidate(candidate: AppUpdateCandidate) {
        activeDestination = NavDestination.DISCOVER
        selectedDetail = candidate.remote
        selectedDetailInstalled = candidate.installed
        openDetail(candidate.remote.target, candidate.region)
    }

    fun closeDetail() {
        detailRequest++
        detailLoading = false
        selectedDetail = null
    }

    fun refreshSelectedDetail() {
        val detail = selectedDetail ?: return
        openDetail(detail.target, detail.region)
    }

    // ---- Dual-Region Authentication ----

    fun openLoginDialog(region: StoreRegion) {
        cnRiskControlHint = null
        globalRiskControlHint = null
        loginDialogRegion = region
    }

    fun dismissLoginDialog() {
        loginDialogRegion = null
    }

    fun sendGlobalEmailCode(email: String) {
        if (authBusy) return
        authBusy = true
        globalRiskControlHint = null
        val allowCf = useGlobalSearchMirror
        authWorker.execute {
            val result = runCatching {
                client.sendGlobalEmailCode(email, currentConfig(StoreRegion.GLOBAL), allowCfFallback = allowCf)
            }
            postMain {
                authBusy = false
                result.onSuccess { ticket ->
                    globalEmailTicket = ticket
                    globalCodeSent = true
                    val via = if (ticket.viaCfMirror) "（已自动通过 CF 海外节点发送）" else ""
                    showBanner("全球区验证码已发送至 $email$via，请查收邮件", isError = false)
                }.onFailure { err ->
                    if (err is RiskControlException) {
                        globalRiskControlHint = err.message
                    }
                    showBanner(err.message ?: "全球区验证码发送失败，建议改用邮箱密码或官方网页登录", isError = true)
                }
            }
        }
    }

    fun loginGlobalEmail(email: String, code: String) {
        if (authBusy) return
        authBusy = true
        globalRiskControlHint = null
        val ticket = globalEmailTicket
        val allowCf = useGlobalSearchMirror
        val existing = globalAccount
        authWorker.execute {
            val result = runCatching {
                val cfg = currentConfig(StoreRegion.GLOBAL)
                val rawAuth = client.loginGlobalEmail(email, code, cfg, ticket = ticket, allowCfFallback = allowCf)
                val mergedAuth = if (!rawAuth.hasDirectCredentials && existing?.auth?.hasDirectCredentials == true) {
                    existing.auth.copy(cfSessionToken = rawAuth.cfSessionToken)
                } else if (rawAuth.hasDirectCredentials && !rawAuth.hasCfSession && existing?.auth?.hasCfSession == true) {
                    rawAuth.copy(cfSessionToken = existing.auth.cfSessionToken)
                } else {
                    rawAuth
                }
                val method = if (!rawAuth.hasDirectCredentials && rawAuth.hasCfSession) {
                    LoginMethod.CF_MIRROR_OTP
                } else {
                    LoginMethod.EMAIL_OTP
                }
                val account = SignedInAccount(
                    region = StoreRegion.GLOBAL,
                    auth = mergedAuth,
                    displayLabel = email.trim(),
                    loginMethod = method,
                )
                accountStore.save(account)
                account
            }
            postMain {
                authBusy = false
                result.onSuccess { account ->
                    globalAccount = account
                    invalidateUpdates()
                    globalCodeSent = false
                    globalEmailTicket = null
                    globalRiskControlHint = null
                    loginDialogRegion = null
                    val suffix = if (account.auth.hasCfSession) "（已启用 CF 海外节点兜底）" else ""
                    showBanner("全球区账号已登录：${account.displayLabel}$suffix", isError = false)
                    refreshSelectedDetail()
                }.onFailure { err ->
                    if (err is RiskControlException) {
                        globalRiskControlHint = err.message
                    }
                    showBanner(err.message ?: "全球区登录失败，建议改用邮箱密码或官方网页登录", isError = true)
                }
            }
        }
    }

    fun loginGlobalPassword(email: String, password: String) {
        if (authBusy) return
        authBusy = true
        globalRiskControlHint = null
        val existingCf = globalAccount?.auth?.cfSessionToken.orEmpty()
        authWorker.execute {
            val result = runCatching {
                val cfg = currentConfig(StoreRegion.GLOBAL)
                val rawAuth = client.loginGlobalPassword(email, password, cfg)
                val mergedAuth = if (existingCf.isNotBlank()) rawAuth.copy(cfSessionToken = existingCf) else rawAuth
                val account = SignedInAccount(
                    region = StoreRegion.GLOBAL,
                    auth = mergedAuth,
                    displayLabel = email.trim(),
                    loginMethod = LoginMethod.EMAIL_PASSWORD,
                )
                accountStore.save(account)
                account
            }
            postMain {
                authBusy = false
                result.onSuccess { account ->
                    globalAccount = account
                    invalidateUpdates()
                    globalCodeSent = false
                    globalEmailTicket = null
                    globalRiskControlHint = null
                    loginDialogRegion = null
                    showBanner("全球区账号已通过密码登录：${account.displayLabel}", isError = false)
                    refreshSelectedDetail()
                }.onFailure { err ->
                    if (err is RiskControlException) {
                        globalRiskControlHint = err.message
                    }
                    showBanner(err.message ?: "全球区密码登录失败，请核对密码或改用官方网页登录", isError = true)
                }
            }
        }
    }

    fun sendCnSmsCode(countryCode: String, mobile: String) {
        if (authBusy) return
        authBusy = true
        cnRiskControlHint = null
        authWorker.execute {
            val result = runCatching { client.sendCnSmsCode(countryCode, mobile, currentConfig(StoreRegion.CN)) }
            postMain {
                authBusy = false
                result.onSuccess { ticket ->
                    cnSmsTicket = ticket
                    showBanner("国区短信验证码已发送至 +$countryCode $mobile", isError = false)
                }.onFailure { err ->
                    if (err is RiskControlException) {
                        cnRiskControlHint = err.message
                    }
                    showBanner(err.message ?: "国区短信发送失败", isError = true)
                }
            }
        }
    }

    fun loginCnSms(countryCode: String, mobile: String, code: String) {
        if (authBusy) return
        val ticket = cnSmsTicket
        if (ticket == null) {
            showBanner("请先获取短信验证码，或直接使用官方网页登录", isError = true)
            return
        }
        authBusy = true
        cnRiskControlHint = null
        authWorker.execute {
            val result = runCatching {
                val cfg = currentConfig(StoreRegion.CN)
                val auth = client.loginCnSms(countryCode, mobile, code, ticket, cfg)
                val account = SignedInAccount(
                    region = StoreRegion.CN,
                    auth = auth,
                    displayLabel = "+${countryCode.trim()} ${mobile.trim()}",
                    loginMethod = LoginMethod.SMS_OTP,
                )
                accountStore.save(account)
                account
            }
            postMain {
                authBusy = false
                result.onSuccess { account ->
                    cnAccount = account
                    invalidateUpdates()
                    cnSmsTicket = null
                    loginDialogRegion = null
                    showBanner("国区账号已登录：${account.displayLabel}", isError = false)
                    refreshSelectedDetail()
                }.onFailure { err ->
                    if (err is RiskControlException) {
                        cnRiskControlHint = err.message
                    }
                    showBanner(err.message ?: "国区短信登录失败", isError = true)
                }
            }
        }
    }

    fun launchWebSsoLogin(region: StoreRegion) {
        loginDialogRegion = null
        val intent = SsoWebLoginActivity.createIntent(appContext, region)
        runCatching { appContext.startActivity(intent) }.onFailure { err ->
            showBanner("无法打开官方登录窗口：${err.message}", isError = true)
        }
    }

    fun completeWebSsoLogin(region: StoreRegion, auth: PicoAuth, displayLabel: String) {
        val existingCf = if (region == StoreRegion.GLOBAL) globalAccount?.auth?.cfSessionToken.orEmpty() else ""
        authWorker.execute {
            val mergedAuth = if (existingCf.isNotBlank() && !auth.hasCfSession) {
                auth.copy(cfSessionToken = existingCf)
            } else {
                auth
            }
            val account = SignedInAccount(
                region = region,
                auth = mergedAuth,
                displayLabel = displayLabel,
                loginMethod = LoginMethod.OFFICIAL_WEB_SSO,
            )
            runCatching { accountStore.save(account) }
            postMain {
                if (region == StoreRegion.CN) {
                    cnAccount = account
                    invalidateUpdates()
                    cnRiskControlHint = null
                    cnSmsTicket = null
                } else {
                    globalAccount = account
                    invalidateUpdates()
                    globalCodeSent = false
                    globalEmailTicket = null
                    globalRiskControlHint = null
                }
                showBanner("${region.labelZh}已通过官方网页登录：$displayLabel", isError = false)
                refreshSelectedDetail()
            }
        }
    }

    fun launchCfMirrorSync(item: PublicItem? = null) {
        pendingCfRetryItem = item
        val url = if (item != null) {
            "${DualRegionProtocol.WEB_MIRROR_HOST}/detail?region=${item.region.wireName}&device=${activeDevice.code}&itemId=${item.itemId}&package=${item.packageName}"
        } else {
            "${DualRegionProtocol.WEB_MIRROR_HOST}/"
        }
        val intent = SsoWebLoginActivity.createCfSyncIntent(appContext, url, item?.itemId)
        runCatching { appContext.startActivity(intent) }.onFailure { err ->
            showBanner("无法打开 CF 节点登录窗口：${err.message}", isError = true)
        }
    }

    fun completeCfSessionSync(cfSessionToken: String, displayLabel: String, retryItemId: String? = null) {
        val existing = globalAccount
        val retryItem = pendingCfRetryItem?.takeIf { retryItemId == null || it.itemId == retryItemId }
        pendingCfRetryItem = null
        authWorker.execute {
            val mergedAuth = if (existing != null) {
                existing.auth.copy(cfSessionToken = cfSessionToken)
            } else {
                PicoAuth(uid = "cf", region = StoreRegion.GLOBAL, cfSessionToken = cfSessionToken)
            }
            val updated = SignedInAccount(
                region = StoreRegion.GLOBAL,
                auth = mergedAuth,
                displayLabel = existing?.displayLabel?.ifBlank { displayLabel } ?: displayLabel,
                loginMethod = existing?.loginMethod ?: LoginMethod.CF_MIRROR_OTP,
            )
            runCatching { accountStore.save(updated) }
            postMain {
                globalAccount = updated
                invalidateUpdates()
                regionRestrictedPrompt = null
                showBanner("已同步 pico.kanglives.top CF 海外节点会话，后续全球区遇 110004 将自动兜底", isError = false)
                if (retryItem != null) {
                    downloadAndInstall(retryItem)
                }
            }
        }
    }

    fun verifyRegionAccount(region: StoreRegion) {
        val account = accountFor(region) ?: return
        if (authBusy) return
        authBusy = true
        authWorker.execute {
            val result = runCatching { client.verifyAccount(account.auth, currentConfig(region)) }
            postMain {
                authBusy = false
                result.onSuccess { info ->
                    val updated = account.copy(
                        auth = account.auth.copy(uid = info.uid),
                        displayLabel = info.displayName.ifBlank { account.displayLabel },
                    )
                    if (region == StoreRegion.CN) cnAccount = updated else globalAccount = updated
                    if (account.auth.uid != updated.auth.uid) invalidateUpdates()
                    runCatching { accountStore.save(updated) }
                    showBanner("${region.shortLabel} 会话有效（UID ${info.uid}）", isError = false)
                }.onFailure { err ->
                    showBanner("${region.shortLabel} 会话已失效：${err.message ?: "请重新登录"}", isError = true)
                }
            }
        }
    }

    fun logout(region: StoreRegion) {
        authWorker.execute {
            runCatching { accountStore.clear(region) }
            postMain {
                if (region == StoreRegion.CN) {
                    cnAccount = null
                    invalidateUpdates()
                    cnSmsTicket = null
                    cnRiskControlHint = null
                } else {
                    globalAccount = null
                    invalidateUpdates()
                    globalCodeSent = false
                    globalEmailTicket = null
                    globalRiskControlHint = null
                }
                showBanner("已退出${region.labelZh}账号", isError = false)
                refreshSelectedDetail()
            }
        }
    }

    // ---- Download, Install & Launch ----

    fun quickDownloadApp(app: StoreAppSummary) {
        downloadAndInstall(app.asPublicItem(currentConfig(app.region)))
    }

    fun downloadAndInstall(detail: PublicItem) {
        val account = accountFor(detail.region) ?: return openLoginDialog(detail.region)
        if (detail.requiresPurchase) return openWebStorePurchase(detail)
        if (downloadTask != null || pendingConflictInstall != null) return showBanner("请先完成当前安装任务")
        if (!installer.canInstallPackages()) {
            showInstallPermissionDialog = true
            return
        }
        val config = currentConfig(detail.region)
        val useMirror = useGlobalSearchMirror
        val globalMirror = useMirror && detail.region == StoreRegion.GLOBAL
        val auth = account.auth
        val id = ++downloadId
        downloadTask = DownloadTaskState(detail.name, detail.packageName, detail.region, "正在获取下载地址")
        fun update(block: () -> Unit) = postMain { if (id == downloadId) block() }
        activeDownloadFuture = downloadWorker.submit {
            DownloadKeepAliveService.start(appContext, "正在下载 ${detail.name}")
            var resolving = true
            try {
                val first = client.entitledDownloadInfo(detail.target, auth, config, detail, useMirror)
                resolving = false
                val (info, apk) = downloadWithRecovery(first, refresh = {
                    if (auth.hasDirectCredentials) client.tryDownloadInfoWithFallback(detail.target, auth, config) else null
                }, mirror = {
                    if (globalMirror && auth.hasCfSession) client.cfEntitledDownloadInfo(detail.target, config, auth.cfSessionToken) else null
                }) { source ->
                    if (source.versionCode < detail.versionCode) throw ApkDownloadException("apk_metadata", "下载版本低于商店版本")
                    val meter = TransferSpeedMeter()
                    installer.downloadVerifiedApk(source) { received, total ->
                        val size = total?.takeIf { it > 0L } ?: source.size.takeIf { it > 0L }
                        val speed = meter.sample(received)
                        val pct = size?.let { (received.toDouble() * 100 / it).toInt().coerceIn(0, 100) }
                        DownloadKeepAliveService.updateProgress(appContext, "正在下载 ${detail.name}", "正在下载安装包", pct)
                        update {
                            downloadTask = downloadTask?.copy(phaseLabel = "下载并校验安装包", receivedBytes = received,
                                totalBytes = size, speedBytesPerSec = speed)
                        }
                    }
                }
                if (downloadId != id || Thread.currentThread().isInterrupted) return@submit
                val pending = PendingConflictInstall(detail.name, detail.packageName, apk, info.versionCode, detail.region, detail.itemId)
                update {
                    downloadTask = downloadTask?.copy(phaseLabel = "请在系统窗口确认安装", cancellable = false, speedBytesPerSec = 0)
                }
                submitInstall(pending, id)
            } catch (error: Exception) {
                update {
                    downloadTask = null
                    refreshCacheSize()
                    val code = (error as? StoreApiException)?.errorCode
                    when {
                        error is PurchaseRequiredException -> openWebStorePurchase(error.item)
                        error is UnavailableItemException -> showBanner(error.message.orEmpty(), true)
                        code in listOf(10006, 10005, 10001) -> openLoginDialog(detail.region)
                        error is ApkDownloadException && error.code == "apk_metadata" ->
                            showBanner("安装包与商店版本或校验信息不一致，已停止安装。请稍后刷新重试。", true)
                        resolving || (error is ApkDownloadException && error.code in setOf("apk_network", "apk_expired", "apk_transfer")) -> {
                            regionRestrictedPrompt = RegionRestrictedPrompt(
                                detail, "无法下载「${detail.name}」。可在${detail.region.labelZh}核对权益，或从网页下载。",
                                code, globalMirror && !auth.hasCfSession,
                            )
                        }
                        else -> showBanner(error.message ?: "安装失败，请重试", true)
                    }
                }
            } finally {
                DownloadKeepAliveService.stop(appContext)
                update { activeDownloadFuture = null }
            }
        }
    }

    fun dismissInstallPermissionDialog() {
        showInstallPermissionDialog = false
    }

    fun openInstallPermissionSettings() {
        showInstallPermissionDialog = false
        installer.openInstallPermissionSettings()
    }

    private fun hasConflict(pending: PendingConflictInstall): Boolean =
        installer.confirmedSignerConflict(pending.apkFile, pending.packageName)

    private fun submitInstall(pending: PendingConflictInstall, id: Long) {
        if (id != downloadId) return
        val data = JSONObject().put("item", pending.itemId).put("pkg", pending.packageName)
            .put("version", pending.versionCode).put("file", pending.apkFile.name)
            .put("name", pending.appName).put("region", pending.region.wireName)
        val conflict = hasConflict(pending)
        if (id != downloadId) return
        check(prefs.edit().putString("install", data.toString()).putBoolean("conflict", conflict).commit()) { "无法记录待安装任务" }
        lastDownloadedForInstall = pending
        if (conflict) {
            postMain {
                if (id != downloadId) return@postMain
                downloadTask = null
                pendingConflictInstall = pending.copy(waitingUninstallResume = false)
            }
            return
        }
        if (id == downloadId) installer.installApk(pending.apkFile, pending.packageName, expectedVersion = pending.versionCode)
    }

    private fun recordInstalled(pending: PendingConflictInstall) {
        trackedApps.remember(StoreTarget(pending.itemId, pending.packageName, pending.appName), pending.region)
        lastDownloadedForInstall = null
        prefs.edit().remove("install").remove("conflict").apply()
        downloadWorker.execute {
            installer.cleanupInstalledPackageApks(pending.packageName, pending.versionCode)
            refreshCacheSize()
        }
    }

    private fun restoreInstall() {
        val saved = prefs.getString("install", null)
        val selfVersion = prefs.getString("self_install_version", null)
        val id = downloadId
        downloadWorker.execute {
            if (selfVersion != null && AppSelfUpdater.compareVersions(appVersionName, selfVersion) >= 0) {
                selfUpdater.clearCache()
                if (selfUpdater.cacheSizeBytes() == 0L) prefs.edit().remove("self_install_version").apply()
                refreshCacheSize()
            }
            if (saved == null) return@execute
            val pending = runCatching {
                val obj = JSONObject(saved)
                PendingConflictInstall(obj.getString("name"), obj.getString("pkg"), installer.cachedApk(obj.getString("file")),
                    obj.getLong("version"), StoreRegion.fromWireName(obj.getString("region")), obj.getString("item"))
            }.getOrNull() ?: return@execute
            val local = runCatching { scanner.findInstalled(pending.packageName) }.getOrElse { return@execute }
            val conflict = prefs.getBoolean("conflict", false)
            val canResume = conflict && pending.apkFile.isFile &&
                (local == null || installer.confirmedSignerConflict(pending.apkFile, pending.packageName))
            postMain {
                if (downloadId != id) return@postMain
                when {
                    canResume -> pendingConflictInstall = pending
                    local != null && local.versionCode >= pending.versionCode -> recordInstalled(pending)
                    else -> prefs.edit().remove("install").remove("conflict").apply()
                }
            }
        }
    }

    fun dismissConflictInstallDialog() {
        if (downloadTask != null) return
        pendingConflictInstall = null
        lastDownloadedForInstall = null
        prefs.edit().remove("install").remove("conflict").apply()
    }

    fun requestUninstallForConflict() {
        val pending = pendingConflictInstall ?: return
        if (downloadTask != null) return
        val checking = if (pending.waitingUninstallResume) pending.copy(waitingUninstallResume = false) else pending
        pendingConflictInstall = checking
        downloadTask = DownloadTaskState(pending.appName, pending.packageName, pending.region, "正在校验缓存安装包", cancellable = false)
        downloadWorker.execute {
            val result = runCatching {
                check(installer.canInstallPackages()) { "请先允许安装未知应用" }
                installer.verifyCached(pending.apkFile, pending.packageName, pending.versionCode)
                if (scanner.findInstalled(pending.packageName) == null) return@runCatching false
                check(installer.confirmedSignerConflict(pending.apkFile, pending.packageName)) { "无法确认签名冲突，请检查已安装版本" }
                check(prefs.edit().putBoolean("conflict", true).commit()) { "无法保存续装任务" }
                true
            }
            postMain {
                downloadTask = null
                if (pendingConflictInstall !== checking) return@postMain
                result.onSuccess { needsUninstall ->
                    if (!needsUninstall) {
                        retryPendingConflictInstall()
                    } else if (installer.requestUninstall(pending.packageName)) {
                        pendingConflictInstall = checking.copy(waitingUninstallResume = true)
                    } else showBanner("无法打开系统卸载界面", true)
                }.onFailure { showBanner(it.message ?: "安装包校验失败", true) }
            }
        }
    }

    fun retryPendingConflictInstall() {
        val pending = pendingConflictInstall ?: return
        if (downloadTask != null) return
        val id = ++downloadId
        downloadTask = DownloadTaskState(pending.appName, pending.packageName, pending.region, "正在校验缓存安装包", cancellable = false)
        downloadWorker.execute {
            try {
                check(scanner.findInstalled(pending.packageName) == null) { "旧版仍在本机，已停止续装" }
                installer.verifyCached(pending.apkFile, pending.packageName, pending.versionCode)
                postMain {
                    pendingConflictInstall = null
                    downloadTask = downloadTask?.copy(phaseLabel = "请在系统窗口确认安装")
                }
                submitInstall(pending, id)
            } catch (error: Exception) {
                postMain {
                    downloadTask = null
                    pendingConflictInstall = pending.copy(waitingUninstallResume = false)
                    showBanner(error.message ?: "继续安装失败", true)
                }
            }
        }
    }

    fun dismissRegionRestrictedPrompt() {
        regionRestrictedPrompt = null
    }

    fun openWebClaimForRestrictedPrompt() {
        val prompt = regionRestrictedPrompt ?: return
        regionRestrictedPrompt = null
        openWebStorePurchase(prompt.item)
        showBanner("返回后将刷新购买状态")
    }

    fun openMirrorWebForRestrictedPrompt() {
        val prompt = regionRestrictedPrompt ?: return
        regionRestrictedPrompt = null
        val url = "${DualRegionProtocol.WEB_MIRROR_HOST}/detail?region=${prompt.item.region.wireName}&device=${activeDevice.code}&itemId=${prompt.item.itemId}&package=${prompt.item.packageName}"
        openInSystemBrowser(url)
    }

    fun launchCfSyncForRestrictedPrompt() {
        val prompt = regionRestrictedPrompt ?: return
        regionRestrictedPrompt = null
        launchCfMirrorSync(prompt.item)
    }

    fun openWebStorePurchase(detail: PublicItem) {
        val intent = StoreWebPurchaseActivity.createIntent(
            context = appContext,
            url = detail.officialUrl,
            region = detail.region,
            target = detail.target,
        )
        runCatching { appContext.startActivity(intent) }.onFailure {
            openInSystemBrowser(detail.officialUrl)
        }
    }

    fun openInSystemBrowser(url: String) {
        if (!StoreWebPurchaseActivity.openUrlInBrowserOnly(appContext, url)) {
            showBanner("未找到可用的系统浏览器", isError = true)
        }
    }

    fun onPurchaseWindowClosed(target: StoreTarget, region: StoreRegion) {
        val auth = accountFor(region)?.auth
        val config = currentConfig(region)
        val useMirror = useGlobalSearchMirror
        catalogWorker.execute {
            val loaded = runCatching { client.item(target, config, auth, useGlobalWebMirror = useMirror) }.getOrNull() ?: return@execute
            val refreshed = if (loaded.entitlementStatus == null && auth != null && auth.hasDirectCredentials) {
                val owned = runCatching { client.downloadInfo(target, auth, config) }.isSuccess
                if (owned) loaded.copy(entitlementStatus = 1) else loaded
            } else {
                loaded
            }
            postMain {
                if (selectedDetail?.itemId == target.itemId && selectedDetail?.region == region) {
                    selectedDetail = refreshed
                    selectedDetailInstalled = scanner.readInstalled(refreshed.packageName)
                }
                if (auth != null) {
                    if (refreshed.isOwned) {
                        showBanner("已确认「${refreshed.name}」购买成功，现在可以直接点击「获取并安装」", isError = false)
                    } else if (refreshed.requiresPurchase) {
                        showBanner("暂未检测到「${refreshed.name}」已入库，如刚完成支付可稍后点右上角刷新", isError = false)
                    } else if (!refreshed.isFree) {
                        showBanner("暂时无法确认购买状态，请稍后刷新")
                    }
                }
            }
        }
    }

    fun openInstalledApp(packageName: String) {
        if (!scanner.openApp(packageName)) {
            showBanner("未能启动应用 $packageName", isError = true)
        }
    }

    // ---- Local Installed App Scan & Cross-Region Update Detection ----

    fun refreshInstalledSnapshot() {
        reconcileInstalledState()
    }

    private fun invalidateUpdates(clearHistory: Boolean = true) {
        regionCatalogCache.clear()
        scanRevision++
        scanJob?.cancel(true)
        if (clearHistory) scanWorker.execute { updateChecker.resetHistory() }
        checkingUpdates = false
        backgroundChecking = false
        hasScannedUpdates = false
        updateScanProgress = null
        matches = emptyMap()
        unmatched = emptySet()
        incomplete = emptySet()
        publishUpdates()
        if (activeDestination == NavDestination.UPDATES) checkPackages(null)
    }

    private fun publishUpdates() {
        val fresh = matches.mapNotNull { (pkg, candidate) ->
            installedByPackage[pkg]?.let { candidate.withInstalled(it) }
        }.sortedBy { it.remote.name.lowercase() }
        availableUpdates = fresh.filter { it.hasUpdate }
        upToDateApps = fresh.filter { !it.hasUpdate && !it.incomplete }
        unmatchedInstalledApps = unmatched.mapNotNull(installedByPackage::get)
        incompleteApps = (incomplete + fresh.filter { !it.hasUpdate && it.incomplete }.map { it.installed.packageName })
            .mapNotNull(installedByPackage::get)
    }

    fun reconcileInstalledState(changedPackage: String? = null) {
        val extra = catalogApps.mapTo(mutableSetOf()) { it.packageName }
        val pending = pendingConflictInstall
        packageWorker.execute {
            val snapshot = runCatching {
                if (changedPackage == null) scanner.scanCandidateApps(extra + knownPackages).associateBy { it.packageName }
                else scanner.findInstalled(changedPackage)?.let { mapOf(changedPackage to it) }.orEmpty()
            }.getOrElse {
                postMain { showBanner("读取本机应用失败，请重试", true) }
                return@execute
            }
            val waiting = pending?.takeIf { it.waitingUninstallResume && (changedPackage == null || changedPackage == it.packageName) }
            val removed = waiting != null && runCatching { scanner.findInstalled(waiting.packageName) == null }.getOrDefault(false)
            postMain {
                val before = installedByPackage
                installedByPackage = if (changedPackage == null) snapshot else (before - changedPackage) + snapshot
                selectedDetail?.let { selectedDetailInstalled = installedByPackage[it.packageName] }
                publishUpdates()
                if (removed && pendingConflictInstall === waiting) {
                    retryPendingConflictInstall()
                }
                val added = snapshot.keys.filter { it !in before && it !in matches }
                if (checkingUpdates || backgroundChecking) changedDuringScan.addAll(added)
                else if (hasScannedUpdates && added.isNotEmpty()) checkPackages(added.toSet())
            }
        }
    }

    fun scanLocalAndCheckUpdates() {
        if (!checkingUpdates && !backgroundChecking) checkPackages(null)
    }

    private fun checkPackages(packages: Set<String>?) {
        val revision = ++scanRevision
        scanJob?.cancel(true)
        backgroundChecking = false
        val started = android.os.SystemClock.elapsedRealtime()
        checkingUpdates = true
        changedDuringScan.clear()
        updateScanProgress = 0 to 0
        val device = activeDevice
        val region = activeRegion
        val cn = cnAccount?.auth
        val global = globalAccount?.auth
        val mirror = useGlobalSearchMirror
        val extra = catalogApps.mapTo(mutableSetOf()) { it.packageName }
        packageWorker.execute {
            val local = runCatching {
                if (packages == null) scanner.scanCandidateApps(extra + knownPackages)
                else packages.mapNotNull(scanner::findInstalled)
            }
            postMain {
                if (revision != scanRevision) return@postMain
                val installed = local.getOrElse {
                    checkingUpdates = false
                    updateScanProgress = null
                    showBanner("无法读取已安装应用", true)
                    return@postMain
                }
                if (packages == null) installedByPackage = installed.associateBy { it.packageName }
                val networkStarted = android.os.SystemClock.elapsedRealtime()
                updateScanProgress = 0 to installed.size
                fun applySummary(summary: dev.nkanf.picostore.core.data.UpdateScanSummary) {
                    val checked = packages ?: emptySet()
                    matches = (if (packages == null) emptyMap() else matches - checked) +
                        (summary.updates + summary.upToDate).associateBy { it.installed.packageName }
                    incomplete = (if (packages == null) emptySet() else incomplete - checked) +
                        summary.incompleteApps.map { it.packageName }
                    unmatched = (if (packages == null) emptySet() else unmatched - checked) +
                        summary.unmatchedInstalled.map { it.packageName }
                    hasScannedUpdates = true
                    if (packages == null) lastScanAt = android.os.SystemClock.elapsedRealtime()
                    publishUpdates()
                }
                scanJob = scanWorker.submit {
                    val result = runCatching {
                        updateChecker.scanUpdates(installed, device, region, cn, global, mirror, trackedApps,
                            onBackground = { snapshot ->
                                postMain {
                                    if (revision == scanRevision) {
                                        checkingUpdates = false
                                        backgroundChecking = true
                                        updateScanProgress = null
                                        applySummary(snapshot)
                                    }
                                }
                            }, onUpdate = { candidate ->
                            postMain partial@{
                                val pkg = candidate.installed.packageName
                                if (revision != scanRevision || pkg !in installedByPackage) return@partial
                                matches = matches + (pkg to candidate)
                                unmatched = unmatched - pkg
                                incomplete = incomplete - pkg
                                publishUpdates()
                            }
                        }) { done, total ->
                            postMain { if (revision == scanRevision) updateScanProgress = done to total }
                        }
                    }
                    postMain finish@{
                        if (revision != scanRevision) return@finish
                        checkingUpdates = false
                        backgroundChecking = false
                        updateScanProgress = null
                        val summary = result.getOrElse {
                            showBanner("本次检测未完成，请重试", true)
                            return@finish
                        }
                        val elapsed = android.os.SystemClock.elapsedRealtime() - networkStarted
                        android.util.Log.i("StoreScan", "apps=${installed.size} localMs=${networkStarted - started} " +
                            "networkMs=$elapsed incomplete=${summary.incompleteApps.size + summary.updates.count { it.incomplete }}")
                        applySummary(summary)
                        val more = changedDuringScan.filter { it in installedByPackage && it !in matches }.toSet()
                        if (more.isNotEmpty()) checkPackages(more)
                    }
                }
            }
        }
    }

    // ---- Persistence & Seed Helpers ----

    private fun restoreSessions() {
        runCatching { cnAccount = accountStore.load(StoreRegion.CN) }
        runCatching { globalAccount = accountStore.load(StoreRegion.GLOBAL) }
    }

    private fun restoreFavorites() {
        val keys = prefs.getStringSet("favorite_keys", emptySet()).orEmpty()
        favoriteKeys = keys
        val rawJson = prefs.getString("favorite_items_json", null) ?: return
        runCatching {
            val arr = JSONArray(rawJson)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val region = StoreRegion.fromWireName(obj.optString("region"))
                val itemId = obj.optString("itemId")
                val pkg = obj.optString("packageName")
                if (itemId.isNotBlank() && pkg.isNotBlank()) {
                    val summary = StoreAppSummary(
                        itemId = itemId,
                        packageName = pkg,
                        name = obj.optString("name", pkg),
                        versionCode = obj.optLong("versionCode", 0L),
                        appVersion = obj.optString("appVersion"),
                        price = obj.optString("price"),
                        currency = obj.optString("currency"),
                        iconUrl = obj.optString("iconUrl").ifBlank { null },
                        coverUrl = obj.optString("coverUrl").ifBlank { null },
                        publisher = obj.optString("publisher"),
                    summary = obj.optString("summary"),
                    genres = obj.optString("genres"),
                    score = obj.optDouble("score").takeIf { it.isFinite() && it > 0 },
                        region = region,
                    )
                    favoriteCache[favoriteKey(region, itemId)] = summary
                }
            }
        }
    }

    private fun persistFavorites() {
        val arr = JSONArray()
        favoriteCache.values.forEach { item ->
            arr.put(
                org.json.JSONObject()
                    .put("region", item.region.wireName)
                    .put("itemId", item.itemId)
                    .put("packageName", item.packageName)
                    .put("name", item.name)
                    .put("versionCode", item.versionCode)
                    .put("appVersion", item.appVersion)
                    .put("price", item.price)
                    .put("currency", item.currency)
                    .put("iconUrl", item.iconUrl.orEmpty())
                    .put("coverUrl", item.coverUrl.orEmpty())
                    .put("publisher", item.publisher)
                    .put("summary", item.summary)
                    .put("genres", item.genres)
                    .put("score", item.score),
            )
        }
        prefs.edit()
            .putStringSet("favorite_keys", favoriteKeys)
            .putString("favorite_items_json", arr.toString())
            .apply()
    }

    private fun mergeUnique(primary: List<StoreAppSummary>, secondary: List<StoreAppSummary>): List<StoreAppSummary> {
        val map = linkedMapOf<String, StoreAppSummary>()
        primary.forEach { map.putIfAbsent(it.itemId, it) }
        secondary.forEach { map.putIfAbsent(it.itemId, it) }
        return map.values.toList()
    }

    fun close() {
        scanRevision++
        scanJob?.cancel(true)
        DownloadKeepAliveService.stop(appContext)
        installer.close()
        runCatching { appContext.unregisterReceiver(packageEvents) }
        scanWorker.shutdownNow()
        packageWorker.shutdownNow()
        imageLoader.close()
        catalogWorker.shutdownNow()
        ownershipWorker.shutdownNow()
        authWorker.shutdownNow()
        downloadWorker.shutdownNow()
        updateWorker.shutdownNow()
    }
}
