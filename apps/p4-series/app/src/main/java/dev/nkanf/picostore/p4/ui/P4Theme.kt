package dev.nkanf.picostore.p4.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.res.painterResource
import dev.nkanf.picostore.p4.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nkanf.picostore.p4.data.InstalledAppInfo
import dev.nkanf.picostore.p4.data.StoreImageLoader
import dev.nkanf.picostore.p4.sdk.StoreAppSummary
import dev.nkanf.picostore.p4.sdk.StoreRegion
import dev.nkanf.picostore.p4.sdk.formatPriceDisplay
import dev.nkanf.picostore.p4.state.DownloadTaskState
import dev.nkanf.picostore.p4.state.StatusBanner
import java.util.Locale

// Lightweight, zero-blur high-contrast Midnight VR palette optimized for PICO 4 / 4 Pro / 4 Ultra.
object P4Palette {
    val BgRoot = Color(0xFF0E1218)
    val BgSidebar = Color(0xFF141A23)
    val BgCard = Color(0xFF1B2330)
    val BgCardRaised = Color(0xFF232E3F)
    val BorderSubtle = Color(0xFF2B384C)
    val AccentBlue = Color(0xFF3B82F6)
    val AccentBlueSoft = Color(0xFF1E3A5F)
    val AccentGreen = Color(0xFF10B981)
    val AccentAmber = Color(0xFFF59E0B)
    val AccentRed = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF3F6FB)
    val TextSecondary = Color(0xFF9FB0C7)
    val TextMuted = Color(0xFF6E8099)
}

private val P4DarkScheme = darkColorScheme(
    primary = P4Palette.AccentBlue,
    onPrimary = Color.White,
    secondary = P4Palette.AccentGreen,
    onSecondary = Color(0xFF052016),
    background = P4Palette.BgRoot,
    onBackground = P4Palette.TextPrimary,
    surface = P4Palette.BgCard,
    onSurface = P4Palette.TextPrimary,
    surfaceVariant = P4Palette.BgCardRaised,
    onSurfaceVariant = P4Palette.TextSecondary,
    outline = P4Palette.BorderSubtle,
    error = P4Palette.AccentRed,
    onError = Color.White,
)

@Composable
fun P4VrTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = P4DarkScheme, content = content)
}

@Composable
fun P4RemoteImage(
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
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(P4Palette.BgCardRaised),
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
                color = P4Palette.TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        }
    }
}

@Composable
fun P4Badge(text: String, background: Color, contentColor: Color = Color.White) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(text = text, color = contentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun P4RegionBadge(region: StoreRegion) {
    P4Badge(
        text = region.shortLabel,
        background = if (region == StoreRegion.CN) P4Palette.AccentBlue else Color(0xFF4F46E5),
    )
}

@Composable
fun P4AppCard(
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
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                P4RemoteImage(
                    url = app.displayImageUrl,
                    fallbackUrl = app.coverUrl,
                    fallbackText = app.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(64.dp),
                    cornerRadius = 14.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = app.name,
                        color = P4Palette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = app.publisher.ifBlank { app.genres.ifBlank { app.packageName } },
                        color = P4Palette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatPriceDisplay(app.price, app.currency),
                            color = if (app.isFree) P4Palette.AccentGreen else P4Palette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (app.score != null) {
                            Text(
                                text = "· ★ ${String.format(Locale.US, "%.1f", app.score)}",
                                color = P4Palette.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        ),
                        contentDescription = if (isFavorite) "取消收藏" else "收藏应用",
                        tint = if (isFavorite) P4Palette.AccentAmber else P4Palette.TextMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (app.summary.isNotBlank()) {
                Text(
                    text = app.summary,
                    color = P4Palette.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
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
                    if (showRegionBadge) P4RegionBadge(app.region)
                    when {
                        hasUpdate -> P4Badge("有更新", P4Palette.AccentAmber, Color(0xFF1F1300))
                        installed != null -> P4Badge("已安装", P4Palette.AccentGreen, Color(0xFF042015))
                        else -> Text(
                            text = if (app.appVersion.isNotBlank()) "v${app.appVersion}" else app.region.shortLabel,
                            color = P4Palette.TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                }

                Button(
                    onClick = onDownload,
                    enabled = !isDownloading,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasUpdate) P4Palette.AccentAmber else P4Palette.BgCardRaised,
                        contentColor = if (hasUpdate) Color(0xFF1F1300) else P4Palette.TextPrimary,
                    ),
                ) {
                    Text(
                        text = when {
                            isDownloading -> "下载中..."
                            hasUpdate -> "更新"
                            else -> "下载"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun P4DownloadFooter(task: DownloadTaskState) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = P4Palette.BgCardRaised,
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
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
                        color = P4Palette.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Text(text = task.phaseLabel, color = P4Palette.TextSecondary, fontSize = 13.sp)
                }
                val sizeText = if (task.totalBytes != null && task.totalBytes > 0L) {
                    "${formatMb(task.receivedBytes)} / ${formatMb(task.totalBytes)}"
                } else if (task.receivedBytes > 0L) {
                    formatMb(task.receivedBytes)
                } else {
                    ""
                }
                if (sizeText.isNotEmpty()) {
                    Text(text = sizeText, color = P4Palette.TextPrimary, fontSize = 13.sp)
                }
            }
            val fraction = task.fraction
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = P4Palette.AccentBlue,
                    trackColor = P4Palette.BgRoot,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = P4Palette.AccentBlue,
                    trackColor = P4Palette.BgRoot,
                )
            }
        }
    }
}

@Composable
fun P4StatusBanner(banner: StatusBanner, onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (banner.isError) Color(0xFF4A181F) else P4Palette.BgCardRaised,
        border = BorderStroke(1.dp, if (banner.isError) P4Palette.AccentRed else P4Palette.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = banner.message,
                color = P4Palette.TextPrimary,
                fontSize = 13.5.sp,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = P4Palette.BgCard,
                    contentColor = P4Palette.TextPrimary,
                ),
            ) {
                Text("知道了", fontSize = 12.sp)
            }
        }
    }
}

fun formatMb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
