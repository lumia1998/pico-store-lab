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
internal fun P4DualAccountsView(controller: SpatialStoreController, wide: Boolean = true) {
    var selectedTab by rememberSaveable { mutableStateOf(controller.activeRegion) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("双区账号并行管理", color = P4Palette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    "中国区与全球区会话独立加密保存，可同时在线无需重登",
                    color = P4Palette.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!wide) {
                Row(
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(P4Palette.BgCard)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    StoreRegion.entries.forEach { region ->
                        val active = selectedTab == region
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) P4Palette.PrimarySurface else Color.Transparent)
                                .clickable { selectedTab = region }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = region.shortLabel,
                                color = if (active) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = P4Palette.BorderSubtle)
        if (wide) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                P4CnAccountCard(controller.cnAccount, controller, Modifier.weight(1f), horizontalSplit = false)
                P4GlobalAccountCard(controller.globalAccount, controller, Modifier.weight(1f), horizontalSplit = false)
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                if (selectedTab == StoreRegion.CN) {
                    P4CnAccountCard(controller.cnAccount, controller, Modifier.fillMaxWidth(), horizontalSplit = true)
                } else {
                    P4GlobalAccountCard(controller.globalAccount, controller, Modifier.fillMaxWidth(), horizontalSplit = true)
                }
            }
        }
    }
}

