package dev.nkanf.picostore.spatial.sdk

import org.json.JSONObject
import java.math.BigInteger
import java.net.URI
import java.net.URLEncoder

object DualRegionProtocol {
    val SESSION_COOKIE_NAMES = setOf("sessionid", "sessionid_ss", "sid_tt")
    val PERSIST_COOKIE_NAMES = setOf("sessionid", "sessionid_ss", "sid_tt", "sid_guard", "uid_tt", "uid_tt_ss")
    val FOLLOW_SSO_HOSTS = setOf("sso.picoxr.com", "store.picoxr.com", "www.picoxr.com", "sso-global.picoxr.com", "store-global.picoxr.com")
    val ALLOWED_PAYMENT_SCHEMES = setOf("alipays", "alipay", "weixin", "wxpay")
    val ALLOWED_WEBVIEW_INITIAL_HOSTS = setOf(
        "store.picoxr.com",
        "store-global.picoxr.com",
        "www.picoxr.com",
        "sso.picoxr.com",
        "sso-global.picoxr.com",
        "pico.kanglives.top",
    )
    private val ALLOWED_CDN_HOST_SUFFIXES = listOf(
        "picoxr.com",
        "picovr.com",
        "byteoversea.com",
        "ibytedtos.com",
        "ibyteimg.com",
        "byteimg.com",
        "bytedance.com",
        "bytecdn.cn",
        "pstatp.com",
        "snssdk.com",
        "tiktokcdn.com",
        "tiktokcdn-us.com",
        "tiktokcdn-eu.com",
        "volccdn.com",
        "volces.com",
        "akamaized.net",
        "cloudfront.net",
        "edgesuite.net",
        "fastly.net",
        "aliyuncs.com",
        "myqcloud.com",
        "qcloudcdn.com",
    )

    fun hostMatchesDomain(host: String, domain: String): Boolean {
        val h = host.trim().lowercase().trimEnd('.')
        val d = domain.trim().lowercase().trimEnd('.')
        return h == d || h.endsWith(".$d")
    }

