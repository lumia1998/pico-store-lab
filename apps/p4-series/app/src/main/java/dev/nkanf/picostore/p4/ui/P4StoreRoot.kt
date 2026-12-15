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
fun P4StoreRoot(controller: SpatialStoreController) {
    BackHandler(enabled = controller.selectedDetail != null) {
        controller.closeDetail()
    }

    P4VrTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = P4Palette.BgRoot) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
            ) {
                // Proportionally scale the whole UI to match the OS 6 Spatial layout canvas (~1100x640dp)
                // when PICO OS opens this 2D app inside a compact 1920x1080 high-DPI window.
                val baseDensity = LocalDensity.current
                val uiScale = minOf(maxWidth.value / 1100f, maxHeight.value / 640f).coerceIn(0.64f, 1.0f)
                val scaledDensity = remember(baseDensity, uiScale) {
                    Density(
                        density = baseDensity.density * uiScale,
                        fontScale = baseDensity.fontScale,
                    )
                }

                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val wide = maxWidth >= 680.dp
                        val dualColumnAccounts = maxWidth >= 900.dp
                        if (wide) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                P4Sidebar(controller = controller)
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(P4Palette.BorderSubtle),
                                )
                                P4MainContentPane(
                                    controller = controller,
                                    dualColumnAccounts = dualColumnAccounts,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                P4CompactTopBar(controller = controller)
                                HorizontalDivider(color = P4Palette.BorderSubtle)
                                P4MainContentPane(
                                    controller = controller,
                                    dualColumnAccounts = false,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        }
                    }

                    controller.loginDialogRegion?.let { region ->
                        P4QuickLoginDialog(region = region, controller = controller, density = scaledDensity)
                    }

                    if (controller.showInstallPermissionDialog) {
                        AlertDialog(
                            onDismissRequest = { controller.dismissInstallPermissionDialog() },
                            containerColor = P4Palette.BgCard,
                            titleContentColor = P4Palette.TextPrimary,
                            textContentColor = P4Palette.TextSecondary,
                            title = { Text("需要允许安装未知应用权限", fontWeight = FontWeight.Bold) },
                            text = { Text("要在头显上直接安装和更新下载的 APK，请先在系统设置中开启「允许来自此来源的应用」，开启后返回即可继续安装。") },
                            confirmButton = {
                                Button(onClick = { controller.openInstallPermissionSettings() }) {
                                    Text("前往系统设置")
                                }
                            },
                            dismissButton = {
                                OutlinedButton(onClick = { controller.dismissInstallPermissionDialog() }) {
                                    Text("取消")
                                }
                            },
                        )
                    }

                    if (controller.showSelfUpdateDialog && controller.selfUpdateResult?.hasUpdate == true) {
                        P4SelfUpdateDialog(controller = controller, density = scaledDensity)
                    }

                    controller.pendingConflictInstall?.let { pending ->
                        P4ConflictInstallDialog(pending = pending, controller = controller, density = scaledDensity)
                    }

                    controller.regionRestrictedPrompt?.let { prompt ->
                        P4RegionRestrictedDialog(prompt = prompt, controller = controller, density = scaledDensity)
                    }
                }
            }
        }
    }
}

@Composable
private fun P4MainContentPane(controller: SpatialStoreController, dualColumnAccounts: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        P4ActivePageBody(
            controller = controller,
            dualColumnAccounts = dualColumnAccounts,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        P4StatusBannerSlot(controller = controller)
        P4DownloadFooterSlot(controller = controller)
    }
}

@Composable
private fun P4ActivePageBody(
    controller: SpatialStoreController,
    dualColumnAccounts: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        val detail = controller.selectedDetail
        when {
            detail != null && controller.activeDestination == NavDestination.DISCOVER -> {
                P4DetailView(detail = detail, controller = controller)
            }
            controller.activeDestination == NavDestination.DISCOVER -> {
                P4DiscoverView(controller = controller)
            }
            controller.activeDestination == NavDestination.UPDATES -> {
                P4UpdatesView(controller = controller)
            }
            controller.activeDestination == NavDestination.FAVORITES -> {
                P4FavoritesView(controller = controller)
            }
            controller.activeDestination == NavDestination.ACCOUNTS -> {
                P4DualAccountsView(controller = controller, wide = dualColumnAccounts)
            }
        }
    }
}

@Composable
private fun P4StatusBannerSlot(controller: SpatialStoreController) {
    controller.statusBanner?.let { banner ->
        P4StatusBanner(banner = banner, onDismiss = { controller.dismissBanner() })
    }
}

@Composable
private fun P4DownloadFooterSlot(controller: SpatialStoreController) {
    controller.downloadTask?.let { task ->
        P4DownloadFooter(task = task, onCancel = { controller.cancelActiveDownload() })
    }
}

