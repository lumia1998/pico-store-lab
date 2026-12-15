package dev.nkanf.picostore.spatial.content

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Chip
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.LinearProgressDefaults
import com.pico.spatial.ui.design.LinearProgressIndicator
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import dev.nkanf.picostore.spatial.R
import dev.nkanf.picostore.core.data.InstalledAppInfo
import dev.nkanf.picostore.core.data.StoreImageLoader
import dev.nkanf.picostore.core.sdk.StoreAppSummary
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.sdk.formatPriceDisplay
import dev.nkanf.picostore.core.state.DownloadTaskState
import dev.nkanf.picostore.core.state.StatusBanner
import java.util.Locale

@Composable
fun StoreRemoteImage(
    url: String?,
    fallbackText: String,
    imageLoader: StoreImageLoader,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackUrl: String? = null,
    maxDimPx: Int = StoreImageLoader.DEFAULT_THUMB_PX,
) {
    val primary = url?.takeIf { it.isNotBlank() }
    val secondary = fallbackUrl?.takeIf { it.isNotBlank() && it != primary }
    var bitmap by remember(primary, secondary, maxDimPx) {
        mutableStateOf(
            imageLoader.cached(primary, maxDimPx) ?: imageLoader.cached(secondary, maxDimPx),
        )
    }
    LaunchedEffect(primary, secondary, maxDimPx) {
        if (primary == null && secondary == null) {
            bitmap = null
            return@LaunchedEffect
        }
        val first = primary ?: secondary
        imageLoader.load(first, maxDimPx) { loaded ->
            if (loaded != null) {
                bitmap = loaded
            } else if (primary != null && secondary != null) {
                imageLoader.load(secondary, maxDimPx) { fb -> bitmap = fb }
            } else {
                bitmap = null
            }
        }
    }
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(PicoTheme.colorScheme.fillSecondary),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = fallbackText,
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale,
            )
        } else {
            Text(
                text = fallbackText.trim().take(2).uppercase(Locale.ROOT),
                style = PicoTheme.typography.titleMedium,
                color = PicoTheme.colorScheme.labelSecondary,
            )
        }
    }
}

@Composable
fun RegionTagChip(region: StoreRegion) {
    Chip(
        label = { Text(region.shortLabel) },
        onClick = null,
    )
}

@Composable
fun AppGridCard(
    app: StoreAppSummary,
    installed: InstalledAppInfo?,
    isFavorite: Boolean,
    imageLoader: StoreImageLoader,
    showRegionBadge: Boolean = false,
    isDownloading: Boolean = false,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val hasUpdate = installed != null && app.versionCode > 0L && app.versionCode > installed.versionCode
    val cardShape = RoundedCornerShape(18.dp)
    // Shape & fill -> spatialHoverEffect -> clickable order per SpatialUI guidelines.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(PicoTheme.colorScheme.fillTertiary)
            .spatialHoverEffect(style = SpatialHoverStyle.Default)
            .clickable(onClick = onOpen)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            StoreRemoteImage(
                url = app.displayImageUrl,
                fallbackUrl = app.coverUrl,
                fallbackText = app.name,
                imageLoader = imageLoader,
                modifier = Modifier.size(64.dp),
                cornerRadius = 14.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = app.name,
                    style = PicoTheme.typography.titleSmall,
                    color = PicoTheme.colorScheme.labelPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.publisher.ifBlank { app.genres.ifBlank { app.packageName } },
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatPriceDisplay(app.price, app.currency),
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (app.score != null) {
                        Text(
                            text = "  ★ ${String.format(Locale.US, "%.1f", app.score)}",
                            style = PicoTheme.typography.labelSmall,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .spatialHoverEffect(style = SpatialHoverStyle.Default)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (isFavorite) "取消收藏" else "收藏应用",
                        onClick = onToggleFavorite,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        if (isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                    ),
                    contentDescription = if (isFavorite) "取消收藏" else "收藏应用",
                    tint = if (isFavorite) PicoTheme.colorScheme.labelPrimary else PicoTheme.colorScheme.labelTertiary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Text(
            text = app.summary.ifBlank { " " },
            style = PicoTheme.typography.bodySmall,
            color = PicoTheme.colorScheme.labelSecondary,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showRegionBadge) {
                    RegionTagChip(app.region)
                }
                when {
                    hasUpdate -> Chip(
                        label = { Text("有更新") },
                        onClick = null,
                    )
                    installed != null -> Chip(
                        label = { Text("已安装") },
                        onClick = null,
                    )
                    else -> Text(
                        text = if (app.appVersion.isNotBlank()) "v${app.appVersion}" else app.region.shortLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = PicoTheme.typography.labelSmall,
                        color = PicoTheme.colorScheme.labelTertiary,
                    )
                }
            }

            Button(
                onClick = onDownload,
                enabled = !isDownloading,
                size = ButtonDefaults.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillSecondary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) {
                Text(
                    when {
                        isDownloading -> "下载中..."
                        hasUpdate -> "更新"
                        else -> "下载"
                    },
                )
            }
        }
    }
}

@Composable
fun DownloadProgressFooter(task: DownloadTaskState, onCancel: () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(PicoTheme.colorScheme.fillSecondary)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${task.region.shortLabel}  ${task.appName}",
                    style = PicoTheme.typography.titleSmall,
                    color = PicoTheme.colorScheme.labelPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = task.phaseLabel,
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val speedText = formatTransferSpeed(task.speedBytesPerSec)
                val totalBytes = task.totalBytes
                val sizeText = buildString {
                    if (totalBytes != null && totalBytes > 0L) {
                        append("${formatMegabytes(task.receivedBytes)} / ${formatMegabytes(totalBytes)}")
                    } else if (task.receivedBytes > 0L) {
                        append(formatMegabytes(task.receivedBytes))
                    }
                    if (speedText.isNotEmpty()) {
                        if (isNotEmpty()) append("  ")
                        append(speedText)
                    }
                }
                if (sizeText.isNotEmpty()) {
                    Text(
                        text = sizeText,
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                }
                if (task.cancellable) Button(
                    onClick = onCancel,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillTertiary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text("取消")
                }
            }
        }
        val fraction = task.fraction
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                height = LinearProgressDefaults.Regular,
            )
        } else {
            LinearProgressIndicator(
                progress = { 0.35f },
                modifier = Modifier.fillMaxWidth(),
                height = LinearProgressDefaults.Regular,
            )
        }
    }
}

@Composable
fun StatusNotificationBar(banner: StatusBanner, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(PicoTheme.colorScheme.fillSecondary)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = banner.message,
            style = PicoTheme.typography.bodyMedium,
            color = if (banner.isError) PicoTheme.colorScheme.error else PicoTheme.colorScheme.labelPrimary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Button(
            onClick = onDismiss,
            size = ButtonDefaults.Small,
            colors = ButtonDefaults.buttonColors(
                containerColor = PicoTheme.colorScheme.fillTertiary,
                contentColor = PicoTheme.colorScheme.labelPrimary,
            ),
        ) {
            Text("知道了")
        }
    }
}

fun formatMegabytes(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))

fun formatTransferSpeed(bytesPerSec: Long): String = when {
    bytesPerSec >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec.toDouble() / (1024.0 * 1024.0))
    bytesPerSec >= 1024L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec.toDouble() / 1024.0)
    else -> ""
}
