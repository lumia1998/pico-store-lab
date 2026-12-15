package dev.nkanf.picostore.spatial.content

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SegmentControl
import com.pico.spatial.ui.design.SegmentControlDefaults
import com.pico.spatial.ui.design.SegmentItem
import com.pico.spatial.ui.design.SideNavigation
import com.pico.spatial.ui.design.SideNavigationItem
import com.pico.spatial.ui.design.SideNavigationSection
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.containerCornerRadius
import com.pico.spatial.ui.design.itemContentPadding
import com.pico.spatial.ui.design.textStyle
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import dev.nkanf.picostore.spatial.R
import dev.nkanf.picostore.spatial.platform.SpatialApplication
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.state.NavDestination
import dev.nkanf.picostore.core.state.SpatialStoreController

@Composable
fun HomePage() {
    val context = LocalContext.current
    val controller = remember(context) {
        (context.applicationContext as SpatialApplication).storeController
    }
    SpatialStoreShell(controller)
}

@Composable
fun SpatialStoreShell(controller: SpatialStoreController) {
    val segSize = SegmentControlDefaults.Regular

    Row(modifier = Modifier.fillMaxSize()) {
        SideNavigation(
            modifier = Modifier
                .width(276.dp)
                .fillMaxHeight(),
            header = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(start = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("PICO Store Lab", maxLines = 1, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${controller.activeDevice.displayName} · 2D 空间版",
                            style = PicoTheme.typography.labelMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                            maxLines = 1,
                        )
                    }

                    // Instant CN / Global Store Region Switcher
                    SegmentControl(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(segSize.height),
                        cornerRadius = segSize.containerCornerRadius(),
                    ) {
                        StoreRegion.entries.forEach { region ->
                            SegmentItem(
                                selected = controller.activeRegion == region,
                                onClick = {
                                    controller.switchRegion(region)
                                    if (controller.activeDestination != NavDestination.DISCOVER) {
                                        controller.navigateTo(NavDestination.DISCOVER)
                                    }
                                },
                                title = { Text(region.shortLabel) },
                                contentPadding = segSize.itemContentPadding(),
                                textStyle = segSize.textStyle(),
                            )
                        }
                    }
                }
            },
        ) {
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    NavItem(
                        label = "商店发现",
                        iconRes = R.drawable.ic_nav_store,
                        selected = controller.activeDestination == NavDestination.DISCOVER,
                        badge = null,
                        onClick = { controller.navigateTo(NavDestination.DISCOVER) },
                    )
                    NavItem(
                        label = "本地更新",
                        iconRes = R.drawable.ic_nav_updates,
                        selected = controller.activeDestination == NavDestination.UPDATES,
                        badge = controller.availableUpdates.size.takeIf { it > 0 }?.toString(),
                        onClick = { controller.navigateTo(NavDestination.UPDATES) },
                    )
                    NavItem(
                        label = "我的收藏",
                        iconRes = R.drawable.ic_nav_favorites,
                        selected = controller.activeDestination == NavDestination.FAVORITES,
                        badge = controller.favoriteKeys.size.takeIf { it > 0 }?.toString(),
                        onClick = { controller.navigateTo(NavDestination.FAVORITES) },
                    )

                    Spacer(Modifier.height(10.dp))

                    SideNavigationSection(title = { Text("账号与会话") }) {
                        NavItem(
                            label = "双区账号管理",
                            iconRes = R.drawable.ic_nav_accounts,
                            selected = controller.activeDestination == NavDestination.ACCOUNTS,
                            badge = null,
                            onClick = { controller.navigateTo(NavDestination.ACCOUNTS) },
                        )
                    }
                }

                // Bottom Dual-Region Live Session Status Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PicoTheme.colorScheme.fillTertiary)
                        .spatialHoverEffect()
                        .clickable { controller.navigateTo(NavDestination.ACCOUNTS) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "双区在线状态",
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                    RegionSessionIndicator(
                        regionLabel = "国区 CN",
                        accountLabel = controller.cnAccount?.displayLabel,
                    )
                    RegionSessionIndicator(
                        regionLabel = "全球 Global",
                        accountLabel = controller.globalAccount?.displayLabel,
                    )
                }
            }
        }

        // Main Right Content Pane (isolated slots keep 120ms download progress updates from recomposing lists)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            SpatialActivePageBody(
                controller = controller,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
            SpatialStatusBannerSlot(controller = controller)
            SpatialDownloadFooterSlot(controller = controller)
        }
    }

    SpatialOverlayDialogs(controller = controller)
}

@Composable
private fun SpatialActivePageBody(controller: SpatialStoreController, modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        val detail = controller.selectedDetail
        when {
            detail != null && controller.activeDestination == NavDestination.DISCOVER -> {
                AppDetailView(detail = detail, controller = controller)
            }
            controller.activeDestination == NavDestination.DISCOVER -> {
                DiscoverView(controller = controller)
            }
            controller.activeDestination == NavDestination.UPDATES -> {
                UpdatesView(controller = controller)
            }
            controller.activeDestination == NavDestination.FAVORITES -> {
                FavoritesView(controller = controller)
            }
            controller.activeDestination == NavDestination.ACCOUNTS -> {
                DualAccountsView(controller = controller)
            }
        }
    }
}

@Composable
private fun SpatialStatusBannerSlot(controller: SpatialStoreController) {
    controller.statusBanner?.let { banner ->
        StatusNotificationBar(banner = banner, onDismiss = { controller.dismissBanner() })
    }
}

@Composable
private fun SpatialDownloadFooterSlot(controller: SpatialStoreController) {
    controller.downloadTask?.let { task ->
        DownloadProgressFooter(task = task, onCancel = { controller.cancelActiveDownload() })
    }
}

@Composable
private fun SpatialOverlayDialogs(controller: SpatialStoreController) {
    controller.loginDialogRegion?.let { region ->
        QuickLoginDialog(region = region, controller = controller)
    }

    if (controller.showInstallPermissionDialog) {
        InstallPermissionDialog(controller = controller)
    }

    if (controller.showSelfUpdateDialog && controller.selfUpdateResult?.hasUpdate == true) {
        SelfUpdatePromptDialog(controller = controller)
    }

    controller.pendingConflictInstall?.let { pending ->
        ConflictInstallDialog(pending = pending, controller = controller)
    }

    controller.regionRestrictedPrompt?.let { prompt ->
        RegionRestrictedDialog(prompt = prompt, controller = controller)
    }
}

@Composable
private fun NavItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    badge: String?,
    onClick: () -> Unit,
) {
    SideNavigationItem(
        selected = selected,
        leading = {
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(PicoTheme.colorScheme.fillSecondary)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badge,
                        style = PicoTheme.typography.labelSmall,
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun RegionSessionIndicator(regionLabel: String, accountLabel: String?) {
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
                .background(
                    if (online) PicoTheme.colorScheme.passable else PicoTheme.colorScheme.labelQuaternary,
                ),
        )
        Text(
            text = regionLabel,
            style = PicoTheme.typography.labelSmall,
            color = PicoTheme.colorScheme.labelSecondary,
        )
        Text(
            text = accountLabel ?: "未登录",
            style = PicoTheme.typography.labelSmall,
            color = if (online) PicoTheme.colorScheme.labelPrimary else PicoTheme.colorScheme.labelTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
