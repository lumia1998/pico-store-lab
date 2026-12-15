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
internal fun P4QuickLoginDialog(region: StoreRegion, controller: SpatialStoreController, density: Density) {
    Dialog(
        onDismissRequest = { controller.dismissLoginDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = P4Palette.BgSidebar,
                border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 620.dp),
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (region == StoreRegion.CN) {
                        P4CnAccountCard(controller.cnAccount, controller, Modifier.fillMaxWidth(), horizontalSplit = true)
                    } else {
                        P4GlobalAccountCard(controller.globalAccount, controller, Modifier.fillMaxWidth(), horizontalSplit = true)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(
                            onClick = { controller.dismissLoginDialog() },
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text("关闭", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun P4SelfUpdateDialog(controller: SpatialStoreController, density: Density) {
    val latest = controller.selfUpdateResult?.latest ?: return
    val sizeText = latest.sizeBytes.takeIf { it > 0L }?.let { bytes ->
        String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
    Dialog(
        onDismissRequest = { controller.dismissSelfUpdateDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = P4Palette.BgCard,
                border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .widthIn(max = 560.dp),
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "发现客户端新版本 v${latest.versionName}",
                        color = P4Palette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = buildString {
                            append("当前版本：v${controller.appVersionName} → 最新版本：v${latest.versionName}")
                            if (sizeText != null) append("（$sizeText）")
                            append("\n来源：${latest.sourceLabel} · 下载后自动校验 SHA-256 原地升级")
                        },
                        color = P4Palette.TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                    if (latest.notes.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = P4Palette.BgRoot,
                            border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = latest.notes,
                                color = P4Palette.TextPrimary,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.padding(12.dp),
                            )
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
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) P4Palette.PrimarySurface else P4Palette.BgCardRaised)
                                    .clickable { controller.selectSelfUpdateMirrorMode(mode) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = mode.labelZh,
                                    color = if (selected) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { controller.dismissSelfUpdateDialog() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(40.dp),
                        ) {
                            Text("稍后再说", fontSize = 13.sp)
                        }
                        Button(
                            onClick = { controller.downloadAndInstallSelfUpdate() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(40.dp),
                        ) {
                            Text("立即更新本体", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun P4ConflictInstallDialog(pending: PendingConflictInstall, controller: SpatialStoreController, density: Density) {
    Dialog(
        onDismissRequest = { controller.dismissConflictInstallDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = P4Palette.BgCard,
                border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .widthIn(max = 560.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "签名冲突 · 需先卸载旧版",
                        color = P4Palette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "本机已安装的「${pending.appName}」来自其他渠道，签名与 PICO 官方商店包不一致，Android 系统禁止直接覆盖更新。",
                        color = P4Palette.TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Text(
                        text = "官方新版 APK 已下载并校验完毕，无需重新下载。点击「先卸载旧版」并在系统弹窗确认卸载，返回本应用后将自动继续安装（卸载旧版会清除该应用本地数据）。",
                        color = P4Palette.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    if (pending.detailMessage.isNotBlank()) {
                        Text(
                            text = "系统提示：${pending.detailMessage}",
                            color = P4Palette.TextMuted,
                            fontSize = 11.5.sp,
                        )
                    }
                    Button(
                        onClick = { controller.requestUninstallForConflict() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                    ) {
                        Text("先卸载旧版（卸载后自动安装新版）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { controller.dismissConflictInstallDialog() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(38.dp),
                        ) {
                            Text("取消", fontSize = 12.5.sp)
                        }
                        OutlinedButton(
                            onClick = { controller.retryPendingConflictInstall() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(38.dp),
                        ) {
                            Text("已卸载，立即安装", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun P4RegionRestrictedDialog(prompt: RegionRestrictedPrompt, controller: SpatialStoreController, density: Density) {
    Dialog(
        onDismissRequest = { controller.dismissRegionRestrictedPrompt() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = P4Palette.BgCard,
                border = BorderStroke(1.dp, P4Palette.BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .widthIn(max = 560.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (prompt.needsCfSession) {
                            "下载受限（${prompt.errorCode ?: 110004}）· 可切 CF 节点重试"
                        } else {
                            "下载失败 · 请从网页领取或下载"
                        },
                        color = P4Palette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = prompt.message,
                        color = P4Palette.TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                    )
                    if (prompt.needsCfSession) {
                        Button(
                            onClick = { controller.launchCfSyncForRestrictedPrompt() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                        ) {
                            Text("同步 CF 海外节点并自动重试（推荐）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { controller.openWebClaimForRestrictedPrompt() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(38.dp),
                            ) {
                                Text("官方网页领取", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { controller.openMirrorWebForRestrictedPrompt() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(38.dp),
                            ) {
                                Text("网页版下载", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { controller.dismissRegionRestrictedPrompt() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(38.dp),
                            ) {
                                Text("关闭", fontSize = 12.sp)
                            }
                        }
                    } else {
                        Button(
                            onClick = { controller.openMirrorWebForRestrictedPrompt() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                        ) {
                            Text("前往 pico.kanglives.top 网页下载", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = { controller.openWebClaimForRestrictedPrompt() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(38.dp),
                            ) {
                                Text("官方网页商店领取", fontSize = 12.5.sp)
                            }
                            OutlinedButton(
                                onClick = { controller.dismissRegionRestrictedPrompt() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(38.dp),
                            ) {
                                Text("关闭", fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
