package dev.nkanf.picostore.core.data

import dev.nkanf.picostore.core.sdk.DualRegionClient
import dev.nkanf.picostore.core.sdk.DualRegionProtocol
import dev.nkanf.picostore.core.sdk.PicoAuth
import dev.nkanf.picostore.core.sdk.PicoDevice
import dev.nkanf.picostore.core.sdk.RegionOfferRestrictedException
import dev.nkanf.picostore.core.sdk.RiskControlException
import dev.nkanf.picostore.core.sdk.StoreApiException
import dev.nkanf.picostore.core.sdk.StoreConfig
import dev.nkanf.picostore.core.sdk.StoreRegion
import dev.nkanf.picostore.core.sdk.StoreResponse
import dev.nkanf.picostore.core.sdk.StoreTarget
import dev.nkanf.picostore.core.sdk.StoreTransport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AppSelfUpdaterAndSearchTest {
    private val validApkBytes = buildMinimalApkBytes()
    private val validSha256 = sha256Hex(validApkBytes)

    @Test
    fun globalSearchPrefersOfficialAndFallsBackToMirror() {
        val mirrorJson = """
            {"items":[{"itemId":"1444","packageName":"games.b4t.epicrollercoasters.pico.neo2","name":"疯狂过山车 VR","versionCode":5765,"price":"0","currency":"USD","iconUrl":null,"coverUrl":"https://zstatic.us-appstore.picovr.com/c.png","genres":"竞速","score":3.5}],"nextId":16}
        """.trimIndent()
        val seenUrls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                seenUrls += req.url
                StoreResponse(200, mirrorJson)
            },
        )
        val cfg = StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4_ULTRA)
        val page = client.search("疯狂过山车 VR", cfg, nextId = 1, useGlobalWebMirror = true)
        assertEquals(1, page.items.size)
        assertEquals("1444", page.items[0].itemId)
        assertEquals("疯狂过山车 VR", page.items[0].name)
        assertEquals(16, page.nextId)
        assertTrue(seenUrls.any { it.startsWith(cfg.storeHost) })
        assertTrue(seenUrls.any { it.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/search") })

        val fallbackRequests = java.util.concurrent.CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        val fallbackClient = DualRegionClient(
            StoreTransport { req, _ ->
                fallbackRequests += req.url to req.headers
                if (req.url.startsWith(DualRegionProtocol.WEB_MIRROR_HOST)) {
                    throw IOException("mirror unreachable")
                }
                StoreResponse(
                    200,
                    """{"code":0,"data":{"search_list":[{"items":[{"item_id":1444,"package_name":"games.b4t.epicrollercoasters.pico.neo2","name":"疯狂过山车 VR","version_code":5765,"price":"0"}],"has_more":true,"next_id":16}]}}""",
                )
            },
        )
        val auth = PicoAuth(uid = "98765", token = "tok123", region = StoreRegion.GLOBAL)
        val recovered = fallbackClient.search("疯狂过山车 VR", cfg, nextId = 1, auth = auth, useGlobalWebMirror = true)
        assertEquals(1, recovered.items.size)
        assertEquals(16, recovered.nextId)
        val picoReq = fallbackRequests.single { it.first.startsWith(cfg.storeHost) }
        assertFalse(fallbackRequests.single { it.first.startsWith(DualRegionProtocol.WEB_MIRROR_HOST) }.second.containsKey("X-Tt-Token"))
        assertTrue(picoReq.first.contains("uid=98765"))
        assertEquals("tok123", picoReq.second["X-Tt-Token"])
    }

    @Test
    fun selfUpdaterChecksChinaMirrorAndFallsBackToGitHubApi() = inTempDir { dir ->
        val calledUrls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val apiJson = """
            {
              "tag_name": "vr-v0.2.0",
              "body": "新版本说明",
              "published_at": "2026-12-15T00:00:00Z",
              "html_url": "https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.2.0",
              "assets": [
                {
                  "name": "pico-store-p4-series-os5-v0.2.0.apk",
                  "size": ${validApkBytes.size},
                  "digest": "sha256:$validSha256",
                  "browser_download_url": "https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.2.0/pico-store-p4-series-os5-v0.2.0.apk"
                }
              ]
            }
        """.trimIndent()

        val updater = AppSelfUpdater(
            directory = dir,
            editionKey = "p4",
            assetPrefix = "pico-store-p4-series-os5-",
            openConnection = { url ->
                calledUrls += url
                if (url.contains("api.github.com")) {
                    fakeConn(url, apiJson.toByteArray())
                } else {
                    fakeConn(url, ByteArray(0), status = 502)
                }
            },
        )
        val check = updater.checkForUpdate("0.1.1-p4", 2, UpdateMirrorMode.CHINA_MIRROR_FIRST)
        assertTrue(calledUrls.any { it.contains("gh-proxy.com") })
        assertTrue(calledUrls.all { it.contains("?_t=") })
        assertFalse(calledUrls.any { it.contains("jsdelivr.net") })
        assertTrue(check.hasUpdate)
        assertEquals("0.2.0", check.latest.versionName)
        assertEquals(validSha256, check.latest.sha256)
        assertFalse(AppSelfUpdater.isNewer(2, "0.1.1", 2, "0.1.1-p4"))
        assertTrue(AppSelfUpdater.isNewer(3, "0.1.2", 2, "0.1.1-p4"))
    }

    @Test fun parallelVersionCheckIgnoresStaleMirrorAndRejectsRollback() = inTempDir { dir ->
        val ready = java.util.concurrent.CountDownLatch(2)
        var staleOnly = false
        val updater = AppSelfUpdater(directory = dir, openConnection = { url ->
            ready.countDown()
            check(ready.await(2, java.util.concurrent.TimeUnit.SECONDS))
            val recent = url.startsWith("https://raw.githubusercontent.com/") && !staleOnly
            val name = if (recent) "0.1.12" else "0.1.5"
            val code = if (recent) 13 else 6
            val file = "pico-store-p4-series-os5-v$name.apk"
            val body = """{"tag":"vr-v$name","versionName":"$name","versionCode":$code,"assets":{"p4":{"fileName":"$file","url":"https://github.com/lumia1998/pico-store-lab/releases/download/vr-v$name/$file","sha256":"$validSha256","size":123}}}"""
            fakeConn(url, body.toByteArray())
        })
        val first = updater.checkForUpdate("0.1.5-p4", 6)
        assertTrue(first.hasUpdate)
        assertEquals(13, first.latest.versionCode)
        staleOnly = true
        val result = runCatching {
            updater.checkForUpdate("0.1.5-p4", 6, highestName = first.latest.versionName, highestCode = first.latest.versionCode)
        }
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("同步"))
    }

    @Test
    fun selfUpdaterRejectsBadMirrorAndRecoversFromNextMirrorWithSha256() = inTempDir { dir ->
        val tried = mutableListOf<String>()
        val release = SelfUpdateRelease(
            tag = "vr-v0.1.2",
            versionName = "0.1.2",
            versionCode = 3,
            notes = "update",
            publishedAt = "2026-12-15",
            releaseUrl = "https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.2",
            fileName = "pico-store-p4-series-os5-v0.1.2.apk",
            downloadUrl = "https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.1.2/pico-store-p4-series-os5-v0.1.2.apk",
            sha256 = validSha256,
            sizeBytes = validApkBytes.size.toLong(),
            sourceLabel = "jsDelivr Gcore",
        )
        val updater = AppSelfUpdater(
            directory = dir,
            editionKey = "p4",
            assetPrefix = "pico-store-p4-series-os5-",
            openConnection = { url ->
                tried += url
                when (tried.size) {
                    1 -> fakeConn(url, "<html>mirror error</html>".toByteArray())
                    2 -> fakeConn(url, buildMinimalApkBytes(seed = 9))
                    else -> fakeConn(url, validApkBytes)
                }
            },
        )
        val apk = updater.downloadUpdateApk(release, UpdateMirrorMode.CHINA_MIRROR_FIRST) { _, _, _ -> }
        assertEquals(3, tried.size)
        assertTrue(tried[0].startsWith("https://gh-proxy.com/"))
        assertTrue(tried[1].startsWith("https://ghfast.top/"))
        assertTrue(tried[2].startsWith("https://hk.gh-proxy.com/"))
        assertArrayEquals(validApkBytes, apk.readBytes())
    }

    @Test
    fun globalDetailUsesMirrorFallbackAndDownloadStillGoesDirectlyToPicoCdn() {
        val target = StoreTarget("1444", "games.b4t.epicrollercoasters.pico.neo2", "疯狂过山车 VR")
        val cfg = StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4_ULTRA)
        val auth = PicoAuth(uid = "12345", token = "tok", region = StoreRegion.GLOBAL)
        val mirrorItemJson = """
            {
              "itemId": "1444",
              "packageName": "games.b4t.epicrollercoasters.pico.neo2",
              "name": "疯狂过山车 VR",
              "versionCode": 5765,
              "price": "0",
              "currency": "USD",
              "iconUrl": "https://zstatic.us-appstore.picovr.com/icon.png",
              "coverUrl": "https://zstatic.us-appstore.picovr.com/cover.png",
              "summary": "过山车",
              "description": "完整介绍",
              "screenshots": ["https://zstatic.us-appstore.picovr.com/s1.png"],
              "publisher": "B4T Games",
              "genres": "竞速",
              "ageRating": "12+",
              "supportedPlatforms": "PICO 4 Ultra, PICO Space Pro",
              "appVersion": "8.53.01",
              "score": 3.5,
              "officialUrl": "https://store-global.picoxr.com/global/detail/1/1444",
              "entitlementStatus": 2,
              "offerExists": true
            }
        """.trimIndent()
        val cdnDownloadJson = """
            {"code":0,"data":{"item_id":1444,"package":{"package_name":"games.b4t.epicrollercoasters.pico.neo2","version_code":5765,"version":"8.53.01","size":1024,"md5":"0123456789abcdef0123456789abcdef","path":"https://cdn.picovr.com/roller.apk"}}}
        """.trimIndent()

        var downloadCalls = 0
        var acquired = false
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/api/app/v1/item/info") -> throw IOException("China IP geo-blocked")
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/item") -> StoreResponse(200, mirrorItemJson)
                    req.url.contains("/api/app/v1/item/price") -> {
                        acquired = true
                        StoreResponse(200, """{"code":0,"data":{"free":true,"order_id":99999}}""")
                    }
                    req.url.contains("/api/app/v1/download/info") -> {
                        downloadCalls++
                        if (!acquired) StoreResponse(200, """{"code":10001,"msg":"not owned"}""")
                        else StoreResponse(200, cdnDownloadJson)
                    }
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )

        val detail = client.item(target, cfg, auth = auth, useGlobalWebMirror = true)
        assertEquals("疯狂过山车 VR", detail.name)
        assertEquals(1, detail.screenshots.size)
        assertNull(detail.entitlementStatus)

        val info = client.entitledDownloadInfo(target, auth, cfg, fallbackItem = detail, useGlobalWebMirror = true)
        assertTrue(acquired)
        assertEquals(2, downloadCalls)
        assertEquals("https://cdn.picovr.com/roller.apk", info.url)
    }

    @Test
    fun localUpdateScannerMatchesGeoBlockedRealityAppsViaMirrorCatalogAndSearch() {
        val catalogJson = """
            {"items":[{"itemId":"7200001","packageName":"com.nextgenreality.GunClubVR","name":"枪械俱乐部","versionCode":315,"appVersion":"1.9","price":"19.99","currency":"USD"}],"total":1}
        """.trimIndent()
        val searchJson = """
            {"items":[{"itemId":"7200002","packageName":"com.hidden.reality.series","name":"Reality Series VR","versionCode":42,"price":"0","currency":"USD"}],"nextId":null}
        """.trimIndent()
        var catalogCalls = 0
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/api/app/v1/item/info") -> throw IOException("geo-blocked")
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/apps") -> {
                        catalogCalls++
                        StoreResponse(200, catalogJson)
                    }
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/search") -> StoreResponse(200, searchJson)
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val checker = CrossRegionUpdateChecker(client)
        val installed = listOf(
            InstalledAppInfo("com.nextgenreality.GunClubVR", "Gun Club VR", 300L, "1.8", false),
            InstalledAppInfo("com.hidden.reality.series", "Reality Series VR", 40L, "1.0", false),
            InstalledAppInfo("com.local.unlisted.tool", "Local Tool", 1L, "1.0", false),
        )
        val summary = checker.scanUpdates(
            installedApps = installed,
            device = PicoDevice.PICO_4_ULTRA,
            activeRegion = StoreRegion.CN,
            cnAuth = null,
            globalAuth = null,
            useGlobalWebMirror = true,
        )
        assertEquals(1, catalogCalls)
        assertEquals(2, summary.updates.size)
        assertEquals(setOf("com.nextgenreality.GunClubVR", "com.hidden.reality.series"), summary.updates.map { it.installed.packageName }.toSet())
        assertEquals(listOf("com.local.unlisted.tool"), summary.incompleteApps.map { it.packageName })
    }

    @Test
    fun globalUsAccountFreeClaimRetriesUsdAndPico4FallbackOn110004() {
        val target = StoreTarget("7288745304105664518", "com.vrchat.android", "VRChat")
        val cfg = StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4_PRO)
        val auth = PicoAuth(uid = "88888", token = "us-tok", region = StoreRegion.GLOBAL)
        val jpyMirrorItem = """
            {
              "itemId": "7288745304105664518",
              "packageName": "com.vrchat.android",
              "name": "VRChat",
              "versionCode": 976200,
              "price": "0",
              "currency": "JPY",
              "offerExists": true
            }
        """.trimIndent()
        val vrchatCdnJson = """
            {"code":0,"data":{"item_id":7288745304105664518,"package":{"package_name":"com.vrchat.android","version_code":976200,"version":"2026.2.1","size":4096,"md5":"fedcba9876543210fedcba9876543210","path":"https://cdn.picovr.com/vrchat.apk"}}}
        """.trimIndent()

        val claimAttempts = mutableListOf<Pair<String, String>>()
        var acquired = false
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/api/app/v1/item/info") -> throw IOException("China IP geo-blocked")
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/item") -> StoreResponse(200, jpyMirrorItem)
                    req.url.contains("/api/app/v1/item/price") -> {
                        val body = req.body.orEmpty()
                        assertTrue("Free claim must strictly set is_free_entitlment=true", body.contains("\"is_free_entitlment\":true"))
                        assertTrue("Free claim must strictly set amount=0", body.contains("\"amount\":\"0\""))
                        val cur = Regex("\"currency\":\"([A-Z]+)\"").find(body)?.groupValues?.get(1).orEmpty()
                        val dev = Regex("device_name=([A-Z0-9]+)").find(req.url)?.groupValues?.get(1).orEmpty()
                        claimAttempts += cur to dev
                        if (cur == "USD" && dev == PicoDevice.PICO_4.code) {
                            acquired = true
                            StoreResponse(200, """{"code":0,"data":{"free":true,"order_id":777777}}""")
                        } else {
                            StoreResponse(200, """{"code":110004,"msg":"no offer in this region"}""")
                        }
                    }
                    req.url.contains("/api/app/v1/download/info") -> {
                        val dev = Regex("device_name=([A-Z0-9]+)").find(req.url)?.groupValues?.get(1).orEmpty()
                        if (acquired && dev == PicoDevice.PICO_4.code) {
                            StoreResponse(200, vrchatCdnJson)
                        } else {
                            StoreResponse(200, """{"code":110001,"msg":"has no entitlement"}""")
                        }
                    }
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )

        val info = client.entitledDownloadInfo(target, auth, cfg, useGlobalWebMirror = true)
        assertTrue(acquired)
        assertEquals("https://cdn.picovr.com/vrchat.apk", info.url)
        assertEquals(
            listOf(
                "JPY" to PicoDevice.PICO_4_PRO.code,
                "JPY" to PicoDevice.PICO_4.code,
                "JPY" to PicoDevice.PICO_4_ULTRA.code,
                "USD" to PicoDevice.PICO_4_PRO.code,
                "USD" to PicoDevice.PICO_4.code,
            ),
            claimAttempts,
        )
    }

    @Test
    fun globalFreeClaimExhausted110004ReturnsFriendlyErrorAndAuthErrorStopsFast() {
        val target = StoreTarget("7288745304105664518", "com.vrchat.android", "VRChat")
        val cfg = StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4_ULTRA)
        val auth = PicoAuth(uid = "88888", token = "us-tok", region = StoreRegion.GLOBAL)
        val jpyMirrorItem = """{"itemId":"7288745304105664518","packageName":"com.vrchat.android","name":"VRChat","versionCode":976200,"price":"0","currency":"JPY","offerExists":true}"""

        val exhaustedClient = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/api/app/v1/item/info") -> throw IOException("geo-blocked")
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/item") -> StoreResponse(200, jpyMirrorItem)
                    req.url.contains("/api/app/v1/item/price") -> StoreResponse(200, """{"code":110004,"msg":"no offer in this region"}""")
                    req.url.contains("/api/app/v1/download/info") -> StoreResponse(200, """{"code":110001,"msg":"has no entitlement"}""")
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val err = runCatching { exhaustedClient.entitledDownloadInfo(target, auth, cfg, useGlobalWebMirror = true) }.exceptionOrNull()
        assertTrue(err is RegionOfferRestrictedException)
        assertEquals(110004, (err as StoreApiException).errorCode)
        assertTrue((err as RegionOfferRestrictedException).needsCfSession)
        assertTrue(err.message.orEmpty().contains("pico.kanglives.top"))

        var authClaimCalls = 0
        val authExpiredClient = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/api/app/v1/item/info") -> throw IOException("geo-blocked")
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/item") -> StoreResponse(200, jpyMirrorItem)
                    req.url.contains("/api/app/v1/item/price") -> {
                        authClaimCalls++
                        StoreResponse(200, """{"code":10006,"msg":"Login required"}""")
                    }
                    req.url.contains("/api/app/v1/download/info") -> StoreResponse(200, """{"code":110001,"msg":"has no entitlement"}""")
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val authErr = runCatching { authExpiredClient.entitledDownloadInfo(target, auth, cfg, useGlobalWebMirror = true) }.exceptionOrNull()
        assertTrue(authErr is StoreApiException)
        assertEquals(10006, (authErr as StoreApiException).errorCode)
        assertEquals(1, authClaimCalls)
    }

    @Test
    fun globalEmailLoginForwardsSendCodeCookiesAndClassifiesRiskControl() {
        var loginCookieHeader = ""
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/passport/email/send_code/") -> StoreResponse(
                        status = 200,
                        body = """{"message":"success","data":{}}""",
                        headers = mapOf("Set-Cookie" to listOf("passport_csrf_token=csrf123; Path=/")),
                    )
                    req.url.contains("/passport/app/email/code_login/") -> {
                        loginCookieHeader = req.headers["Cookie"].orEmpty()
                        StoreResponse(
                            status = 200,
                            body = """{"message":"success","data":{"user_id_str":"555666"}}""",
                            headers = mapOf("x-tt-token" to listOf("tok-global")),
                        )
                    }
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val ticket = client.sendGlobalEmailCode("user@example.com")
        assertEquals("csrf123", ticket.cookies["passport_csrf_token"])
        val auth = client.loginGlobalEmail("user@example.com", "123456", ticket = ticket)
        assertTrue(loginCookieHeader.contains("passport_csrf_token=csrf123"))
        assertEquals("555666", auth.uid)
        assertEquals("tok-global", auth.token)

        val riskClient = DualRegionClient(
            StoreTransport { _, _ ->
                StoreResponse(200, """{"message":"error","data":{"error_code":1105,"description":"captcha required","captcha":"abc"}}""")
            },
        )
        val riskErr = runCatching { riskClient.sendGlobalEmailCode("user@example.com") }.exceptionOrNull()
        assertTrue(riskErr is RiskControlException)
        assertEquals(1105, (riskErr as RiskControlException).errorCode)
    }

    @Test
    fun emptyMirrorAfterBlockedDirectSearchDoesNotRetryOfficial() {
        var directSearchCalls = 0
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/search") -> StoreResponse(200, """{"items":[],"nextId":null}""")
                    req.url.contains("/api/app/v2/search/aggregation") -> {
                        directSearchCalls++
                        throw IOException("offline")
                    }
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val page = client.search("SomeSideloadedTool", StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4_PRO), useGlobalWebMirror = true)
        assertTrue(page.items.isEmpty())
        assertEquals(1, directSearchCalls)
    }

    @Test
    fun global110004FallsBackAutomaticallyToCfAcquireAndReturnsDirectPicoCdnUrl() {
        val target = StoreTarget("7288745304105664518", "com.vrchat.android", "VRChat")
        val cfg = StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4_PRO)
        val authWithCf = PicoAuth(uid = "88888", token = "us-tok", region = StoreRegion.GLOBAL, cfSessionToken = "psl_tok_abc")
        val jpyMirrorItem = """{"itemId":"7288745304105664518","packageName":"com.vrchat.android","name":"VRChat","versionCode":976200,"price":"0","currency":"JPY","offerExists":true}"""
        val cfAcquireResp = """{"available":true,"itemId":"7288745304105664518","packageName":"com.vrchat.android","name":"VRChat","versionCode":976200,"version":"2026.4.2","size":382730240,"md5":"0123456789abcdef0123456789abcdef","directUrl":"https://cdn-us.picovr.com/vrchat-direct.apk","downloadUrl":"/api/download?itemId=7288745304105664518"}"""

        var cfCookieSent = ""
        var cfOriginSent = ""
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/api/app/v1/item/info") -> throw IOException("China IP geo-blocked")
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/item") -> StoreResponse(200, jpyMirrorItem)
                    req.url.contains("/api/app/v1/item/price") -> StoreResponse(200, """{"code":110004,"msg":"no offer in this region"}""")
                    req.url.contains("/api/app/v1/download/info") -> StoreResponse(200, """{"code":110001,"msg":"has no entitlement"}""")
                    req.url == "${DualRegionProtocol.WEB_MIRROR_HOST}/api/download/acquire" -> {
                        cfCookieSent = req.headers["Cookie"].orEmpty()
                        cfOriginSent = req.headers["Origin"].orEmpty()
                        StoreResponse(200, cfAcquireResp)
                    }
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val info = client.entitledDownloadInfo(target, authWithCf, cfg, useGlobalWebMirror = true)
        assertEquals("psl_session=psl_tok_abc", cfCookieSent)
        assertEquals(DualRegionProtocol.WEB_MIRROR_HOST, cfOriginSent)
        assertEquals("https://cdn-us.picovr.com/vrchat-direct.apk", info.url)
        assertEquals(382730240L, info.size)
    }

    @Test
    fun globalPasswordLoginAndCfEmailFallbackWorkCleanly() {
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/passport/user/login/") -> {
                        assertTrue(req.body.contains("email="))
                        assertTrue(req.body.contains("password="))
                        assertTrue(req.body.contains("mix_mode=1"))
                        StoreResponse(
                            200,
                            """{"message":"success","data":{"user_id_str":"990011"}}""",
                            mapOf("x-tt-token" to listOf("pwd-tok")),
                        )
                    }
                    req.url.contains("/passport/email/send_code/") -> StoreResponse(
                        200,
                        """{"message":"error","data":{"error_code":1105,"description":"captcha required","captcha":"xyz"}}""",
                    )
                    req.url == "${DualRegionProtocol.WEB_MIRROR_HOST}/api/account/send-code" -> StoreResponse(
                        200,
                        """{"sent":true,"region":"global"}""",
                    )
                    req.url == "${DualRegionProtocol.WEB_MIRROR_HOST}/api/account/login" -> StoreResponse(
                        200,
                        """{"authenticated":true,"region":"global","email":"user@example.com"}""",
                        mapOf("Set-Cookie" to listOf("psl_session=cf_session_xyz; Path=/; HttpOnly")),
                    )
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val pwdAuth = client.loginGlobalPassword("user@example.com", "Secret123!")
        assertEquals("990011", pwdAuth.uid)
        assertEquals("pwd-tok", pwdAuth.token)

        val cfTicket = client.sendGlobalEmailCode("user@example.com", allowCfFallback = true)
        assertTrue(cfTicket.viaCfMirror)
        val cfAuth = client.loginGlobalEmail("user@example.com", "654321", ticket = cfTicket, allowCfFallback = true)
        assertEquals("cf_session_xyz", cfAuth.cfSessionToken)
        assertTrue(cfAuth.hasCfSession)
    }

    @Test
    fun parsersFilterOutPreOrderAndUnreleasedBookingApps() {
        val searchJson = """
            {
              "code": 0,
              "data": {
                "search_list": [{
                  "items": [
                    {"item_id": 7634520595786645557, "package_name": "com.TouchGrass.IamCashier.cn", "name": "扫描还是诈骗（预约）", "version_code": 0, "sales_status": 3, "booking_status_switch": 1, "price": "0"},
                    {"item_id": 2075, "package_name": "com.released.game", "name": "梦境世界", "version_code": 284, "sales_status": 1, "booking_status_switch": 2, "price": "0"}
                  ],
                  "has_more": false
                }]
              }
            }
        """.trimIndent()
        val parsedSearch = DualRegionProtocol.parseSearchResults(searchJson, StoreRegion.CN)
        assertEquals(listOf("com.released.game"), parsedSearch.items.map { it.packageName })

        val sectionJson = """
            {
              "code": 0,
              "data": {
                "items": [
                  {"item_id": 7634520595786645557, "package_name": "com.TouchGrass.IamCashier.cn", "name": "预约应用", "version_code": 0, "sales_status": 3, "booking_status_switch": 1, "price": "0"},
                  {"item_id": 2075, "package_name": "com.released.game", "name": "已发售应用", "version_code": 284, "sales_status": 1, "booking_status_switch": 2, "price": "0"}
                ],
                "has_more": false
              }
            }
        """.trimIndent()
        val parsedSection = DualRegionProtocol.parseSectionPage(sectionJson, StoreRegion.CN)
        assertEquals(listOf("com.released.game"), parsedSection.items.map { it.packageName })

        val mirrorJson = """
            {
              "items": [
                {"itemId": "7634520595786645557", "packageName": "com.TouchGrass.IamCashier.cn", "name": "预约应用", "versionCode": 0, "price": "0"},
                {"itemId": "2075", "packageName": "com.released.game", "name": "已发售应用", "versionCode": 284, "price": "0"}
              ],
              "nextId": null
            }
        """.trimIndent()
        val parsedMirror = DualRegionProtocol.parseWebMirrorSearchResults(mirrorJson, StoreRegion.GLOBAL)
        assertEquals(listOf("com.released.game"), parsedMirror.items.map { it.packageName })
    }

    @Test
    fun globalBrowseCatalogFallsBackToMirrorPagesWhenDirectSectionBlocked() {
        val mirrorPageJson = """
            {
              "page": 1,
              "pageTotal": 3,
              "items": [
                {"itemId": "7288745304105664518", "packageName": "com.vrchat.android", "name": "VRChat", "versionCode": 976200, "price": "0", "currency": "USD"},
                {"itemId": "7634520595786645557", "packageName": "com.unreleased.app", "name": "预约应用", "versionCode": 0, "price": "0"}
              ]
            }
        """.trimIndent()
        val client = DualRegionClient(
            StoreTransport { req, _ ->
                when {
                    req.url.contains("/api/app/v1/section/info") -> throw IOException("China IP blocked")
                    req.url.startsWith("${DualRegionProtocol.WEB_MIRROR_HOST}/api/apps") -> {
                        assertTrue(req.url.contains("page=1"))
                        assertTrue(req.url.contains("pageSize=36"))
                        StoreResponse(200, mirrorPageJson)
                    }
                    else -> throw AssertionError("Unexpected URL: ${req.url}")
                }
            },
        )
        val page = client.browseCatalog(StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4_PRO), page = 1, size = 36, useGlobalWebMirror = true)
        assertEquals(listOf("com.vrchat.android"), page.items.map { it.packageName })
        assertTrue(page.hasMore)
    }

    @Test
    fun selfUpdaterRejectsMissingSha256AndUntrustedRepoUrls() = inTempDir { dir ->
        val updater = AppSelfUpdater(
            directory = dir,
            editionKey = "p4",
            assetPrefix = "pico-store-p4-series-os5-",
        )
        val missingShaManifest = """
            {"tag":"vr-v0.2.0","versionName":"0.2.0","versionCode":20,"assets":{"p4":{"fileName":"pico-store-p4-series-os5-v0.2.0.apk","url":"https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.2.0/pico-store-p4-series-os5-v0.2.0.apk","size":123}}}
        """.trimIndent()
        assertNull(updater.parseVrManifest(missingShaManifest, "proxy"))

        val evilUrlManifest = """
            {"tag":"vr-v0.2.0","versionName":"0.2.0","versionCode":20,"assets":{"p4":{"fileName":"evil.apk","url":"https://evil.example.com/evil.apk","sha256":"$validSha256","size":123}}}
        """.trimIndent()
        assertNull(updater.parseVrManifest(evilUrlManifest, "proxy"))

        val missingShaRelease = SelfUpdateRelease(
            tag = "vr-v0.2.0",
            versionName = "0.2.0",
            versionCode = 20,
            notes = "",
            publishedAt = "",
            releaseUrl = "https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.2.0",
            fileName = "pico-store-p4-series-os5-v0.2.0.apk",
            downloadUrl = "https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.2.0/pico-store-p4-series-os5-v0.2.0.apk",
            sha256 = null,
            sizeBytes = 123L,
            sourceLabel = "proxy",
        )
        val missingShaErr = runCatching { updater.downloadUpdateApk(missingShaRelease) { _, _, _ -> } }.exceptionOrNull()
        assertTrue(missingShaErr is ApkDownloadException && missingShaErr.code == "apk_sha_missing")

        val evilUrlRelease = missingShaRelease.copy(
            downloadUrl = "https://github.com/attacker/other-repo/releases/download/v1/fake.apk",
            sha256 = validSha256,
        )
        val evilUrlErr = runCatching { updater.downloadUpdateApk(evilUrlRelease) { _, _, _ -> } }.exceptionOrNull()
        assertTrue(evilUrlErr is IllegalArgumentException)
    }

    @Test
    fun apkPackageVerifierEnforcesPackageNameAndSelfUpdateSignatureMatch() {
        val certA = ApkPackageVerifier.sha256Fingerprints(listOf("cert-a".toByteArray()))
        val certB = ApkPackageVerifier.sha256Fingerprints(listOf("cert-b".toByteArray()))

        ApkPackageVerifier.verifyIdentity("com.vrchat.android", "com.vrchat.android")
        ApkPackageVerifier.verifyIdentity(
            actualPackageName = "dev.nkanf.picostore.core",
            expectedPackageName = "dev.nkanf.picostore.core",
            requireMatchingSelfSignature = true,
            apkSignerDigests = certA,
            selfSignerDigests = certA,
        )

        assertTrue(runCatching {
            ApkPackageVerifier.verifyIdentity("com.evil.trojan", "dev.nkanf.picostore.core")
        }.isFailure)
        assertTrue(runCatching {
            ApkPackageVerifier.verifyIdentity(null, "com.vrchat.android")
        }.isFailure)
        assertTrue(runCatching {
            ApkPackageVerifier.verifyIdentity(
                actualPackageName = "dev.nkanf.picostore.core",
                expectedPackageName = "dev.nkanf.picostore.core",
                requireMatchingSelfSignature = true,
                apkSignerDigests = certB,
                selfSignerDigests = certA,
            )
        }.isFailure)
        assertTrue(runCatching {
            ApkPackageVerifier.verifyIdentity(
                actualPackageName = "dev.nkanf.picostore.core",
                expectedPackageName = "dev.nkanf.picostore.core",
                requireMatchingSelfSignature = true,
                apkSignerDigests = emptySet(),
                selfSignerDigests = certA,
            )
        }.isFailure)
    }

    @Test
    fun cfDownloadAllowlistAndWebViewSecurityHelpersRejectUntrustedTargets() {
        val target = StoreTarget("7288745304105664518", "com.vrchat.android", "VRChat")
        val okByteCdn = """{"available":true,"itemId":"7288745304105664518","packageName":"com.vrchat.android","versionCode":976200,"size":1024,"md5":"0123456789abcdef0123456789abcdef","directUrl":"https://sf16-va.tiktokcdn.com/vrchat.apk"}"""
        assertEquals(
            "https://sf16-va.tiktokcdn.com/vrchat.apk",
            DualRegionProtocol.parseCfDownloadMetadata(okByteCdn, target).url,
        )

        val evilCdn = """{"available":true,"itemId":"7288745304105664518","packageName":"com.vrchat.android","versionCode":976200,"size":1024,"md5":"0123456789abcdef0123456789abcdef","directUrl":"https://evil.example.com/vrchat.apk"}"""
        assertTrue(runCatching { DualRegionProtocol.parseCfDownloadMetadata(evilCdn, target) }.exceptionOrNull() is StoreApiException)

        assertFalse(DualRegionProtocol.isAllowedCdnDownloadUrl("https://user@cdn.picovr.com/a.apk"))
        assertFalse(DualRegionProtocol.isAllowedCdnDownloadUrl("https://127.0.0.1/a.apk"))
        assertTrue(DualRegionProtocol.isAllowedWebViewInitialUrl("https://store-global.picoxr.com/global/detail/1/1444"))
        assertTrue(DualRegionProtocol.isAllowedWebViewInitialUrl("https://pico.kanglives.top/account", requireCfMirrorHost = true))
        assertFalse(DualRegionProtocol.isAllowedWebViewInitialUrl("https://store-global.picoxr.com/global/", requireCfMirrorHost = true))
        assertFalse(DualRegionProtocol.isAllowedWebViewInitialUrl("https://evil.example.com/phish"))
        assertFalse(DualRegionProtocol.isAllowedWebViewInitialUrl("http://store.picoxr.com/cn/"))
        assertTrue(DualRegionProtocol.isAllowedPaymentScheme("alipays"))
        assertTrue(DualRegionProtocol.isAllowedPaymentScheme("weixin"))
        assertFalse(DualRegionProtocol.isAllowedPaymentScheme("intent"))
        assertFalse(DualRegionProtocol.isAllowedPaymentScheme("file"))
        assertFalse(DualRegionProtocol.isAllowedPaymentScheme("javascript"))
    }

    private fun fakeConn(url: String, body: ByteArray, status: Int = 200): HttpURLConnection =
        object : HttpURLConnection(URL(url)) {
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy(): Boolean = false
            override fun getResponseCode(): Int = status
            override fun getContentLengthLong(): Long = body.size.toLong()
            override fun getInputStream(): InputStream = body.inputStream()
        }

    private fun inTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("pico-selfupdate-test-").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun buildMinimalApkBytes(seed: Int = 1): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write(byteArrayOf(0x03, 0x00, 0x08, 0x00, seed.toByte(), 0x00, 0x00, 0x00))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
