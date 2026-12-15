package dev.nkanf.picostore.core.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import dev.nkanf.picostore.core.sdk.StoreApiException
import dev.nkanf.picostore.core.sdk.UnavailableItemException
import dev.nkanf.picostore.core.sdk.UnlistedItemException
import dev.nkanf.picostore.core.sdk.DualRegionClient
import dev.nkanf.picostore.core.sdk.PicoAuth
import dev.nkanf.picostore.core.sdk.PicoDevice
import dev.nkanf.picostore.core.sdk.PublicItem
import dev.nkanf.picostore.core.sdk.StoreConfig
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.sdk.StoreTarget
import org.json.JSONObject
import java.util.concurrent.CompletableFuture
import dev.nkanf.picostore.core.sdk.asPublicItem
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val versionCode: Long,
    val versionName: String,
    val isSystemApp: Boolean,
    val preferredRegion: StoreRegion? = null,
)

data class AppUpdateCandidate(
    val installed: InstalledAppInfo,
    val remote: PublicItem,
    val hasUpdate: Boolean,
    val alternative: PublicItem? = null,
    val incomplete: Boolean = false,
) {
    val region: StoreRegion get() = remote.region

    fun withInstalled(current: InstalledAppInfo): AppUpdateCandidate {
        val other = alternative
        val swap = other != null && remote.versionCode <= current.versionCode && other.versionCode > current.versionCode
        val best = if (swap) requireNotNull(other) else remote
        return copy(installed = current, remote = best, hasUpdate = best.versionCode > current.versionCode,
            alternative = if (swap) remote else other)
    }
}

data class UpdateScanSummary(
    val totalScanned: Int,
    val updates: List<AppUpdateCandidate>,
    val upToDate: List<AppUpdateCandidate>,
    val unmatchedInstalled: List<InstalledAppInfo>,
    val incompleteApps: List<InstalledAppInfo> = emptyList(),
)

class TrackedAppsStore(
    context: Context,
    prefsName: String = if (context.applicationContext.packageName.endsWith(".p4")) "p4_tracked_apps" else "spatial_tracked_apps",
) {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun remember(target: StoreTarget, region: StoreRegion) {
        val value = JSONObject()
            .put("itemId", target.itemId)
            .put("packageName", target.packageName)
            .put("name", target.name)
            .put("region", region.wireName)
            .toString()
        prefs.edit().putString(target.packageName, value).apply()
    }

    fun preferredRegion(packageName: String): StoreRegion? {
        val raw = prefs.getString(packageName, null) ?: return null
        return runCatching {
            StoreRegion.fromWireName(JSONObject(raw).optString("region"))
        }.getOrNull()
    }

    fun trackedTarget(packageName: String): StoreTarget? {
        val raw = prefs.getString(packageName, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val itemId = obj.optString("itemId")
            val pkg = obj.optString("packageName")
            val name = obj.optString("name", pkg).ifBlank { pkg }
            StoreTarget(itemId, pkg, name)
        }.getOrNull()
    }

    fun allTrackedPackages(): Set<String> = prefs.all.keys.toSet()
}

