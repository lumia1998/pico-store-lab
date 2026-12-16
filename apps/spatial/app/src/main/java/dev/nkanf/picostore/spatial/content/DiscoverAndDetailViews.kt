package dev.nkanf.picostore.spatial.content

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Chip
import com.pico.spatial.ui.design.CircularProgressIndicator
import com.pico.spatial.ui.design.Divider
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SearchField
import com.pico.spatial.ui.design.SegmentControl
import com.pico.spatial.ui.design.SegmentControlDefaults
import com.pico.spatial.ui.design.SegmentItem
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TitleAlignment
import com.pico.spatial.ui.design.TitleBar
import com.pico.spatial.ui.design.ToggleableChip
import com.pico.spatial.ui.design.containerCornerRadius
import com.pico.spatial.ui.design.itemContentPadding
import com.pico.spatial.ui.design.textStyle
import dev.nkanf.picostore.spatial.R
import dev.nkanf.picostore.core.data.StoreImageLoader
import dev.nkanf.picostore.core.sdk.PicoDevice
import dev.nkanf.picostore.core.sdk.PublicItem
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.sdk.formatPriceDisplay
import dev.nkanf.picostore.core.state.PriceFilter
import dev.nkanf.picostore.core.state.SpatialStoreController
import java.util.Locale

