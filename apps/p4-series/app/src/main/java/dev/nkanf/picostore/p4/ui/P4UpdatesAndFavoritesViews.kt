package dev.nkanf.picostore.p4.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.nkanf.picostore.p4.R
import dev.nkanf.picostore.core.data.AppUpdateCandidate
import dev.nkanf.picostore.core.data.SignedInAccount
import dev.nkanf.picostore.core.data.StoreImageLoader
import dev.nkanf.picostore.core.data.UpdateMirrorMode
import dev.nkanf.picostore.core.sdk.PicoDevice
import dev.nkanf.picostore.core.sdk.PublicItem
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.sdk.formatPriceDisplay
import dev.nkanf.picostore.core.state.NavDestination
import dev.nkanf.picostore.core.state.PendingConflictInstall
import dev.nkanf.picostore.core.state.PriceFilter
import dev.nkanf.picostore.core.state.RegionRestrictedPrompt
import dev.nkanf.picostore.core.state.SpatialStoreController
import java.util.Locale


@Composable
internal fun P4UpdatesView(controller: SpatialStoreController) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("应用更新", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (controller.backgroundChecking) Text("正在后台补查", color = P4Palette.TextSecondary, fontSize = 12.sp)
            }
            val cacheMb = String.format(Locale.US, "%.1f MB", controller.cacheSizeBytes / (1024.0 * 1024.0))
            OutlinedButton(
                onClick = { controller.clearAppCaches(apksOnly = true) },
                enabled = controller.canClearCaches,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(44.dp),
            ) { Text("清理安装包", fontSize = 12.sp) }
            OutlinedButton(
                onClick = { controller.clearAppCaches() },
                enabled = controller.canClearCaches,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Text("清理缓存 ($cacheMb)", maxLines = 1, fontSize = 12.sp)
            }
            Button(
                onClick = { controller.scanLocalAndCheckUpdates() },
                enabled = !controller.checkingUpdates && !controller.backgroundChecking,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(44.dp),
            ) {
                val progress = controller.updateScanProgress
                Text(if (progress != null && progress.second > 0) "检测中 ${progress.first}/${progress.second}"
                    else if (controller.checkingUpdates) "检测中" else "扫描更新", maxLines = 1)
            }
        }
        HorizontalDivider(color = P4Palette.BorderSubtle)

        if (controller.checkingUpdates && !controller.hasScannedUpdates && controller.availableUpdates.isEmpty()) {
            val progress = controller.updateScanProgress
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = P4Palette.TextSecondary)
                    Text(
                        text = if (progress != null && progress.second > 0) {
                            "正在跨区比对版本：${progress.first} / ${progress.second}..."
                        } else {
                            "正在扫描本机已安装应用..."
                        },
                        color = P4Palette.TextPrimary,
                    )
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (controller.supportsGitHubUpdates) {
                item { P4ClientSelfUpdateCard(controller = controller) }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    P4StatCard("发现可更新", "${controller.availableUpdates.size}", controller.availableUpdates.isNotEmpty(), Modifier.weight(1f))
                    P4StatCard("商店已匹配（最新）", "${controller.upToDateApps.size}", false, Modifier.weight(1f))
                    P4StatCard("其他本机应用", "${controller.unmatchedInstalledApps.size}", false, Modifier.weight(1f))
                }
            }

            if (controller.availableUpdates.isNotEmpty()) {
                item {
                    Text("有新版本可更新（${controller.availableUpdates.size}）", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                items(controller.availableUpdates, key = { it.installed.packageName }) { candidate ->
                    P4UpdateRow(candidate = candidate, controller = controller, isUpdate = true)
                }
            } else if (controller.hasScannedUpdates && controller.incompleteApps.isEmpty() && controller.upToDateApps.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = P4Palette.BgCard,
                        border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("所有已匹配商店的本地应用均为最新版本", color = P4Palette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("更新检测会自动同时查询中国区与全球区商店，并标注对应区域。", color = P4Palette.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (controller.incompleteApps.isNotEmpty()) {
                item {
                    Text("双区检测未完成（${controller.incompleteApps.size}）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(controller.incompleteApps.joinToString("、") { it.label }, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = P4Palette.TextSecondary)
                }
            }
            if (controller.upToDateApps.isNotEmpty()) {
                item { Text("已是最新（${controller.upToDateApps.size}）", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                items(controller.upToDateApps, key = { "ok:${it.installed.packageName}" }) { candidate ->
                    P4UpdateRow(candidate = candidate, controller = controller, isUpdate = false)
                }
            }

            if (controller.unmatchedInstalledApps.isNotEmpty()) {
                item { Text("其他已安装本地应用（${controller.unmatchedInstalledApps.size}）", color = P4Palette.TextSecondary, fontSize = 14.sp) }
                items(controller.unmatchedInstalledApps, key = { "raw:${it.packageName}" }) { app ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = P4Palette.BgCard,
                        border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, color = P4Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("${app.packageName}  v${app.versionName} (${app.versionCode})", color = P4Palette.TextSecondary, fontSize = 12.sp)
                            }
                            OutlinedButton(onClick = { controller.openInstalledApp(app.packageName) }, shape = RoundedCornerShape(10.dp)) {
                                Text("打开")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun P4ClientSelfUpdateCard(controller: SpatialStoreController) {
    val check = controller.selfUpdateResult
    val hasUpdate = check?.hasUpdate == true
    val latest = check?.latest
    val sizeText = latest?.sizeBytes?.takeIf { it > 0L }?.let { bytes ->
        String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "客户端版本与在线升级  ${controller.appEditionLabel}",
                        color = P4Palette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = when {
                            controller.selfUpdateChecking -> "正在通过${controller.selfUpdateMirrorMode.labelZh}检查最新版本..."
                            hasUpdate && latest != null -> buildString {
                                append("发现新版本 v${latest.versionName}（${latest.tag}）")
                                if (sizeText != null) append("  $sizeText")
                                append("  来源：${latest.sourceLabel}")
                            }
                            latest != null -> "当前 v${controller.appVersionName} (Build ${controller.appVersionCode}) 已是最新  来源：${latest.sourceLabel}"
                            controller.selfUpdateError != null -> "当前 v${controller.appVersionName}  检测失败：${controller.selfUpdateError}"
                            else -> "当前版本 v${controller.appVersionName} (Build ${controller.appVersionCode})  支持大陆镜像自动加速与 SHA-256 校验"
                        },
                        color = if (hasUpdate) P4Palette.TextPrimary else P4Palette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { controller.checkAppSelfUpdate(silent = false) },
                        enabled = !controller.selfUpdateChecking,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(if (controller.selfUpdateChecking) "检测中..." else "检查更新")
                    }
                    if (hasUpdate && latest != null) {
                        Button(
                            onClick = { controller.downloadAndInstallSelfUpdate() },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("升级 v${latest.versionName}")
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("下载线路：", color = P4Palette.TextSecondary, fontSize = 12.sp)
                UpdateMirrorMode.entries.forEach { mode ->
                    val selected = controller.selfUpdateMirrorMode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) P4Palette.PrimarySurface else P4Palette.BgCardRaised)
                            .clickable { controller.selectSelfUpdateMirrorMode(mode) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = mode.labelZh,
                            color = if (selected) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }

            if (hasUpdate && latest != null && latest.notes.isNotBlank()) {
                Text(
                    text = latest.notes,
                    color = P4Palette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun P4StatCard(title: String, value: String, highlight: Boolean, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = P4Palette.TextSecondary, fontSize = 12.sp)
            Text(
                text = value,
                color = P4Palette.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun P4UpdateRow(candidate: AppUpdateCandidate, controller: SpatialStoreController, isUpdate: Boolean) {
    val regionSignedIn = controller.accountFor(candidate.region) != null
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            P4RemoteImage(
                url = candidate.remote.iconUrl ?: candidate.remote.coverUrl,
                fallbackText = candidate.remote.name,
                imageLoader = controller.imageLoader,
                modifier = Modifier.size(54.dp),
                cornerRadius = 12.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(candidate.remote.name, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = P4Palette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    P4RegionBadge(candidate.region)
                }
                val localVer = "v${candidate.installed.versionName} (${candidate.installed.versionCode})"
                val remoteVer = if (candidate.remote.appVersion.isNotBlank()) {
                    "v${candidate.remote.appVersion} (${candidate.remote.versionCode})"
                } else {
                    "(${candidate.remote.versionCode})"
                }
                Text(
                    text = if (isUpdate) "本地 $localVer  →  $remoteVer" + (if (candidate.incomplete) "  部分来源未验证" else "") else "本地 $localVer  已是最新",
                    color = if (isUpdate) P4Palette.TextPrimary else P4Palette.TextSecondary,
                    fontSize = 12.sp,
                )
            }
            OutlinedButton(onClick = { controller.openDetailFromCandidate(candidate) }, shape = RoundedCornerShape(10.dp)) {
                Text("详情")
            }
            if (isUpdate) {
                Button(onClick = { controller.downloadAndInstall(candidate.remote) }, shape = RoundedCornerShape(10.dp)) {
                    Text(if (!regionSignedIn) "登录更新" else if (candidate.remote.requiresPurchase) "前往购买" else "立即更新")
                }
            } else {
                Button(onClick = { controller.openInstalledApp(candidate.installed.packageName) }, shape = RoundedCornerShape(10.dp)) {
                    Text("打开")
                }
            }
        }
    }
}

@Composable
internal fun P4FavoritesView(controller: SpatialStoreController) {
    val favorites = controller.favoriteAppsList()
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text("我的收藏", color = P4Palette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("跨区保存你关注的中国区与全球区应用（共 ${favorites.size} 款）", color = P4Palette.TextSecondary, fontSize = 12.sp)
        }
        HorizontalDivider(color = P4Palette.BorderSubtle)
        if (favorites.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("暂无收藏应用", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("在国区或全球区商店点击卡片右上角的星标即可收藏。", color = P4Palette.TextSecondary)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 250.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(favorites, key = { "${it.region.wireName}:${it.itemId}" }) { app ->
                    P4AppCard(
                        app = app,
                        installed = controller.installedByPackage[app.packageName],
                        isFavorite = true,
                        imageLoader = controller.imageLoader,
                        showRegionBadge = true,
                        isDownloading = controller.downloadTask?.packageName == app.packageName && controller.downloadTask?.isActive == true,
                        onOpen = { controller.openDetail(app.target, app.region) },
                        onDownload = { controller.quickDownloadApp(app) },
                        onToggleFavorite = { controller.toggleFavorite(app) },
                    )
                }
            }
        }
    }
}

