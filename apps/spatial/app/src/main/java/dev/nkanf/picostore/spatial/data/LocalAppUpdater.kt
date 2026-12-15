package dev.nkanf.picostore.spatial.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import dev.nkanf.picostore.spatial.sdk.DualRegionClient
import dev.nkanf.picostore.spatial.sdk.PicoAuth
import dev.nkanf.picostore.spatial.sdk.PicoDevice
import dev.nkanf.picostore.spatial.sdk.PublicItem
import dev.nkanf.picostore.spatial.sdk.StoreConfig
import dev.nkanf.picostore.spatial.sdk.StoreRegion
import dev.nkanf.picostore.spatial.sdk.StoreTarget
import org.json.JSONObject
import java.util.concurrent.Callable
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
) {
    val region: StoreRegion get() = remote.region
}

data class UpdateScanSummary(
    val totalScanned: Int,
    val updates: List<AppUpdateCandidate>,
    val upToDate: List<AppUpdateCandidate>,
    val unmatchedInstalled: List<InstalledAppInfo>,
)

class TrackedAppsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("spatial_tracked_apps", Context.MODE_PRIVATE)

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

    fun readInstalled(packageName: String): InstalledAppInfo? = runCatching {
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
    }.getOrNull()

    fun scanCandidateApps(extraKnownPackages: Set<String> = emptySet()): List<InstalledAppInfo> {
        val pm = context.packageManager
        val tracked = trackedApps.allTrackedPackages()
        val selfPkg = context.packageName
        val packages = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
        return packages.mapNotNull { pkg ->
            val name = pkg.packageName
            if (name == selfPkg || name == "android") return@mapNotNull null
            if (excludedPrefixes.any { name.startsWith(it) }) return@mapNotNull null
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val explicitlyTracked = name in tracked || name in extraKnownPackages
            val hasLauncher = pm.getLaunchIntentForPackage(name) != null
            // Include all user-installed apps, tracked/catalog apps, and user-launchable updated system apps.
            if (isSystem && !explicitlyTracked && !(isUpdatedSystem && hasLauncher)) return@mapNotNull null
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
        // Fetch the full Global catalog once (~900+ apps in 1 cached request) so geo-blocked overseas
        // apps (e.g. Reality series, Epic Roller Coasters VR) match locally on China IPs without per-app spam.
        val globalMirrorCatalog: Map<String, PublicItem> = if (useGlobalWebMirror) {
            runCatching { client.webMirrorCatalogByPackage(globalConfig, timeoutMs = 8_000) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        val poolSize = minOf(8, installedApps.size).coerceAtLeast(1)
        val pool = Executors.newFixedThreadPool(poolSize)
        val globalDirectTransportFailures = AtomicInteger(0)
        val cnDirectTransportFailures = AtomicInteger(0)
        try {
            val total = installedApps.size
            var completed = 0
            val lock = Any()
            val futures = installedApps.map { app ->
                pool.submit(
                    Callable {
                        val match = lookupBestMatch(
                            app = app,
                            cnConfig = cnConfig,
                            globalConfig = globalConfig,
                            activeRegion = activeRegion,
                            cnAuth = cnAuth,
                            globalAuth = globalAuth,
                            useGlobalWebMirror = useGlobalWebMirror,
                            globalMirrorCatalog = globalMirrorCatalog,
                            trackedApps = trackedApps,
                            cnDirectTransportFailures = cnDirectTransportFailures,
                            globalDirectTransportFailures = globalDirectTransportFailures,
                        )
                        synchronized(lock) {
                            completed++
                            onProgress(completed, total)
                        }
                        app to match
                    },
                )
            }
            val updates = mutableListOf<AppUpdateCandidate>()
            val upToDate = mutableListOf<AppUpdateCandidate>()
            val unmatched = mutableListOf<InstalledAppInfo>()
            for (future in futures) {
                val (app, match) = future.get()
                if (match == null) {
                    unmatched += app
                } else if (match.hasUpdate) {
                    updates += match
                } else {
                    upToDate += match
                }
            }
            return UpdateScanSummary(
                totalScanned = total,
                updates = updates.sortedBy { it.remote.name.lowercase() },
                upToDate = upToDate.sortedBy { it.remote.name.lowercase() },
                unmatchedInstalled = unmatched,
            )
        } finally {
            pool.shutdownNow()
        }
    }

    private fun lookupBestMatch(
        app: InstalledAppInfo,
        cnConfig: StoreConfig,
        globalConfig: StoreConfig,
        activeRegion: StoreRegion,
        cnAuth: PicoAuth?,
        globalAuth: PicoAuth?,
        useGlobalWebMirror: Boolean,
        globalMirrorCatalog: Map<String, PublicItem>,
        trackedApps: TrackedAppsStore?,
        cnDirectTransportFailures: AtomicInteger,
        globalDirectTransportFailures: AtomicInteger,
    ): AppUpdateCandidate? {
        val cnItem = if (cnDirectTransportFailures.get() < 3) {
            val result = runCatching { client.itemByPackageFast(app.packageName, cnConfig, cnAuth, timeoutMs = 4_500) }
            val err = result.exceptionOrNull()
            if (err != null && (err as? dev.nkanf.picostore.spatial.sdk.StoreApiException)?.errorCode == null) {
                cnDirectTransportFailures.incrementAndGet()
            } else if (err == null) {
                cnDirectTransportFailures.set(0)
            }
            result.getOrNull()
        } else {
            null
        }

        var globalItem: PublicItem? = if (useGlobalWebMirror) globalMirrorCatalog[app.packageName] else null
        if (globalItem == null && globalDirectTransportFailures.get() < 2) {
            val result = runCatching { client.itemByPackageFast(app.packageName, globalConfig, globalAuth, timeoutMs = 4_500) }
            val err = result.exceptionOrNull()
            if (err != null && (err as? dev.nkanf.picostore.spatial.sdk.StoreApiException)?.errorCode == null) {
                globalDirectTransportFailures.incrementAndGet()
            } else if (err == null) {
                globalDirectTransportFailures.set(0)
            }
            globalItem = result.getOrNull()
        }
        if (globalItem == null && useGlobalWebMirror) {
            // Tier 2: Tracked app with known itemId -> lightweight /api/item mirror lookup.
            val trackedTarget = trackedApps?.trackedTarget(app.packageName)
            if (trackedTarget != null) {
                globalItem = runCatching {
                    client.item(trackedTarget, globalConfig, globalAuth, useGlobalWebMirror = true)
                }.getOrNull()
            }
            // Tier 3: Still-unmatched user app -> exact packageName match via Global mirror search by label.
            if (globalItem == null && cnItem == null && !app.isSystemApp &&
                app.label.isNotBlank() && app.label != app.packageName
            ) {
                val query = app.label.trim().take(48)
                val exactMatch = runCatching {
                    client.search(query, globalConfig, nextId = 1, useGlobalWebMirror = true)
                        .items
                        .firstOrNull { it.packageName == app.packageName && it.versionCode > 0L }
                }.getOrNull()
                if (exactMatch != null) {
                    trackedApps?.remember(exactMatch.target, StoreRegion.GLOBAL)
                    globalItem = PublicItem(
                        itemId = exactMatch.itemId,
                        packageName = exactMatch.packageName,
                        name = exactMatch.name,
                        versionCode = exactMatch.versionCode,
                        price = exactMatch.price,
                        officialUrl = "${globalConfig.webStoreHost.trimEnd('/')}/${globalConfig.webRegion}/detail/1/${exactMatch.itemId}",
                        region = StoreRegion.GLOBAL,
                        iconUrl = exactMatch.iconUrl,
                        coverUrl = exactMatch.coverUrl,
                        summary = exactMatch.summary,
                        publisher = exactMatch.publisher,
                        genres = exactMatch.genres,
                        appVersion = exactMatch.appVersion,
                        currency = exactMatch.currency,
                        score = exactMatch.score,
                        entitlementStatus = null,
                        offerExists = true,
                    )
                }
            }
        }
        val chosen = pickBestStoreItem(
            installedVersionCode = app.versionCode,
            preferredRegion = app.preferredRegion ?: activeRegion,
            cnItem = cnItem,
            globalItem = globalItem,
        ) ?: return null
        return AppUpdateCandidate(
            installed = app,
            remote = chosen,
            hasUpdate = chosen.versionCode > app.versionCode,
        )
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
