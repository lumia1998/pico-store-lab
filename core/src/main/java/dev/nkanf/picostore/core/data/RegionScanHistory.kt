package dev.nkanf.picostore.core.data

import android.content.SharedPreferences
import dev.nkanf.picostore.core.sdk.PicoDevice
import dev.nkanf.picostore.core.sdk.StoreRegion

/** Scheduling hints only. Never persist a user's credentials, ownership or remote version as current. */
internal class RegionScanHistory(
    private val prefs: SharedPreferences? = null,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Route { PRIORITY, NORMAL, UNLISTED, DEFERRED }

    private val memory = mutableMapOf<String, String>()
    private fun key(app: InstalledAppInfo, device: PicoDevice, region: StoreRegion) =
        "${device.code}:${region.wireName}:${app.packageName}"

    private data class Entry(val version: Long, val checked: Long, val status: Int)

    private fun read(key: String, version: Long): Entry? {
        val values = (prefs?.getString(key, null) ?: memory[key])?.split(':') ?: return null
        if (values.size != 3 || values[0].toLongOrNull() != version) return null
        return Entry(version, values[1].toLongOrNull() ?: return null, values[2].toIntOrNull() ?: return null)
    }

    fun route(app: InstalledAppInfo, device: PicoDevice, region: StoreRegion, force: Boolean): Route {
        val last = read(key(app, device, region), app.versionCode) ?: return Route.NORMAL
        val age = now() - last.checked
        return when {
            last.status == MATCH -> Route.PRIORITY
            force || age < 0 -> Route.NORMAL
            last.status == MISS && age < 30 * 60_000L -> Route.UNLISTED
            last.status >= 2 && age < (15L shl (last.status - 2).coerceAtMost(3)) * 60_000L -> Route.DEFERRED
            else -> Route.NORMAL
        }
    }

    fun record(app: InstalledAppInfo, device: PicoDevice, region: StoreRegion, found: Boolean, failed: Boolean) {
        val key = key(app, device, region)
        val status = when {
            found -> MATCH
            failed -> ((read(key, app.versionCode)?.status ?: 0).coerceIn(0, 4) + 1)
            else -> MISS
        }
        val value = "${app.versionCode}:${now()}:$status"
        if (prefs != null) prefs.edit().putString(key, value).apply() else memory[key] = value
    }

    fun clear() {
        prefs?.edit()?.clear()?.apply()
        memory.clear()
    }

    private companion object {
        const val MATCH = -1
        const val MISS = 0
    }
}
