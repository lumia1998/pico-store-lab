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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import dev.nkanf.picostore.core.data.RegionScanHistory.Route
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

class CrossRegionUpdateChecker @JvmOverloads constructor(
    private val client: DualRegionClient,
    private val scanTimeoutMs: Long = 9_000L,
    private val totalTimeoutMs: Long = 60_000L,
    historyPrefs: android.content.SharedPreferences? = null,
) {
    private val history = RegionScanHistory(historyPrefs)
    internal fun resetHistory() = history.clear()

    private data class Reply(val index: Int, val region: StoreRegion, val lookup: Lookup)

    @JvmOverloads
    fun scanUpdates(
        installedApps: List<InstalledAppInfo>,
        device: PicoDevice,
        activeRegion: StoreRegion,
        cnAuth: PicoAuth?,
        globalAuth: PicoAuth?,
        useGlobalWebMirror: Boolean = true,
        trackedApps: TrackedAppsStore? = null,
        forceRefresh: Boolean = false,
        onBackground: ((UpdateScanSummary) -> Unit)? = null,
        onUpdate: (AppUpdateCandidate) -> Unit = {},
        onProgress: (checked: Int, total: Int) -> Unit = { _, _ -> },
    ): UpdateScanSummary {
        if (installedApps.isEmpty()) {
            return UpdateScanSummary(0, emptyList(), emptyList(), emptyList())
        }
        val cnConfig = StoreConfig.forRegion(StoreRegion.CN, device)
        val globalConfig = StoreConfig.forRegion(StoreRegion.GLOBAL, device)
        val count = installedApps.size
        val start = System.nanoTime()
        val deadline = start + TimeUnit.MILLISECONDS.toNanos(minOf(scanTimeoutMs, totalTimeoutMs))
        val stopAt = start + TimeUnit.MILLISECONDS.toNanos(totalTimeoutMs)
        val pool = Executors.newFixedThreadPool(minOf(8, count * 2))
        val supplements = Executors.newFixedThreadPool(minOf(8, count))
        val replies = LinkedBlockingQueue<Reply>()
        val cn = RegionLookup(cnConfig, cnAuth)
        val global = RegionLookup(globalConfig, globalAuth)
        val china = arrayOfNulls<Lookup>(count)
        val overseas = arrayOfNulls<Lookup>(count)
        val searches = AtomicInteger()
        val searchFailures = AtomicInteger()
        // Only the supplement pool can wait for this single shared request.
        val catalog by lazy {
            runCatching { client.webMirrorCatalogByPackage(globalConfig, 2_500) }.getOrNull()
        }
        fun supplement(app: InstalledAppInfo, direct: Lookup): Lookup {
            catalog?.get(app.packageName)?.let { return Lookup(it, direct.failed) }
            if (app.isSystemApp || app.label.isBlank() || app.label == app.packageName ||
                searchFailures.get() >= 2 || searches.incrementAndGet() > 8) return direct
            val found = runCatching {
                val name = trackedApps?.trackedTarget(app.packageName)?.name?.takeIf { it != app.packageName } ?: app.label
                client.mirrorSearch(name.trim().take(48), globalConfig, timeoutMs = 1_800)
                    .items.firstOrNull { it.packageName == app.packageName }
            }.onFailure { searchFailures.incrementAndGet() }.getOrNull()
            return if (found != null) Lookup(found.asPublicItem(globalConfig), direct.failed) else direct
        }
        fun candidate(index: Int): AppUpdateCandidate? {
            val app = installedApps[index]
            val a = china[index]
            val b = overseas[index]
            val best = pickBestStoreItem(app.versionCode, app.preferredRegion ?: activeRegion, a?.item, b?.item)
                ?: return null
            val other = if (best.region == StoreRegion.GLOBAL) a?.item else b?.item
            return AppUpdateCandidate(app, best, best.versionCode > app.versionCode, other,
                incomplete = a?.failed != false || b?.failed != false)
        }
        val regions = listOf(cn, global)
        fun submit(i: Int, source: RegionLookup, retry: Boolean = false) {
            pool.execute {
                val result = source.lookup(installedApps[i].packageName, retry)
                replies.offer(Reply(i, source.config.region, result.copy(supplemented = retry)))
            }
        }

        var completed = 0
        fun drain(until: Long, pending: Int, foreground: Boolean) {
            var remaining = pending
            while (remaining > 0) {
                val left = until - System.nanoTime()
                if (left <= 0) break
                val reply = replies.poll(left, TimeUnit.NANOSECONDS) ?: break
                val i = reply.index
                val result = reply.lookup
                if (reply.region == StoreRegion.CN) {
                    china[i] = result
                } else if (useGlobalWebMirror && result.item == null && !result.excluded &&
                    !result.supplemented && !result.cached) {
                    supplements.execute {
                        val fallback = supplement(installedApps[i], result)
                        replies.offer(Reply(i, StoreRegion.GLOBAL, fallback.copy(supplemented = true)))
                    }
                    continue
                } else {
                    // A failed retry must not discard an update already found via the mirror.
                    if (!result.failed || overseas[i]?.item == null) overseas[i] = result
                }
                remaining--
                candidate(i)?.takeIf { it.hasUpdate }?.let(onUpdate)
                if (foreground && china[i] != null && overseas[i] != null) onProgress(++completed, count)
            }
        }

        fun summary(): UpdateScanSummary {
            val updates = mutableListOf<AppUpdateCandidate>()
            val current = mutableListOf<AppUpdateCandidate>()
            val unmatched = mutableListOf<InstalledAppInfo>()
            val incomplete = mutableListOf<InstalledAppInfo>()
            installedApps.forEachIndexed { i, app ->
                val match = candidate(i)
                when {
                    match != null && match.hasUpdate -> updates += match
                    china[i]?.failed != false || overseas[i]?.failed != false -> incomplete += app
                    match != null -> current += match
                    else -> unmatched += app
                }
            }
            return UpdateScanSummary(count, updates.sortedBy { it.remote.name.lowercase() },
                current.sortedBy { it.remote.name.lowercase() }, unmatched, incomplete)
        }

        try {
            val scheduled = installedApps.indices.flatMap { i ->
                regions.map { source ->
                    val route = history.route(installedApps[i], device, source.config.region, forceRefresh)
                    Triple(i, source, route)
                }
            }.sortedBy { it.third.ordinal }
            for ((i, source, route) in scheduled) {
                when (route) {
                    Route.UNLISTED, Route.DEFERRED -> replies.offer(
                        Reply(i, source.config.region, Lookup(null, failed = route == Route.DEFERRED, cached = true)),
                    )
                    else -> submit(i, source)
                }
            }
            drain(deadline, count * 2, foreground = true)
            fun lookup(i: Int, source: RegionLookup) = if (source === cn) china[i] else overseas[i]

            if (onBackground != null && System.nanoTime() < stopAt) {
                val pending = scheduled.filter { (i, source) ->
                    val current = lookup(i, source)
                    current == null || current.retryable
                }
                if (pending.isNotEmpty()) {
                    onBackground(summary())
                    // Keep in-flight requests alive. Only completed transient failures need a new request.
                    for ((i, source) in pending) {
                        if (lookup(i, source) != null) submit(i, source, retry = true)
                    }
                    drain(stopAt, pending.size, foreground = false)
                }
            }
            for ((i, source) in scheduled) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val result = lookup(i, source)
                if (result?.cached != true) history.record(installedApps[i], device, source.config.region,
                    found = result?.item != null, failed = result?.failed != false)
            }
            return summary()
        } finally {
            pool.shutdownNow()
            supplements.shutdownNow()
        }
    }

    private data class Lookup(
        val item: PublicItem?, val failed: Boolean,
        val excluded: Boolean = false, val supplemented: Boolean = false,
        val cached: Boolean = false, val retryable: Boolean = false,
    )

    private inner class RegionLookup(val config: StoreConfig, val auth: PicoAuth?) {
        private val directFailures = AtomicInteger()
        private val retryFailures = AtomicInteger()

        fun lookup(pkg: String, retry: Boolean): Lookup {
            val failures = if (retry) retryFailures else directFailures
            if (failures.get() >= 3) return Lookup(null, true, retryable = !retry)
            return try {
                val item = client.itemByPackageFast(pkg, config, auth?.takeIf { it.hasDirectCredentials }, if (retry) 5_000 else 2_500)
                failures.set(0)
                Lookup(item, false)
            } catch (error: Exception) {
                if (error is UnlistedItemException || error is UnavailableItemException) {
                    failures.set(0)
                    return Lookup(null, false, excluded = error is UnavailableItemException)
                }
                val code = (error as? StoreApiException)?.errorCode
                if (code == null || code == 429) failures.incrementAndGet()
                Lookup(null, code != 404, retryable = !retry && (code == null || code == 10000 || code in 500..599))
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
