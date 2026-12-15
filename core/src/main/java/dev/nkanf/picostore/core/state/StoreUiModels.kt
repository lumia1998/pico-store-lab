package dev.nkanf.picostore.core.state

import dev.nkanf.picostore.core.sdk.PublicItem
import dev.nkanf.picostore.core.sdk.StoreRegion
import java.io.File

data class StoreEditionConfig(
    val prefsName: String,
    val trackedAppsPrefsName: String,
    val editionKey: String,
    val assetPrefix: String,
    val editionLabel: String,
    val versionName: String,
    val versionCode: Int,
)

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
    val cancellable: Boolean = true,
) {
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0L }?.let { (receivedBytes.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
}

internal class TransferSpeedMeter {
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
    val versionCode: Long,
    val region: StoreRegion,
    val itemId: String,
    val detailMessage: String = "",
    val waitingUninstallResume: Boolean = false,
)

data class RegionRestrictedPrompt(
    val item: PublicItem,
    val message: String,
    val errorCode: Int? = 110004,
    val needsCfSession: Boolean = false,
)
