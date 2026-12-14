package dev.nkanf.picostore.spatial

import dev.nkanf.picostore.spatial.data.CrossRegionUpdateChecker
import dev.nkanf.picostore.spatial.data.DualAccountStore
import dev.nkanf.picostore.spatial.data.LoginMethod
import dev.nkanf.picostore.spatial.data.SignedInAccount
import dev.nkanf.picostore.spatial.sdk.CnSmsTicket
import dev.nkanf.picostore.spatial.sdk.DualRegionProtocol
import dev.nkanf.picostore.spatial.sdk.PicoAuth
import dev.nkanf.picostore.spatial.sdk.PicoDevice
import dev.nkanf.picostore.spatial.sdk.PublicItem
import dev.nkanf.picostore.spatial.sdk.RiskControlException
import dev.nkanf.picostore.spatial.sdk.StoreConfig
import dev.nkanf.picostore.spatial.sdk.StoreRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DualRegionProtocolTest {
    @Test
    fun cnAndGlobalConfigsUseDistinctOfficialEndpointsAndSpaceProDevice() {
        val cn = StoreConfig.forRegion(StoreRegion.CN, PicoDevice.SPACE_PRO)
        val global = StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.SPACE_PRO)

        assertEquals("https://appstore-cn.picoxr.com", cn.storeHost)
        assertEquals("https://matrix-cn.picovr.com", cn.accountHost)
        assertEquals("8562", cn.appId)
        assertEquals("305817", cn.passportAid)
        assertEquals("B3110", cn.deviceName)
        assertEquals(listOf(96, 97), cn.sectionIds)

        assertEquals("https://appstore-us.picoxr.com", global.storeHost)
        assertEquals("https://matrix-us.picovr.com", global.accountHost)
        assertEquals("314431", global.appId)
        assertEquals("308733", global.passportAid)
        assertEquals("B3110", global.deviceName)
        assertEquals(listOf(51), global.sectionIds)
    }

    @Test
    fun xor5EncodingMatchesPicoPassportSpec() {
        assertEquals("3437", DualRegionProtocol.encodeAccountField("12"))
        val cnSsoUrl = DualRegionProtocol.ssoLoginStartUrl(StoreConfig.forRegion(StoreRegion.CN))
        assertTrue(cnSsoUrl.startsWith("https://sso.picoxr.com/passport/?"))
        assertTrue(cnSsoUrl.contains("aid=264297"))
        assertTrue(cnSsoUrl.contains("account_sdk_source=sso"))

        val globalSsoUrl = DualRegionProtocol.ssoLoginStartUrl(StoreConfig.forRegion(StoreRegion.GLOBAL))
        assertTrue(globalSsoUrl.startsWith("https://sso-global.picoxr.com/passport?"))
    }

    @Test
    fun cnSmsRequestsAndRiskControlClassificationWork() {
        val cn = StoreConfig.forRegion(StoreRegion.CN)
        val sendSpec = DualRegionProtocol.cnSsoSendCodeRequest("86", "13800138000", cn)
        assertTrue(sendSpec.url.startsWith("https://sso.picoxr.com/send_activation_code/v2/?"))
        assertTrue(sendSpec.body.contains("is6Digits=1"))

        val ticket = CnSmsTicket("mobile_ticket_abc123", mapOf("ttwid" to "xyz"))
        val loginSpec = DualRegionProtocol.cnSsoQuickLoginRequest("86", "13800138000", "123456", ticket, cn)
        assertTrue(loginSpec.url.startsWith("https://sso.picoxr.com/quick_login/v2/?"))
        assertEquals("ttwid=xyz", loginSpec.headers["Cookie"])

        val riskErr = DualRegionProtocol.classifyCnSsoError(7, "risk control")
        assertTrue(riskErr is RiskControlException)
    }

    @Test
    fun cnSectionExhaustedCode110203ParsesAsEmptyPage() {
        val page = DualRegionProtocol.parseSectionPage("""{"code":110203,"msg":"empty"}""", StoreRegion.CN)
        assertTrue(page.items.isEmpty())
        assertFalse(page.hasMore)
    }

    @Test
    fun dualSessionSerializationPreservesIndependentRegions() {
        val cnAccount = SignedInAccount(
            region = StoreRegion.CN,
            auth = PicoAuth("10001", "", mapOf("sessionid" to "cn_sid"), StoreRegion.CN),
            displayLabel = "+86 13800138000",
            loginMethod = LoginMethod.OFFICIAL_WEB_SSO,
        )
        val globalAccount = SignedInAccount(
            region = StoreRegion.GLOBAL,
            auth = PicoAuth("20002", "gl_tok", mapOf("sid_tt" to "gl_sid"), StoreRegion.GLOBAL),
            displayLabel = "user@example.com",
            loginMethod = LoginMethod.EMAIL_OTP,
        )

        val decodedCn = DualAccountStore.decodeSession(DualAccountStore.encodeSession(cnAccount), StoreRegion.CN)
        val decodedGlobal = DualAccountStore.decodeSession(DualAccountStore.encodeSession(globalAccount), StoreRegion.GLOBAL)

        assertNotNull(decodedCn)
        assertNotNull(decodedGlobal)
        assertEquals("10001", decodedCn!!.auth.uid)
        assertEquals("cn_sid", decodedCn.auth.cookies["sessionid"])
        assertEquals(LoginMethod.OFFICIAL_WEB_SSO, decodedCn.loginMethod)

        assertEquals("20002", decodedGlobal!!.auth.uid)
        assertEquals("gl_tok", decodedGlobal.auth.token)
        assertEquals(LoginMethod.EMAIL_OTP, decodedGlobal.loginMethod)
    }

    @Test
    fun crossRegionUpdateCheckerSelectsRegionWithNewerUpdate() {
        val cnItem = PublicItem(
            itemId = "1001",
            packageName = "com.example.vr",
            name = "VR Demo",
            versionCode = 120L,
            price = "0",
            officialUrl = "https://store.picoxr.com/cn/detail/1/1001",
            region = StoreRegion.CN,
        )
        val globalItem = cnItem.copy(
            itemId = "2002",
            versionCode = 150L,
            officialUrl = "https://store-global.picoxr.com/global/detail/1/2002",
            region = StoreRegion.GLOBAL,
        )

        // Local version is 120 -> CN has no update, Global has update (150) -> picks Global!
        val picked = CrossRegionUpdateChecker.pickBestStoreItem(
            installedVersionCode = 120L,
            preferredRegion = StoreRegion.CN,
            cnItem = cnItem,
            globalItem = globalItem,
        )
        assertEquals(StoreRegion.GLOBAL, picked?.region)
        assertEquals(150L, picked?.versionCode)

        // Local version is 100 -> both have updates, Global version is higher -> picks Global!
        val pickedHigher = CrossRegionUpdateChecker.pickBestStoreItem(
            installedVersionCode = 100L,
            preferredRegion = StoreRegion.CN,
            cnItem = cnItem,
            globalItem = globalItem,
        )
        assertEquals(StoreRegion.GLOBAL, pickedHigher?.region)

        // Local version is 150 -> neither has update -> respects preferredRegion (CN)
        val pickedPreferred = CrossRegionUpdateChecker.pickBestStoreItem(
            installedVersionCode = 150L,
            preferredRegion = StoreRegion.CN,
            cnItem = cnItem.copy(versionCode = 150L),
            globalItem = globalItem,
        )
        assertEquals(StoreRegion.CN, pickedPreferred?.region)
    }
}
