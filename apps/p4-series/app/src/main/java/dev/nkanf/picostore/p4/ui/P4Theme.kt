package dev.nkanf.picostore.p4.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nkanf.picostore.core.data.InstalledAppInfo
import dev.nkanf.picostore.core.data.StoreImageLoader
import dev.nkanf.picostore.core.sdk.StoreAppSummary
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.sdk.formatPriceDisplay
import dev.nkanf.picostore.core.state.DownloadTaskState
import dev.nkanf.picostore.core.state.StatusBanner
import java.util.Locale

// Minimalist, zero-blur neutral charcoal monochrome palette optimized for PICO 4 / 4 Pro / 4 Ultra.
object P4Palette {
    // Radix Slate Dark 1–6 for surfaces, 11–12 for foregrounds.
    val BgRoot = Color(0xFF111113)
    val BgSidebar = Color(0xFF18191B)
    val BgCard = Color(0xFF212225)
    val BgCardRaised = Color(0xFF272A2D)
    val BgSelected = Color(0xFF2E3135)
    val BorderSubtle = Color(0xFF363A3F)
    val PrimarySurface = Color(0xFFEDEEF0)
    val PrimaryContent = BgRoot
    val StatusOnline = Color(0xFF3DD68C)
    val StatusError = Color(0xFFFF9592)
    val TextPrimary = Color(0xFFEDEEF0)
    val TextSecondary = Color(0xFFB0B4BA)
    val TextMuted = TextSecondary
}

private val P4DarkScheme = darkColorScheme(
    primary = P4Palette.PrimarySurface,
    onPrimary = P4Palette.PrimaryContent,
    secondary = P4Palette.BgCardRaised,
    onSecondary = P4Palette.TextPrimary,
    background = P4Palette.BgRoot,
    onBackground = P4Palette.TextPrimary,
    surface = P4Palette.BgCard,
    onSurface = P4Palette.TextPrimary,
    surfaceVariant = P4Palette.BgCardRaised,
    onSurfaceVariant = P4Palette.TextSecondary,
    outline = P4Palette.BorderSubtle,
    error = P4Palette.StatusError,
    onError = P4Palette.TextPrimary,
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
                fontSize = 16.sp,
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
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = text, color = contentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun P4RegionBadge(region: StoreRegion) {
    P4Badge(
        text = region.shortLabel,
        background = P4Palette.BgCardRaised,
        contentColor = P4Palette.TextSecondary,
    )
}

@Composable
fun P4CompactInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(P4Palette.BgRoot)
            .border(
                width = 1.dp,
                color = if (focused) P4Palette.TextSecondary else P4Palette.BorderSubtle,
                shape = shape,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = P4Palette.TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                color = P4Palette.TextPrimary,
                fontSize = 12.sp,
            ),
            cursorBrush = SolidColor(P4Palette.TextPrimary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
        )
    }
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
        border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                P4RemoteImage(
                    url = app.displayImageUrl,
                    fallbackUrl = app.coverUrl,
                    fallbackText = app.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(58.dp),
                    cornerRadius = 13.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = app.name,
                        color = P4Palette.TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = app.publisher.ifBlank { app.genres.ifBlank { app.packageName } },
                        color = P4Palette.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatPriceDisplay(app.price, app.currency),
                            color = P4Palette.TextPrimary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (app.score != null) {
                            Text(
                                text = "  ★ ${String.format(Locale.US, "%.1f", app.score)}",
                                color = P4Palette.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        ),
                        contentDescription = if (isFavorite) "取消收藏" else "收藏应用",
                        tint = if (isFavorite) P4Palette.TextPrimary else P4Palette.TextMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Text(
                text = app.summary.ifBlank { " " },
                color = P4Palette.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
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
                    if (showRegionBadge) P4RegionBadge(app.region)
                    when {
                        hasUpdate -> P4Badge("有更新", P4Palette.BgSelected, P4Palette.TextPrimary)
                        installed != null -> P4Badge("已安装", P4Palette.BgCardRaised, P4Palette.TextSecondary)
                        else -> Text(
                            text = if (app.appVersion.isNotBlank()) "v${app.appVersion}" else app.region.shortLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = P4Palette.TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                }

                Button(
                    onClick = onDownload,
                    enabled = !isDownloading,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = P4Palette.BgCardRaised,
                        contentColor = P4Palette.TextPrimary,
                    ),
                ) {
                    Text(
                        text = when {
                            isDownloading -> "下载中..."
                            hasUpdate -> "更新"
                            else -> "下载"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun P4DownloadFooter(task: DownloadTaskState, onCancel: () -> Unit = {}) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = P4Palette.BgCardRaised,
        border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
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
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${task.region.shortLabel}  ${task.appName}",
                        color = P4Palette.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = task.phaseLabel,
                        color = P4Palette.TextSecondary,
                        fontSize = 12.sp,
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
                            append("${formatMb(task.receivedBytes)} / ${formatMb(totalBytes)}")
                        } else if (task.receivedBytes > 0L) {
                            append(formatMb(task.receivedBytes))
                        }
                        if (speedText.isNotEmpty()) {
                            if (isNotEmpty()) append("  ")
                            append(speedText)
                        }
                    }
                    if (sizeText.isNotEmpty()) {
                        Text(text = sizeText, color = P4Palette.TextPrimary, fontSize = 12.sp, maxLines = 1)
                    }
                    Button(
                        onClick = onCancel,
                        enabled = task.cancellable,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(30.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = P4Palette.BgCard,
                            contentColor = P4Palette.TextPrimary,
                        ),
                    ) {
                        Text("取消", fontSize = 12.sp)
                    }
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
                    color = P4Palette.PrimarySurface,
                    trackColor = P4Palette.BgRoot,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = P4Palette.PrimarySurface,
                    trackColor = P4Palette.BgRoot,
                )
            }
        }
    }
}

@Composable
fun P4StatusBanner(banner: StatusBanner, onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = P4Palette.BgCardRaised,
        border = BorderStroke(
            1.dp,
            if (banner.isError) P4Palette.StatusError.copy(alpha = 0.45f) else P4Palette.BorderSubtle,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = banner.message,
                color = if (banner.isError) P4Palette.StatusError else P4Palette.TextPrimary,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(30.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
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

fun formatTransferSpeed(bytesPerSec: Long): String = when {
    bytesPerSec >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec.toDouble() / (1024.0 * 1024.0))
    bytesPerSec >= 1024L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec.toDouble() / 1024.0)
    else -> ""
}