    fun isSafePublicHttpsUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        val host = uri.host?.trim()?.lowercase()?.trimEnd('.') ?: return false
        if (host.isEmpty() || host == "localhost" || host.endsWith(".local")) return false
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("169.254.") || host.startsWith("0.") || host.contains(':')) {
            return false
        }
        val m172 = Regex("^172\\.(\\d+)\\.").find(host)
        if (m172 != null && (m172.groupValues[1].toIntOrNull() ?: -1) in 16..31) return false
        return host.contains('.')
    }

    fun isAllowedCdnDownloadUrl(rawUrl: String): Boolean {
        if (!isSafePublicHttpsUrl(rawUrl)) return false
        val host = runCatching { URI(rawUrl.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
        return ALLOWED_CDN_HOST_SUFFIXES.any { suffix -> hostMatchesDomain(host, suffix) }
    }

    fun isAllowedWebViewInitialUrl(rawUrl: String, requireCfMirrorHost: Boolean = false): Boolean {
        if (!isSafePublicHttpsUrl(rawUrl)) return false
        val host = runCatching { URI(rawUrl.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
        if (requireCfMirrorHost) return host == "pico.kanglives.top"
        return host in ALLOWED_WEBVIEW_INITIAL_HOSTS
    }

    fun isOfficialPicoHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return hostMatchesDomain(host, "picoxr.com") || hostMatchesDomain(host, "picovr.com")
    }

    fun isAllowedPaymentScheme(scheme: String?): Boolean =
        !scheme.isNullOrBlank() && scheme.lowercase() in ALLOWED_PAYMENT_SCHEMES

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun imageUrl(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return null
        return value.trim().takeIf {
            uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank()
        }
    }

    private fun iconFromSquare(value: String?): String? {
        val url = imageUrl(value) ?: return null
        val path = runCatching { URI(url).path?.lowercase().orEmpty() }.getOrDefault("")
        if (path.contains("/cover_art/")) return null
        return if (Regex("/(?:app_)?icon(?:[/\\.]|$)").containsMatchIn(path)) url else null
    }

    fun encodeAccountField(value: String): String =
        value.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format((it.toInt() and 0xff) xor 5) }

    private fun formBody(fields: Map<String, String>): String =
        fields.entries.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }

    private fun storeHeaders(config: StoreConfig, auth: PicoAuth? = null): Map<String, String> = buildMap {
        put("Content-Type", "application/json")
        put("Locale", config.language)
        if (auth != null) {
            require(auth.hasDirectCredentials) { "authenticated PICO session required" }
            if (auth.token.isNotEmpty()) put("X-Tt-Token", auth.token)
            if (auth.cookies.isNotEmpty()) {
                put("Cookie", auth.cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" })
            }
        }
    }

    private fun storeUrl(
        path: String,
        config: StoreConfig,
        uid: String = "0",
        timestamp: Long = System.currentTimeMillis() / 1000,
    ): String {
        val query = linkedMapOf(
            "manifest_version_code" to config.manifestVersionCode,
            "device_name" to config.deviceName,
            "uid" to uid,
            "app_id" to config.appId,
            "app_language" to config.language,
            "client_type" to config.clientType,
            "zone_name" to config.zone,
            "timestamp" to timestamp.toString(),
        ).entries.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
        return "${config.storeHost.trimEnd('/')}$path?$query"
    }

    fun itemByPackageRequest(
        packageName: String,
        config: StoreConfig,
        auth: PicoAuth? = null,
        timestamp: Long = System.currentTimeMillis() / 1000,
    ): RequestSpec {
        require(StoreTarget.PACKAGE_REGEX.matches(packageName)) { "valid package name required" }
        return RequestSpec(
            url = storeUrl("/api/app/v1/item/info", config, uid = auth?.uid ?: "0", timestamp = timestamp),
            method = "POST",
            headers = storeHeaders(config, auth),
            body = JSONObject().put("package_name", packageName).toString(),
        )
    }

    fun parseItemByPackage(
        text: String,
        expectedPackageName: String,
        config: StoreConfig,
        expectedItemId: String? = null,
    ): PublicItem {
        val root = JSONObject(text)
        val code = root.optInt("code", -1)
        if (code != 0) throw StoreApiException("PICO item lookup failed: $code", code)
        val data = root.optJSONObject("data") ?: throw StoreApiException("PICO item lookup missing data")
        val itemId = data.opt("item_id")?.toString().orEmpty()
        val packageName = data.optString("package_name")
        if (!StoreTarget.ITEM_ID_REGEX.matches(itemId) || packageName != expectedPackageName) {
            throw StoreApiException("PICO returned an unexpected item or package")
        }
        if (expectedItemId != null && itemId != expectedItemId) {
            throw StoreApiException("PICO returned mismatched item ID")
        }
        if (data.has("booking_status_switch") && data.optInt("booking_status_switch", 2) == 1 ||
            (data.has("sales_status") && data.optInt("sales_status", 1) != 1)
        ) {
            throw StoreApiException("该应用目前处于预约或未发售状态，暂未提供安装包下载")
        }
        val version = data.optLong("version_code", -1L)
        if (version <= 0L) throw StoreApiException("该应用暂未发布可下载版本（版本号为 0）")

        val cover = data.optJSONObject("cover")
        val detail = data.optJSONObject("detail")
        val screenshots = buildList {
            val images = data.optJSONArray("images")
            if (images != null) {
                for (i in 0 until images.length()) {
                    imageUrl(images.optJSONObject(i)?.optString("image_url"))?.let(::add)
                }
            }
        }
        val score = data.optDouble("score", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        val squareIcon = imageUrl(data.optString("icon")) ?: iconFromSquare(cover?.optString("square"))
        return PublicItem(
            itemId = itemId,
            packageName = packageName,
            name = data.optString("name", packageName).ifBlank { packageName },
            versionCode = version,
            price = data.opt("price")?.toString().orEmpty(),
            officialUrl = "${config.webStoreHost.trimEnd('/')}/${config.webRegion}/detail/1/$itemId",
            region = config.region,
            iconUrl = squareIcon,
            coverUrl = imageUrl(cover?.optString("landscape")) ?: imageUrl(cover?.optString("square")),
            summary = data.optString("abstract"),
            description = data.optJSONObject("description")?.optString("app_description").orEmpty(),
            screenshots = screenshots,
            score = score,
            ageRating = data.optJSONObject("age_rating")?.optString("name").orEmpty(),
            genres = detail?.optString("app_genres").orEmpty(),
            publisher = detail?.optString("app_publisher").orEmpty(),
            supportedPlatforms = detail?.optString("app_supported_platforms").orEmpty(),
            appVersion = detail?.optString("app_version").orEmpty(),
            currency = data.optString("currency"),
            entitlementStatus = data.optInt("entitlement_status", -1).takeIf { data.has("entitlement_status") },
            offerExists = data.optBoolean("is_offer_exist").takeIf { data.has("is_offer_exist") },
        )
    }

    const val WEB_MIRROR_HOST = "https://pico.kanglives.top"
    const val CF_SESSION_COOKIE = "psl_session"

    fun cfSendGlobalEmailCodeRequest(email: String): RequestSpec {
        require(Regex("^\\S+@\\S+\\.\\S+$").matches(email.trim())) { "请输入有效的邮箱地址" }
        return RequestSpec(
            url = "$WEB_MIRROR_HOST/api/account/send-code",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "Origin" to WEB_MIRROR_HOST,
                "User-Agent" to "PicoStoreVR/0.1.7",
            ),
            body = JSONObject().put("email", email.trim()).toString(),
            timeoutMs = 15_000,
        )
    }

    fun cfLoginGlobalEmailRequest(email: String, code: String): RequestSpec {
        require(Regex("^\\S+@\\S+\\.\\S+$").matches(email.trim())) { "请输入有效的邮箱地址" }
        require(code.trim().isNotBlank()) { "请输入邮箱验证码" }
        return RequestSpec(
            url = "$WEB_MIRROR_HOST/api/account/login",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "Origin" to WEB_MIRROR_HOST,
                "User-Agent" to "PicoStoreVR/0.1.7",
            ),
            body = JSONObject().put("email", email.trim()).put("code", code.trim()).toString(),
            timeoutMs = 15_000,
        )
    }

    fun cfSessionStatusRequest(cfSessionToken: String): RequestSpec = RequestSpec(
        url = "$WEB_MIRROR_HOST/api/account/session",
        method = "GET",
        headers = mapOf(
            "Accept" to "application/json",
            "Cookie" to "$CF_SESSION_COOKIE=$cfSessionToken",
            "User-Agent" to "PicoStoreVR/0.1.7",
        ),
        timeoutMs = 12_000,
    )

    fun cfAcquireDownloadRequest(target: StoreTarget, config: StoreConfig, cfSessionToken: String): RequestSpec {
        require(cfSessionToken.isNotBlank()) { "CF session required" }
        return RequestSpec(
            url = "$WEB_MIRROR_HOST/api/download/acquire",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "Origin" to WEB_MIRROR_HOST,
                "Cookie" to "$CF_SESSION_COOKIE=$cfSessionToken",
                "User-Agent" to "PicoStoreVR/0.1.7",
            ),
            body = JSONObject()
                .put("region", config.region.wireName)
                .put("device", config.deviceName)
                .put("itemId", target.itemId)
                .put("packageName", target.packageName)
                .toString(),
            timeoutMs = 20_000,
        )
    }

    fun parseCfDownloadMetadata(text: String, target: StoreTarget): DownloadInfo {
        val root = JSONObject(text)
        if (!root.optBoolean("available", false)) {
            val errCode = root.optString("error").ifBlank { "cf_unavailable" }
            throw StoreApiException("CF 加速节点暂无法获取下载信息（$errCode）")
        }
        val itemId = root.opt("itemId")?.toString().orEmpty()
        val packageName = root.optString("packageName")
        if (itemId != target.itemId || packageName != target.packageName) {
            throw StoreApiException("CF 节点返回了不匹配的应用安装包信息")
        }
        val versionCode = root.optLong("versionCode", -1L)
        val size = root.optLong("size", -1L)
        val md5 = root.optString("md5")
        val directUrl = root.optString("directUrl")
        if (versionCode <= 0L || size <= 0L || !Regex("^[a-fA-F0-9]{32}$").matches(md5) || !isAllowedCdnDownloadUrl(directUrl)) {
            throw StoreApiException("CF 节点未返回受信任的官方 PICO CDN 下载链接，已拦截")
        }
        return DownloadInfo(
            itemId = target.itemId,
            packageName = target.packageName,
            versionCode = versionCode,
            version = root.optString("version"),
            size = size,
            md5 = md5.lowercase(),
            url = directUrl,
        )
    }

    fun globalPasswordLoginRequest(email: String, password: String, config: StoreConfig): RequestSpec {
        require(config.region == StoreRegion.GLOBAL) { "password login is for the Global region" }
        require(Regex("^\\S+@\\S+\\.\\S+$").matches(email.trim())) { "请输入有效的邮箱地址" }
        require(password.isNotEmpty()) { "请输入登录密码" }
        val query = formBody(
            linkedMapOf(
                "multi_login" to "1",
                "account_sdk_source" to "app",
                "passport-sdk-version" to "30490",
                "aid" to config.passportAid,
                "device_platform" to config.devicePlatform,
            ),
        )
        val fields = linkedMapOf(
            "email" to encodeAccountField(email.trim()),
            "password" to encodeAccountField(password),
            "mix_mode" to "1",
        )
        return RequestSpec(
            url = "${config.accountHost.trimEnd('/')}/passport/user/login/?$query",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Accept" to "application/json, text/plain, */*",
            ),
            body = formBody(fields),
        )
    }

    fun webMirrorCatalogRequest(config: StoreConfig): RequestSpec {
        val query = linkedMapOf(
            "region" to config.region.wireName,
            "device" to config.deviceName,
            "lang" to config.language,
        ).entries.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
        return RequestSpec(
            url = "$WEB_MIRROR_HOST/api/apps?$query",
            method = "GET",
            headers = mapOf(
                "Accept" to "application/json",
                "User-Agent" to "PicoStoreVR/0.1.9",
            ),
        )
    }

    fun webMirrorCatalogPageRequest(config: StoreConfig, page: Int, pageSize: Int): RequestSpec {
        val query = linkedMapOf(
            "region" to config.region.wireName,
            "device" to config.deviceName,
            "lang" to config.language,
            "page" to page.coerceAtLeast(1).toString(),
            "pageSize" to pageSize.coerceIn(1, 100).toString(),
        ).entries.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
        return RequestSpec(
            url = "$WEB_MIRROR_HOST/api/apps?$query",
            method = "GET",
            headers = mapOf(
                "Accept" to "application/json",
                "User-Agent" to "PicoStoreVR/0.1.9",
            ),
            timeoutMs = 12_000,
        )
    }

    fun parseWebMirrorCatalogPage(text: String, region: StoreRegion): SectionPage {
        val root = JSONObject(text)
        val rawItems = root.optJSONArray("items") ?: return SectionPage(emptyList(), false)
        val seen = linkedSetOf<String>()
        val results = mutableListOf<StoreAppSummary>()
        for (i in 0 until rawItems.length()) {
            val item = rawItems.optJSONObject(i) ?: continue
            val itemId = item.opt("itemId")?.toString().orEmpty()
            val packageName = item.optString("packageName")
            val version = item.optLong("versionCode", 0L)
            if (version <= 0L ||
                (item.has("salesStatus") && item.optInt("salesStatus", 1) != 1) ||
                (item.has("bookingStatusSwitch") && item.optInt("bookingStatusSwitch", 2) == 1)
            ) continue
            if (!StoreTarget.ITEM_ID_REGEX.matches(itemId) ||
                !StoreTarget.PACKAGE_REGEX.matches(packageName) ||
                !seen.add(itemId)
            ) continue
            val score = item.optDouble("score", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
            results += StoreAppSummary(
                itemId = itemId,
                packageName = packageName,
                name = item.optString("name", packageName).ifBlank { packageName },
                versionCode = version,
                appVersion = item.optString("appVersion"),
                price = item.opt("price")?.toString().orEmpty(),
                currency = item.optString("currency"),
                iconUrl = imageUrl(item.optString("iconUrl")),
                coverUrl = imageUrl(item.optString("coverUrl")),
                summary = item.optString("summary"),
                publisher = item.optString("publisher"),
                genres = item.optString("genres"),
                score = score,
                region = region,
            )
        }
        val currentPage = root.optInt("page", 1)
        val pageTotal = root.optInt("pageTotal", 1)
        return SectionPage(results, results.isNotEmpty() && currentPage < pageTotal)
    }

    fun parseWebMirrorCatalog(text: String, config: StoreConfig): List<PublicItem> {
        val root = JSONObject(text)
        val rawItems = root.optJSONArray("items") ?: return emptyList()
        val results = mutableListOf<PublicItem>()
        for (i in 0 until rawItems.length()) {
            val item = rawItems.optJSONObject(i) ?: continue
            val itemId = item.opt("itemId")?.toString().orEmpty()
            val packageName = item.optString("packageName")
            val version = item.optLong("versionCode", 0L)
            if (!StoreTarget.ITEM_ID_REGEX.matches(itemId) ||
                !StoreTarget.PACKAGE_REGEX.matches(packageName) ||
                version <= 0L
            ) continue
            val score = item.optDouble("score", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
            results += PublicItem(
                itemId = itemId,
                packageName = packageName,
                name = item.optString("name", packageName).ifBlank { packageName },
                versionCode = version,
                price = item.opt("price")?.toString().orEmpty(),
                officialUrl = "${config.webStoreHost.trimEnd('/')}/${config.webRegion}/detail/1/$itemId",
                region = config.region,
                iconUrl = imageUrl(item.optString("iconUrl")),
                coverUrl = imageUrl(item.optString("coverUrl")),
                publisher = item.optString("publisher"),
                genres = item.optString("genres"),
                appVersion = item.optString("appVersion"),
                currency = item.optString("currency"),
                score = score,
                entitlementStatus = null,
                offerExists = true,
            )
        }
        return results
    }

    fun webMirrorItemRequest(target: StoreTarget, config: StoreConfig): RequestSpec {
        val query = linkedMapOf(
            "region" to config.region.wireName,
            "device" to config.deviceName,
            "itemId" to target.itemId,
            "package" to target.packageName,
            "lang" to config.language,
        ).entries.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
        return RequestSpec(
            url = "$WEB_MIRROR_HOST/api/item?$query",
            method = "GET",
            headers = mapOf(
                "Accept" to "application/json",
                "User-Agent" to "PicoStoreVR/0.1.2",
            ),
        )
    }

    fun parseWebMirrorItem(text: String, config: StoreConfig, expectedTarget: StoreTarget): PublicItem {
        val data = JSONObject(text)
        val itemId = data.opt("itemId")?.toString().orEmpty()
        val packageName = data.optString("packageName")
        if (!StoreTarget.ITEM_ID_REGEX.matches(itemId) ||
            !StoreTarget.PACKAGE_REGEX.matches(packageName) ||
            packageName != expectedTarget.packageName
        ) {
            throw StoreApiException("镜像详情返回了不匹配的应用信息")
        }
        val version = data.optLong("versionCode", -1L)
        if (version <= 0L) throw StoreApiException("镜像详情缺少有效版本号")
        val screenshots = buildList {
            val arr = data.optJSONArray("screenshots")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    imageUrl(arr.optString(i))?.let(::add)
                }
            }
        }
        val score = data.optDouble("score", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        val officialUrl = data.optString("officialUrl").trim()
            .takeIf { it.startsWith("https://") }
            ?: "${config.webStoreHost.trimEnd('/')}/${config.webRegion}/detail/1/$itemId"
        return PublicItem(
            itemId = itemId,
            packageName = packageName,
            name = data.optString("name", packageName).ifBlank { packageName },
            versionCode = version,
            price = data.opt("price")?.toString().orEmpty(),
            officialUrl = officialUrl,
            region = config.region,
            iconUrl = imageUrl(data.optString("iconUrl")),
            coverUrl = imageUrl(data.optString("coverUrl")),
            summary = data.optString("summary"),
            description = data.optString("description"),
            screenshots = screenshots,
            score = score,
            ageRating = data.optString("ageRating"),
            genres = data.optString("genres"),
            publisher = data.optString("publisher"),
            supportedPlatforms = data.optString("supportedPlatforms"),
            appVersion = data.optString("appVersion"),
            currency = data.optString("currency"),
            // Mirror is anonymous: never treat anonymous entitlementStatus as confirmed unowned.
            entitlementStatus = null,
            offerExists = data.optBoolean("offerExists").takeIf { data.has("offerExists") },
        )
    }

    fun searchRequest(
        word: String,
        config: StoreConfig,
        nextId: Int = 1,
        size: Int = 20,
        auth: PicoAuth? = null,
    ): RequestSpec {
        require(word.isNotBlank() && word.length <= 100) { "search word required" }
        val body = JSONObject()
            .put("word", word.trim())
            .put("pageable", JSONObject().put("next_id", nextId).put("size", size))
        return RequestSpec(
            url = storeUrl("/api/app/v2/search/aggregation", config, uid = auth?.uid ?: "0"),
            method = "POST",
            headers = storeHeaders(config, auth),
            body = body.toString(),
        )
    }

    fun webMirrorSearchRequest(word: String, config: StoreConfig): RequestSpec {
        require(word.isNotBlank() && word.length <= 100) { "search word required" }
        val query = linkedMapOf(
            "region" to config.region.wireName,
            "device" to config.deviceName,
            "q" to word.trim(),
            "lang" to config.language,
        ).entries.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
        return RequestSpec(
            url = "$WEB_MIRROR_HOST/api/search?$query",
            method = "GET",
            headers = mapOf(
                "Accept" to "application/json",
                "User-Agent" to "PicoStoreVR/0.1.1",
            ),
        )
    }

    private fun isPreOrderOrNotDownloadable(item: JSONObject): Boolean {
        val versionCode = item.optLong("version_code", -1L)
        if (item.has("version_code") && versionCode <= 0L) return true
        if (item.has("sales_status") && item.optInt("sales_status", 1) != 1) return true
        if (item.has("booking_status_switch") && item.optInt("booking_status_switch", 2) == 1) return true
        if (item.has("is_offer_exist") && !item.optBoolean("is_offer_exist", true)) return true
        return false
    }

    fun parseWebMirrorSearchResults(text: String, region: StoreRegion): SearchPage {
        val root = JSONObject(text)
        val rawItems = root.optJSONArray("items") ?: return SearchPage(emptyList(), null)
        val seen = linkedSetOf<String>()
        val results = mutableListOf<StoreAppSummary>()
        for (i in 0 until rawItems.length()) {
            val item = rawItems.optJSONObject(i) ?: continue
            val itemId = item.opt("itemId")?.toString().orEmpty()
            val packageName = item.optString("packageName")
            val versionCode = item.optLong("versionCode", 0L)
            if (versionCode <= 0L ||
                (item.has("salesStatus") && item.optInt("salesStatus", 1) != 1) ||
                (item.has("bookingStatusSwitch") && item.optInt("bookingStatusSwitch", 2) == 1)
            ) continue
            if (!StoreTarget.ITEM_ID_REGEX.matches(itemId) ||
                !StoreTarget.PACKAGE_REGEX.matches(packageName) ||
                !seen.add(itemId)
            ) continue
            val icon = imageUrl(item.optString("iconUrl"))
            val cover = imageUrl(item.optString("coverUrl"))
            val score = item.optDouble("score", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
            results += StoreAppSummary(
                itemId = itemId,
                packageName = packageName,
                name = item.optString("name", packageName).ifBlank { packageName },
                versionCode = item.optLong("versionCode", 0L),
                appVersion = item.optString("appVersion"),
                price = item.opt("price")?.toString().orEmpty(),
                currency = item.optString("currency"),
                iconUrl = icon,
                coverUrl = cover,
                summary = item.optString("summary"),
                publisher = item.optString("publisher"),
                genres = item.optString("genres"),
                score = score,
                region = region,
            )
        }
        val nextId = root.optInt("nextId", -1).takeIf { !root.isNull("nextId") && it > 0 }
        return SearchPage(results, nextId)
    }

    fun parseSearchResults(text: String, region: StoreRegion): SearchPage {
        val root = JSONObject(text)
        val code = root.optInt("code", -1)
        if (code != 0) throw StoreApiException("PICO search failed: $code", code)
        val data = root.optJSONObject("data") ?: return SearchPage(emptyList(), null)
        val groups = data.optJSONArray("search_list") ?: return SearchPage(emptyList(), null)
        val seen = linkedSetOf<String>()
        val results = mutableListOf<StoreAppSummary>()
        var nextId: Int? = null
        for (g in 0 until groups.length()) {
            val group = groups.optJSONObject(g) ?: continue
            val items = group.optJSONArray("items")
            if (items != null) {
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    if (isPreOrderOrNotDownloadable(item)) continue
                    val itemId = item.opt("item_id")?.toString().orEmpty()
                    val packageName = item.optString("package_name")
                    if (!StoreTarget.ITEM_ID_REGEX.matches(itemId) ||
                        !StoreTarget.PACKAGE_REGEX.matches(packageName) ||
                        !seen.add(itemId)
                    ) continue
                    val cover = item.optJSONObject("cover")
                    val detail = item.optJSONObject("detail")
                    val square = imageUrl(cover?.optString("square"))
                    val landscape = imageUrl(cover?.optString("landscape"))
                    val icon = imageUrl(item.optString("icon")) ?: square
                    val score = item.optDouble("score", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
                    results += StoreAppSummary(
                        itemId = itemId,
                        packageName = packageName,
                        name = item.optString("name", packageName).ifBlank { packageName },
                        versionCode = item.optLong("version_code", 0L),
                        appVersion = detail?.optString("app_version").orEmpty().ifBlank { item.optString("version") },
                        price = item.opt("price")?.toString().orEmpty(),
                        currency = item.optString("currency"),
                        iconUrl = icon,
                        coverUrl = landscape ?: square,
                        summary = item.optString("abstract"),
                        publisher = detail?.optString("app_publisher").orEmpty(),
                        genres = detail?.optString("app_genres").orEmpty().ifBlank { item.optString("genres") },
                        score = score,
                        region = region,
                    )
                }
            }
            if (group.optBoolean("has_more", false) && nextId == null) {
                val candidate = group.optInt("next_id", -1)
                if (candidate > 0) nextId = candidate
            }
        }
        return SearchPage(results, nextId)
    }

    fun sectionRequest(
        sectionId: Int,
        config: StoreConfig,
        page: Int = 1,
        size: Int = 50,
        auth: PicoAuth? = null,
    ): RequestSpec {
        require(sectionId > 0 && page in 1..100 && size in 1..100) { "invalid section request" }
        val body = JSONObject()
            .put("section_id", sectionId)
            .put("pageable", JSONObject().put("page", page).put("size", size))
        return RequestSpec(
            url = storeUrl("/api/app/v1/section/info", config, uid = auth?.uid ?: "0"),
            method = "POST",
            headers = storeHeaders(config, auth),
            body = body.toString(),
        )
    }

    fun parseSectionPage(text: String, region: StoreRegion): SectionPage {
        val root = JSONObject(text)
        val code = root.optInt("code", -1)
        // CN store returns 110203 when a section has no more items.
        if (code == 110203) return SectionPage(emptyList(), false)
        if (code != 0) throw StoreApiException("PICO section lookup failed: $code", code)
        val data = root.optJSONObject("data") ?: return SectionPage(emptyList(), false)
        val rawItems = data.optJSONArray("items") ?: return SectionPage(emptyList(), false)
        val seen = linkedSetOf<String>()
        val items = mutableListOf<StoreAppSummary>()
        for (i in 0 until rawItems.length()) {
            val item = rawItems.optJSONObject(i) ?: continue
            if (isPreOrderOrNotDownloadable(item)) continue
            val itemId = item.opt("item_id")?.toString().orEmpty().ifBlank { item.opt("safe_item_id")?.toString().orEmpty() }
            val packageName = item.optString("package_name")
            if (!StoreTarget.ITEM_ID_REGEX.matches(itemId) ||
                !StoreTarget.PACKAGE_REGEX.matches(packageName) ||
                !seen.add(itemId)
            ) continue
            val cover = item.optJSONObject("cover")
            val detail = item.optJSONObject("detail")
            val square = imageUrl(cover?.optString("square"))
            val landscape = imageUrl(cover?.optString("landscape"))
            val icon = imageUrl(item.optString("icon")) ?: square
            val score = item.optDouble("score", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
            items += StoreAppSummary(
                itemId = itemId,
                packageName = packageName,
                name = item.optString("name", packageName).ifBlank { packageName },
                versionCode = item.optLong("version_code", 0L),
                appVersion = detail?.optString("app_version").orEmpty().ifBlank { item.optString("version") },
                price = item.opt("price")?.toString().orEmpty(),
                currency = item.optString("currency"),
                iconUrl = icon,
                coverUrl = landscape ?: square,
                summary = item.optString("abstract"),
                publisher = detail?.optString("app_publisher").orEmpty(),
                genres = detail?.optString("app_genres").orEmpty().ifBlank { item.optString("genres") },
                score = score,
                region = region,
            )
        }
        return SectionPage(items, data.optBoolean("has_more", false) && items.isNotEmpty())
    }

    fun freeAcquisitionRequest(auth: PicoAuth, item: PublicItem, config: StoreConfig): RequestSpec {
        require(item.isFree && item.currency.isNotBlank()) { "free app price and currency required" }
        require(StoreTarget.ITEM_ID_REGEX.matches(item.itemId)) { "valid PICO item ID required" }
        val amount = item.price.ifBlank { "0" }
        val body = "{\"item_id\":${item.itemId},\"is_free_entitlment\":true,\"currency\":${JSONObject.quote(item.currency)},\"amount\":${JSONObject.quote(amount)},\"support_cross_pay\":false}"
        return RequestSpec(
            url = storeUrl("/api/app/v1/item/price", config, uid = auth.uid),
            method = "POST",
            headers = storeHeaders(config, auth),
            body = body,
        )
    }

    fun parseFreeAcquisition(text: String): String {
        val root = JSONObject(text)
        val code = root.optInt("code", -1)
        if (code != 0) {
            val msg = root.optString("msg").trim()
            val detail = if (msg.isNotBlank()) "$code ($msg)" else "$code"
            throw StoreApiException("PICO free acquisition failed: $detail", code)
        }
        val data = root.optJSONObject("data") ?: throw StoreApiException("PICO free acquisition returned no order")
        if (!data.optBoolean("free", false)) throw StoreApiException("PICO did not confirm a free order")
        val orderId = data.opt("order_id")?.toString().orEmpty()
        if (orderId.toBigIntegerOrNull()?.let { it > BigInteger.ZERO } != true) {
            throw StoreApiException("PICO free acquisition returned no order")
        }
        return orderId
    }

    fun downloadInfoRequest(auth: PicoAuth, target: StoreTarget, config: StoreConfig): RequestSpec = RequestSpec(
        url = storeUrl("/api/app/v1/download/info", config, uid = auth.uid),
        method = "POST",
        headers = storeHeaders(config, auth),
        body = "{\"item_id\":${target.itemId},\"package_name\":\"${target.packageName}\"}",
    )

    fun parseDownloadInfo(text: String, target: StoreTarget): DownloadInfo {
        val root = JSONObject(text)
        val code = root.optInt("code", -1)
        if (code != 0) {
            val msg = root.optString("msg").trim()
            val detail = if (msg.isNotBlank()) "$code ($msg)" else "$code"
            throw StoreApiException("PICO download info failed: $detail", code)
        }
        val data = root.optJSONObject("data") ?: throw StoreApiException("PICO download info missing data")
        val pkg = data.optJSONObject("package") ?: throw StoreApiException("PICO download info missing package")
        if (data.opt("item_id")?.toString() != target.itemId || pkg.optString("package_name") != target.packageName) {
            throw StoreApiException("PICO returned an unexpected download package")
        }
        val version = pkg.optLong("version_code", -1L)
        val size = pkg.optLong("size", -1L)
        val md5 = pkg.optString("md5")
        val url = pkg.optString("path")
        if (version <= 0L || size <= 0L || !Regex("^[a-fA-F0-9]{32}$").matches(md5) || !isSafePublicHttpsUrl(url)) {
            throw StoreApiException("PICO returned incomplete APK metadata")
        }
        return DownloadInfo(target.itemId, target.packageName, version, pkg.optString("version"), size, md5.lowercase(), url)
    }

    fun globalEmailAccountRequest(
        kind: String,
        email: String,
        code: String? = null,
        config: StoreConfig,
        cookies: Map<String, String> = emptyMap(),
    ): RequestSpec {
        require(config.region == StoreRegion.GLOBAL) { "email OTP is for the Global region" }
        require(Regex("^\\S+@\\S+\\.\\S+$").matches(email.trim())) { "请输入有效的邮箱地址" }
        require(kind == "send-code" || kind == "login") { "unknown account action" }
        if (kind == "login") require(!code.isNullOrBlank()) { "请输入邮箱验证码" }
        val path = if (kind == "send-code") "/passport/email/send_code/" else "/passport/app/email/code_login/"
        val query = formBody(
            linkedMapOf(
                "multi_login" to "1",
                "account_sdk_source" to "app",
                "passport-sdk-version" to "30490",
                "aid" to config.passportAid,
                "device_platform" to config.devicePlatform,
            ),
        )
        val fields = if (kind == "send-code") {
            linkedMapOf(
                "email" to encodeAccountField(email.trim()),
                "type" to encodeAccountField("13"),
                "email_logic_type" to "0",
                "mix_mode" to "1",
            )
        } else {
            linkedMapOf(
                "email" to encodeAccountField(email.trim()),
                "ect_type" to "13",
                "code" to encodeAccountField(code.orEmpty().trim()),
                "mix_mode" to "1",
                "email_logic_type" to "0",
            )
        }
        val headers = buildMap {
            put("Content-Type", "application/x-www-form-urlencoded")
            put("Accept", "application/json, text/plain, */*")
            if (cookies.isNotEmpty()) {
                put("Cookie", cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" })
            }
        }
        return RequestSpec(
            url = "${config.accountHost.trimEnd('/')}$path?$query",
            method = "POST",
            headers = headers,
            body = formBody(fields),
        )
    }

    private fun cnSsoEndpoint(path: String, config: StoreConfig): String {
        val query = formBody(
            linkedMapOf(
                "aid" to config.ssoAid.ifBlank { "264297" },
                "account_sdk_source" to "sso",
                "sdk_version" to config.ssoSdkVersion,
                "language" to "zh",
            ),
        )
        return "${config.ssoHost.trimEnd('/')}$path?$query"
    }

    fun validateCnMobile(countryCode: String, mobile: String): Pair<String, String> {
        val cc = countryCode.trim().removePrefix("+")
        val num = mobile.trim()
        require(Regex("^[1-9][0-9]{0,2}$").matches(cc)) { "请输入有效的国家区号（如 86）" }
        require(Regex("^[0-9]{5,14}$").matches(num) && (cc.length + num.length) <= 15) { "请输入有效的手机号" }
        if (cc == "86") require(Regex("^1[3-9][0-9]{9}$").matches(num)) { "请输入有效的中国大陆 11 位手机号" }
        return cc to num
    }

    fun cnSsoSendCodeRequest(countryCode: String, mobile: String, config: StoreConfig): RequestSpec {
        require(config.region == StoreRegion.CN) { "CN SMS OTP requires CN region" }
        val (cc, num) = validateCnMobile(countryCode, mobile)
        val fields = linkedMapOf(
            "mix_mode" to "1",
            "mobile" to encodeAccountField("+$cc $num"),
            "type" to encodeAccountField("24"),
            "is6Digits" to "1",
            "fixed_mix_mode" to "1",
        )
        return RequestSpec(
            url = cnSsoEndpoint("/send_activation_code/v2/", config),
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Accept" to "application/json, text/javascript",
                "Origin" to config.ssoHost.trimEnd('/'),
                "Referer" to "${config.ssoHost.trimEnd('/')}/passport",
            ),
            body = formBody(fields),
            followRedirects = false,
        )
    }

    fun cnSsoQuickLoginRequest(
        countryCode: String,
        mobile: String,
        code: String,
        ticket: CnSmsTicket,
        config: StoreConfig,
    ): RequestSpec {
        require(config.region == StoreRegion.CN) { "CN SMS login requires CN region" }
        val (cc, num) = validateCnMobile(countryCode, mobile)
        val trimmedCode = code.trim()
        require(Regex("^[0-9]{6}$").matches(trimmedCode)) { "请输入 6 位短信验证码" }
        require(Regex("^mobile_ticket_[A-Za-z0-9]+$").matches(ticket.mobileTicket)) { "验证码已失效，请重新获取" }
        val fields = linkedMapOf(
            "mix_mode" to "1",
            "mobile" to encodeAccountField("+$cc $num"),
            "code" to encodeAccountField(trimmedCode),
            "mobile_ticket" to ticket.mobileTicket,
            "service" to "${config.webStoreHost.trimEnd('/')}/",
            "is6Digits" to "1",
            "fixed_mix_mode" to "1",
        )
        val headers = buildMap {
            put("Content-Type", "application/x-www-form-urlencoded")
            put("Accept", "application/json, text/javascript")
            put("Origin", config.ssoHost.trimEnd('/'))
            put("Referer", "${config.ssoHost.trimEnd('/')}/passport")
            if (ticket.cookies.isNotEmpty()) {
                put("Cookie", ticket.cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" })
            }
        }
        return RequestSpec(
            url = cnSsoEndpoint("/quick_login/v2/", config),
            method = "POST",
            headers = headers,
            body = formBody(fields),
            followRedirects = false,
        )
    }

    fun ssoLoginStartUrl(config: StoreConfig): String {
        val service = "${config.webStoreHost.trimEnd('/')}/${config.webRegion}/"
        val query = linkedMapOf("service" to service)
        if (config.ssoAid.isNotBlank()) {
            query["aid"] = config.ssoAid
            query["account_sdk_source"] = "sso"
            query["sdk_version"] = config.ssoSdkVersion
            query["language"] = config.language
        }
        return "${config.ssoHost.trimEnd('/')}${config.ssoPassportPath}?${formBody(query)}"
    }

    fun accountInfoRequest(auth: PicoAuth, config: StoreConfig): RequestSpec {
        val query = formBody(
            linkedMapOf(
                "aid" to config.passportAid,
                "device_platform" to config.devicePlatform,
                "account_sdk_source" to "app",
                "passport-sdk-version" to "30490",
            ),
        )
        val headers = buildMap {
            if (auth.token.isNotEmpty()) put("X-Tt-Token", auth.token)
            if (auth.cookies.isNotEmpty()) {
                put("Cookie", auth.cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" })
            }
        }
        return RequestSpec(
            url = "${config.accountHost.trimEnd('/')}/passport/account/info/v2/?$query",
            method = "GET",
            headers = headers,
        )
    }

    fun parseAccountInfo(text: String): VerifiedAccountInfo {
        val root = JSONObject(text)
        if (root.optString("message") != "success") {
            val data = root.optJSONObject("data")
            val code = data?.optInt("error_code", -1)
            val desc = data?.optString("description").orEmpty()
            throw StoreApiException("账号会话无效 (${code ?: "?"}) $desc".trim(), code)
        }
        val data = root.optJSONObject("data") ?: throw StoreApiException("账号服务返回为空")
        val uid = data.optString("user_id_str").ifBlank { data.opt("user_id")?.toString().orEmpty() }
        if (!Regex("^[1-9][0-9]{0,19}$").matches(uid)) {
            throw StoreApiException("账号服务未返回有效的 UID")
        }
        val label = listOf(
            data.optString("screen_name"),
            data.optString("name"),
            data.optString("email"),
            data.optString("mobile"),
        ).firstOrNull { it.isNotBlank() } ?: "UID $uid"
        return VerifiedAccountInfo(uid = uid, displayName = label)
    }

    fun parseCookieHeaderString(cookieHeader: String?): Map<String, String> {
        if (cookieHeader.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        cookieHeader.split(';').forEach { part ->
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val key = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) result[key] = value
            }
        }
        return result
    }

    fun extractPersistableCookies(rawCookies: Map<String, String>): Map<String, String> =
        rawCookies.filterKeys { it in PERSIST_COOKIE_NAMES }.filterValues { it.isNotBlank() }

    fun hasSessionCookie(cookies: Map<String, String>): Boolean =
        SESSION_COOKIE_NAMES.any { !cookies[it].isNullOrBlank() }

    fun classifyGlobalMatrixError(errorCode: Int, description: String, hasCaptcha: Boolean = false): StoreApiException {
        val descSuffix = if (description.isNotBlank()) "：$description" else ""
        if (hasCaptcha || errorCode in setOf(7, 16, 1027, 1051, 1052, 1105, 1109, 1110)) {
            return RiskControlException(
                "全球区邮箱直登触发 PICO 安全验证/风控（错误码 $errorCode$descSuffix），请直接点击下方「打开全球区官方网页登录」完成验证。",
                errorCode,
            )
        }
        return when (errorCode) {
            1009 -> StoreApiException("邮箱、密码或验证码不正确（1009）$descSuffix", errorCode)
            1202 -> StoreApiException("邮箱验证码错误或已过期（1202）$descSuffix", errorCode)
            1031 -> StoreApiException("邮箱地址格式无效（1031）$descSuffix", errorCode)
            1005, 1011 -> StoreApiException("未找到该全球区邮箱账号（$errorCode），如使用第三方账号登录请改用官方网页登录", errorCode)
            else -> RiskControlException(
                "全球区直登失败（错误码 $errorCode$descSuffix），建议尝试密码登录或点击下方「打开全球区官方网页登录」。",
                errorCode,
            )
        }
    }

    fun classifyCnSsoError(errorCode: Int, description: String): StoreApiException {
        val descSuffix = if (description.isNotBlank()) "：$description" else ""
        return when (errorCode) {
            7, 16, 1105, 1109, 1110 -> RiskControlException(
                "触发 PICO 安全风控（错误码 $errorCode$descSuffix），请点击下方「官方网页登录」完成滑块/短信验证。",
                errorCode,
            )
            1202 -> StoreApiException("短信验证码错误或已过期（$errorCode）$descSuffix", errorCode)
            1203 -> StoreApiException("账号或手机号校验被拒绝（$errorCode）$descSuffix", errorCode)
            else -> StoreApiException("国区登录失败（错误码 $errorCode$descSuffix）", errorCode)
        }
    }
}
