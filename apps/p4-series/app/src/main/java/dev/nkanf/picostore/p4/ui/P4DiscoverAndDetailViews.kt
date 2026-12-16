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
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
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
internal fun P4DiscoverView(controller: SpatialStoreController) {
    val visibleApps = remember(controller.catalogApps, controller.priceFilter) {
        controller.visibleCatalogApps()
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(controller.activeRegion, controller.activeDevice, controller.submittedSearch, controller.catalogRevision) {
        gridState.scrollToItem(0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Single-row OS 6-style Header + Search
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = controller.activeRegion.labelZh,
                    color = P4Palette.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text = if (controller.submittedSearch.isNotBlank()) {
                        "搜索「${controller.submittedSearch}」  ${visibleApps.size} 项结果"
                    } else {
                        "${controller.activeDevice.displayName} (${controller.activeDevice.code})  ${visibleApps.size} 款应用"
                    },
                    color = P4Palette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            P4CompactInput(
                value = controller.searchQuery,
                onValueChange = { controller.searchQuery = it },
                placeholder = "搜索${controller.activeRegion.shortLabel}应用...",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { controller.submitSearch(controller.searchQuery) }),
                modifier = Modifier.width(240.dp),
            )
            Button(
                onClick = { controller.submitSearch(controller.searchQuery) },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp),
            ) {
                Text("搜索", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            IconButton(
                onClick = {
                    if (controller.submittedSearch.isNotBlank()) controller.submitSearch("")
                    else controller.loadActiveRegionCatalog(forceRefresh = true)
                },
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(P4Palette.BgCard),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = "刷新",
                    tint = P4Palette.TextPrimary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }

        // Price filter + Headset selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(P4Palette.BgCard)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PriceFilter.entries.forEach { filter ->
                    val selected = controller.priceFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) P4Palette.PrimarySurface else Color.Transparent)
                            .clickable { controller.selectPriceFilter(filter) }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = filter.labelZh,
                            color = if (selected) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("头显目录：", color = P4Palette.TextSecondary, fontSize = 12.sp)
                PicoDevice.entries.forEach { device ->
                    val active = controller.activeDevice == device
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) P4Palette.PrimarySurface else P4Palette.BgCard)
                            .clickable { controller.selectDevice(device) }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = device.displayName.removePrefix("PICO "),
                            color = if (active) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
                if (controller.activeRegion == StoreRegion.GLOBAL) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (controller.useGlobalSearchMirror) P4Palette.BgSelected else P4Palette.BgCard)
                            .clickable { controller.toggleGlobalSearchMirror() }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (controller.useGlobalSearchMirror) "全球镜像: 开" else "全球镜像: 关",
                            color = if (controller.useGlobalSearchMirror) P4Palette.TextPrimary else P4Palette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = P4Palette.BorderSubtle)

        if (controller.detailLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = P4Palette.TextSecondary)
                    Text("正在读取应用详情...", color = P4Palette.TextSecondary)
                }
            }
            return
        }

        val err = controller.catalogError
        if (err != null && visibleApps.isEmpty() && !controller.catalogLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(err, color = P4Palette.StatusError, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Button(onClick = { controller.retryCatalog() }) { Text("重新加载") }
                }
            }
            return
        }

        if (controller.catalogHasMore && !controller.catalogLoading && err == null) {
            LaunchedEffect(gridState, controller.catalogBatchId, controller.priceFilter) {
                if (visibleApps.isNotEmpty()) {
                    snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                        .first { it >= 0 && it >= visibleApps.size - 7 }
                }
                controller.loadMoreCatalog()
            }
        }

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 250.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (controller.catalogLoading && visibleApps.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = P4Palette.TextSecondary)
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

            if (visibleApps.isEmpty() && !controller.catalogLoading && !controller.catalogHasMore) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("未找到符合条件的应用", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("可尝试更换关键词、切换国区/全球区，或切换为「全部」价格筛选。", color = P4Palette.TextSecondary)
                        if (controller.submittedSearch.isNotBlank()) {
                            Button(onClick = { controller.submitSearch("") }) { Text("返回全部应用") }
                        }
                    }
                }
            }

            if (visibleApps.isNotEmpty() && (controller.catalogLoading || err != null)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        if (err != null) {
                            Button(onClick = { controller.retryCatalog() }) { Text("重试加载") }
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun P4DetailView(detail: PublicItem, controller: SpatialStoreController) {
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
                fontSize = 16.sp,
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
                    containerColor = if (isFav) P4Palette.PrimarySurface else P4Palette.BgCardRaised,
                    contentColor = if (isFav) P4Palette.PrimaryContent else P4Palette.TextPrimary,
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
                border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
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
                        Text(detail.name, color = P4Palette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = listOf(detail.publisher, detail.genres).filter { it.isNotBlank() }.joinToString("  ")
                                .ifBlank { detail.packageName },
                            color = P4Palette.TextSecondary,
                            fontSize = 12.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            P4Badge(formatPriceDisplay(detail.price, detail.currency), P4Palette.BgCardRaised, P4Palette.TextPrimary)
                            P4Badge(
                                if (detail.appVersion.isNotBlank()) "v${detail.appVersion} (${detail.versionCode})" else "版本码 ${detail.versionCode}",
                                P4Palette.BgCardRaised,
                                P4Palette.TextSecondary,
                            )
                            if (detail.score != null) {
                                P4Badge("★ ${String.format(Locale.US, "%.1f", detail.score)}", P4Palette.BgCardRaised, P4Palette.TextPrimary)
                            }
                        }
                        if (installed != null) {
                            Text(
                                text = if (hasUpdate) {
                                    "本机已安装：v${installed.versionName} (${installed.versionCode}) → 可更新至 ${detail.versionCode}"
                                } else {
                                    "本机已安装：v${installed.versionName} (${installed.versionCode})（已是最新）"
                                },
                                color = if (hasUpdate) P4Palette.TextPrimary else P4Palette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val primaryLabel = when {
                            downloadingThis -> "正在处理中..."
                            !isSignedIn -> "登录${detail.region.shortLabel}后获取"
                            detail.requiresPurchase -> "前往购买"
                            !detail.isFree && !detail.isOwned -> "核对购买状态"
                            hasUpdate -> "下载并更新"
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
                    border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
                    modifier = Modifier.weight(2f),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("应用简介", color = P4Palette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = detail.description.ifBlank { detail.summary.ifBlank { "暂无简介" } },
                            color = P4Palette.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 20.sp,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = P4Palette.BgCard,
                    border = BorderStroke(0.5.dp, P4Palette.BorderSubtle),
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
                                "${regionAccount.displayLabel} (${detail.entitlementLabel})"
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
        Text(label, color = P4Palette.TextMuted, fontSize = 12.sp)
        Text(value, color = P4Palette.TextPrimary, fontSize = 12.sp)
    }
}

