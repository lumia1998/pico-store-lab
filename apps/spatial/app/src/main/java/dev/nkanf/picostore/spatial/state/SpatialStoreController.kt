package dev.nkanf.picostore.spatial.state

import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nkanf.picostore.spatial.BuildConfig
import dev.nkanf.picostore.spatial.data.AppSelfUpdater
import dev.nkanf.picostore.spatial.data.AppUpdateCandidate
import dev.nkanf.picostore.spatial.data.CrossRegionUpdateChecker
import dev.nkanf.picostore.spatial.data.DualAccountStore
import dev.nkanf.picostore.spatial.data.InstalledAppInfo
import dev.nkanf.picostore.spatial.data.LocalAppScanner
import dev.nkanf.picostore.spatial.data.LoginMethod
import dev.nkanf.picostore.spatial.data.SelfUpdateCheckResult
import dev.nkanf.picostore.spatial.data.SignedInAccount
import dev.nkanf.picostore.spatial.data.SpatialInstaller
import dev.nkanf.picostore.spatial.data.StoreImageLoader
import dev.nkanf.picostore.spatial.data.TrackedAppsStore
import dev.nkanf.picostore.spatial.data.UpdateMirrorMode
import java.io.File
import dev.nkanf.picostore.spatial.platform.SsoWebLoginActivity
import dev.nkanf.picostore.spatial.platform.StoreWebPurchaseActivity
import dev.nkanf.picostore.spatial.sdk.CnSmsTicket
import dev.nkanf.picostore.spatial.sdk.DualRegionClient
import dev.nkanf.picostore.spatial.sdk.DualRegionProtocol
import dev.nkanf.picostore.spatial.sdk.GlobalEmailTicket
import dev.nkanf.picostore.spatial.sdk.PicoAuth
import dev.nkanf.picostore.spatial.sdk.PicoDevice
import dev.nkanf.picostore.spatial.sdk.PublicItem
import dev.nkanf.picostore.spatial.sdk.RegionOfferRestrictedException
import dev.nkanf.picostore.spatial.sdk.RiskControlException
import dev.nkanf.picostore.spatial.sdk.StoreAppSummary
import dev.nkanf.picostore.spatial.sdk.StoreConfig
import dev.nkanf.picostore.spatial.sdk.StoreRegion
import dev.nkanf.picostore.spatial.sdk.StoreTarget
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.Future

enum class NavDestination {
    DISCOVER,
    UPDATES,
    FAVORITES,
    ACCOUNTS,
}

enum class PriceFilter(val labelZh: String) {
    ALL("全部"),
    FREE("免费"),
    PAID("付费"),
}

