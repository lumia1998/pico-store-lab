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
import dev.nkanf.picostore.spatial.data.AppUpdateCandidate
import dev.nkanf.picostore.spatial.data.SignedInAccount
import dev.nkanf.picostore.spatial.data.UpdateMirrorMode
import dev.nkanf.picostore.spatial.sdk.StoreRegion
import dev.nkanf.picostore.spatial.state.PendingConflictInstall
import dev.nkanf.picostore.spatial.state.RegionRestrictedPrompt
import dev.nkanf.picostore.spatial.state.SpatialStoreController

@Composable
fun UpdatesView(controller: SpatialStoreController) {
    Column(modifier = Modifier.fillMaxSize()) {
        TitleBar(
            modifier = Modifier.fillMaxWidth(),
            titleAlignment = TitleAlignment.Center,
            title = {
                Column {
                    Text("本地应用与双区更新中心", fontWeight = FontWeight.Bold)
                    Text(
                        text = "自动扫描头显已安装的第三方应用，同时对照中国区与全球区商店最新版本",
                        style = PicoTheme.typography.bodySmall,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
            },
            trailingActions = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val cacheMb = String.format(java.util.Locale.US, "%.1f MB", controller.cacheSizeBytes / (1024.0 * 1024.0))
                    Button(
                        onClick = { controller.clearAppCaches() },
                        enabled = controller.downloadTask?.isActive != true,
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
                        enabled = !controller.checkingUpdates,
                        size = ButtonDefaults.Regular,
                    ) {
                        Text(if (controller.checkingUpdates) "正在扫描检测..." else "扫描本机并检查更新")
                    }
                }
            },
        )

        Divider(modifier = Modifier.fillMaxWidth())

        if (controller.checkingUpdates) {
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
            item {
                ClientSelfUpdateCard(controller = controller)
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
            } else if (controller.hasScannedUpdates) {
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
                        text = "其他已安装的本地应用（未在商店目录匹配 · ${controller.unmatchedInstalledApps.size}）",
                        style = PicoTheme.typography.titleSmall,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
                items(controller.unmatchedInstalledApps.take(30), key = { "raw:${it.packageName}" }) { app ->
                    ListItem(
                        headlineContent = { Text(app.label) },
                        supportingContent = {
                            Text("${app.packageName} · 本地 v${app.versionName} (${app.versionCode})")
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
                    text = "客户端版本与在线升级 · ${controller.appEditionLabel}",
                    style = PicoTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = when {
                        controller.selfUpdateChecking -> "正在通过${controller.selfUpdateMirrorMode.labelZh}检查最新版本..."
                        hasUpdate && latest != null -> buildString {
                            append("发现新版本 v${latest.versionName}（${latest.tag}）")
                            if (sizeText != null) append(" · $sizeText")
                            append(" · 来源：${latest.sourceLabel}")
                        }
                        latest != null -> "当前 v${controller.appVersionName} (Build ${controller.appVersionCode}) 已是最新 · 来源：${latest.sourceLabel}"
                        controller.selfUpdateError != null -> "当前 v${controller.appVersionName} · 上次检测失败：${controller.selfUpdateError}"
                        else -> "当前版本 v${controller.appVersionName} (Build ${controller.appVersionCode}) · 支持大陆镜像自动加速与 SHA-256 校验"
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
                Text(candidate.remote.name, fontWeight = FontWeight.SemiBold)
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
                if (isUpdate) "本地 $localVer  →  商店最新 $remoteVer" else "本地 $localVer · 已是最新",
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
                        Text(if (regionSignedIn) "立即更新" else "登录${candidate.region.shortLabel}更新")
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

@Composable
fun DualAccountsView(controller: SpatialStoreController) {
    Column(modifier = Modifier.fillMaxSize()) {
        TitleBar(
            modifier = Modifier.fillMaxWidth(),
            titleAlignment = TitleAlignment.Center,
            title = {
                Column {
                    Text("双区账号并行管理", fontWeight = FontWeight.Bold)
                    Text(
                        text = "中国区与全球区会话独立加密保存在本机 Keystore，可同时保持登录，切换商店无需重登",
                        style = PicoTheme.typography.bodySmall,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
            },
        )
        Divider(modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            CnAccountCard(
                account = controller.cnAccount,
                controller = controller,
                modifier = Modifier.weight(1f),
            )
            GlobalAccountCard(
                account = controller.globalAccount,
                controller = controller,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun CnAccountCard(
    account: SignedInAccount?,
    controller: SpatialStoreController,
    modifier: Modifier = Modifier,
) {
    var countryCode by rememberSaveable { mutableStateOf("86") }
    var mobile by rememberSaveable { mutableStateOf("") }
    var smsCode by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(PicoTheme.colorScheme.fillTertiary)
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("中国区账号 (CN)", style = PicoTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "appstore-cn.picoxr.com",
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
            }
            AccountStatusChip(signedIn = account != null)
        }

        Divider(modifier = Modifier.fillMaxWidth())

        if (account != null) {
            SignedInAccountDetails(
                account = account,
                busy = controller.authBusy,
                onVerify = { controller.verifyRegionAccount(StoreRegion.CN) },
                onLogout = { controller.logout(StoreRegion.CN) },
            )
        } else {
            val riskHint = controller.cnRiskControlHint
            if (riskHint != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PicoTheme.colorScheme.fillSecondary)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(riskHint, style = PicoTheme.typography.bodySmall, color = PicoTheme.colorScheme.error)
                    Button(
                        onClick = { controller.launchWebSsoLogin(StoreRegion.CN) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("立即使用官方网页登录（支持滑块验证）")
                    }
                }
            }

            Text("方式一：手机号短信直登", style = PicoTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = countryCode,
                    onValueChange = { countryCode = it.filter(Char::isDigit).take(3) },
                    modifier = Modifier.width(108.dp),
                    placeholder = { Text("86") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                TextField(
                    value = mobile,
                    onValueChange = { mobile = it.filter(Char::isDigit).take(14) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("请输入中国区手机号") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = smsCode,
                    onValueChange = { smsCode = it.filter(Char::isDigit).take(6) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("6 位短信验证码") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Button(
                    onClick = { controller.sendCnSmsCode(countryCode, mobile) },
                    enabled = !controller.authBusy && mobile.length >= 5,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillSecondary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text(if (controller.cnSmsTicket != null) "重新发送" else "发送验证码")
                }
            }

            Button(
                onClick = { controller.loginCnSms(countryCode, mobile, smsCode) },
                enabled = !controller.authBusy && mobile.length >= 5 && smsCode.length == 6 && controller.cnSmsTicket != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (controller.authBusy) "正在登录..." else "短信登录中国区")
            }

            Divider(modifier = Modifier.fillMaxWidth())

            Text("方式二：官方 SSO 网页登录（推荐，免风控）", style = PicoTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = "若短信直登触发 PICO 风控（error 7/16）或需要滑块验证，可直接使用内置官方网页登录，成功后自动提取会话并返回。",
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelSecondary,
            )
            Button(
                onClick = { controller.launchWebSsoLogin(StoreRegion.CN) },
                enabled = !controller.authBusy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillSecondary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) {
                Text("打开中国区官方网页登录")
            }
        }
    }
}

@Composable
fun GlobalAccountCard(
    account: SignedInAccount?,
    controller: SpatialStoreController,
    modifier: Modifier = Modifier,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var emailCode by rememberSaveable { mutableStateOf("") }
    var loginTab by rememberSaveable { mutableStateOf(0) } // 0 = Web SSO, 1 = Password, 2 = Email OTP

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(PicoTheme.colorScheme.fillTertiary)
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("全球区账号 (Global)", style = PicoTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "appstore-us.picoxr.com",
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
            }
            AccountStatusChip(signedIn = account != null)
        }

        Divider(modifier = Modifier.fillMaxWidth())

        if (account != null) {
            SignedInAccountDetails(
                account = account,
                busy = controller.authBusy,
                onVerify = { controller.verifyRegionAccount(StoreRegion.GLOBAL) },
                onLogout = { controller.logout(StoreRegion.GLOBAL) },
                onSyncCf = { controller.launchCfMirrorSync() },
            )
        } else {
            val globalRiskHint = controller.globalRiskControlHint
            if (globalRiskHint != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PicoTheme.colorScheme.fillSecondary)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(globalRiskHint, style = PicoTheme.typography.bodySmall, color = PicoTheme.colorScheme.error)
                    Button(
                        onClick = { controller.launchWebSsoLogin(StoreRegion.GLOBAL) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("立即使用全球区官方网页登录（支持滑块/密码）")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("官方网页", "邮箱密码", "邮箱验证码").forEachIndexed { idx, label ->
                    ToggleableChip(
                        label = { Text(label) },
                        isToggleOn = loginTab == idx,
                        onClick = { loginTab = idx },
                    )
                }
            }

            when (loginTab) {
                0 -> {
                    Text("内置全球官方网页登录（推荐）", style = PicoTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "支持邮箱/密码/验证码/滑块/第三方登录，不易触发风控，完成后自动保存会话。",
                        style = PicoTheme.typography.bodySmall,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                    Button(
                        onClick = { controller.launchWebSsoLogin(StoreRegion.GLOBAL) },
                        enabled = !controller.authBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("打开全球区官方网页登录")
                    }
                    Button(
                        onClick = { controller.launchCfMirrorSync() },
                        enabled = !controller.authBusy,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PicoTheme.colorScheme.fillSecondary,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    ) {
                        Text("或通过 CF 海外节点登录（免 110004）")
                    }
                }
                1 -> {
                    Text("全球账号邮箱 + 密码直登", style = PicoTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    TextField(
                        value = email,
                        onValueChange = { email = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("请输入 PICO 全球账号注册邮箱") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                    TextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("请输入账号登录密码") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    Button(
                        onClick = { controller.loginGlobalPassword(email, password) },
                        enabled = !controller.authBusy && email.contains("@") && password.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (controller.authBusy) "正在登录..." else "密码登录全球区")
                    }
                }
                else -> {
                    Text("邮箱验证码登录（风控自动切 CF 海外节点）", style = PicoTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    TextField(
                        value = email,
                        onValueChange = { email = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("请输入 PICO 全球账号注册邮箱") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextField(
                            value = emailCode,
                            onValueChange = { emailCode = it.trim() },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("邮件验证码") },
                        )
                        Button(
                            onClick = { controller.sendGlobalEmailCode(email) },
                            enabled = !controller.authBusy && email.contains("@"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillSecondary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text(if (controller.globalCodeSent) "重新发送" else "发送验证码")
                        }
                    }

                    Button(
                        onClick = { controller.loginGlobalEmail(email, emailCode) },
                        enabled = !controller.authBusy && email.contains("@") && emailCode.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (controller.authBusy) "正在登录..." else "验证码登录全球区")
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountStatusChip(signedIn: Boolean) {
    Chip(
        label = { Text(if (signedIn) "已登录在线" else "未登录") },
        onClick = null,
        colors = ChipsDefaults.chipColors(
            backgroundColor = if (signedIn) PicoTheme.colorScheme.fillPrimary else PicoTheme.colorScheme.fillSecondary,
            contentColor = if (signedIn) PicoTheme.colorScheme.labelPrimaryLight else PicoTheme.colorScheme.labelSecondary,
        ),
    )
}

@Composable
private fun SignedInAccountDetails(
    account: SignedInAccount,
    busy: Boolean,
    onVerify: () -> Unit,
    onLogout: () -> Unit,
    onSyncCf: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("账号标识：${account.displayLabel}", style = PicoTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("UID：${account.auth.uid}", style = PicoTheme.typography.bodyMedium, color = PicoTheme.colorScheme.labelSecondary)
        Text("登录方式：${account.loginMethod.labelZh}", style = PicoTheme.typography.bodySmall, color = PicoTheme.colorScheme.labelSecondary)
        if (account.region == StoreRegion.GLOBAL) {
            Text(
                text = if (account.auth.hasCfSession) {
                    "CF 海外兜底：已同步（遇 110004 自动切 CF 拿官链）"
                } else {
                    "CF 海外兜底：未同步（遇 110004 可点击下方同步）"
                },
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelSecondary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onVerify,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillSecondary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) {
                Text("验证会话")
            }
            if (account.region == StoreRegion.GLOBAL && onSyncCf != null) {
                Button(
                    onClick = onSyncCf,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillSecondary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text(if (account.auth.hasCfSession) "更新 CF" else "同步 CF")
                }
            }
            Button(
                onClick = onLogout,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillSecondary,
                    contentColor = PicoTheme.colorScheme.error,
                ),
            ) {
                Text("退出${account.region.shortLabel}")
            }
        }
    }
}

@Composable
fun QuickLoginDialog(region: StoreRegion, controller: SpatialStoreController) {
    BasicAlertDialog(onDismissRequest = { controller.dismissLoginDialog() }) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (region == StoreRegion.CN) {
                CnAccountCard(account = controller.cnAccount, controller = controller, modifier = Modifier.fillMaxWidth())
            } else {
                GlobalAccountCard(account = controller.globalAccount, controller = controller, modifier = Modifier.fillMaxWidth())
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = { controller.dismissLoginDialog() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillSecondary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text("关闭")
                }
            }
        }
    }
}

@Composable
fun InstallPermissionDialog(controller: SpatialStoreController) {
    AlertDialog(
        onDismissRequest = { controller.dismissInstallPermissionDialog() },
        title = { Text("需要允许安装未知应用权限") },
        content = {
            Text(
                text = "要在头显上直接安装和更新从商店下载的 APK，请先在系统设置中开启「允许来自此来源的应用」。开启后返回即可继续下载安装。",
                style = PicoTheme.typography.bodyMediumMultiline,
            )
        },
        buttons = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { controller.dismissInstallPermissionDialog() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillSecondary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text("取消")
                }
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { controller.openInstallPermissionSettings() },
                ) {
                    Text("前往系统设置")
                }
            }
        },
    )
}

@Composable
fun SelfUpdatePromptDialog(controller: SpatialStoreController) {
    val latest = controller.selfUpdateResult?.latest ?: return
    val sizeText = latest.sizeBytes.takeIf { it > 0L }?.let { bytes ->
        String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
    AlertDialog(
        onDismissRequest = { controller.dismissSelfUpdateDialog() },
        title = { Text("发现客户端新版本 v${latest.versionName}") },
        content = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = buildString {
                        append("当前版本：v${controller.appVersionName} → 最新版本：v${latest.versionName}")
                        if (sizeText != null) append("（$sizeText）")
                        append("\n检测来源：${latest.sourceLabel}，下载后自动校验 SHA-256 并原地升级。")
                    },
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
                if (latest.notes.isNotBlank()) {
                    Text(
                        text = latest.notes,
                        style = PicoTheme.typography.bodyMediumMultiline,
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("线路：", style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelSecondary)
                    UpdateMirrorMode.entries.forEach { mode ->
                        ToggleableChip(
                            label = { Text(mode.labelZh) },
                            isToggleOn = controller.selfUpdateMirrorMode == mode,
                            onClick = { controller.selectSelfUpdateMirrorMode(mode) },
                        )
                    }
                }
            }
        },
        buttons = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { controller.dismissSelfUpdateDialog() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillSecondary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text("稍后再说")
                }
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { controller.downloadAndInstallSelfUpdate() },
                ) {
                    Text("立即更新本体")
                }
            }
        },
    )
}

@Composable
fun ConflictInstallDialog(pending: PendingConflictInstall, controller: SpatialStoreController) {
    AlertDialog(
        onDismissRequest = { controller.dismissConflictInstallDialog() },
        title = { Text("签名冲突 · 需先卸载旧版") },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "本机已安装的「${pending.appName}」来自其他渠道，签名与 PICO 官方商店包不一致，Android 系统禁止直接覆盖更新。",
                    style = PicoTheme.typography.bodyMediumMultiline,
                    color = PicoTheme.colorScheme.labelPrimary,
                )
                Text(
                    text = "官方新版 APK 已下载并校验完毕，无需重新下载。点击「先卸载旧版」并在系统弹窗确认卸载，返回本应用后将自动继续安装（卸载旧版会清除该应用本地数据）。",
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
                if (pending.detailMessage.isNotBlank()) {
                    Text(
                        text = "系统提示：${pending.detailMessage}",
                        style = PicoTheme.typography.labelSmall,
                        color = PicoTheme.colorScheme.labelTertiary,
                    )
                }
            }
        },
        buttons = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { controller.requestUninstallForConflict() },
                ) {
                    Text("先卸载旧版（卸载后自动安装新版）")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { controller.dismissConflictInstallDialog() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PicoTheme.colorScheme.fillSecondary,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    ) {
                        Text("取消")
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { controller.retryPendingConflictInstall() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PicoTheme.colorScheme.fillSecondary,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    ) {
                        Text("已卸载，立即安装")
                    }
                }
            }
        },
    )
}

@Composable
fun RegionRestrictedDialog(prompt: RegionRestrictedPrompt, controller: SpatialStoreController) {
    AlertDialog(
        onDismissRequest = { controller.dismissRegionRestrictedPrompt() },
        title = {
            Text(
                if (prompt.needsCfSession) {
                    "下载受限（${prompt.errorCode ?: 110004}）· 可切 CF 节点重试"
                } else {
                    "下载失败 · 请从网页领取或下载"
                },
            )
        },
        content = {
            Text(
                text = prompt.message,
                style = PicoTheme.typography.bodyMediumMultiline,
                color = PicoTheme.colorScheme.labelPrimary,
            )
        },
        buttons = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (prompt.needsCfSession) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { controller.launchCfSyncForRestrictedPrompt() },
                    ) {
                        Text("同步 CF 海外节点并自动重试（推荐）")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { controller.openWebClaimForRestrictedPrompt() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillSecondary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text("官方网页领取")
                        }
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { controller.openMirrorWebForRestrictedPrompt() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillSecondary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text("网页版下载")
                        }
                        Button(
                            onClick = { controller.dismissRegionRestrictedPrompt() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillSecondary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text("关闭")
                        }
                    }
                } else {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { controller.openMirrorWebForRestrictedPrompt() },
                    ) {
                        Text("前往 pico.kanglives.top 网页下载")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { controller.openWebClaimForRestrictedPrompt() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillSecondary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text("官方网页领取")
                        }
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { controller.dismissRegionRestrictedPrompt() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillSecondary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text("关闭")
                        }
                    }
                }
            }
        },
    )
}
