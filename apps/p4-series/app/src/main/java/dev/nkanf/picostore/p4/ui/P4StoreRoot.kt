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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.nkanf.picostore.p4.R
import dev.nkanf.picostore.p4.data.AppUpdateCandidate
import dev.nkanf.picostore.p4.data.SignedInAccount
import dev.nkanf.picostore.p4.data.StoreImageLoader
import dev.nkanf.picostore.p4.data.UpdateMirrorMode
import dev.nkanf.picostore.p4.sdk.PicoDevice
import dev.nkanf.picostore.p4.sdk.PublicItem
import dev.nkanf.picostore.p4.sdk.StoreRegion
import dev.nkanf.picostore.p4.sdk.formatPriceDisplay
import dev.nkanf.picostore.p4.state.NavDestination
import dev.nkanf.picostore.p4.state.PriceFilter
import dev.nkanf.picostore.p4.state.SpatialStoreController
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
                val wide = maxWidth >= 680.dp
                val dualColumnAccounts = maxWidth >= 960.dp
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
        }

        controller.loginDialogRegion?.let { region ->
            P4QuickLoginDialog(region = region, controller = controller)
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
    }
}

@Composable
private fun P4MainContentPane(controller: SpatialStoreController, dualColumnAccounts: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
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

        controller.statusBanner?.let { banner ->
            P4StatusBanner(banner = banner, onDismiss = { controller.dismissBanner() })
        }

        controller.downloadTask?.let { task ->
            P4DownloadFooter(task = task)
        }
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
                            .background(if (selected) P4Palette.AccentBlue else Color.Transparent)
                            .clickable {
                                controller.switchRegion(region)
                                if (controller.activeDestination != NavDestination.DISCOVER) {
                                    controller.navigateTo(NavDestination.DISCOVER)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(region.shortLabel, color = if (selected) Color.White else P4Palette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                        .background(if (selected) P4Palette.AccentBlueSoft else P4Palette.BgCard)
                        .clickable { controller.navigateTo(dest) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(title, color = if (selected) Color.White else P4Palette.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun P4Sidebar(controller: SpatialStoreController) {
    Column(
        modifier = Modifier
            .width(214.dp)
            .fillMaxHeight()
            .background(P4Palette.BgSidebar)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "PICO Store Lab",
                    color = P4Palette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${controller.activeDevice.displayName} · P4 轻量版",
                    color = P4Palette.TextSecondary,
                    fontSize = 12.sp,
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
                            .height(40.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) P4Palette.AccentBlue else Color.Transparent)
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
                            color = if (selected) Color.White else P4Palette.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                Text("账号与会话", color = P4Palette.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))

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
                .clip(RoundedCornerShape(14.dp))
                .clickable { controller.navigateTo(NavDestination.ACCOUNTS) },
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("双区在线状态", color = P4Palette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) P4Palette.AccentBlueSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (selected) P4Palette.TextPrimary else P4Palette.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            color = if (selected) P4Palette.TextPrimary else P4Palette.TextSecondary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (online) P4Palette.AccentGreen else P4Palette.TextMuted),
        )
        Text(regionLabel, color = P4Palette.TextSecondary, fontSize = 12.sp)
        Text(
            text = accountLabel ?: "未登录",
            color = if (online) P4Palette.TextPrimary else P4Palette.TextMuted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun P4DiscoverView(controller: SpatialStoreController) {
    val visibleApps = controller.visibleCatalogApps()
    val gridState = rememberLazyGridState()
    LaunchedEffect(controller.activeRegion, controller.activeDevice, controller.submittedSearch, controller.catalogRevision) {
        gridState.scrollToItem(0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header + Search (clean 2-line layout so compact 760dp windows never wrap titles)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = controller.activeRegion.labelZh,
                        color = P4Palette.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Text(
                        text = if (controller.submittedSearch.isNotBlank()) {
                            "搜索「${controller.submittedSearch}」 · ${visibleApps.size} 项结果"
                        } else {
                            "${controller.activeDevice.displayName} (${controller.activeDevice.code}) · ${visibleApps.size} 款应用"
                        },
                        color = P4Palette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = {
                        if (controller.submittedSearch.isNotBlank()) controller.submitSearch("")
                        else controller.loadActiveRegionCatalog(forceRefresh = true)
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(P4Palette.BgCard),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = "刷新",
                        tint = P4Palette.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = controller.searchQuery,
                    onValueChange = { controller.searchQuery = it },
                    placeholder = { Text("搜索${controller.activeRegion.shortLabel}应用...", fontSize = 13.sp, maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { controller.submitSearch(controller.searchQuery) }),
                    colors = p4FieldColors(),
                )
                Button(
                    onClick = { controller.submitSearch(controller.searchQuery) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(50.dp),
                ) {
                    Text("搜索")
                }
            }
        }

        // Price filter + Headset selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(P4Palette.BgCard)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                PriceFilter.entries.forEach { filter ->
                    val selected = controller.priceFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) P4Palette.AccentBlue else Color.Transparent)
                            .clickable { controller.selectPriceFilter(filter) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = filter.labelZh,
                            color = if (selected) Color.White else P4Palette.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("头显目录：", color = P4Palette.TextSecondary, fontSize = 12.5.sp)
                PicoDevice.entries.forEach { device ->
                    val active = controller.activeDevice == device
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) P4Palette.AccentBlueSoft else P4Palette.BgCard)
                            .clickable { controller.selectDevice(device) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = device.displayName.removePrefix("PICO "),
                            color = if (active) Color.White else P4Palette.TextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
                if (controller.activeRegion == StoreRegion.GLOBAL) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (controller.useGlobalSearchMirror) P4Palette.AccentGreen.copy(alpha = 0.22f) else P4Palette.BgCard)
                            .clickable { controller.toggleGlobalSearchMirror() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (controller.useGlobalSearchMirror) "全球镜像: 开" else "全球镜像: 关",
                            color = if (controller.useGlobalSearchMirror) P4Palette.AccentGreen else P4Palette.TextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = P4Palette.BorderSubtle)

        if (controller.detailLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = P4Palette.AccentBlue)
                    Text("正在读取应用详情...", color = P4Palette.TextSecondary)
                }
            }
            return
        }

        val err = controller.catalogError
        if (err != null && visibleApps.isEmpty() && !controller.catalogLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(err, color = P4Palette.AccentRed, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Button(onClick = { controller.loadActiveRegionCatalog(forceRefresh = true) }) { Text("重新加载") }
                }
            }
            return
        }

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 270.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (controller.catalogLoading && visibleApps.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = P4Palette.AccentBlue)
                    }
                }
            }

            items(visibleApps, key = { "${it.region.wireName}:${it.itemId}" }) { app ->
                P4AppCard(
                    app = app,
                    installed = controller.installedByPackage[app.packageName],
                    isFavorite = controller.isFavorite(app.region, app.itemId),
                    imageLoader = controller.imageLoader,
                    isDownloading = controller.downloadTask?.packageName == app.packageName && controller.downloadTask?.isActive == true,
                    onOpen = { controller.openDetail(app.target, app.region) },
                    onDownload = { controller.quickDownloadApp(app) },
                    onToggleFavorite = { controller.toggleFavorite(app) },
                )
            }

            if (visibleApps.isEmpty() && !controller.catalogLoading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("未找到符合条件的应用", color = P4Palette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("可尝试更换关键词、切换国区/全球区，或切换为「全部」价格筛选。", color = P4Palette.TextSecondary)
                        if (controller.submittedSearch.isNotBlank()) {
                            Button(onClick = { controller.submitSearch("") }) { Text("返回全部应用") }
                        }
                    }
                }
            }

            if (controller.catalogHasMore) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Button(
                            onClick = { controller.loadMoreCatalog() },
                            enabled = !controller.catalogLoading,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (controller.catalogLoading) "正在加载更多..." else "加载更多应用")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun P4DetailView(detail: PublicItem, controller: SpatialStoreController) {
    val installed = controller.selectedDetailInstalled
    val regionAccount = controller.accountFor(detail.region)
    val isSignedIn = regionAccount != null
    val hasUpdate = installed != null && detail.versionCode > installed.versionCode
    val isFav = controller.isFavorite(detail.region, detail.itemId)
    val downloadingThis = controller.downloadTask?.packageName == detail.packageName && controller.downloadTask?.isActive == true

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = { controller.closeDetail() },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = P4Palette.BgCard, contentColor = P4Palette.TextPrimary),
            ) {
                Icon(painterResource(R.drawable.ic_arrow_back), null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("返回商店")
            }
            Text(
                text = detail.name,
                color = P4Palette.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            P4RegionBadge(detail.region)
            Button(
                onClick = { controller.toggleFavorite(detail) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isFav) P4Palette.AccentBlue else P4Palette.BgCard,
                    contentColor = P4Palette.TextPrimary,
                ),
            ) {
                Text(if (isFav) "已收藏" else "收藏")
            }
            IconButton(
                onClick = { controller.refreshSelectedDetail() },
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(P4Palette.BgCard),
            ) {
                Icon(painterResource(R.drawable.ic_refresh), "刷新详情", tint = P4Palette.TextPrimary, modifier = Modifier.size(18.dp))
            }
        }

        HorizontalDivider(color = P4Palette.BorderSubtle)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = P4Palette.BgCard,
                border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    P4RemoteImage(
                        url = detail.iconUrl ?: detail.coverUrl,
                        fallbackUrl = detail.coverUrl,
                        fallbackText = detail.name,
                        imageLoader = controller.imageLoader,
                        modifier = Modifier.size(100.dp),
                        cornerRadius = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(detail.name, color = P4Palette.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = listOf(detail.publisher, detail.genres).filter { it.isNotBlank() }.joinToString(" · ")
                                .ifBlank { detail.packageName },
                            color = P4Palette.TextSecondary,
                            fontSize = 13.5.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            P4Badge(formatPriceDisplay(detail.price, detail.currency), P4Palette.BgCardRaised, P4Palette.TextPrimary)
                            P4Badge(
                                if (detail.appVersion.isNotBlank()) "v${detail.appVersion} (${detail.versionCode})" else "版本码 ${detail.versionCode}",
                                P4Palette.BgCardRaised,
                                P4Palette.TextSecondary,
                            )
                            if (detail.score != null) {
                                P4Badge("★ ${String.format(Locale.US, "%.1f", detail.score)}", P4Palette.BgCardRaised, P4Palette.AccentAmber)
                            }
                        }
                        if (installed != null) {
                            Text(
                                text = if (hasUpdate) {
                                    "本机已安装：v${installed.versionName} (${installed.versionCode}) → 可更新至 ${detail.versionCode}"
                                } else {
                                    "本机已安装：v${installed.versionName} (${installed.versionCode})（已是最新）"
                                },
                                color = if (hasUpdate) P4Palette.AccentAmber else P4Palette.AccentGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val primaryLabel = when {
                            downloadingThis -> "正在处理中..."
                            !isSignedIn -> "登录${detail.region.shortLabel}后获取"
                            hasUpdate -> "下载并更新"
                            !detail.isOwned && !detail.isFree -> "前往网页商店购买"
                            installed != null -> "重新下载安装"
                            else -> "获取并安装"
                        }
                        Button(
                            onClick = { controller.downloadAndInstall(detail) },
                            enabled = !downloadingThis,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text(primaryLabel, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (installed != null) {
                                OutlinedButton(
                                    onClick = { controller.openInstalledApp(detail.packageName) },
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text("打开应用") }
                            }
                            OutlinedButton(
                                onClick = { controller.openWebStorePurchase(detail) },
                                shape = RoundedCornerShape(10.dp),
                            ) { Text("网页商店详情") }
                        }
                    }
                }
            }

            val mediaUrls = buildList {
                detail.coverUrl?.let(::add)
                detail.screenshots.forEach { if (it !in this) add(it) }
            }
            if (mediaUrls.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("应用预览截图", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(mediaUrls) { url ->
                            P4RemoteImage(
                                url = url,
                                fallbackText = detail.name,
                                imageLoader = controller.imageLoader,
                                modifier = Modifier.width(340.dp).height(192.dp),
                                cornerRadius = 14.dp,
                                contentScale = ContentScale.Crop,
                                maxDimPx = StoreImageLoader.DETAIL_BANNER_PX,
                            )
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = P4Palette.BgCard,
                    border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                    modifier = Modifier.weight(2f),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("应用简介", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = detail.description.ifBlank { detail.summary.ifBlank { "暂无简介" } },
                            color = P4Palette.TextSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = P4Palette.BgCard,
                    border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("技术信息", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        P4MetaRow("包名", detail.packageName)
                        P4MetaRow("Item ID", detail.itemId)
                        P4MetaRow("所属商店", detail.region.labelZh)
                        if (detail.supportedPlatforms.isNotBlank()) P4MetaRow("支持头显", detail.supportedPlatforms)
                        P4MetaRow(
                            "账号状态",
                            if (regionAccount != null) {
                                "${regionAccount.displayLabel} (${if (detail.isOwned) "已拥有" else "未领取/未购"})"
                            } else {
                                "未登录${detail.region.shortLabel}"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun P4MetaRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = P4Palette.TextMuted, fontSize = 11.5.sp)
        Text(value, color = P4Palette.TextPrimary, fontSize = 13.sp)
    }
}

@Composable
private fun P4UpdatesView(controller: SpatialStoreController) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("本地应用与双区更新中心", color = P4Palette.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("扫描头显已安装的第三方应用，并发比对国区与全球区最新版本", color = P4Palette.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = { controller.scanLocalAndCheckUpdates() },
                enabled = !controller.checkingUpdates,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Text(if (controller.checkingUpdates) "扫描中..." else "扫描更新", maxLines = 1)
            }
        }
        HorizontalDivider(color = P4Palette.BorderSubtle)

        if (controller.checkingUpdates) {
            val progress = controller.updateScanProgress
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = P4Palette.AccentBlue)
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
            item {
                P4ClientSelfUpdateCard(controller = controller)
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
                    Text("有新版本可更新（${controller.availableUpdates.size}）", color = P4Palette.AccentAmber, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                items(controller.availableUpdates, key = { it.installed.packageName }) { candidate ->
                    P4UpdateRow(candidate = candidate, controller = controller, isUpdate = true)
                }
            } else if (controller.hasScannedUpdates) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = P4Palette.BgCard,
                        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("所有已匹配商店的本地应用均为最新版本", color = P4Palette.AccentGreen, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("更新检测会自动同时查询中国区与全球区商店，并标注对应区域。", color = P4Palette.TextSecondary, fontSize = 13.sp)
                        }
                    }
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
                items(controller.unmatchedInstalledApps.take(30), key = { "raw:${it.packageName}" }) { app ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = P4Palette.BgCard,
                        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, color = P4Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("${app.packageName} · v${app.versionName} (${app.versionCode})", color = P4Palette.TextSecondary, fontSize = 12.sp)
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
        border = BorderStroke(1.dp, if (hasUpdate) P4Palette.AccentAmber else P4Palette.BorderSubtle),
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
                        text = "客户端版本与在线升级 · ${controller.appEditionLabel}",
                        color = P4Palette.TextPrimary,
                        fontSize = 15.5.sp,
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
                            controller.selfUpdateError != null -> "当前 v${controller.appVersionName} · 检测失败：${controller.selfUpdateError}"
                            else -> "当前版本 v${controller.appVersionName} (Build ${controller.appVersionCode}) · 支持大陆镜像自动加速与 SHA-256 校验"
                        },
                        color = if (hasUpdate) P4Palette.AccentAmber else P4Palette.TextSecondary,
                        fontSize = 12.5.sp,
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
                Text("下载线路：", color = P4Palette.TextSecondary, fontSize = 12.5.sp)
                UpdateMirrorMode.entries.forEach { mode ->
                    val selected = controller.selfUpdateMirrorMode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) P4Palette.AccentBlueSoft else P4Palette.BgCardRaised)
                            .clickable { controller.selectSelfUpdateMirrorMode(mode) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = mode.labelZh,
                            color = if (selected) Color.White else P4Palette.TextSecondary,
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
                    fontSize = 12.5.sp,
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
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = P4Palette.TextSecondary, fontSize = 12.5.sp)
            Text(
                text = value,
                color = if (highlight) P4Palette.AccentAmber else P4Palette.TextPrimary,
                fontSize = 26.sp,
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
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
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
                    Text(candidate.remote.name, color = P4Palette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    P4RegionBadge(candidate.region)
                }
                val localVer = "v${candidate.installed.versionName} (${candidate.installed.versionCode})"
                val remoteVer = if (candidate.remote.appVersion.isNotBlank()) {
                    "v${candidate.remote.appVersion} (${candidate.remote.versionCode})"
                } else {
                    "(${candidate.remote.versionCode})"
                }
                Text(
                    text = if (isUpdate) "本地 $localVer  →  商店最新 $remoteVer" else "本地 $localVer · 已是最新",
                    color = if (isUpdate) P4Palette.AccentAmber else P4Palette.TextSecondary,
                    fontSize = 12.5.sp,
                )
            }
            OutlinedButton(onClick = { controller.openDetailFromCandidate(candidate) }, shape = RoundedCornerShape(10.dp)) {
                Text("详情")
            }
            if (isUpdate) {
                Button(onClick = { controller.downloadAndInstall(candidate.remote) }, shape = RoundedCornerShape(10.dp)) {
                    Text(if (regionSignedIn) "立即更新" else "登录${candidate.region.shortLabel}更新")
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
private fun P4FavoritesView(controller: SpatialStoreController) {
    val favorites = controller.favoriteAppsList()
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text("我的收藏", color = P4Palette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("跨区保存你关注的中国区与全球区应用（共 ${favorites.size} 款）", color = P4Palette.TextSecondary, fontSize = 12.5.sp)
        }
        HorizontalDivider(color = P4Palette.BorderSubtle)
        if (favorites.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("暂无收藏应用", color = P4Palette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("在国区或全球区商店点击卡片上的「收藏」即可保存。", color = P4Palette.TextSecondary)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 270.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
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

@Composable
private fun P4DualAccountsView(controller: SpatialStoreController, wide: Boolean = true) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text("双区账号并行管理", color = P4Palette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("中国区与全球区会话独立加密保存在本机 Keystore，可同时保持登录，切换商店无需重登", color = P4Palette.TextSecondary, fontSize = 12.5.sp)
        }
        HorizontalDivider(color = P4Palette.BorderSubtle)
        if (wide) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                P4CnAccountCard(controller.cnAccount, controller, Modifier.weight(1f))
                P4GlobalAccountCard(controller.globalAccount, controller, Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                P4CnAccountCard(controller.cnAccount, controller, Modifier.fillMaxWidth())
                P4GlobalAccountCard(controller.globalAccount, controller, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun P4CnAccountCard(account: SignedInAccount?, controller: SpatialStoreController, modifier: Modifier = Modifier) {
    var countryCode by rememberSaveable { mutableStateOf("86") }
    var mobile by rememberSaveable { mutableStateOf("") }
    var smsCode by rememberSaveable { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("中国区账号 (CN)", color = P4Palette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("appstore-cn.picoxr.com", color = P4Palette.TextSecondary, fontSize = 12.sp)
                }
                P4Badge(
                    if (account != null) "已登录在线" else "未登录",
                    if (account != null) P4Palette.AccentGreen else P4Palette.BgCardRaised,
                    if (account != null) Color(0xFF042015) else P4Palette.TextSecondary,
                )
            }
            HorizontalDivider(color = P4Palette.BorderSubtle)

            if (account != null) {
                P4SignedInBody(
                    account = account,
                    busy = controller.authBusy,
                    onVerify = { controller.verifyRegionAccount(StoreRegion.CN) },
                    onLogout = { controller.logout(StoreRegion.CN) },
                )
            } else {
                controller.cnRiskControlHint?.let { hint ->
                    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF4A181F), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(hint, color = P4Palette.TextPrimary, fontSize = 12.5.sp)
                            Button(onClick = { controller.launchWebSsoLogin(StoreRegion.CN) }, modifier = Modifier.fillMaxWidth()) {
                                Text("立即使用官方网页登录（支持滑块验证）")
                            }
                        }
                    }
                }
                Text("方式一：手机号短信直登", color = P4Palette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = countryCode,
                        onValueChange = { countryCode = it.filter(Char::isDigit).take(3) },
                        modifier = Modifier.width(88.dp),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = p4FieldColors(),
                    )
                    OutlinedTextField(
                        value = mobile,
                        onValueChange = { mobile = it.filter(Char::isDigit).take(14) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("请输入中国区手机号", fontSize = 13.sp) },
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        colors = p4FieldColors(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = smsCode,
                        onValueChange = { smsCode = it.filter(Char::isDigit).take(6) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("6 位短信验证码", fontSize = 13.sp) },
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = p4FieldColors(),
                    )
                    OutlinedButton(
                        onClick = { controller.sendCnSmsCode(countryCode, mobile) },
                        enabled = !controller.authBusy && mobile.length >= 5,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(50.dp),
                    ) {
                        Text(if (controller.cnSmsTicket != null) "重新发送" else "发送验证码")
                    }
                }
                Button(
                    onClick = { controller.loginCnSms(countryCode, mobile, smsCode) },
                    enabled = !controller.authBusy && mobile.length >= 5 && smsCode.length == 6 && controller.cnSmsTicket != null,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text(if (controller.authBusy) "正在登录..." else "短信登录中国区")
                }

                HorizontalDivider(color = P4Palette.BorderSubtle)
                Text("方式二：官方 SSO 网页登录（推荐，免风控）", color = P4Palette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("支持短信/密码/滑块验证，登录完成后自动捕获会话并返回。", color = P4Palette.TextSecondary, fontSize = 12.sp)
                Button(
                    onClick = { controller.launchWebSsoLogin(StoreRegion.CN) },
                    enabled = !controller.authBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("打开中国区官方网页登录")
                }
            }
        }
    }
}

@Composable
private fun P4GlobalAccountCard(account: SignedInAccount?, controller: SpatialStoreController, modifier: Modifier = Modifier) {
    var email by rememberSaveable { mutableStateOf("") }
    var emailCode by rememberSaveable { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("全球区账号 (Global)", color = P4Palette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("appstore-us.picoxr.com", color = P4Palette.TextSecondary, fontSize = 12.sp)
                }
                P4Badge(
                    if (account != null) "已登录在线" else "未登录",
                    if (account != null) P4Palette.AccentGreen else P4Palette.BgCardRaised,
                    if (account != null) Color(0xFF042015) else P4Palette.TextSecondary,
                )
            }
            HorizontalDivider(color = P4Palette.BorderSubtle)

            if (account != null) {
                P4SignedInBody(
                    account = account,
                    busy = controller.authBusy,
                    onVerify = { controller.verifyRegionAccount(StoreRegion.GLOBAL) },
                    onLogout = { controller.logout(StoreRegion.GLOBAL) },
                )
            } else {
                Text("邮箱验证码登录", color = P4Palette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("请输入 PICO 全球账号注册邮箱", fontSize = 13.sp) },
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    colors = p4FieldColors(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = emailCode,
                        onValueChange = { emailCode = it.trim() },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("邮件验证码", fontSize = 13.sp) },
                        shape = RoundedCornerShape(10.dp),
                        colors = p4FieldColors(),
                    )
                    OutlinedButton(
                        onClick = { controller.sendGlobalEmailCode(email) },
                        enabled = !controller.authBusy && email.contains("@"),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(50.dp),
                    ) {
                        Text(if (controller.globalCodeSent) "重新发送" else "发送验证码")
                    }
                }
                Button(
                    onClick = { controller.loginGlobalEmail(email, emailCode) },
                    enabled = !controller.authBusy && email.contains("@") && emailCode.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text(if (controller.authBusy) "正在登录..." else "登录全球区")
                }

                HorizontalDivider(color = P4Palette.BorderSubtle)
                Text("备选方式：官方网页登录", color = P4Palette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("在内置全球官网登录页完成登录并自动保存全球区会话。", color = P4Palette.TextSecondary, fontSize = 12.sp)
                OutlinedButton(
                    onClick = { controller.launchWebSsoLogin(StoreRegion.GLOBAL) },
                    enabled = !controller.authBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("打开全球区官方网页登录")
                }
            }
        }
    }
}

@Composable
private fun P4SignedInBody(account: SignedInAccount, busy: Boolean, onVerify: () -> Unit, onLogout: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("账号标识：${account.displayLabel}", color = P4Palette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text("UID：${account.auth.uid}", color = P4Palette.TextSecondary, fontSize = 13.sp)
        Text("登录方式：${account.loginMethod.labelZh}", color = P4Palette.TextSecondary, fontSize = 12.5.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onVerify, enabled = !busy, shape = RoundedCornerShape(10.dp)) { Text("验证会话状态") }
            Button(
                onClick = onLogout,
                enabled = !busy,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = P4Palette.AccentRed, contentColor = Color.White),
            ) {
                Text("退出${account.region.shortLabel}")
            }
        }
    }
}

@Composable
private fun P4QuickLoginDialog(region: StoreRegion, controller: SpatialStoreController) {
    Dialog(
        onDismissRequest = { controller.dismissLoginDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = P4Palette.BgSidebar,
            border = BorderStroke(1.dp, P4Palette.BorderSubtle),
            modifier = Modifier.width(540.dp),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (region == StoreRegion.CN) {
                    P4CnAccountCard(controller.cnAccount, controller, Modifier.fillMaxWidth())
                } else {
                    P4GlobalAccountCard(controller.globalAccount, controller, Modifier.fillMaxWidth())
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = { controller.dismissLoginDialog() }, shape = RoundedCornerShape(10.dp)) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
private fun p4FieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = P4Palette.TextPrimary,
    unfocusedTextColor = P4Palette.TextPrimary,
    focusedContainerColor = P4Palette.BgRoot,
    unfocusedContainerColor = P4Palette.BgRoot,
    focusedBorderColor = P4Palette.AccentBlue,
    unfocusedBorderColor = P4Palette.BorderSubtle,
    focusedPlaceholderColor = P4Palette.TextMuted,
    unfocusedPlaceholderColor = P4Palette.TextMuted,
)
