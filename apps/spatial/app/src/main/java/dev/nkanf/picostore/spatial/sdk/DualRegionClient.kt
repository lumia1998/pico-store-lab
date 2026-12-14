package dev.nkanf.picostore.spatial.sdk

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class StoreResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, List<String>> = emptyMap(),
) {
    fun header(name: String): String =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull().orEmpty()

    fun headerValues(name: String): List<String> =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()

    fun setCookies(): Map<String, String> = buildMap {
        headerValues("Set-Cookie").forEach { line ->
            val pair = line.substringBefore(';')
            val sep = pair.indexOf('=')
            if (sep > 0) {
                val key = pair.substring(0, sep).trim()
                val value = pair.substring(sep + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) put(key, value)
            }
        }
    }
}

fun interface StoreTransport {
    fun execute(request: RequestSpec, retries: Int): StoreResponse
}

object HttpStoreTransport : StoreTransport {
    override fun execute(request: RequestSpec, retries: Int): StoreResponse {
        require(retries > 0) { "at least one request attempt required" }
        var lastError: Exception? = null
        repeat(retries) { attempt ->
            try {
                val connection = URL(request.url).openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = request.method
                    connection.connectTimeout = 25_000
                    connection.readTimeout = 25_000
                    connection.instanceFollowRedirects = request.followRedirects
                    request.headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                    if (request.method == "POST") {
                        connection.doOutput = true
                        connection.outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
                    }
                    val status = connection.responseCode
                    if (status >= 400) {
                        if (status < 500 && status != 429) throw StoreApiException("PICO HTTP $status", status)
                        throw IOException("PICO HTTP $status")
                    }
                    val stream = runCatching { connection.inputStream }.getOrNull()
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    require(body.length <= 8 * 1024 * 1024) { "PICO response too large" }
                    return StoreResponse(
                        status = status,
                        body = body,
                        headers = connection.headerFields.filterKeys { !it.isNullOrEmpty() },
                    )
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                if (error is StoreApiException) throw error
                lastError = error
                if (attempt + 1 < retries) Thread.sleep((attempt + 1).coerceAtMost(4) * 800L)
            }
        }
        throw StoreApiException("网络请求失败：${lastError?.message ?: "请检查网络连接"}", cause = lastError)
    }
}

