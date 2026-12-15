package dev.nkanf.picostore.core.sdk

import android.os.Build

enum class StoreRegion(val wireName: String, val labelZh: String, val shortLabel: String) {
    CN("cn", "中国区商店", "国区 CN"),
    GLOBAL("global", "全球区商店", "全球 Global");

    companion object {
        fun fromWireName(value: String?): StoreRegion =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: CN
    }
}

enum class PicoDevice(val code: String, val displayName: String) {
    SPACE_PRO("B3110", "PICO Space Pro"),
    PICO_4_ULTRA("A9210", "PICO 4 Ultra"),
    PICO_4_PRO("A8A10", "PICO 4 Pro"),
    PICO_4("A8110", "PICO 4"),
    NEO_3("A7H10", "PICO Neo3");

    companion object {
        fun detectCurrent(): PicoDevice {
            val fingerprint = listOfNotNull(
                runCatching { Build.MODEL }.getOrNull(),
                runCatching { Build.DEVICE }.getOrNull(),
                runCatching { Build.PRODUCT }.getOrNull(),
            ).joinToString(" ").uppercase()
            return entries.firstOrNull { fingerprint.contains(it.code) }
                ?: when {
                    fingerprint.contains("SPACE") -> SPACE_PRO
                    fingerprint.contains("ULTRA") -> PICO_4_ULTRA
                    fingerprint.contains("PRO") -> PICO_4_PRO
                    fingerprint.contains("NEO3") || fingerprint.contains("NEO 3") -> NEO_3
                    else -> PICO_4_ULTRA
                }
        }

        fun fromCode(code: String?): PicoDevice =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: PICO_4_ULTRA
    }
}

data class StoreConfig(
    val region: StoreRegion,
    val storeHost: String,
    val accountHost: String,
    val webStoreHost: String,
    val webRegion: String,
    val manifestVersionCode: String,
    val deviceName: String,
    val appId: String,
    val clientType: String = "1",
    val language: String,
    val zone: String = "Asia/Shanghai",
    val passportAid: String,
    val devicePlatform: String = "android",
    val ssoHost: String,
    val ssoPassportPath: String,
    val ssoAid: String,
    val ssoSdkVersion: String = "2.2.2",
    val sectionIds: List<Int>,
) {
    companion object {
        const val GLOBAL_STORE_HOST = "https://appstore-us.picoxr.com"
        const val GLOBAL_ACCOUNT_HOST = "https://matrix-us.picovr.com"
        const val GLOBAL_WEB_STORE_HOST = "https://store-global.picoxr.com"
        const val GLOBAL_SSO_HOST = "https://sso-global.picoxr.com"

        const val CN_STORE_HOST = "https://appstore-cn.picoxr.com"
        const val CN_ACCOUNT_HOST = "https://matrix-cn.picovr.com"
        const val CN_WEB_STORE_HOST = "https://store.picoxr.com"
        const val CN_SSO_HOST = "https://sso.picoxr.com"

        fun forRegion(
            region: StoreRegion,
            device: PicoDevice = PicoDevice.SPACE_PRO,
            language: String? = null,
        ): StoreConfig = when (region) {
            StoreRegion.CN -> StoreConfig(
                region = StoreRegion.CN,
                storeHost = CN_STORE_HOST,
                accountHost = CN_ACCOUNT_HOST,
                webStoreHost = CN_WEB_STORE_HOST,
                webRegion = "cn",
                manifestVersionCode = "401000505",
                deviceName = device.code,
                appId = "8562",
                language = language ?: "zh",
                passportAid = "305817",
                ssoHost = CN_SSO_HOST,
                ssoPassportPath = "/passport/",
                ssoAid = "264297",
                sectionIds = listOf(96, 97),
            )

            StoreRegion.GLOBAL -> StoreConfig(
                region = StoreRegion.GLOBAL,
                storeHost = GLOBAL_STORE_HOST,
                accountHost = GLOBAL_ACCOUNT_HOST,
                webStoreHost = GLOBAL_WEB_STORE_HOST,
                webRegion = "global",
                manifestVersionCode = "401200000",
                deviceName = device.code,
                appId = "314431",
                language = language ?: "zh",
                passportAid = "308733",
                ssoHost = GLOBAL_SSO_HOST,
                ssoPassportPath = "/passport",
                ssoAid = "",
                sectionIds = listOf(51),
            )
        }
    }
}

data class RequestSpec(
    val url: String,
    val method: String = "POST",
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
    val followRedirects: Boolean = true,
    val timeoutMs: Int = 25_000,
)

data class StoreTarget(
    val itemId: String,
    val packageName: String,
    val name: String = packageName,
) {
    init {
        require(ITEM_ID_REGEX.matches(itemId)) { "valid PICO item ID required: $itemId" }
        require(PACKAGE_REGEX.matches(packageName)) { "valid PICO package name required: $packageName" }
    }

    companion object {
        val ITEM_ID_REGEX = Regex("^[0-9]{1,20}$")
        val PACKAGE_REGEX = Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$")
    }
}

