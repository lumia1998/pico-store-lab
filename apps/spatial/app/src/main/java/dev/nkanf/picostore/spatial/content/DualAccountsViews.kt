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