class DualRegionClient(
    private val transport: StoreTransport = HttpStoreTransport,
) {
    fun search(
        word: String,
        config: StoreConfig,
        nextId: Int = 1,
        size: Int = 20,
        auth: PicoAuth? = null,
        useGlobalWebMirror: Boolean = true,
    ): SearchPage {
        if (config.region == StoreRegion.GLOBAL && useGlobalWebMirror && nextId == 1) {
            val mirrored = runCatching {
                val resp = transport.execute(DualRegionProtocol.webMirrorSearchRequest(word, config), 1)
                DualRegionProtocol.parseWebMirrorSearchResults(resp.body, config.region)
            }.getOrNull()
            if (mirrored != null && mirrored.items.isNotEmpty()) {
                return mirrored
            }
        }
        val usableAuth = auth?.takeIf { it.isUsable }
        if (usableAuth != null) {
            val authed = runCatching {
                DualRegionProtocol.parseSearchResults(
                    transport.execute(DualRegionProtocol.searchRequest(word, config, nextId, size, usableAuth), 2).body,
                    config.region,
                )
            }.getOrNull()
            if (authed != null) return authed
        }
        return DualRegionProtocol.parseSearchResults(
            transport.execute(DualRegionProtocol.searchRequest(word, config, nextId, size, auth = null), 3).body,
            config.region,
        )
    }

    fun sectionPage(
        sectionId: Int,
        config: StoreConfig,
        page: Int = 1,
        size: Int = 40,
        auth: PicoAuth? = null,
    ): SectionPage {
        val usableAuth = auth?.takeIf { it.isUsable }
        if (usableAuth != null) {
            val authed = runCatching {
                DualRegionProtocol.parseSectionPage(
                    transport.execute(DualRegionProtocol.sectionRequest(sectionId, config, page, size, usableAuth), 2).body,
                    config.region,
                )
            }.getOrNull()
            if (authed != null) return authed
        }
        return DualRegionProtocol.parseSectionPage(
            transport.execute(DualRegionProtocol.sectionRequest(sectionId, config, page, size, auth = null), 3).body,
            config.region,
        )
    }

    fun browseCatalog(
        config: StoreConfig,
        page: Int = 1,
        size: Int = 36,
        auth: PicoAuth? = null,
    ): SectionPage {
        val merged = linkedMapOf<String, StoreAppSummary>()
        var hasMore = false
        for (sectionId in config.sectionIds) {
            val result = sectionPage(sectionId, config, page = page, size = size, auth = auth)
            result.items.forEach { merged.putIfAbsent(it.itemId, it) }
            if (result.hasMore) hasMore = true
        }
        return SectionPage(merged.values.toList(), hasMore)
    }

    fun webMirrorCatalogByPackage(config: StoreConfig): Map<String, PublicItem> {
        val resp = transport.execute(DualRegionProtocol.webMirrorCatalogRequest(config), 1)
        return DualRegionProtocol.parseWebMirrorCatalog(resp.body, config).associateBy { it.packageName }
    }

    fun itemByPackage(packageName: String, config: StoreConfig, auth: PicoAuth? = null): PublicItem =
        DualRegionProtocol.parseItemByPackage(
            transport.execute(DualRegionProtocol.itemByPackageRequest(packageName, config, auth), 2).body,
            expectedPackageName = packageName,
            config = config,
        )

    fun item(
        target: StoreTarget,
        config: StoreConfig,
        auth: PicoAuth? = null,
        useGlobalWebMirror: Boolean = true,
    ): PublicItem {
        val usableAuth = auth?.takeIf { it.isUsable }
        if (config.region == StoreRegion.GLOBAL && useGlobalWebMirror) {
            if (usableAuth != null) {
                // Prefer direct authenticated lookup first so real entitlementStatus is preserved.
                val direct = runCatching {
                    DualRegionProtocol.parseItemByPackage(
                        transport.execute(DualRegionProtocol.itemByPackageRequest(target.packageName, config, usableAuth), 2).body,
                        expectedPackageName = target.packageName,
                        config = config,
                        expectedItemId = target.itemId,
                    )
                }.getOrNull()
                if (direct != null) return direct
                // If direct lookup fails (e.g. China IP geo-block), fall back to lightweight /api/item metadata mirror.
                val mirrored = runCatching {
                    val resp = transport.execute(DualRegionProtocol.webMirrorItemRequest(target, config), 1)
                    DualRegionProtocol.parseWebMirrorItem(resp.body, config, target)
                }.getOrNull()
                if (mirrored != null) return mirrored
            } else {
                // Anonymous Global browse: try lightweight /api/item mirror first so China IP opens details immediately.
                val mirrored = runCatching {
                    val resp = transport.execute(DualRegionProtocol.webMirrorItemRequest(target, config), 1)
                    DualRegionProtocol.parseWebMirrorItem(resp.body, config, target)
                }.getOrNull()
                if (mirrored != null) return mirrored
            }
        }
        return DualRegionProtocol.parseItemByPackage(
            transport.execute(DualRegionProtocol.itemByPackageRequest(target.packageName, config, usableAuth), 3).body,
            expectedPackageName = target.packageName,
            config = config,
            expectedItemId = target.itemId,
        )
    }

    fun acquireFree(item: PublicItem, auth: PicoAuth, config: StoreConfig): String =
        DualRegionProtocol.parseFreeAcquisition(
            transport.execute(DualRegionProtocol.freeAcquisitionRequest(auth, item, config), 1).body,
        )

    private fun candidateConfigsForDownload(config: StoreConfig): List<StoreConfig> = buildList {
        add(config)
        // PICO 4 Pro (A8A10) is China-exclusive hardware; some Global offers only map to PICO 4 (A8110)
        // while both headsets share the exact same APK binaries.
        if (config.region == StoreRegion.GLOBAL && config.deviceName == PicoDevice.PICO_4_PRO.code) {
            add(config.copy(deviceName = PicoDevice.PICO_4.code))
        }
    }

    private fun candidateCurrenciesForFreeClaim(item: PublicItem, config: StoreConfig): List<String> {
        val primary = item.currency.trim().uppercase().takeIf { it.isNotBlank() }
        if (config.region == StoreRegion.CN) {
            return listOf(primary ?: "CNY")
        }
        return buildList {
            if (primary != null) add(primary)
            for (cur in GLOBAL_FREE_CLAIM_CURRENCIES) {
                if (cur !in this) add(cur)
            }
        }
    }

    private fun tryDownloadInfoWithFallback(
        target: StoreTarget,
        auth: PicoAuth,
        config: StoreConfig,
    ): DownloadInfo? {
        for (cfg in candidateConfigsForDownload(config)) {
            val info = runCatching { downloadInfo(target, auth, cfg) }.getOrNull()
            if (info != null) return info
        }
        return null
    }

    private fun resolveItemWithFallback(
        target: StoreTarget,
        auth: PicoAuth,
        config: StoreConfig,
        fallbackItem: PublicItem?,
        useGlobalWebMirror: Boolean,
    ): PublicItem? {
        var resolved: PublicItem? = null
        for (cfg in candidateConfigsForDownload(config)) {
            val candidate = runCatching { item(target, cfg, auth, useGlobalWebMirror) }.getOrNull()
            if (candidate != null) {
                resolved = candidate
                if (candidate.offerExists != false) return candidate
            }
        }
        return resolved ?: fallbackItem
    }

    private fun acquireFreeWithFallbacks(
        item: PublicItem,
        auth: PicoAuth,
        config: StoreConfig,
    ): Throwable? {
        val configs = candidateConfigsForDownload(config)
        val currencies = candidateCurrenciesForFreeClaim(item, config)
        var firstError: Throwable? = null
        // Currency outer loop so US accounts (USD) succeed within 2-4 requests even when A8A10 -> A8110 fallback is needed.
        for (currency in currencies) {
            for (cfg in configs) {
                val err = runCatching {
                    acquireFree(item.copy(currency = currency), auth, cfg)
                }.exceptionOrNull()
                if (err == null) return null
                if (firstError == null) firstError = err
                val code = (err as? StoreApiException)?.errorCode
                if (code == 10006 || code == 10005 || code == 10001) {
                    return err
                }
            }
        }
        val apiErr = firstError as? StoreApiException
        if (apiErr?.errorCode == 110004 || apiErr?.errorCode == 11004) {
            return StoreApiException(
                "该免费应用在当前账号地区或网络下无法自动领取入库（错误码 ${apiErr.errorCode}）。" +
                    "可先点应用详情页「网页商店详情」手动免费领取，或前往 pico.kanglives.top 领取入库后再回来直连下载。",
                apiErr.errorCode,
                apiErr,
            )
        }
        return firstError
    }

    fun ensureEntitlement(
        target: StoreTarget,
        auth: PicoAuth,
        config: StoreConfig,
        fallbackItem: PublicItem? = null,
        useGlobalWebMirror: Boolean = true,
    ): PublicItem {
        val current = resolveItemWithFallback(target, auth, config, fallbackItem, useGlobalWebMirror)
            ?: throw StoreApiException("无法读取应用详情，请稍后重试")
        if (current.isOwned) return current
        if (current.offerExists == false) {
            throw StoreApiException("当前账号地区无法获取该应用（无可用发行报价）")
        }
        if (!current.isFree) {
            throw StoreApiException("该应用为付费应用，请先在官方商店购买后再下载")
        }
        val acquisitionError = acquireFreeWithFallbacks(current, auth, config)
        repeat(3) { attempt ->
            val updated = resolveItemWithFallback(target, auth, config, null, useGlobalWebMirror = false)
            if (updated?.isOwned == true) return updated
            if (attempt < 2) Thread.sleep(450)
        }
        if (acquisitionError != null) throw acquisitionError
        return current
    }

    fun downloadInfo(target: StoreTarget, auth: PicoAuth, config: StoreConfig): DownloadInfo =
        DualRegionProtocol.parseDownloadInfo(
            transport.execute(DualRegionProtocol.downloadInfoRequest(auth, target, config), 3).body,
            target,
        )

    fun entitledDownloadInfo(
        target: StoreTarget,
        auth: PicoAuth,
        config: StoreConfig,
        fallbackItem: PublicItem? = null,
        useGlobalWebMirror: Boolean = true,
    ): DownloadInfo {
        // Direct download/info first: if already owned (free or paid), get PICO CDN URL immediately
        // even when item/info is geo-blocked on China IPs.
        val directInfo = tryDownloadInfoWithFallback(target, auth, config)
        if (directInfo != null) return directInfo

        val current = resolveItemWithFallback(target, auth, config, fallbackItem, useGlobalWebMirror)
            ?: throw StoreApiException("无法获取应用权益信息，请稍后重试")
        if (current.offerExists == false) {
            throw StoreApiException("当前账号地区无法获取该应用（无可用发行报价）")
        }
        if (!current.isFree) {
            throw StoreApiException("该应用为付费应用且尚未入库，请先在官方网页商店购买后再下载")
        }
        val acquisitionError = acquireFreeWithFallbacks(current, auth, config)
        repeat(3) { attempt ->
            val info = tryDownloadInfoWithFallback(target, auth, config)
            if (info != null) return info
            if (attempt < 2) Thread.sleep(450)
        }
        if (acquisitionError != null) throw acquisitionError
        return downloadInfo(target, auth, candidateConfigsForDownload(config).last())
    }

    private companion object {
        private val GLOBAL_FREE_CLAIM_CURRENCIES = listOf(
            "USD",
            "JPY",
            "EUR",
            "GBP",
            "SGD",
            "HKD",
            "TWD",
            "KRW",
            "AUD",
            "CAD",
        )
    }

    fun sendGlobalEmailCode(email: String, config: StoreConfig = StoreConfig.forRegion(StoreRegion.GLOBAL)) {
        val response = transport.execute(DualRegionProtocol.globalEmailAccountRequest("send-code", email, null, config), 1)
        parseMatrixAccountData(response.body)
    }

    fun loginGlobalEmail(email: String, code: String, config: StoreConfig = StoreConfig.forRegion(StoreRegion.GLOBAL)): PicoAuth {
        val response = transport.execute(DualRegionProtocol.globalEmailAccountRequest("login", email, code, config), 1)
        val data = parseMatrixAccountData(response.body)
        val cookies = response.setCookies()
        val uid = data.optString("user_id_str").ifBlank { data.opt("user_id")?.toString() ?: "0" }
        val auth = PicoAuth(
            uid = uid,
            token = response.header("x-tt-token"),
            cookies = cookies,
            region = StoreRegion.GLOBAL,
        )
        if (!auth.isUsable) throw StoreApiException("全球区登录未返回有效会话凭据")
        return auth
    }

    fun sendCnSmsCode(
        countryCode: String,
        mobile: String,
        config: StoreConfig = StoreConfig.forRegion(StoreRegion.CN),
    ): CnSmsTicket {
        val response = transport.execute(DualRegionProtocol.cnSsoSendCodeRequest(countryCode, mobile, config), 1)
        val root = runCatching { JSONObject(response.body) }.getOrElse {
            throw StoreApiException("国区短信接口返回异常，请改用官方网页登录")
        }
        val errorCode = root.optInt("error_code", -1)
        if (errorCode != 0) {
            throw DualRegionProtocol.classifyCnSsoError(errorCode, root.optString("description"))
        }
        val ticket = root.optString("mobile_ticket")
        if (!Regex("^mobile_ticket_[A-Za-z0-9]+$").matches(ticket)) {
            throw StoreApiException("未获取到短信凭证，请改用官方网页登录")
        }
        return CnSmsTicket(mobileTicket = ticket, cookies = response.setCookies())
    }

    fun loginCnSms(
        countryCode: String,
        mobile: String,
        code: String,
        ticket: CnSmsTicket,
        config: StoreConfig = StoreConfig.forRegion(StoreRegion.CN),
    ): PicoAuth {
        val response = transport.execute(
            DualRegionProtocol.cnSsoQuickLoginRequest(countryCode, mobile, code, ticket, config),
            1,
        )
        val root = if (response.body.isNotBlank()) {
            runCatching { JSONObject(response.body) }.getOrNull() ?: JSONObject()
        } else {
            JSONObject()
        }
        if (root.has("error_code") && root.optInt("error_code", 0) != 0) {
            val codeNum = root.optInt("error_code", -1)
            throw DualRegionProtocol.classifyCnSsoError(codeNum, root.optString("description"))
        }
        val data = root.optJSONObject("data") ?: JSONObject()
        val cookies = linkedMapOf<String, String>()
        cookies.putAll(ticket.cookies)
        cookies.putAll(response.setCookies())

        val redirectUrl = data.optString("redirect_url").ifBlank { root.optString("redirect_url") }
        if (redirectUrl.isNotBlank()) {
            followSsoRedirects(redirectUrl, cookies, config)
        }
        DualRegionProtocol.SESSION_COOKIE_NAMES.forEach { name ->
            val v = data.optString(name)
            if (v.isNotBlank()) cookies[name] = v
        }
        val nestedCookies = data.optJSONObject("cookies")
        if (nestedCookies != null) {
            nestedCookies.keys().forEach { k ->
                val v = nestedCookies.optString(k)
                if (v.isNotBlank()) cookies[k] = v
            }
        }
        val token = response.header("x-tt-token").ifBlank {
            data.optString("x_tt_token").ifBlank { data.optString("x-tt-token") }
        }
        val persisted = DualRegionProtocol.extractPersistableCookies(cookies).ifEmpty { cookies }
        if (token.isEmpty() && !DualRegionProtocol.hasSessionCookie(persisted)) {
            throw RiskControlException("短信登录未返回有效会话，请改用官方网页登录完成验证")
        }
        val candidate = PicoAuth(
            uid = data.optString("user_id_str")
                .ifBlank { data.opt("user_id")?.toString().orEmpty() }
                .ifBlank { root.optString("user_id_str") }
                .ifBlank { persisted["uid_tt"] ?: persisted["uid_tt_ss"] ?: "0" },
            token = token,
            cookies = persisted,
            region = StoreRegion.CN,
        )
        val verified = runCatching { verifyAccount(candidate, config) }.getOrNull()
        return if (verified != null) candidate.copy(uid = verified.uid) else candidate
    }

    fun verifyAccount(auth: PicoAuth, config: StoreConfig): VerifiedAccountInfo {
        val response = transport.execute(DualRegionProtocol.accountInfoRequest(auth, config), 2)
        return DualRegionProtocol.parseAccountInfo(response.body)
    }

    private fun followSsoRedirects(startUrl: String, cookies: MutableMap<String, String>, config: StoreConfig) {
        var next: String? = startUrl
        repeat(6) {
            val current = next ?: return
            val uri = runCatching { URI(config.ssoHost).resolve(current) }.getOrNull() ?: return
            if (uri.host?.lowercase() !in DualRegionProtocol.FOLLOW_SSO_HOSTS) return
            val response = runCatching {
                transport.execute(
                    RequestSpec(
                        url = uri.toString(),
                        method = "GET",
                        headers = buildMap {
                            put("Accept", "text/html,application/xhtml+xml")
                            put("Referer", "${config.ssoHost.trimEnd('/')}/passport")
                            if (cookies.isNotEmpty()) {
                                put("Cookie", cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" })
                            }
                        },
                        followRedirects = false,
                    ),
                    1,
                )
            }.getOrNull() ?: return
            cookies.putAll(response.setCookies())
            if (response.status !in 300..399) return
            val location = response.header("Location")
            if (location.isBlank()) return
            next = runCatching { uri.resolve(location).toString() }.getOrNull()
        }
    }

    private fun parseMatrixAccountData(body: String): JSONObject {
        val root = JSONObject(body)
        if (root.optString("message") != "success") {
            val data = root.optJSONObject("data")
            val code = data?.optInt("error_code", -1)
            val desc = data?.optString("description").orEmpty()
            throw StoreApiException("账号请求被拒绝（${code ?: "?"}）${if (desc.isNotBlank()) "：$desc" else ""}", code)
        }
        return root.optJSONObject("data") ?: JSONObject()
    }
}