data class DownloadTaskState(
    val appName: String,
    val packageName: String,
    val region: StoreRegion,
    val phaseLabel: String,
    val receivedBytes: Long = 0L,
    val totalBytes: Long? = null,
    val speedBytesPerSec: Long = 0L,
    val isActive: Boolean = true,
) {
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0L }?.let { (receivedBytes.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
}

private class TransferSpeedMeter {
    private var lastSampleAtMs = System.currentTimeMillis()
    private var lastSampleBytes = 0L
    private var smoothedBytesPerSec = 0L

    fun sample(receivedBytes: Long): Long {
        val now = System.currentTimeMillis()
        val elapsedMs = now - lastSampleAtMs
        if (receivedBytes < lastSampleBytes) {
            lastSampleBytes = receivedBytes
            lastSampleAtMs = now
            return smoothedBytesPerSec
        }
        if (elapsedMs >= 450L) {
            val instant = ((receivedBytes - lastSampleBytes) * 1000L) / elapsedMs
            smoothedBytesPerSec = if (smoothedBytesPerSec <= 0L) instant else (smoothedBytesPerSec * 4L + instant * 6L) / 10L
            lastSampleBytes = receivedBytes
            lastSampleAtMs = now
        }
        return smoothedBytesPerSec
    }
}

data class StatusBanner(
    val message: String,
    val isError: Boolean = false,
)

data class PendingConflictInstall(
    val appName: String,
    val packageName: String,
    val apkFile: File,
    val detailMessage: String = "",
    val waitingUninstallResume: Boolean = false,
)

data class RegionRestrictedPrompt(
    val item: PublicItem,
    val message: String,
    val errorCode: Int? = 110004,
    val needsCfSession: Boolean = false,
)

class SpatialStoreController(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val catalogWorker = Executors.newSingleThreadExecutor()
    private val authWorker = Executors.newSingleThreadExecutor()
    private val downloadWorker = Executors.newSingleThreadExecutor()
    private val updateWorker = Executors.newSingleThreadExecutor()

    private val prefs = appContext.getSharedPreferences("spatial_store_prefs", Context.MODE_PRIVATE)
    private val client = DualRegionClient()
    private val accountStore = DualAccountStore(appContext)
    private val trackedApps = TrackedAppsStore(appContext)
    private val scanner = LocalAppScanner(appContext, trackedApps)
    private val updateChecker = CrossRegionUpdateChecker(client)
    private val selfUpdater = AppSelfUpdater(
        directory = File(
            appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.filesDir,
            "pico-store-self-updates",
        ),
        editionKey = "psp",
        assetPrefix = "pico-store-psp-os6-",
    )
    val imageLoader = StoreImageLoader(appContext)
    val appVersionName: String = BuildConfig.VERSION_NAME
    val appVersionCode: Int = BuildConfig.VERSION_CODE
    val appEditionLabel: String = "PSP 空间版 (PICO OS 6)"

    @Volatile
    private var lastDownloadedForInstall: Triple<String, String, File>? = null
    @Volatile
    private var pendingCfRetryItem: PublicItem? = null
    @Volatile
    private var activeDownloadFuture: Future<*>? = null

    private val installer = SpatialInstaller(
        context = appContext,
        onInstalled = { pkg ->
            postMain {
                downloadTask = null
                if (pendingConflictInstall?.packageName == pkg) {
                    pendingConflictInstall = null
                }
                reconcileInstalledState(changedPackage = pkg)
                refreshCacheSize()
                showBanner("安装成功：$pkg（已同步最新本地版本状态）", isError = false)
            }
        },
        onStatus = { text, isErr ->
            postMain {
                if (isErr || text == "已取消安装") downloadTask = null
                showBanner(text, isError = isErr)
            }
        },
        onConflict = { pkg, statusMsg ->
            postMain {
                downloadTask = null
                val recent = lastDownloadedForInstall
                if (recent != null && recent.first == pkg && recent.third.isFile) {
                    pendingConflictInstall = PendingConflictInstall(
                        appName = recent.second,
                        packageName = pkg,
                        apkFile = recent.third,
                        detailMessage = statusMsg,
                    )
                }
            }
        },
    )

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
    var checkingUpdates by mutableStateOf(false)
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
    private val regionCatalogCache = mutableMapOf<Pair<StoreRegion, PicoDevice>, Pair<List<StoreAppSummary>, Boolean>>()
    private val seedGlobalCatalog: List<StoreAppSummary> = loadGlobalSeeds()

    init {
        restoreSessions()
        restoreFavorites()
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

    fun clearAppCaches() {
        if (downloadTask?.isActive == true) {
            showBanner("当前正在下载中，请等下载完成或取消后再清理缓存", isError = false)
            return
        }
        updateWorker.execute {
            val freed = installer.clearCache() + selfUpdater.clearCache() + imageLoader.clearDiskCache()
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
        val future = activeDownloadFuture
        activeDownloadFuture = null
        future?.cancel(true)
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
            selectedDetail = null
        }
        if (destination == NavDestination.UPDATES) {
            refreshCacheSize()
            if (!hasScannedUpdates && !checkingUpdates) {
                scanLocalAndCheckUpdates()
            }
        }
    }

    fun switchRegion(region: StoreRegion) {
        if (activeRegion == region) return
        activeRegion = region
        prefs.edit().putString("region", region.wireName).apply()
        selectedDetail = null
        submittedSearch = ""
        searchQuery = ""
        searchNextId = null
        loadActiveRegionCatalog(forceRefresh = false)
    }

    fun selectDevice(device: PicoDevice) {
        if (activeDevice == device) return
        activeDevice = device
        prefs.edit().putString("device", device.code).apply()
        selectedDetail = null
        if (submittedSearch.isNotBlank()) {
            submitSearch(submittedSearch)
        } else {
            loadActiveRegionCatalog(forceRefresh = true)
        }
    }

    fun toggleGlobalSearchMirror() {
        useGlobalSearchMirror = !useGlobalSearchMirror
        prefs.edit().putBoolean("use_global_search_mirror", useGlobalSearchMirror).apply()
        val label = if (useGlobalSearchMirror) {
            "已开启全球镜像加速（大陆直连也可搜全海外应用并打开详情页，APK 仍直连官方 CDN）"
        } else {
            "已切换为全球直连模式（依赖当前网络/账号地区）"
        }
        showBanner(label, isError = false)
        if (activeRegion == StoreRegion.GLOBAL && submittedSearch.isNotBlank()) {
            submitSearch(submittedSearch)
        }
    }

    fun selectSelfUpdateMirrorMode(mode: UpdateMirrorMode) {
        if (selfUpdateMirrorMode == mode) return
        selfUpdateMirrorMode = mode
        prefs.edit().putString("self_update_mirror_mode", mode.wireName).apply()
        showBanner("客户端更新线路已切换为：${mode.labelZh}", isError = false)
    }

    fun checkAppSelfUpdate(silent: Boolean = false) {
        if (selfUpdateChecking) return
        selfUpdateChecking = true
        selfUpdateError = null
        val mode = selfUpdateMirrorMode
        updateWorker.execute {
            val result = runCatching {
                selfUpdater.checkForUpdate(
                    currentVersionName = appVersionName,
                    currentVersionCode = appVersionCode,
                    mirrorMode = mode,
                )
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
        val release = selfUpdateResult?.latest
        if (release == null) {
            checkAppSelfUpdate(silent = false)
            return
        }
        if (!installer.canInstallPackages()) {
            showInstallPermissionDialog = true
            return
        }
        if (downloadTask?.isActive == true) {
            showBanner("当前已有正在进行的下载任务，请稍候", isError = false)
            return
        }
        showSelfUpdateDialog = false
        val mode = selfUpdateMirrorMode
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
            try {
                val apkFile = selfUpdater.downloadUpdateApk(release, mode) { mirrorLabel, received, total ->
                    val speed = speedMeter.sample(received)
                    postMain {
                        downloadTask = downloadTask?.copy(
                            phaseLabel = "正在通过 $mirrorLabel 下载并校验 SHA-256...",
                            receivedBytes = received,
                            totalBytes = total ?: release.sizeBytes.takeIf { it > 0L },
                            speedBytesPerSec = speed,
                        )
                    }
                }
                val finalSize = apkFile.length().takeIf { it > 0L } ?: release.sizeBytes
                postMain {
                    downloadTask = downloadTask?.copy(
                        phaseLabel = "校验通过，正在调起系统安装器升级客户端...",
                        receivedBytes = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                    )
                }
                installer.installApk(apkFile, appContext.packageName, requireMatchingSelfSignature = true)
            } catch (error: Exception) {
                postMain {
                    downloadTask = null
                    refreshCacheSize()
                    if (error.message != "已取消下载更新") {
                        showBanner("客户端更新失败：${error.message ?: "请稍后重试"}", isError = true)
                    }
                }
            } finally {
                activeDownloadFuture = null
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
        val region = activeRegion
        val device = activeDevice
        val cacheKey = region to device
        if (!forceRefresh) {
            regionCatalogCache[cacheKey]?.let { (cached, hasMore) ->
                catalogApps = cached
                catalogHasMore = hasMore
                catalogPage = 1
                catalogError = null
                catalogLoading = false
                return
            }
        }
        val seeds = seedsFor(region, device)
        if (catalogApps.isEmpty() || catalogApps.firstOrNull()?.region != region) {
            catalogApps = seeds
        }
        catalogLoading = true
        catalogError = null
        catalogPage = 1
        searchNextId = null
        val auth = accountFor(region)?.auth
        val useMirror = useGlobalSearchMirror
        catalogWorker.execute {
            val result = runCatching {
                client.browseCatalog(
                    StoreConfig.forRegion(region, device),
                    page = 1,
                    size = 36,
                    auth = auth,
                    useGlobalWebMirror = useMirror,
                )
            }
            postMain {
                if (activeRegion != region || activeDevice != device) return@postMain
                catalogLoading = false
                result.onSuccess { page ->
                    val merged = if (page.items.isNotEmpty()) page.items else seeds
                    regionCatalogCache[cacheKey] = merged to page.hasMore
                    catalogApps = merged
                    catalogHasMore = page.hasMore
                    catalogRevision++
                    catalogError = null
                    refreshInstalledSnapshot()
                }.onFailure { err ->
                    catalogError = err.message ?: "商店列表加载失败"
                    if (catalogApps.isEmpty()) catalogApps = seeds
                }
            }
        }
    }

    fun loadMoreCatalog() {
        if (catalogLoading || !catalogHasMore) return
        val region = activeRegion
        val device = activeDevice
        val nextPage = catalogPage + 1
        val query = submittedSearch
        val nextCursor = searchNextId
        val auth = accountFor(region)?.auth
        val useMirror = useGlobalSearchMirror
        if (query.isNotBlank() && nextCursor == null) {
            catalogHasMore = false
            return
        }
        catalogLoading = true
        catalogWorker.execute {
            val result = runCatching {
                val cfg = StoreConfig.forRegion(region, device)
                if (query.isBlank()) {
                    val page = client.browseCatalog(cfg, page = nextPage, size = 36, auth = auth, useGlobalWebMirror = useMirror)
                    Triple(page.items, page.hasMore, null as Int?)
                } else {
                    val page = client.search(
                        word = query,
                        config = cfg,
                        nextId = nextCursor ?: nextPage,
                        auth = auth,
                        useGlobalWebMirror = useMirror,
                    )
                    Triple(page.items, page.nextId != null, page.nextId)
                }
            }
            postMain {
                if (activeRegion != region || activeDevice != device || submittedSearch != query) return@postMain
                catalogLoading = false
                result.onSuccess { (items, hasMore, nextIdVal) ->
                    catalogApps = mergeUnique(catalogApps, items)
                    catalogPage = nextPage
                    searchNextId = nextIdVal
                    catalogHasMore = hasMore
                }.onFailure { err ->
                    showBanner(err.message ?: "加载更多失败", isError = true)
                }
            }
        }
    }

    fun submitSearch(rawQuery: String) {
        val trimmed = rawQuery.trim()
        searchQuery = trimmed
        submittedSearch = trimmed
        selectedDetail = null
        searchNextId = null
        if (trimmed.isEmpty()) {
            loadActiveRegionCatalog(forceRefresh = false)
            return
        }
        val region = activeRegion
        val device = activeDevice
        val auth = accountFor(region)?.auth
        val useMirror = useGlobalSearchMirror
        catalogLoading = true
        catalogError = null
        catalogWorker.execute {
            val result = runCatching {
                client.search(
                    word = trimmed,
                    config = StoreConfig.forRegion(region, device),
                    nextId = 1,
                    auth = auth,
                    useGlobalWebMirror = useMirror,
                )
            }
            postMain {
                if (activeRegion != region || activeDevice != device) return@postMain
                catalogLoading = false
                result.onSuccess { page ->
                    catalogApps = page.items
                    catalogPage = 1
                    searchNextId = page.nextId
                    catalogHasMore = page.nextId != null
                    catalogRevision++
                    catalogError = null
                }.onFailure { err ->
                    catalogError = err.message ?: "搜索失败"
                }
            }
        }
    }

    fun openDetail(target: StoreTarget, region: StoreRegion = activeRegion) {
        activeDestination = NavDestination.DISCOVER
        detailLoading = true
        selectedDetailInstalled = scanner.readInstalled(target.packageName)
        val device = activeDevice
        val auth = accountFor(region)?.auth
        val useMirror = useGlobalSearchMirror
        catalogWorker.execute {
            val result = runCatching {
                val cfg = StoreConfig.forRegion(region, device)
                val loaded = client.item(target, cfg, auth, useGlobalWebMirror = useMirror)
                if (loaded.entitlementStatus == null && auth != null && auth.hasDirectCredentials) {
                    val owned = runCatching { client.downloadInfo(target, auth, cfg) }.isSuccess
                    loaded.copy(entitlementStatus = if (owned) 1 else 2)
                } else {
                    loaded
                }
            }
            postMain {
                detailLoading = false
                result.onSuccess { detail ->
                    selectedDetail = detail
                    selectedDetailInstalled = scanner.readInstalled(detail.packageName)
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
                    cnRiskControlHint = null
                    cnSmsTicket = null
                } else {
                    globalAccount = account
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
                    cnSmsTicket = null
                    cnRiskControlHint = null
                } else {
                    globalAccount = null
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
        val account = accountFor(app.region)
        if (account == null) {
            showBanner("请先登录${app.region.labelZh}账号后再下载安装", isError = false)
            openLoginDialog(app.region)
            return
        }
        if (!installer.canInstallPackages()) {
            showInstallPermissionDialog = true
            return
        }
        if (downloadTask?.isActive == true) {
            showBanner("当前已有正在进行的下载任务，请稍候", isError = false)
            return
        }
        val config = currentConfig(app.region)
        val useMirror = useGlobalSearchMirror
        downloadTask = DownloadTaskState(
            appName = app.name,
            packageName = app.packageName,
            region = app.region,
            phaseLabel = "正在获取「${app.name}」权益与下载地址...",
        )
        activeDownloadFuture = downloadWorker.submit {
            val speedMeter = TransferSpeedMeter()
            try {
                val loaded = runCatching {
                    client.item(app.target, config, account.auth, useGlobalWebMirror = useMirror)
                }.getOrNull()
                val detail = loaded?.let {
                    if (it.entitlementStatus == null && account.auth.hasDirectCredentials) {
                        val owned = runCatching { client.downloadInfo(app.target, account.auth, config) }.isSuccess
                        it.copy(entitlementStatus = if (owned) 1 else 2)
                    } else {
                        it
                    }
                } ?: PublicItem(
                    itemId = app.itemId,
                    packageName = app.packageName,
                    name = app.name,
                    versionCode = app.versionCode.coerceAtLeast(1L),
                    price = app.price,
                    officialUrl = "${config.webStoreHost.trimEnd('/')}/${config.webRegion}/detail/1/${app.itemId}",
                    region = app.region,
                    iconUrl = app.iconUrl,
                    coverUrl = app.coverUrl,
                    summary = app.summary,
                    publisher = app.publisher,
                    genres = app.genres,
                    appVersion = app.appVersion,
                    currency = app.currency,
                    score = app.score,
                    entitlementStatus = null,
                    offerExists = true,
                )
                if (detail.entitlementStatus != null && !detail.isOwned && !detail.isFree) {
                    postMain {
                        downloadTask = null
                        openWebStorePurchase(detail)
                        showBanner("已打开${detail.region.shortLabel}网页商店，完成付款并返回后将自动刷新购买状态", isError = false)
                    }
                    return@submit
                }
                val info = client.entitledDownloadInfo(
                    target = detail.target,
                    auth = account.auth,
                    config = config,
                    fallbackItem = detail,
                    useGlobalWebMirror = useMirror,
                )
                postMain {
                    downloadTask = DownloadTaskState(
                        appName = detail.name,
                        packageName = detail.packageName,
                        region = detail.region,
                        phaseLabel = "正在下载 APK...",
                        receivedBytes = 0L,
                        totalBytes = info.size,
                    )
                }
                val apkFile = installer.downloadVerifiedApk(info) { received, total ->
                    val speed = speedMeter.sample(received)
                    postMain {
                        downloadTask = downloadTask?.copy(
                            phaseLabel = "正在下载并校验安装包完整性...",
                            receivedBytes = received,
                            totalBytes = total ?: info.size,
                            speedBytesPerSec = speed,
                        )
                    }
                }
                trackedApps.remember(detail.target, detail.region)
                lastDownloadedForInstall = Triple(detail.packageName, detail.name, apkFile)
                val finalSize = apkFile.length().takeIf { it > 0L } ?: info.size
                postMain {
                    downloadTask = downloadTask?.copy(
                        phaseLabel = "正在调起系统安装器，请在弹窗中确认...",
                        receivedBytes = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                    )
                }
                installer.installApk(apkFile, detail.packageName)
            } catch (error: Exception) {
                postMain {
                    downloadTask = null
                    refreshCacheSize()
                    if (error.message == "下载已取消") return@postMain
                    if (error is RegionOfferRestrictedException) {
                        regionRestrictedPrompt = RegionRestrictedPrompt(
                            item = error.item,
                            message = error.message ?: "PICO 全球区返回 110004 地区限制",
                            errorCode = error.errorCode,
                            needsCfSession = error.needsCfSession,
                        )
                    }
                    showBanner("下载或安装失败：${error.message ?: "请稍后重试"}", isError = true)
                }
            } finally {
                activeDownloadFuture = null
            }
        }
    }

    fun downloadAndInstall(detail: PublicItem) {
        val account = accountFor(detail.region)
        if (account == null) {
            showBanner("请先登录${detail.region.labelZh}账号后再下载安装", isError = false)
            openLoginDialog(detail.region)
            return
        }
        if (!installer.canInstallPackages()) {
            showInstallPermissionDialog = true
            return
        }
        if (downloadTask?.isActive == true) {
            showBanner("当前已有正在进行的下载任务，请稍候", isError = false)
            return
        }
        if (!detail.isOwned && !detail.isFree) {
            openWebStorePurchase(detail)
            showBanner("已打开${detail.region.shortLabel}网页商店，完成付款并返回后将自动刷新购买状态", isError = false)
            return
        }

        val config = currentConfig(detail.region)
        val useMirror = useGlobalSearchMirror
        downloadTask = DownloadTaskState(
            appName = detail.name,
            packageName = detail.packageName,
            region = detail.region,
            phaseLabel = "正在校验应用权益与下载地址...",
        )
        activeDownloadFuture = downloadWorker.submit {
            val speedMeter = TransferSpeedMeter()
            try {
                val info = client.entitledDownloadInfo(
                    target = detail.target,
                    auth = account.auth,
                    config = config,
                    fallbackItem = detail,
                    useGlobalWebMirror = useMirror,
                )
                postMain {
                    downloadTask = DownloadTaskState(
                        appName = detail.name,
                        packageName = detail.packageName,
                        region = detail.region,
                        phaseLabel = "正在下载 APK...",
                        receivedBytes = 0L,
                        totalBytes = info.size,
                    )
                }
                val apkFile = installer.downloadVerifiedApk(info) { received, total ->
                    val speed = speedMeter.sample(received)
                    postMain {
                        downloadTask = downloadTask?.copy(
                            phaseLabel = "正在下载并校验安装包完整性...",
                            receivedBytes = received,
                            totalBytes = total ?: info.size,
                            speedBytesPerSec = speed,
                        )
                    }
                }
                trackedApps.remember(detail.target, detail.region)
                lastDownloadedForInstall = Triple(detail.packageName, detail.name, apkFile)
                val finalSize = apkFile.length().takeIf { it > 0L } ?: info.size
                postMain {
                    downloadTask = downloadTask?.copy(
                        phaseLabel = "正在调起系统安装器，请在弹窗中确认...",
                        receivedBytes = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                    )
                }
                installer.installApk(apkFile, detail.packageName)
            } catch (error: Exception) {
                postMain {
                    downloadTask = null
                    refreshCacheSize()
                    if (error.message == "下载已取消") return@postMain
                    if (error is RegionOfferRestrictedException) {
                        regionRestrictedPrompt = RegionRestrictedPrompt(
                            item = error.item,
                            message = error.message ?: "PICO 全球区返回 110004 地区限制",
                            errorCode = error.errorCode,
                            needsCfSession = error.needsCfSession,
                        )
                    }
                    showBanner("下载或安装失败：${error.message ?: "请稍后重试"}", isError = true)
                }
            } finally {
                activeDownloadFuture = null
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

    fun dismissConflictInstallDialog() {
        pendingConflictInstall = null
    }

    fun requestUninstallForConflict() {
        val pending = pendingConflictInstall ?: return
        pendingConflictInstall = pending.copy(waitingUninstallResume = true)
        if (!installer.requestUninstall(pending.packageName)) {
            showBanner("无法拉起系统卸载界面，请在头显应用管理中手动卸载 ${pending.appName} 后返回本应用", isError = true)
        }
    }

    fun retryPendingConflictInstall() {
        val pending = pendingConflictInstall ?: return
        if (!pending.apkFile.isFile) {
            pendingConflictInstall = null
            showBanner("缓存安装包已清理，请重新点击下载安装", isError = true)
            return
        }
        val stillInstalled = scanner.readInstalled(pending.packageName) != null
        if (stillInstalled) {
            showBanner("检测到本机仍存在旧版「${pending.appName}」，请先完成卸载后再继续安装", isError = true)
            return
        }
        pendingConflictInstall = null
        val size = pending.apkFile.length()
        downloadTask = DownloadTaskState(
            appName = pending.appName,
            packageName = pending.packageName,
            region = activeRegion,
            phaseLabel = "旧版已卸载，正在直接安装已校验的官方安装包...",
            receivedBytes = size,
            totalBytes = size,
        )
        downloadWorker.execute {
            try {
                lastDownloadedForInstall = Triple(pending.packageName, pending.appName, pending.apkFile)
                installer.installApk(pending.apkFile, pending.packageName)
            } catch (error: Exception) {
                postMain {
                    downloadTask = null
                    showBanner("继续安装失败：${error.message ?: "请重试"}", isError = true)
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
        showBanner("请在官方网页点击免费获取，完成后关闭窗口会自动刷新入库状态", isError = false)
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
                loaded.copy(entitlementStatus = if (owned) 1 else 2)
            } else {
                loaded
            }
            postMain {
                if (selectedDetail?.itemId == target.itemId) {
                    selectedDetail = refreshed
                    selectedDetailInstalled = scanner.readInstalled(refreshed.packageName)
                }
                if (auth != null) {
                    if (refreshed.isOwned) {
                        showBanner("已确认「${refreshed.name}」购买成功，现在可以直接点击「获取并安装」", isError = false)
                    } else if (!refreshed.isFree) {
                        showBanner("暂未检测到「${refreshed.name}」已入库，如刚完成支付可稍后点右上角刷新", isError = false)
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

    fun reconcileInstalledState(changedPackage: String? = null) {
        val extra = (catalogApps.map { it.packageName } + seedGlobalCatalog.map { it.packageName }).toSet()
        val scanned = scanner.scanCandidateApps(extraKnownPackages = extra)
        val freshMap = scanned.associateBy { it.packageName }
        installedByPackage = freshMap

        selectedDetail?.let { detail ->
            selectedDetailInstalled = freshMap[detail.packageName] ?: scanner.readInstalled(detail.packageName)
        }

        if (availableUpdates.isNotEmpty() || upToDateApps.isNotEmpty()) {
            val combined = (availableUpdates + upToDateApps).distinctBy { it.installed.packageName }
            val nextUpdates = mutableListOf<AppUpdateCandidate>()
            val nextUpToDate = mutableListOf<AppUpdateCandidate>()
            for (candidate in combined) {
                val pkg = candidate.installed.packageName
                val fresh = freshMap[pkg] ?: scanner.readInstalled(pkg) ?: continue
                val stillHasUpdate = candidate.remote.versionCode > fresh.versionCode
                val refreshedCandidate = candidate.copy(installed = fresh, hasUpdate = stillHasUpdate)
                if (stillHasUpdate) nextUpdates += refreshedCandidate else nextUpToDate += refreshedCandidate
            }
            availableUpdates = nextUpdates.sortedBy { it.remote.name.lowercase() }
            upToDateApps = nextUpToDate.sortedBy { it.remote.name.lowercase() }
        }

        if (changedPackage != null && unmatchedInstalledApps.any { it.packageName == changedPackage }) {
            val fresh = freshMap[changedPackage] ?: scanner.readInstalled(changedPackage)
            unmatchedInstalledApps = if (fresh == null) {
                unmatchedInstalledApps.filterNot { it.packageName == changedPackage }
            } else {
                unmatchedInstalledApps.map { if (it.packageName == changedPackage) fresh else it }
            }
        }

        val conflict = pendingConflictInstall
        if (conflict != null && conflict.waitingUninstallResume &&
            freshMap[conflict.packageName] == null && scanner.readInstalled(conflict.packageName) == null
        ) {
            retryPendingConflictInstall()
        }
    }

    fun scanLocalAndCheckUpdates() {
        if (checkingUpdates) return
        checkingUpdates = true
        updateScanProgress = 0 to 0
        val device = activeDevice
        val currentRegion = activeRegion
        val cnAuth = cnAccount?.auth
        val globalAuth = globalAccount?.auth
        val extraKnown = (catalogApps.map { it.packageName } + seedGlobalCatalog.map { it.packageName }).toSet()

        val useMirror = useGlobalSearchMirror
        updateWorker.execute {
            val installed = scanner.scanCandidateApps(extraKnownPackages = extraKnown)
            postMain {
                installedByPackage = installed.associateBy { it.packageName }
                updateScanProgress = 0 to installed.size
            }
            val summary = updateChecker.scanUpdates(
                installedApps = installed,
                device = device,
                activeRegion = currentRegion,
                cnAuth = cnAuth,
                globalAuth = globalAuth,
                useGlobalWebMirror = useMirror,
                trackedApps = trackedApps,
            ) { checked, total ->
                postMain { updateScanProgress = checked to total }
            }
            postMain {
                checkingUpdates = false
                hasScannedUpdates = true
                updateScanProgress = null
                availableUpdates = summary.updates
                upToDateApps = summary.upToDate
                unmatchedInstalledApps = summary.unmatchedInstalled
                val msg = when {
                    summary.updates.isNotEmpty() -> "扫描完成：发现 ${summary.updates.size} 个本地应用有新版本可更新"
                    summary.totalScanned == 0 -> "未发现可检测的第三方已安装应用"
                    else -> "已扫描 ${summary.totalScanned} 个本机应用，匹配商店的 ${summary.upToDate.size} 个应用均为最新版本"
                }
                showBanner(msg, isError = false)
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
                    .put("publisher", item.publisher),
            )
        }
        prefs.edit()
            .putStringSet("favorite_keys", favoriteKeys)
            .putString("favorite_items_json", arr.toString())
            .apply()
    }

    private fun loadGlobalSeeds(): List<StoreAppSummary> = runCatching {
        val text = appContext.assets.open("catalog.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        (0 until arr.length()).map { idx ->
            val obj = arr.getJSONObject(idx)
            StoreAppSummary(
                itemId = obj.getString("itemId"),
                packageName = obj.getString("packageName"),
                name = obj.getString("name"),
                versionCode = 0L,
                price = "0",
                region = StoreRegion.GLOBAL,
            )
        }
    }.getOrDefault(emptyList())

    private fun seedsFor(region: StoreRegion, device: PicoDevice): List<StoreAppSummary> =
        if (region == StoreRegion.GLOBAL) {
            seedGlobalCatalog
        } else {
            val videoApp = if (device == PicoDevice.SPACE_PRO) {
                StoreAppSummary(
                    itemId = "7633313726493491206",
                    packageName = "com.ss.android.picotv",
                    name = "PICO TV",
                    versionCode = 0L,
                    price = "0",
                    iconUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/icon/2026-05-18/b0e6ed59346e7fab9a653d99eb90ecd7.png",
                    summary = "PICO Space Pro 上的视频入口，聚合影视、音乐和直播内容。",
                    region = StoreRegion.CN,
                )
            } else {
                StoreAppSummary(
                    itemId = "3159",
                    packageName = "com.ss.android.ttvr",
                    name = "PICO 视频",
                    versionCode = 0L,
                    price = "0",
                    coverUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/cover_art/square/2024-05-13/7fcdacf67faa451b92b6d744486976ad.png",
                    summary = "在 PICO 头显里看电影、剧集和全景视频。",
                    region = StoreRegion.CN,
                )
            }
            listOf(
                StoreAppSummary(
                    itemId = "7677488165888163845",
                    packageName = "com.JigSpace.JigViewer",
                    name = "JigSpace",
                    versionCode = 0L,
                    price = "0",
                    iconUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/icon/2026-08-26/aaacc47e1eba5063844798ebbc7dd22d.png",
                    summary = "把 3D 模型和步骤说明放进空间里，适合演示、教学和产品讲解。",
                    region = StoreRegion.CN,
                ),
                videoApp,
                StoreAppSummary(
                    itemId = "7699788148594950180",
                    packageName = "cn.wps.moffice_eng",
                    name = "WPS Office",
                    versionCode = 0L,
                    price = "0",
                    iconUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/icon/2026-10-27/1b4d99faa96a6e54221262b7307bec50.jpeg",
                    summary = "在空间里查看、编辑文档，做演示和扫描，把办公桌带进 VR。",
                    region = StoreRegion.CN,
                ),
            )
        }

    private fun mergeUnique(primary: List<StoreAppSummary>, secondary: List<StoreAppSummary>): List<StoreAppSummary> {
        val map = linkedMapOf<String, StoreAppSummary>()
        primary.forEach { map.putIfAbsent(it.itemId, it) }
        secondary.forEach { map.putIfAbsent(it.itemId, it) }
        return map.values.toList()
    }

    fun close() {
        installer.close()
        imageLoader.close()
        catalogWorker.shutdownNow()
        authWorker.shutdownNow()
        downloadWorker.shutdownNow()
        updateWorker.shutdownNow()
    }
}