class LocalAppScanner(
    private val context: Context,
    private val trackedApps: TrackedAppsStore,
) {
    private val excludedPrefixes = listOf(
        "com.android.",
        "com.google.android.ext.",
        "com.google.android.overlay.",
        "com.qualcomm.",
        "com.qti.",
    )

    fun readInstalled(packageName: String): InstalledAppInfo? = runCatching { findInstalled(packageName) }.getOrNull()

    fun findInstalled(packageName: String): InstalledAppInfo? = try {
        val pm = context.packageManager
        val info = pm.getPackageInfo(packageName, 0)
        val appInfo = info.applicationInfo
        val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        InstalledAppInfo(
            packageName = packageName,
            label = appInfo?.loadLabel(pm)?.toString()?.ifBlank { packageName } ?: packageName,
            versionCode = info.longVersionCode,
            versionName = info.versionName.orEmpty(),
            isSystemApp = isSystem,
            preferredRegion = trackedApps.preferredRegion(packageName),
        )
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        null
    }

    fun scanCandidateApps(extraKnownPackages: Set<String> = emptySet()): List<InstalledAppInfo> {
        val pm = context.packageManager
        val tracked = trackedApps.allTrackedPackages()
        val selfPkg = context.packageName
        val packages = pm.getInstalledPackages(0)
        return packages.mapNotNull { pkg ->
            val name = pkg.packageName
            if (name == selfPkg || name == "android") return@mapNotNull null
            if (excludedPrefixes.any { name.startsWith(it) }) return@mapNotNull null
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val explicitlyTracked = name in tracked || name in extraKnownPackages
            // Include all user-installed apps, tracked/catalog apps, and user-launchable updated system apps.
            if (isSystem && !explicitlyTracked && !(isUpdatedSystem && pm.getLaunchIntentForPackage(name) != null)) return@mapNotNull null
            InstalledAppInfo(
                packageName = name,
                label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(name).ifBlank { name },
                versionCode = pkg.longVersionCode,
                versionName = pkg.versionName.orEmpty(),
                isSystemApp = isSystem,
                preferredRegion = trackedApps.preferredRegion(name),
            )
        }.sortedBy { it.label.lowercase() }
    }

    fun openApp(packageName: String): Boolean = runCatching {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}

class CrossRegionUpdateChecker(
    private val client: DualRegionClient,
) {
    fun scanUpdates(
        installedApps: List<InstalledAppInfo>,
        device: PicoDevice,
        activeRegion: StoreRegion,
        cnAuth: PicoAuth?,
        globalAuth: PicoAuth?,
        useGlobalWebMirror: Boolean = true,
        trackedApps: TrackedAppsStore? = null,
        onProgress: (checked: Int, total: Int) -> Unit = { _, _ -> },
    ): UpdateScanSummary {
        if (installedApps.isEmpty()) {
            return UpdateScanSummary(0, emptyList(), emptyList(), emptyList())
        }
        val cnConfig = StoreConfig.forRegion(StoreRegion.CN, device)
        val globalConfig = StoreConfig.forRegion(StoreRegion.GLOBAL, device)
        val pool = Executors.newFixedThreadPool(minOf(8, installedApps.size * 2))
        val cn = RegionLookup(cnConfig, cnAuth)
        val global = RegionLookup(globalConfig, globalAuth)
        val mirror by lazy { runCatching { client.webMirrorCatalogByPackage(globalConfig, 4_000) }.getOrNull() }
        val searchBudget = AtomicInteger(8)
        val searchFailures = AtomicInteger()
        val completed = AtomicInteger()
        fun lookup(app: InstalledAppInfo, region: RegionLookup) = CompletableFuture.supplyAsync({
            val direct = region.lookup(app.packageName)
            if (region !== global || !useGlobalWebMirror || direct.item != null || direct.excluded) return@supplyAsync direct
            val catalog = mirror
            val match = catalog?.get(app.packageName)
            if (match != null) return@supplyAsync Lookup(match, direct.failed)
            if (app.isSystemApp || app.label.isBlank() || app.label == app.packageName ||
                searchFailures.get() >= 2 || searchBudget.getAndDecrement() <= 0) return@supplyAsync direct
            val found = runCatching {
                val name = trackedApps?.trackedTarget(app.packageName)?.name?.takeIf { it != app.packageName } ?: app.label
                client.mirrorSearch(name.trim().take(48), globalConfig, timeoutMs = 3_000)
                    .items.firstOrNull { it.packageName == app.packageName }
            }.onFailure { searchFailures.incrementAndGet() }.getOrNull()
            if (found != null) Lookup(found.asPublicItem(globalConfig), direct.failed) else direct
        }, pool)

        try {
            val futures = installedApps.map { app ->
                lookup(app, cn).thenCombine(lookup(app, global)) { china, overseas ->
                    val best = pickBestStoreItem(app.versionCode, app.preferredRegion ?: activeRegion, china.item, overseas.item)
                    val other = if (best?.region == StoreRegion.GLOBAL) china.item else overseas.item
                    val incomplete = china.failed || overseas.failed
                    val candidate = best?.let {
                        AppUpdateCandidate(app, it, it.versionCode > app.versionCode, other, incomplete)
                    }
                    synchronized(completed) { onProgress(completed.incrementAndGet(), installedApps.size) }
                    Triple(app, candidate, incomplete)
                }
            }
            val results = futures.map { it.get() }
            val matched = results.mapNotNull { it.second }.sortedBy { it.remote.name.lowercase() }
            return UpdateScanSummary(
                installedApps.size,
                matched.filter { it.hasUpdate },
                matched.filter { !it.hasUpdate && !it.incomplete },
                results.filter { it.second == null && !it.third }.map { it.first },
                results.filter { it.third && it.second?.hasUpdate != true }.map { it.first },
            )
        } finally {
            pool.shutdownNow()
        }
    }

    private data class Lookup(val item: PublicItem?, val failed: Boolean, val excluded: Boolean = false)

    private inner class RegionLookup(val config: StoreConfig, val auth: PicoAuth?) {
        private val failures = AtomicInteger()

        fun lookup(pkg: String): Lookup {
            if (failures.get() >= 3) return Lookup(null, true)
            return try {
                val item = client.itemByPackageFast(pkg, config, auth?.takeIf { it.hasDirectCredentials }, 3_500)
                failures.set(0)
                Lookup(item, false)
            } catch (error: Exception) {
                if (error is UnlistedItemException || error is UnavailableItemException) {
                    failures.set(0)
                    return Lookup(null, false, excluded = error is UnavailableItemException)
                }
                val code = (error as? StoreApiException)?.errorCode
                if (code == null || code == 429) failures.incrementAndGet()
                Lookup(null, code != 404)
            }
        }
    }

    companion object {
        internal fun pickBestStoreItem(
            installedVersionCode: Long,
            preferredRegion: StoreRegion,
            cnItem: PublicItem?,
            globalItem: PublicItem?,
        ): PublicItem? {
            if (cnItem == null && globalItem == null) return null
            if (cnItem != null && globalItem == null) return cnItem
            if (globalItem != null && cnItem == null) return globalItem
            val cn = cnItem!!
            val gl = globalItem!!
            val cnHasUpdate = cn.versionCode > installedVersionCode
            val glHasUpdate = gl.versionCode > installedVersionCode
            return when {
                cnHasUpdate && !glHasUpdate -> cn
                glHasUpdate && !cnHasUpdate -> gl
                cnHasUpdate && glHasUpdate -> {
                    when {
                        cn.isOwned && !gl.isOwned && !gl.isFree -> cn
                        gl.isOwned && !cn.isOwned && !cn.isFree -> gl
                        cn.isFree && gl.requiresPurchase -> cn
                        gl.isFree && cn.requiresPurchase -> gl
                        preferredRegion == StoreRegion.CN && cn.versionCode >= gl.versionCode -> cn
                        preferredRegion == StoreRegion.GLOBAL && gl.versionCode >= cn.versionCode -> gl
                        cn.versionCode >= gl.versionCode -> cn
                        else -> gl
                    }
                }
                else -> if (preferredRegion == StoreRegion.CN) cn else gl
            }
        }
    }
}
