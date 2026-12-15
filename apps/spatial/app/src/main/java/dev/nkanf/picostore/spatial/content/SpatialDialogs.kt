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
