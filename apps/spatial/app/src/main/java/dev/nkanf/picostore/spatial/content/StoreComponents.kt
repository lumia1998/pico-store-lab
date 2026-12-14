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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Chip
import com.pico.spatial.ui.design.ChipsDefaults
import com.pico.spatial.ui.design.LinearProgressDefaults
import com.pico.spatial.ui.design.LinearProgressIndicator
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import dev.nkanf.picostore.spatial.data.InstalledAppInfo
import dev.nkanf.picostore.spatial.data.StoreImageLoader
import dev.nkanf.picostore.spatial.sdk.StoreAppSummary
import dev.nkanf.picostore.spatial.sdk.StoreRegion
import dev.nkanf.picostore.spatial.sdk.formatPriceDisplay
import dev.nkanf.picostore.spatial.state.DownloadTaskState
import dev.nkanf.picostore.spatial.state.StatusBanner
import java.util.Locale

@Composable
fun StoreRemoteImage(
    url: String?,
    fallbackText: String,
    imageLoader: StoreImageLoader,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    contentScale: ContentScale = ContentScale.Crop,
) {
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(imageLoader.cached(url)) }
    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            bitmap = null
        } else {
            imageLoader.load(url) { loaded -> bitmap = loaded }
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
        colors = ChipsDefaults.chipColors(
            backgroundColor = if (region == StoreRegion.CN) {
                PicoTheme.colorScheme.interaction
            } else {
                PicoTheme.colorScheme.fillSecondary
            },
            contentColor = PicoTheme.colorScheme.labelPrimary,
        ),
    )
}

@Composable
fun AppGridCard(
    app: StoreAppSummary,
    installed: InstalledAppInfo?,
    isFavorite: Boolean,
    imageLoader: StoreImageLoader,
    showRegionBadge: Boolean = false,
    onOpen: () -> Unit,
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
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StoreRemoteImage(
                url = app.displayImageUrl,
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
                        color = if (app.isFree) PicoTheme.colorScheme.interaction else PicoTheme.colorScheme.labelPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (app.score != null) {
                        Text(
                            text = "· ★ ${String.format(Locale.US, "%.1f", app.score)}",
                            style = PicoTheme.typography.labelSmall,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    }
                }
            }
        }

        if (app.summary.isNotBlank()) {
            Text(
                text = app.summary,
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showRegionBadge) {
                    RegionTagChip(app.region)
                }
                when {
                    hasUpdate -> Chip(
                        label = { Text("有更新") },
                        onClick = null,
                        colors = ChipsDefaults.chipColors(
                            backgroundColor = PicoTheme.colorScheme.alert,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    )
                    installed != null -> Chip(
                        label = { Text("已安装") },
                        onClick = null,
                        colors = ChipsDefaults.chipColors(
                            backgroundColor = PicoTheme.colorScheme.passable,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    )
                    else -> Text(
                        text = if (app.appVersion.isNotBlank()) "v${app.appVersion}" else app.region.shortLabel,
                        style = PicoTheme.typography.labelSmall,
                        color = PicoTheme.colorScheme.labelTertiary,
                    )
                }
            }

            Button(
                onClick = onToggleFavorite,
                size = ButtonDefaults.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isFavorite) PicoTheme.colorScheme.interaction else PicoTheme.colorScheme.fillSecondary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) {
                Text(if (isFavorite) "已收藏" else "收藏")
            }
        }
    }
}

@Composable
fun DownloadProgressFooter(task: DownloadTaskState) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${task.region.shortLabel} · ${task.appName}",
                    style = PicoTheme.typography.titleSmall,
                    color = PicoTheme.colorScheme.labelPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = task.phaseLabel,
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
            }
            val sizeText = if (task.totalBytes != null && task.totalBytes > 0L) {
                "${formatMegabytes(task.receivedBytes)} / ${formatMegabytes(task.totalBytes)}"
            } else if (task.receivedBytes > 0L) {
                formatMegabytes(task.receivedBytes)
            } else {
                ""
            }
            if (sizeText.isNotEmpty()) {
                Text(
                    text = sizeText,
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelPrimary,
                )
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
            .background(
                if (banner.isError) PicoTheme.colorScheme.error else PicoTheme.colorScheme.fillSecondary,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = banner.message,
            style = PicoTheme.typography.bodyMedium,
            color = PicoTheme.colorScheme.labelPrimary,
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