@Composable
fun DiscoverView(controller: SpatialStoreController) {
    val visibleApps = remember(controller.catalogApps, controller.priceFilter) {
        controller.visibleCatalogApps()
    }
    val segSize = SegmentControlDefaults.Small

    Column(modifier = Modifier.fillMaxSize()) {
        TitleBar(
            modifier = Modifier.fillMaxWidth(),
            titleAlignment = TitleAlignment.Center,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = controller.activeRegion.labelZh,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = if (controller.submittedSearch.isNotBlank()) {
                                "搜索「${controller.submittedSearch}」  ${visibleApps.size} 项结果"
                            } else {
                                "${controller.activeDevice.displayName} (${controller.activeDevice.code})  ${visibleApps.size} 款应用"
                            },
                            style = PicoTheme.typography.bodySmall,
                            color = PicoTheme.colorScheme.labelSecondary,
                            maxLines = 1,
                        )
                    }
                    SearchField(
                        value = controller.searchQuery,
                        onValueChange = { controller.searchQuery = it },
                        onSearch = { controller.submitSearch(it) },
                        modifier = Modifier.width(260.dp),
                        placeholder = {
                            Text(
                                text = "搜索${controller.activeRegion.shortLabel}应用...",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                    Button(
                        onClick = { controller.submitSearch(controller.searchQuery) },
                        size = ButtonDefaults.Small,
                    ) {
                        Text("搜索")
                    }
                    IconButton(
                        onClick = {
                            if (controller.submittedSearch.isNotBlank()) {
                                controller.submitSearch("")
                            } else {
                                controller.loadActiveRegionCatalog(forceRefresh = true)
                            }
                        },
                        size = IconButtonDefaults.Small,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "刷新目录",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
        )

        // Filter row: Price filter + Target Headset switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentControl(
                modifier = Modifier
                    .width(220.dp)
                    .height(segSize.height),
                cornerRadius = segSize.containerCornerRadius(),
            ) {
                PriceFilter.entries.forEach { filter ->
                    SegmentItem(
                        selected = controller.priceFilter == filter,
                        onClick = { controller.selectPriceFilter(filter) },
                        title = { Text(filter.labelZh) },
                        contentPadding = segSize.itemContentPadding(),
                        textStyle = segSize.textStyle(),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "头显目录：",
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
                PicoDevice.entries.forEach { device ->
                    ToggleableChip(
                        label = { Text(device.displayName.removePrefix("PICO ")) },
                        isToggleOn = controller.activeDevice == device,
                        onClick = { controller.selectDevice(device) },
                    )
                }
                if (controller.activeRegion == StoreRegion.GLOBAL) {
                    ToggleableChip(
                        label = {
                            Text(if (controller.useGlobalSearchMirror) "全球镜像: 开" else "全球镜像: 关")
                        },
                        isToggleOn = controller.useGlobalSearchMirror,
                        onClick = { controller.toggleGlobalSearchMirror() },
                    )
                }
            }
        }

        Divider(modifier = Modifier.fillMaxWidth())

        if (controller.detailLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text("正在读取应用详情...", style = PicoTheme.typography.bodyMedium, color = PicoTheme.colorScheme.labelSecondary)
                }
            }
            return
        }

        val err = controller.catalogError
        if (err != null && visibleApps.isEmpty() && !controller.catalogLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(err, style = PicoTheme.typography.titleMedium, color = PicoTheme.colorScheme.error)
                    Button(onClick = { controller.retryCatalog() }) {
                        Text("重新加载")
                    }
                }
            }
            return
        }

        val gridState = rememberLazyGridState()
        LaunchedEffect(controller.activeRegion, controller.activeDevice, controller.submittedSearch, controller.catalogRevision) {
            gridState.scrollToItem(0)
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
            columns = GridCells.Adaptive(minSize = 270.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (controller.catalogLoading && visibleApps.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            items(visibleApps, key = { "${it.region.wireName}:${it.itemId}" }) { app ->
                AppGridCard(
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("未找到符合条件的应用", style = PicoTheme.typography.titleLarge)
                        Text(
                            text = "可尝试更换关键词、切换国区/全球区，或清除价格筛选。",
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                        if (controller.submittedSearch.isNotBlank()) {
                            Button(onClick = { controller.submitSearch("") }) {
                                Text("返回全部应用")
                            }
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
fun AppDetailView(detail: PublicItem, controller: SpatialStoreController) {
    val installed = controller.selectedDetailInstalled
    val regionAccount = controller.accountFor(detail.region)
    val isSignedIn = regionAccount != null
    val hasUpdate = installed != null && detail.versionCode > installed.versionCode
    val isFav = controller.isFavorite(detail.region, detail.itemId)
    val downloadingThis = controller.downloadTask?.packageName == detail.packageName && controller.downloadTask?.isActive == true

    Column(modifier = Modifier.fillMaxSize()) {
        // Explicit Back button — Spatial apps must never rely on system Back.
        TitleBar(
            modifier = Modifier.fillMaxWidth(),
            titleAlignment = TitleAlignment.Center,
            leadingActions = {
                Button(
                    onClick = { controller.closeDetail() },
                    size = ButtonDefaults.Small,
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "返回商店",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                ) {
                    Text("返回商店")
                }
            },
            title = {
                Text(
                    text = detail.name,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingActions = {
                RegionTagChip(detail.region)
                Button(
                    onClick = { controller.toggleFavorite(detail) },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isFav) PicoTheme.colorScheme.fillPrimary else PicoTheme.colorScheme.fillSecondary,
                        contentColor = if (isFav) PicoTheme.colorScheme.labelPrimaryLight else PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text(if (isFav) "已收藏" else "收藏")
                }
                IconButton(
                    onClick = { controller.refreshSelectedDetail() },
                    size = IconButtonDefaults.Small,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = "刷新详情",
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )

        Divider(modifier = Modifier.fillMaxWidth())

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Top Hero Section
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(PicoTheme.colorScheme.fillTertiary)
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StoreRemoteImage(
                    url = detail.iconUrl ?: detail.coverUrl,
                    fallbackUrl = detail.coverUrl,
                    fallbackText = detail.name,
                    imageLoader = controller.imageLoader,
                    modifier = Modifier.size(104.dp),
                    cornerRadius = 22.dp,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = detail.name,
                        style = PicoTheme.typography.headlineMedium,
                        color = PicoTheme.colorScheme.labelPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = listOf(detail.publisher, detail.genres).filter { it.isNotBlank() }.joinToString("  ")
                            .ifBlank { detail.packageName },
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Chip(
                            label = { Text(formatPriceDisplay(detail.price, detail.currency)) },
                            onClick = null,
                        )
                        Chip(
                            label = {
                                Text(
                                    if (detail.appVersion.isNotBlank()) {
                                        "商店 v${detail.appVersion} (${detail.versionCode})"
                                    } else {
                                        "版本码 ${detail.versionCode}"
                                    },
                                )
                            },
                            onClick = null,
                        )
                        if (detail.score != null) {
                            Chip(
                                label = { Text("★ ${String.format(Locale.US, "%.1f", detail.score)}") },
                                onClick = null,
                            )
                        }
                        if (detail.ageRating.isNotBlank()) {
                            Chip(label = { Text(detail.ageRating) }, onClick = null)
                        }
                    }

                    if (installed != null) {
                        Text(
                            text = if (hasUpdate) {
                                "本机已安装：v${installed.versionName} (${installed.versionCode}) → 可更新至 ${detail.versionCode}"
                            } else {
                                "本机已安装：v${installed.versionName} (${installed.versionCode})（已是最新）"
                            },
                            style = PicoTheme.typography.labelMedium,
                            color = if (hasUpdate) PicoTheme.colorScheme.labelPrimary else PicoTheme.colorScheme.labelSecondary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Action Column
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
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
                        size = ButtonDefaults.Regular,
                    ) {
                        Text(primaryLabel)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (installed != null) {
                            Button(
                                onClick = { controller.openInstalledApp(detail.packageName) },
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PicoTheme.colorScheme.fillSecondary,
                                    contentColor = PicoTheme.colorScheme.labelPrimary,
                                ),
                            ) {
                                Text("打开应用")
                            }
                        }
                        Button(
                            onClick = { controller.openWebStorePurchase(detail) },
                            size = ButtonDefaults.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillSecondary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text("网页商店详情")
                        }
                    }
                }
            }

            // Cover / Screenshots Strip
            val mediaUrls = buildList {
                detail.coverUrl?.let(::add)
                detail.screenshots.forEach { if (it !in this) add(it) }
            }
            if (mediaUrls.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "应用预览截图",
                        style = PicoTheme.typography.titleMedium,
                        color = PicoTheme.colorScheme.labelPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(mediaUrls) { url ->
                            StoreRemoteImage(
                                url = url,
                                fallbackText = detail.name,
                                imageLoader = controller.imageLoader,
                                modifier = Modifier
                                    .width(340.dp)
                                    .height(192.dp),
                                cornerRadius = 14.dp,
                                contentScale = ContentScale.Crop,
                                maxDimPx = StoreImageLoader.DETAIL_BANNER_PX,
                            )
                        }
                    }
                }
            }

            // Description & Metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(2f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PicoTheme.colorScheme.fillTertiary)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "应用简介",
                        style = PicoTheme.typography.titleMedium,
                        color = PicoTheme.colorScheme.labelPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = detail.description.ifBlank { detail.summary.ifBlank { "暂无简介" } },
                        style = PicoTheme.typography.bodyMediumMultiline,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PicoTheme.colorScheme.fillTertiary)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "技术信息",
                        style = PicoTheme.typography.titleMedium,
                        color = PicoTheme.colorScheme.labelPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    MetaRow("包名", detail.packageName)
                    MetaRow("Item ID", detail.itemId)
                    MetaRow("所属商店", detail.region.labelZh)
                    if (detail.supportedPlatforms.isNotBlank()) {
                        MetaRow("支持头显", detail.supportedPlatforms)
                    }
                    MetaRow(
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

@Composable
private fun MetaRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = PicoTheme.typography.labelSmall, color = PicoTheme.colorScheme.labelTertiary)
        Text(value, style = PicoTheme.typography.bodySmall, color = PicoTheme.colorScheme.labelPrimary)
    }
}
