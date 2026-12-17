package dev.nkanf.picostore.spatial.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Chip
import com.pico.spatial.ui.design.ChipsDefaults
import com.pico.spatial.ui.design.CircularProgressIndicator
import com.pico.spatial.ui.design.Divider
import com.pico.spatial.ui.design.ListItem
import com.pico.spatial.ui.design.ListItemDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.TitleAlignment
import com.pico.spatial.ui.design.TitleBar
import com.pico.spatial.ui.design.ToggleableChip
import com.pico.spatial.ui.design.windows.AlertDialog
import com.pico.spatial.ui.design.windows.BasicAlertDialog
import dev.nkanf.picostore.core.data.AppUpdateCandidate
import dev.nkanf.picostore.core.data.SignedInAccount
import dev.nkanf.picostore.core.data.UpdateMirrorMode
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.state.PendingConflictInstall
import dev.nkanf.picostore.core.state.RegionRestrictedPrompt
import dev.nkanf.picostore.core.state.SpatialStoreController


@Composable
fun UpdatesView(controller: SpatialStoreController) {
    Column(modifier = Modifier.fillMaxSize()) {
        TitleBar(
            modifier = Modifier.fillMaxWidth(),
            titleAlignment = TitleAlignment.Center,
            title = {
                Column {
                    Text("应用更新", fontWeight = FontWeight.Bold)
                    if (controller.backgroundChecking) Text("正在后台补查", style = PicoTheme.typography.bodySmall,
                        color = PicoTheme.colorScheme.labelSecondary)
                }
            },
            trailingActions = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val cacheMb = String.format(java.util.Locale.US, "%.1f MB", controller.cacheSizeBytes / (1024.0 * 1024.0))
                    Button(
                        onClick = { controller.clearAppCaches(apksOnly = true) },
                        enabled = controller.canClearCaches,
                        size = ButtonDefaults.Regular,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PicoTheme.colorScheme.fillSecondary,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    ) { Text("清理安装包") }
                    Button(
                        onClick = { controller.clearAppCaches() },
                        enabled = controller.canClearCaches,
                        size = ButtonDefaults.Regular,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PicoTheme.colorScheme.fillSecondary,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    ) {
                        Text("清理缓存 ($cacheMb)")
                    }
                    Button(
                        onClick = { controller.scanLocalAndCheckUpdates() },
                        enabled = !controller.checkingUpdates && !controller.backgroundChecking,
                        size = ButtonDefaults.Regular,
                    ) {
                        val progress = controller.updateScanProgress
                        Text(if (progress != null && progress.second > 0) "检测中 ${progress.first}/${progress.second}"
                            else if (controller.checkingUpdates) "检测中" else "检查更新", maxLines = 1)
                    }
                }
            },
        )

        Divider(modifier = Modifier.fillMaxWidth())

        if (controller.checkingUpdates && !controller.hasScannedUpdates && controller.availableUpdates.isEmpty()) {
            val progress = controller.updateScanProgress
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = if (progress != null && progress.second > 0) {
                            "正在跨区比对版本：${progress.first} / ${progress.second}..."
                        } else {
                            "正在扫描本机已安装应用..."
                        },
                        style = PicoTheme.typography.titleSmall,
                    )
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (controller.supportsGitHubUpdates) {
                item { ClientSelfUpdateCard(controller = controller) }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SummaryStatCard(
                        title = "发现可更新",
                        value = "${controller.availableUpdates.size}",
                        highlight = controller.availableUpdates.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    SummaryStatCard(
                        title = "商店已匹配（最新）",
                        value = "${controller.upToDateApps.size}",
                        highlight = false,
                        modifier = Modifier.weight(1f),
                    )
                    SummaryStatCard(
                        title = "其他本机应用",
                        value = "${controller.unmatchedInstalledApps.size}",
                        highlight = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (controller.availableUpdates.isNotEmpty()) {
                item {
                    Text(
                        text = "有新版本可更新（${controller.availableUpdates.size}）",
                        style = PicoTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                }
                items(controller.availableUpdates, key = { it.installed.packageName }) { candidate ->
                    UpdateCandidateRow(
                        candidate = candidate,
                        controller = controller,
                        isUpdate = true,
                    )
                }
            } else if (controller.hasScannedUpdates && controller.incompleteApps.isEmpty() && controller.upToDateApps.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(PicoTheme.colorScheme.fillTertiary)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "所有已匹配商店的本地应用均为最新版本",
                            style = PicoTheme.typography.titleMedium,
                            color = PicoTheme.colorScheme.labelPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "如果某个应用仅在国区或全球区上架，更新检测会自动比对两个商店并标注对应区域。",
                            style = PicoTheme.typography.bodySmall,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    }
                }
            }

            if (controller.incompleteApps.isNotEmpty()) {
                item {
                    Text("双区检测未完成（${controller.incompleteApps.size}）", fontWeight = FontWeight.SemiBold)
                    Text(controller.incompleteApps.joinToString("、") { it.label }, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = PicoTheme.colorScheme.labelSecondary)
                }
            }
            if (controller.upToDateApps.isNotEmpty()) {
                item {
                    Text(
                        text = "已是最新（${controller.upToDateApps.size}）",
                        style = PicoTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                }
                items(controller.upToDateApps, key = { "ok:${it.installed.packageName}" }) { candidate ->
                    UpdateCandidateRow(
                        candidate = candidate,
                        controller = controller,
                        isUpdate = false,
                    )
                }
            }

            if (controller.unmatchedInstalledApps.isNotEmpty()) {
                item {
                    Text(
                        text = "其他已安装的本地应用（未在商店目录匹配  ${controller.unmatchedInstalledApps.size}）",
                        style = PicoTheme.typography.titleSmall,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
                items(controller.unmatchedInstalledApps, key = { "raw:${it.packageName}" }) { app ->
                    ListItem(
                        headlineContent = { Text(app.label) },
                        supportingContent = {
                            Text("${app.packageName}  本地 v${app.versionName} (${app.versionCode})")
                        },
                        trailingContent = {
                            Button(
                                onClick = { controller.openInstalledApp(app.packageName) },
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PicoTheme.colorScheme.fillSecondary,
                                    contentColor = PicoTheme.colorScheme.labelPrimary,
                                ),
                            ) {
                                Text("打开")
                            }
                        },
                        padding = PaddingValues(14.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ListItemDefaults.listItemColors(
                            backgroundColor = PicoTheme.colorScheme.fillTertiary,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ClientSelfUpdateCard(controller: SpatialStoreController) {
    val check = controller.selfUpdateResult
    val hasUpdate = check?.hasUpdate == true
    val latest = check?.latest
    val sizeText = latest?.sizeBytes?.takeIf { it > 0L }?.let { bytes ->
        String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(PicoTheme.colorScheme.fillTertiary)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "客户端版本与在线升级  ${controller.appEditionLabel}",
                    style = PicoTheme.typography.titleMedium,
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
                        controller.selfUpdateError != null -> "当前 v${controller.appVersionName}  上次检测失败：${controller.selfUpdateError}"
                        else -> "当前版本 v${controller.appVersionName} (Build ${controller.appVersionCode})  支持大陆镜像自动加速与 SHA-256 校验"
                    },
                    style = PicoTheme.typography.bodySmall,
                    color = if (hasUpdate) PicoTheme.colorScheme.labelPrimary else PicoTheme.colorScheme.labelSecondary,
                    fontWeight = if (hasUpdate) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { controller.checkAppSelfUpdate(silent = false) },
                    enabled = !controller.selfUpdateChecking,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillSecondary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text(if (controller.selfUpdateChecking) "检测中..." else "检查客户端更新")
                }
                if (hasUpdate && latest != null) {
                    Button(
                        onClick = { controller.downloadAndInstallSelfUpdate() },
                        size = ButtonDefaults.Small,
                    ) {
                        Text("下载并升级 v${latest.versionName}")
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "下载线路：",
                style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.labelSecondary,
            )
            UpdateMirrorMode.entries.forEach { mode ->
                ToggleableChip(
                    label = { Text(mode.labelZh) },
                    isToggleOn = controller.selfUpdateMirrorMode == mode,
                    onClick = { controller.selectSelfUpdateMirrorMode(mode) },
                )
            }
        }

        if (hasUpdate && latest != null && latest.notes.isNotBlank()) {
            Text(
                text = latest.notes,
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelSecondary,
                maxLines = 4,
            )
        }
    }
}

@Composable
private fun SummaryStatCard(title: String, value: String, highlight: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(PicoTheme.colorScheme.fillTertiary)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelSecondary)
        Text(
            text = value,
            style = PicoTheme.typography.headlineMedium,
            color = PicoTheme.colorScheme.labelPrimary,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun UpdateCandidateRow(
    candidate: AppUpdateCandidate,
    controller: SpatialStoreController,
    isUpdate: Boolean,
) {
    val regionSignedIn = controller.accountFor(candidate.region) != null
    ListItem(
        leadingContent = {
            StoreRemoteImage(
                url = candidate.remote.iconUrl ?: candidate.remote.coverUrl,
                fallbackText = candidate.remote.name,
                imageLoader = controller.imageLoader,
                modifier = Modifier.size(56.dp),
                cornerRadius = 12.dp,
            )
        },
        headlineContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(candidate.remote.name, modifier = Modifier.weight(1f, fill = false), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                RegionTagChip(candidate.region)
            }
        },
        supportingContent = {
            val localVer = "v${candidate.installed.versionName} (${candidate.installed.versionCode})"
            val remoteVer = if (candidate.remote.appVersion.isNotBlank()) {
                "v${candidate.remote.appVersion} (${candidate.remote.versionCode})"
            } else {
                "(${candidate.remote.versionCode})"
            }
            Text(
                if (isUpdate) "本地 $localVer  →  $remoteVer" + (if (candidate.incomplete) "  部分来源未验证" else "") else "本地 $localVer  已是最新",
            )
        },
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { controller.openDetailFromCandidate(candidate) },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillSecondary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text("详情")
                }
                if (isUpdate) {
                    Button(
                        onClick = { controller.downloadAndInstall(candidate.remote) },
                        size = ButtonDefaults.Small,
                    ) {
                        Text(if (!regionSignedIn) "登录更新" else if (candidate.remote.requiresPurchase) "前往购买" else "立即更新")
                    }
                } else {
                    Button(
                        onClick = { controller.openInstalledApp(candidate.installed.packageName) },
                        size = ButtonDefaults.Small,
                    ) {
                        Text("打开")
                    }
                }
            }
        },
        padding = PaddingValues(16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ListItemDefaults.listItemColors(
            backgroundColor = PicoTheme.colorScheme.fillTertiary,
        ),
    )
}

@Composable
fun FavoritesView(controller: SpatialStoreController) {
    val favorites = controller.favoriteAppsList()
    Column(modifier = Modifier.fillMaxSize()) {
        TitleBar(
            modifier = Modifier.fillMaxWidth(),
            titleAlignment = TitleAlignment.Center,
            title = {
                Column {
                    Text("我的收藏", fontWeight = FontWeight.Bold)
                    Text(
                        text = "跨区保存你关注的中国区与全球区应用（共 ${favorites.size} 款）",
                        style = PicoTheme.typography.bodySmall,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
            },
        )
        Divider(modifier = Modifier.fillMaxWidth())

        if (favorites.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("暂无收藏应用", style = PicoTheme.typography.titleLarge)
                    Text(
                        text = "在国区或全球区商店点击任意应用卡片右上角的星标即可收藏。",
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 270.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(favorites, key = { "${it.region.wireName}:${it.itemId}" }) { app ->
                    AppGridCard(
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