data class PicoAuth(
    val uid: String = "0",
    val token: String = "",
    val cookies: Map<String, String> = emptyMap(),
    val region: StoreRegion = StoreRegion.GLOBAL,
    val cfSessionToken: String = "",
) {
    val hasDirectCredentials: Boolean get() = token.isNotEmpty() || cookies.isNotEmpty()
    val hasCfSession: Boolean get() = cfSessionToken.isNotBlank()
    val isUsable: Boolean get() = hasDirectCredentials || hasCfSession
}

data class PublicItem(
    val itemId: String,
    val packageName: String,
    val name: String,
    val versionCode: Long,
    val price: String,
    val officialUrl: String,
    val region: StoreRegion,
    val iconUrl: String? = null,
    val coverUrl: String? = null,
    val summary: String = "",
    val description: String = "",
    val screenshots: List<String> = emptyList(),
    val score: Double? = null,
    val ageRating: String = "",
    val genres: String = "",
    val publisher: String = "",
    val supportedPlatforms: String = "",
    val appVersion: String = "",
    val currency: String = "",
    val entitlementStatus: Int? = null,
    val offerExists: Boolean? = null,
) {
    val isFree: Boolean get() = isFreePrice(price)
    val isOwned: Boolean get() = entitlementStatus == 1
    val requiresPurchase: Boolean get() = !isFree && entitlementStatus == 2 && offerExists != false
    val entitlementLabel: String get() = when {
        isOwned -> "已拥有"
        requiresPurchase -> "未购买"
        isFree && entitlementStatus == 2 -> "未领取"
        else -> "待确认"
    }
    val target: StoreTarget get() = StoreTarget(itemId, packageName, name)
}

data class StoreAppSummary(
    val itemId: String,
    val packageName: String,
    val name: String,
    val versionCode: Long,
    val appVersion: String = "",
    val price: String = "",
    val currency: String = "",
    val iconUrl: String? = null,
    val coverUrl: String? = null,
    val summary: String = "",
    val publisher: String = "",
    val genres: String = "",
    val score: Double? = null,
    val region: StoreRegion,
) {
    val target: StoreTarget get() = StoreTarget(itemId, packageName, name)
    val isFree: Boolean get() = isFreePrice(price)
    val displayImageUrl: String? get() = iconUrl ?: coverUrl
}

fun StoreAppSummary.asPublicItem(config: StoreConfig) = PublicItem(
    itemId, packageName, name, versionCode, price,
    "${config.webStoreHost.trimEnd('/')}/${config.webRegion}/detail/1/$itemId", region,
    iconUrl = iconUrl, coverUrl = coverUrl, summary = summary, publisher = publisher,
    genres = genres, appVersion = appVersion, currency = currency, score = score,
)

data class SearchPage(
    val items: List<StoreAppSummary>,
    val nextId: Int?,
    val fromMirror: Boolean = false,
    // When both sources have another page, nextId belongs to the official API.
    val mirrorNextId: Int? = null,
)

data class SectionPage(
    val items: List<StoreAppSummary>,
    val hasMore: Boolean,
    val fromMirror: Boolean = false,
)

data class DownloadInfo(
    val itemId: String,
    val packageName: String,
    val versionCode: Long,
    val version: String,
    val size: Long,
    val md5: String,
    val url: String,
)

data class CnSmsTicket(
    val mobileTicket: String,
    val cookies: Map<String, String>,
)

data class GlobalEmailTicket(
    val cookies: Map<String, String> = emptyMap(),
    val viaCfMirror: Boolean = false,
)

data class VerifiedAccountInfo(
    val uid: String,
    val displayName: String,
    val token: String = "",
)

open class StoreApiException(
    message: String,
    val errorCode: Int? = null,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

class UnavailableItemException : StoreApiException("该应用当前不可购买或下载")

class UnlistedItemException : StoreApiException("该地区未收录此应用")

class PurchaseRequiredException(val item: PublicItem) : StoreApiException("此应用需先购买")

class RiskControlException(
    message: String,
    errorCode: Int? = null,
) : StoreApiException(message, errorCode)

class RegionOfferRestrictedException(
    val item: PublicItem,
    message: String,
    errorCode: Int? = 110004,
    val needsCfSession: Boolean = false,
    cause: Throwable? = null,
) : StoreApiException(message, errorCode, cause)

fun isFreePrice(price: String?): Boolean {
    val trimmed = price?.trim().orEmpty()
    return trimmed.toBigDecimalOrNull()?.signum() == 0
}

fun formatPriceDisplay(price: String?, currency: String?): String {
    if (price.isNullOrBlank()) return "价格待确认"
    if (isFreePrice(price)) return "免费"
    val cur = currency?.trim().orEmpty()
    val symbol = when (cur.uppercase()) {
        "CNY", "RMB" -> "¥"
        "USD" -> "$"
        "JPY" -> "¥"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> if (cur.isNotEmpty()) "$cur " else ""
    }
    return "$symbol${price?.trim().orEmpty()}"
}
