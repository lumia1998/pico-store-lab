package dev.nkanf.picostore.core.sdk

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.SocketTimeoutException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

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
                    connection.connectTimeout = request.timeoutMs
                    connection.readTimeout = request.timeoutMs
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
                    val body = connection.inputStream.use { it.readBounded(8 * 1024 * 1024).toString(Charsets.UTF_8) }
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
    private val nowMs: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {
    private var detailTimeouts = 0
    @Volatile private var preferMirrorUntil = Long.MIN_VALUE

    @Synchronized
    private fun recordDetailResult(timeout: Boolean) {
        if (!timeout) {
            detailTimeouts = 0
            preferMirrorUntil = Long.MIN_VALUE
        } else if (++detailTimeouts >= 2) {
            preferMirrorUntil = nowMs() + 30_000L
        }
    }

    internal fun mirrorSearch(word: String, config: StoreConfig, nextId: Int = 1, timeoutMs: Int = 6_000): SearchPage {
        val req = DualRegionProtocol.webMirrorSearchRequest(word, config, nextId).copy(timeoutMs = timeoutMs)
        val page = DualRegionProtocol.parseWebMirrorSearchResults(transport.execute(req, 1).body, config.region)
        return page.copy(nextId = page.nextId?.takeIf { it > nextId }, fromMirror = true)
    }

    fun search(
        word: String,
        config: StoreConfig,
        nextId: Int = 1,
        size: Int = 20,
        auth: PicoAuth? = null,
        useGlobalWebMirror: Boolean = true,
        continueMirror: Boolean = false,
        mirrorNextId: Int? = null,
    ): SearchPage {
        val global = config.region == StoreRegion.GLOBAL
        if (continueMirror && (!global || useGlobalWebMirror)) return mirrorSearch(word, config, nextId)
        // A geographically filtered official page can be full but omit the exact match.
        val parallel = global && useGlobalWebMirror && (nextId == 1 || mirrorNextId != null)
        val extra = if (parallel) CompletableFuture.supplyAsync {
            runCatching { mirrorSearch(word, config, mirrorNextId ?: 1, timeoutMs = 3_500) }
        } else null
        val account = auth?.takeIf { it.hasDirectCredentials }
        val result = runCatching {
            val req = DualRegionProtocol.searchRequest(word, config, nextId, size, account)
            val page = DualRegionProtocol.parseSearchResults(
                transport.execute(req.copy(timeoutMs = if (parallel) 3_500 else 5_000), 1).body, config.region,
            )
            page.copy(nextId = page.nextId?.takeIf { it > nextId })
        }
        val official = result.getOrNull()
        if (nextId == 1 && !global &&
            (official == null || (official.items.isEmpty() && official.nextId == null))) {
            runCatching { mirrorSearch(word, config) }.getOrNull()?.let { return it }
        }
        val mirror = extra?.get()?.getOrNull() ?: return result.getOrThrow()
        if (official == null) return mirror
        val items = (official.items + mirror.items).distinctBy { it.itemId }.distinctBy { it.packageName }
            .sortedByDescending { it.name.trim().equals(word.trim(), ignoreCase = true) }
        if (official.nextId == null) return mirror.copy(items = items)
        return official.copy(items = items, mirrorNextId = mirror.nextId)
    }

    fun sectionPage(
        sectionId: Int,
        config: StoreConfig,
        page: Int = 1,
        size: Int = 40,
        auth: PicoAuth? = null,
    ): SectionPage {
        val usableAuth = auth?.takeIf { it.hasDirectCredentials }
        if (usableAuth != null) {
            val authed = runCatching {
                DualRegionProtocol.parseSectionPage(
                    transport.execute(DualRegionProtocol.sectionRequest(sectionId, config, page, size, usableAuth).copy(timeoutMs = 5_000), 1).body,
                    config.region,
                )
            }.getOrNull()
            if (authed != null) return authed
        }
        return DualRegionProtocol.parseSectionPage(
            transport.execute(DualRegionProtocol.sectionRequest(sectionId, config, page, size, auth = null).copy(timeoutMs = 5_000), 1).body,
            config.region,
        )
    }

    fun browseCatalog(
        config: StoreConfig,
        page: Int = 1,
        size: Int = 36,
        auth: PicoAuth? = null,
        useGlobalWebMirror: Boolean = true,
        continueMirror: Boolean = false,
    ): SectionPage {
        fun mirror(): SectionPage {
            val resp = transport.execute(DualRegionProtocol.webMirrorCatalogPageRequest(config, page, size), 1)
            return DualRegionProtocol.parseWebMirrorCatalogPage(resp.body, config.region)
        }
        if (continueMirror) return mirror()
        val merged = linkedMapOf<String, StoreAppSummary>()
        var hasMore = false
        var directError: Throwable? = null
        for (sectionId in config.sectionIds) {
            val res = runCatching { sectionPage(sectionId, config, page = page, size = size, auth = auth) }
            res.onSuccess { result ->
                result.items.forEach { merged.putIfAbsent(it.itemId, it) }
                if (result.hasMore) hasMore = true
            }.onFailure { err ->
                if (directError == null) directError = err
            }
        }
        if (merged.isNotEmpty() || hasMore) {
            return SectionPage(merged.values.toList(), hasMore)
        }
        if (page == 1 && (config.region == StoreRegion.CN || useGlobalWebMirror)) {
            runCatching { mirror() }.getOrNull()?.let { return it }
        }
        if (directError != null) throw directError
        return SectionPage(emptyList(), false)
    }

    fun webMirrorCatalogByPackage(config: StoreConfig, timeoutMs: Int = 10_000): Map<String, PublicItem> {
        val resp = transport.execute(DualRegionProtocol.webMirrorCatalogRequest(config).copy(timeoutMs = timeoutMs), 1)
        return DualRegionProtocol.parseWebMirrorCatalog(resp.body, config).associateBy { it.packageName }
    }

    fun itemByPackage(packageName: String, config: StoreConfig, auth: PicoAuth? = null): PublicItem =
        DualRegionProtocol.parseItemByPackage(
            transport.execute(DualRegionProtocol.itemByPackageRequest(packageName, config, auth), 2).body,
            expectedPackageName = packageName,
            config = config,
        )

    fun itemByPackageFast(
        packageName: String,
        config: StoreConfig,
        auth: PicoAuth? = null,
        timeoutMs: Int = 5_000,
    ): PublicItem =
        DualRegionProtocol.parseItemByPackage(
            transport.execute(DualRegionProtocol.itemByPackageRequest(packageName, config, auth).copy(timeoutMs = timeoutMs), 1).body,
            expectedPackageName = packageName,
            config = config,
        )

    fun item(
        target: StoreTarget,
        config: StoreConfig,
        auth: PicoAuth? = null,
        useGlobalWebMirror: Boolean = true,
    ): PublicItem {
        val account = auth?.takeIf { it.hasDirectCredentials }
        val req = DualRegionProtocol.itemByPackageRequest(target.packageName, config, account)
        val global = config.region == StoreRegion.GLOBAL
        fun mirrorDetail(): PublicItem {
            val fallback = DualRegionProtocol.webMirrorItemRequest(target, config).copy(timeoutMs = 6_000)
            return DualRegionProtocol.parseWebMirrorItem(transport.execute(fallback, 1).body, config, target)
        }
        val mirrorFirst = global && useGlobalWebMirror && nowMs() < preferMirrorUntil
        if (mirrorFirst) runCatching { mirrorDetail() }.getOrNull()?.let { return it }
        try {
            val response = transport.execute(req.copy(timeoutMs = if (global && useGlobalWebMirror) 2_500 else 5_000), 1)
            if (global) recordDetailResult(false)
            return DualRegionProtocol.parseItemByPackage(response.body, target.packageName, config, target.itemId)
        } catch (e: Exception) {
            if (global) recordDetailResult(e is SocketTimeoutException || e.cause is SocketTimeoutException)
            if (e is UnavailableItemException || mirrorFirst || (global && !useGlobalWebMirror)) throw e
            return mirrorDetail()
        }
    }

    fun acquireFree(item: PublicItem, auth: PicoAuth, config: StoreConfig): String =
        DualRegionProtocol.parseFreeAcquisition(
            transport.execute(DualRegionProtocol.freeAcquisitionRequest(auth, item, config), 1).body,
        )

    private fun candidateConfigsForDownload(config: StoreConfig): List<StoreConfig> = buildList {
        add(config)
        if (config.region == StoreRegion.GLOBAL) {
            // PICO 4 Pro (A8A10) is China-exclusive hardware; PICO Space Pro (B3110) has partial Global mappings.
            // Fall back to mainstream Global devices that share compatible APK binaries.
            when (config.deviceName) {
                PicoDevice.PICO_4_PRO.code -> {
                    add(config.copy(deviceName = PicoDevice.PICO_4.code))
                    add(config.copy(deviceName = PicoDevice.PICO_4_ULTRA.code))
                }
                PicoDevice.SPACE_PRO.code -> {
                    add(config.copy(deviceName = PicoDevice.PICO_4_ULTRA.code))
                }
            }
        }
    }

    private fun candidateCurrenciesForFreeClaim(item: PublicItem, config: StoreConfig): List<String> {
        val primary = item.currency.trim().uppercase().takeIf { it.isNotBlank() }
        if (config.region == StoreRegion.CN) {
            return listOf(primary ?: "CNY")
        }
        // Global mirror metadata (pico.kanglives.top) is served from Japan and defaults to JPY,
        // whereas the signed-in user's Global account may belong to US/EU/UK/SG/HK/TW/KR/AU/CA.
        // Retrying 0-price free entitlement claims across common store currencies resolves 110004/11004
        // currency mismatches safely (always is_free_entitlment=true & amount=0).
        return buildList {
            if (primary != null) add(primary)
            for (cur in GLOBAL_FREE_CLAIM_CURRENCIES) {
                if (cur !in this) add(cur)
            }
        }
    }

    internal fun tryDownloadInfoWithFallback(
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
            val candidate = runCatching { item(target, cfg, auth, useGlobalWebMirror) }
                .onFailure { if (it is UnavailableItemException) throw it }.getOrNull()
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
                // Stop immediately on auth/session failure or non-region/network failures; only retry currency/device on region/offer mismatch.
                if (code == 10006 || code == 10005 || code == 10001) {
                    return err
                }
                if (code != 110004 && code != 11004 && code != 110005) {
                    return err
                }
            }
        }
        val apiErr = firstError as? StoreApiException
        if (apiErr?.errorCode == 110004 || apiErr?.errorCode == 11004) {
            return RegionOfferRestrictedException(
                item = item,
                message = "PICO 全球区拒绝了本次免费入库请求（错误码 ${apiErr.errorCode}：no offer in this region）。" +
                    "中国大陆 IP 直连 PICO 全球区下单接口常触发地区围栏（上游 Web 版因服务器位于海外不受影响）。" +
                    "请开启海外代理后重试，或点击「网页商店领取」/「pico.kanglives.top」完成免费入库后回来直连 PICO CDN 下载。",
                errorCode = apiErr.errorCode,
                cause = apiErr,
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
            transport.execute(DualRegionProtocol.downloadInfoRequest(auth, target, config).copy(timeoutMs = 6_000), 1).body,
            target,
        )

    fun cfEntitledDownloadInfo(
        target: StoreTarget,
        config: StoreConfig,
        cfSessionToken: String,
    ): DownloadInfo {
        var lastErr: Throwable? = null
        for (cfg in candidateConfigsForDownload(config)) {
            val result = runCatching {
                val resp = transport.execute(
                    DualRegionProtocol.cfAcquireDownloadRequest(target, cfg, cfSessionToken),
                    1,
                )
                DualRegionProtocol.parseCfDownloadMetadata(resp.body, target)
            }
            val info = result.getOrNull()
            if (info != null) return info
            lastErr = result.exceptionOrNull()
        }
        throw lastErr ?: StoreApiException("CF 加速节点暂无法获取该应用的官方下载链接")
    }

    fun entitledDownloadInfo(
        target: StoreTarget,
        auth: PicoAuth,
        config: StoreConfig,
        fallbackItem: PublicItem? = null,
        useGlobalWebMirror: Boolean = true,
    ): DownloadInfo {
        var current: PublicItem? = fallbackItem
        var primaryError: Throwable? = null

        // Stage 1: Official direct PICO flow (download/info -> free claim -> download/info)
        if (auth.hasDirectCredentials) {
            val directInfo = tryDownloadInfoWithFallback(target, auth, config)
            if (directInfo != null) return directInfo

            current = resolveItemWithFallback(target, auth, config, fallbackItem, useGlobalWebMirror)
            if (current != null) {
                if (current.offerExists == false) {
                    primaryError = StoreApiException("当前账号地区无法获取该应用（无可用发行报价）")
                } else if (!current.isFree) {
                    if (current.requiresPurchase) throw PurchaseRequiredException(current)
                    primaryError = StoreApiException("未能确认购买状态，请在对应商店核对")
                } else {
                    val acquisitionError = acquireFreeWithFallbacks(current, auth, config)
                    repeat(3) { attempt ->
                        val info = tryDownloadInfoWithFallback(target, auth, config)
                        if (info != null) return info
                        if (attempt < 2) Thread.sleep(450)
                    }
                    primaryError = acquisitionError ?: StoreApiException("暂时无法获取下载地址")
                }
            } else {
                primaryError = StoreApiException("无法获取应用权益信息，请稍后重试")
            }
        }

        // Stage 2: Automatic pico.kanglives.top CF overseas edge fallback (returns direct PICO CDN URL; zero APK traffic via CF)
        val canTryCf = config.region == StoreRegion.GLOBAL && useGlobalWebMirror && auth.hasCfSession
        if (canTryCf) {
            val cfResult = runCatching { cfEntitledDownloadInfo(target, config, auth.cfSessionToken) }
            cfResult.getOrNull()?.let { return it }
            val cfErr = cfResult.exceptionOrNull()
            if (primaryError == null) primaryError = cfErr
        }

        // Stage 3: Final failure -> if Global region/110004/CF failure, surface actionable recovery dialog
        val err = primaryError
        val apiCode = (err as? StoreApiException)?.errorCode
        val isAuthFailure = apiCode == 10006 || apiCode == 10005 || apiCode == 10001
        if (err is RegionOfferRestrictedException) {
            if (!auth.hasCfSession) {
                throw RegionOfferRestrictedException(
                    item = err.item,
                    message = "官方直连免费入库失败（错误码 ${err.errorCode ?: 110004}），且当前尚未同步 pico.kanglives.top CF 节点会话。" +
                        "可点击「同步 CF 节点并重试」自动走海外节点获取官方直链，或直接前往网页领取下载。",
                    errorCode = err.errorCode,
                    needsCfSession = true,
                    cause = err,
                )
            }
            throw RegionOfferRestrictedException(
                item = err.item,
                message = "官方直连与 pico.kanglives.top CF 节点均未能自动完成入库/取链（错误码 ${err.errorCode ?: 110004}），请直接前往网页领取或下载。",
                errorCode = err.errorCode,
                needsCfSession = false,
                cause = err,
            )
        }
        if (config.region == StoreRegion.GLOBAL && !isAuthFailure && current != null && current.isFree) {
            throw RegionOfferRestrictedException(
                item = current,
                message = buildString {
                    append("下载失败：${err?.message ?: "无法从官方与 CF 节点获取下载链接"}。")
                    if (!auth.hasCfSession) {
                        append("可先同步 pico.kanglives.top CF 海外节点会话重试，或直接前往网页领取/下载。")
                    } else {
                        append("已自动尝试官方直连与 pico.kanglives.top CF 节点仍失败，请直接从网页领取或下载。")
                    }
                },
                errorCode = apiCode,
                needsCfSession = !auth.hasCfSession,
                cause = err,
            )
        }
        if (err != null) throw err
        throw StoreApiException("无法获取应用下载链接，请稍后重试")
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
            "MYR",
            "THB",
            "BRL",
            "MXN",
            "CNY",
        )
    }

    fun sendGlobalEmailCode(
        email: String,
        config: StoreConfig = StoreConfig.forRegion(StoreRegion.GLOBAL),
        allowCfFallback: Boolean = true,
    ): GlobalEmailTicket {
        val direct = runCatching {
            val response = transport.execute(DualRegionProtocol.globalEmailAccountRequest("send-code", email, null, config), 1)
            parseMatrixAccountData(response.body)
            GlobalEmailTicket(cookies = response.setCookies(), viaCfMirror = false)
        }
        direct.getOrNull()?.let { return it }
        val directErr = direct.exceptionOrNull()
        val code = (directErr as? StoreApiException)?.errorCode
        // Never fallback on invalid email format; fallback to CF overseas edge on risk-control / network / server rejections.
        if (allowCfFallback && code != 1031) {
            val cfResult = runCatching {
                val resp = transport.execute(DualRegionProtocol.cfSendGlobalEmailCodeRequest(email), 1)
                val root = JSONObject(resp.body)
                if (!root.optBoolean("sent", false)) {
                    throw StoreApiException("CF 节点发码失败：${root.optString("error")}")
                }
                GlobalEmailTicket(cookies = resp.setCookies(), viaCfMirror = true)
            }
            cfResult.getOrNull()?.let { return it }
        }
        throw directErr ?: StoreApiException("全球区验证码发送失败")
    }

    fun loginGlobalEmail(
        email: String,
        code: String,
        config: StoreConfig = StoreConfig.forRegion(StoreRegion.GLOBAL),
        ticket: GlobalEmailTicket? = null,
        allowCfFallback: Boolean = true,
    ): PicoAuth {
        if (ticket?.viaCfMirror == true) {
            return loginGlobalEmailViaCf(email, code)
        }
        val direct = runCatching {
            val response = transport.execute(
                DualRegionProtocol.globalEmailAccountRequest("login", email, code, config, cookies = ticket?.cookies.orEmpty()),
                1,
            )
            parseGlobalDirectAuth(response, config, ticket?.cookies.orEmpty())
        }
        direct.getOrNull()?.let { return it }
        val directErr = direct.exceptionOrNull()
        val errCode = (directErr as? StoreApiException)?.errorCode
        if (allowCfFallback && errCode != 1009 && errCode != 1202 && errCode != 1031) {
            val cfAuth = runCatching { loginGlobalEmailViaCf(email, code) }.getOrNull()
            if (cfAuth != null) return cfAuth
        }
        throw directErr ?: StoreApiException("全球区验证码登录失败")
    }

    private fun loginGlobalEmailViaCf(email: String, code: String): PicoAuth {
        val resp = transport.execute(DualRegionProtocol.cfLoginGlobalEmailRequest(email, code), 1)
        val root = runCatching { JSONObject(resp.body) }.getOrElse {
            throw StoreApiException("CF 节点登录响应异常，请改用密码登录或官方网页登录")
        }
        if (!root.optBoolean("authenticated", false)) {
            val err = root.optString("error").ifBlank { "account_rejected" }
            throw StoreApiException("CF 节点验证失败（$err），请核对验证码或改用密码/官方网页登录")
        }
        val pslSession = resp.setCookies()[DualRegionProtocol.CF_SESSION_COOKIE].orEmpty()
        if (pslSession.isBlank()) {
            throw StoreApiException("CF 节点未返回有效会话凭据")
        }
        return PicoAuth(
            uid = "cf",
            token = "",
            cookies = emptyMap(),
            region = StoreRegion.GLOBAL,
            cfSessionToken = pslSession,
        )
    }

    fun loginGlobalPassword(
        email: String,
        password: String,
        config: StoreConfig = StoreConfig.forRegion(StoreRegion.GLOBAL),
    ): PicoAuth {
        val response = transport.execute(
            DualRegionProtocol.globalPasswordLoginRequest(email, password, config),
            1,
        )
        return parseGlobalDirectAuth(response, config)
    }

    private fun parseGlobalDirectAuth(
        response: StoreResponse,
        config: StoreConfig,
        seedCookies: Map<String, String> = emptyMap(),
    ): PicoAuth {
        val data = parseMatrixAccountData(response.body)
        val cookies = linkedMapOf<String, String>()
        cookies.putAll(seedCookies)
        cookies.putAll(response.setCookies())
        val persisted = DualRegionProtocol.extractPersistableCookies(cookies).ifEmpty { cookies }
        val uid = data.optString("user_id_str").ifBlank { data.opt("user_id")?.toString() ?: "0" }
        val candidate = PicoAuth(
            uid = uid,
            token = response.header("x-tt-token"),
            cookies = persisted,
            region = StoreRegion.GLOBAL,
        )
        if (!candidate.hasDirectCredentials) throw StoreApiException("全球区登录未返回有效会话凭据，请改用官方网页登录")
        if (candidate.uid == "0" || candidate.uid.isBlank()) {
            val verified = runCatching { verifyAccount(candidate, config) }.getOrNull()
            if (verified != null) return candidate.copy(uid = verified.uid, token = candidate.token.ifBlank { verified.token })
        }
        return candidate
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
        if (!auth.hasDirectCredentials && auth.hasCfSession) {
            val resp = transport.execute(DualRegionProtocol.cfSessionStatusRequest(auth.cfSessionToken), 1)
            val root = JSONObject(resp.body)
            val regionObj = root.optJSONObject("regions")?.optJSONObject(config.region.wireName)
            val ok = regionObj?.optBoolean("authenticated", false) == true
            if (!ok) throw StoreApiException("CF 加速节点会话已失效，请重新登录")
            val label = regionObj.optString("label").ifBlank { "CF 全球会话" }
            return VerifiedAccountInfo(uid = "cf", displayName = label)
        }
        val response = transport.execute(DualRegionProtocol.accountInfoRequest(auth, config), 2)
        val info = DualRegionProtocol.parseAccountInfo(response.body)
        val token = response.header("x-tt-token")
        return if (token.isNotBlank()) info.copy(token = token) else info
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
        val root = runCatching { JSONObject(body) }.getOrElse {
            throw RiskControlException("全球区账号接口返回异常，请点击下方「打开全球区官方网页登录」")
        }
        if (root.optString("message") != "success") {
            val data = root.optJSONObject("data")
            val code = data?.optInt("error_code", -1) ?: -1
            val desc = data?.optString("description").orEmpty()
            val hasCaptcha = data?.optString("captcha").orEmpty().isNotBlank() ||
                data?.optString("desc_url").orEmpty().isNotBlank()
            throw DualRegionProtocol.classifyGlobalMatrixError(code, desc, hasCaptcha)
        }
        return root.optJSONObject("data") ?: JSONObject()
    }
}