@Composable
internal fun P4CnAccountCard(
    account: SignedInAccount?,
    controller: SpatialStoreController,
    modifier: Modifier = Modifier,
    horizontalSplit: Boolean = false,
) {
    var countryCode by rememberSaveable { mutableStateOf("86") }
    var mobile by rememberSaveable { mutableStateOf("") }
    var smsCode by rememberSaveable { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("中国区账号 (CN)", color = P4Palette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("appstore-cn.picoxr.com", color = P4Palette.TextSecondary, fontSize = 11.sp)
                }
                P4Badge(
                    if (account != null) "已登录在线" else "未登录",
                    if (account != null) P4Palette.PrimarySurface else P4Palette.BgCardRaised,
                    if (account != null) P4Palette.PrimaryContent else P4Palette.TextSecondary,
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
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = P4Palette.BgCardRaised,
                        border = BorderStroke(1.dp, P4Palette.StatusError.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(hint, color = P4Palette.StatusError, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                            Button(
                                onClick = { controller.launchWebSsoLogin(StoreRegion.CN) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Text("网页登录", fontSize = 12.sp)
                            }
                        }
                    }
                }

                val smsSection: @Composable (Modifier) -> Unit = { mod ->
                    Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("方式一：手机号短信直登", color = P4Palette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            P4CompactInput(
                                value = countryCode,
                                onValueChange = { countryCode = it.filter(Char::isDigit).take(3) },
                                placeholder = "86",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(62.dp),
                            )
                            P4CompactInput(
                                value = mobile,
                                onValueChange = { mobile = it.filter(Char::isDigit).take(14) },
                                placeholder = "中国区手机号",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            P4CompactInput(
                                value = smsCode,
                                onValueChange = { smsCode = it.filter(Char::isDigit).take(6) },
                                placeholder = "6 位验证码",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { controller.sendCnSmsCode(countryCode, mobile) },
                                enabled = !controller.authBusy && mobile.length >= 5,
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.height(38.dp),
                            ) {
                                Text(if (controller.cnSmsTicket != null) "重发" else "发验证码", fontSize = 12.sp)
                            }
                        }
                        Button(
                            onClick = { controller.loginCnSms(countryCode, mobile, smsCode) },
                            enabled = !controller.authBusy && mobile.length >= 5 && smsCode.length == 6 && controller.cnSmsTicket != null,
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.fillMaxWidth().height(38.dp),
                        ) {
                            Text(if (controller.authBusy) "正在登录..." else "短信登录中国区", fontSize = 12.5.sp)
                        }
                    }
                }

                val ssoSection: @Composable (Modifier) -> Unit = { mod ->
                    Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("方式二：官方 SSO 网页登录（推荐）", color = P4Palette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "支持短信/密码/滑块验证，登录完成后自动捕获会话并返回。",
                            color = P4Palette.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                        OutlinedButton(
                            onClick = { controller.launchWebSsoLogin(StoreRegion.CN) },
                            enabled = !controller.authBusy,
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.fillMaxWidth().height(38.dp),
                        ) {
                            Text("打开中国区官方网页登录", fontSize = 12.5.sp)
                        }
                    }
                }

                if (horizontalSplit) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        smsSection(Modifier.weight(1.25f))
                        ssoSection(Modifier.weight(1f))
                    }
                } else {
                    smsSection(Modifier.fillMaxWidth())
                    HorizontalDivider(color = P4Palette.BorderSubtle)
                    ssoSection(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
internal fun P4GlobalAccountCard(
    account: SignedInAccount?,
    controller: SpatialStoreController,
    modifier: Modifier = Modifier,
    horizontalSplit: Boolean = false,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var emailCode by rememberSaveable { mutableStateOf("") }
    var loginTab by rememberSaveable { mutableStateOf(0) } // 0 = Web SSO, 1 = Email+Password, 2 = Email OTP

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = P4Palette.BgCard,
        border = BorderStroke(1.dp, P4Palette.BorderSubtle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("全球区账号 (Global)", color = P4Palette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("appstore-us.picoxr.com", color = P4Palette.TextSecondary, fontSize = 11.sp)
                }
                P4Badge(
                    if (account != null) "已登录在线" else "未登录",
                    if (account != null) P4Palette.PrimarySurface else P4Palette.BgCardRaised,
                    if (account != null) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                )
            }
            HorizontalDivider(color = P4Palette.BorderSubtle)

            if (account != null) {
                P4SignedInBody(
                    account = account,
                    busy = controller.authBusy,
                    onVerify = { controller.verifyRegionAccount(StoreRegion.GLOBAL) },
                    onLogout = { controller.logout(StoreRegion.GLOBAL) },
                    onSyncCf = { controller.launchCfMirrorSync() },
                )
            } else {
                controller.globalRiskControlHint?.let { hint ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = P4Palette.BgCardRaised,
                        border = BorderStroke(1.dp, P4Palette.StatusError.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(hint, color = P4Palette.StatusError, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                            Button(
                                onClick = { controller.launchWebSsoLogin(StoreRegion.GLOBAL) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Text("网页登录", fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Clean 3-mode switcher: Web SSO (Recommended) / Password / Email OTP (Auto CF fallback)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(P4Palette.BgRoot)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("官方网页", "邮箱密码", "邮箱验证码").forEachIndexed { idx, label ->
                        val active = loginTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) P4Palette.PrimarySurface else Color.Transparent)
                                .clickable { loginTab = idx }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (active) P4Palette.PrimaryContent else P4Palette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }

                when (loginTab) {
                    0 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("内置全球官方网页登录（推荐）", color = P4Palette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "支持邮箱/密码/验证码/滑块/第三方登录，不易触发风控，登录成功后自动保存全球区会话。",
                                color = P4Palette.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                            Button(
                                onClick = { controller.launchWebSsoLogin(StoreRegion.GLOBAL) },
                                enabled = !controller.authBusy,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.fillMaxWidth().height(38.dp),
                            ) {
                                Text("打开全球区官方网页登录", fontSize = 12.5.sp)
                            }
                            OutlinedButton(
                                onClick = { controller.launchCfMirrorSync() },
                                enabled = !controller.authBusy,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.fillMaxWidth().height(36.dp),
                            ) {
                                Text("或通过 CF 海外节点登录（免 110004）", fontSize = 12.sp)
                            }
                        }
                    }
                    1 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("全球账号邮箱 + 密码直登", color = P4Palette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            P4CompactInput(
                                value = email,
                                onValueChange = { email = it },
                                placeholder = "PICO 全球账号注册邮箱",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            P4CompactInput(
                                value = password,
                                onValueChange = { password = it },
                                placeholder = "账号登录密码",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = { controller.loginGlobalPassword(email, password) },
                                enabled = !controller.authBusy && email.contains("@") && password.isNotEmpty(),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.fillMaxWidth().height(38.dp),
                            ) {
                                Text(if (controller.authBusy) "正在登录..." else "密码登录全球区", fontSize = 12.5.sp)
                            }
                        }
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("邮箱验证码登录（风控自动切 CF 海外节点）", color = P4Palette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            P4CompactInput(
                                value = email,
                                onValueChange = { email = it },
                                placeholder = "PICO 全球账号注册邮箱",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                P4CompactInput(
                                    value = emailCode,
                                    onValueChange = { emailCode = it.trim() },
                                    placeholder = "邮件验证码",
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = { controller.sendGlobalEmailCode(email) },
                                    enabled = !controller.authBusy && email.contains("@"),
                                    shape = RoundedCornerShape(9.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.height(38.dp),
                                ) {
                                    Text(if (controller.globalCodeSent) "重发" else "发验证码", fontSize = 12.sp)
                                }
                            }
                            Button(
                                onClick = { controller.loginGlobalEmail(email, emailCode) },
                                enabled = !controller.authBusy && email.contains("@") && emailCode.isNotBlank(),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.fillMaxWidth().height(38.dp),
                            ) {
                                Text(if (controller.authBusy) "正在登录..." else "验证码登录全球区", fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun P4SignedInBody(
    account: SignedInAccount,
    busy: Boolean,
    onVerify: () -> Unit,
    onLogout: () -> Unit,
    onSyncCf: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("账号标识：${account.displayLabel}", color = P4Palette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text("UID：${account.auth.uid}", color = P4Palette.TextSecondary, fontSize = 12.5.sp)
        Text("登录方式：${account.loginMethod.labelZh}", color = P4Palette.TextSecondary, fontSize = 12.sp)
        if (account.region == StoreRegion.GLOBAL) {
            Text(
                text = if (account.auth.hasCfSession) {
                    "CF 海外兜底：已同步（遇 110004 自动切 CF 拿官链）"
                } else {
                    "CF 海外兜底：未同步（大陆 IP 遇 110004 可点击下方同步）"
                },
                color = P4Palette.TextSecondary,
                fontSize = 11.5.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onVerify, enabled = !busy, shape = RoundedCornerShape(9.dp)) { Text("验证会话", fontSize = 12.sp) }
            if (account.region == StoreRegion.GLOBAL && onSyncCf != null) {
                OutlinedButton(onClick = onSyncCf, enabled = !busy, shape = RoundedCornerShape(9.dp)) {
                    Text(if (account.auth.hasCfSession) "更新 CF 会话" else "同步 CF 节点", fontSize = 12.sp)
                }
            }
            Button(
                onClick = onLogout,
                enabled = !busy,
                shape = RoundedCornerShape(9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = P4Palette.BgCardRaised, contentColor = P4Palette.StatusError),
            ) {
                Text("退出", fontSize = 12.sp)
            }
        }
    }
}