@Composable
private fun P4CompactTopBar(controller: SpatialStoreController) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(P4Palette.BgSidebar)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("PICO Store P4", color = P4Palette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(P4Palette.BgRoot)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                StoreRegion.entries.forEach { region ->
                    val selected = controller.activeRegion == region
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) P4Palette.PrimarySurface else Color.Transparent)
                            .clickable {
                                controller.switchRegion(region)
                                if (controller.activeDestination != NavDestination.DISCOVER) {
                                    controller.navigateTo(NavDestination.DISCOVER)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(region.shortLabel, color = if (selected) P4Palette.PrimaryContent else P4Palette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                NavDestination.DISCOVER to "商店发现",
                NavDestination.UPDATES to "本地更新",
                NavDestination.FAVORITES to "我的收藏",
                NavDestination.ACCOUNTS to "双区账号管理",
            ).forEach { (dest, title) ->
                val selected = controller.activeDestination == dest
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) P4Palette.BgSelected else P4Palette.BgCard)
                        .clickable { controller.navigateTo(dest) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(title, color = if (selected) P4Palette.TextPrimary else P4Palette.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun P4Sidebar(controller: SpatialStoreController) {
    Column(
        modifier = Modifier
            .width(228.dp)
            .fillMaxHeight()
            .background(P4Palette.BgSidebar)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "PICO Store Lab",
                    color = P4Palette.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text = "${controller.activeDevice.displayName} · P4 轻量版",
                    color = P4Palette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Dual-region instant switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(P4Palette.BgRoot)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StoreRegion.entries.forEach { region ->
                    val selected = controller.activeRegion == region
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) P4Palette.PrimarySurface else Color.Transparent)
                            .clickable {
                                controller.switchRegion(region)
                                if (controller.activeDestination != NavDestination.DISCOVER) {
                                    controller.navigateTo(NavDestination.DISCOVER)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = region.shortLabel,
                            color = if (selected) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                P4NavItem(
                    label = "商店发现",
                    iconRes = R.drawable.ic_nav_store,
                    selected = controller.activeDestination == NavDestination.DISCOVER,
                    badge = null,
                    onClick = { controller.navigateTo(NavDestination.DISCOVER) },
                )
                P4NavItem(
                    label = "本地更新",
                    iconRes = R.drawable.ic_nav_updates,
                    selected = controller.activeDestination == NavDestination.UPDATES,
                    badge = controller.availableUpdates.size.takeIf { it > 0 }?.toString(),
                    onClick = { controller.navigateTo(NavDestination.UPDATES) },
                )
                P4NavItem(
                    label = "我的收藏",
                    iconRes = R.drawable.ic_nav_favorites,
                    selected = controller.activeDestination == NavDestination.FAVORITES,
                    badge = controller.favoriteKeys.size.takeIf { it > 0 }?.toString(),
                    onClick = { controller.navigateTo(NavDestination.FAVORITES) },
                )

                Spacer(Modifier.height(6.dp))
                Text("账号与会话", color = P4Palette.TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(start = 10.dp))

                P4NavItem(
                    label = "双区账号管理",
                    iconRes = R.drawable.ic_nav_accounts,
                    selected = controller.activeDestination == NavDestination.ACCOUNTS,
                    badge = null,
                    onClick = { controller.navigateTo(NavDestination.ACCOUNTS) },
                )
            }
        }

        // Bottom dual-region live session card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = P4Palette.BgCard,
            border = BorderStroke(1.dp, P4Palette.BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { controller.navigateTo(NavDestination.ACCOUNTS) },
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("双区在线状态", color = P4Palette.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                P4AccountDot("国区 CN", controller.cnAccount?.displayLabel)
                P4AccountDot("全球 Global", controller.globalAccount?.displayLabel)
            }
        }
    }
}

@Composable
private fun P4NavItem(label: String, iconRes: Int, selected: Boolean, badge: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) P4Palette.BgSelected else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (selected) P4Palette.TextPrimary else P4Palette.TextSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            color = if (selected) P4Palette.TextPrimary else P4Palette.TextSecondary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            P4Badge(badge, P4Palette.BgCardRaised, P4Palette.TextSecondary)
        }
    }
}

@Composable
private fun P4AccountDot(regionLabel: String, accountLabel: String?) {
    val online = accountLabel != null
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (online) P4Palette.StatusOnline else P4Palette.TextMuted),
        )
        Text(regionLabel, color = P4Palette.TextSecondary, fontSize = 11.5.sp)
        Text(
            text = accountLabel ?: "未登录",
            color = if (online) P4Palette.TextPrimary else P4Palette.TextMuted,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

