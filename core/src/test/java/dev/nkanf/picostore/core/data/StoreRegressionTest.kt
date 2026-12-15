package dev.nkanf.picostore.core.data

import dev.nkanf.picostore.core.sdk.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class StoreRegressionTest {
    private val config = StoreConfig.forRegion(StoreRegion.GLOBAL, PicoDevice.PICO_4)
    private val item = StoreTarget("100", "com.example.game")
    private val local = InstalledAppInfo(item.packageName, "Test", 10, "1.0", false)

    @Test fun globalNonemptyOfficialPageStillGetsHiddenMirrorHit() {
        val officialItems = (1..16).joinToString(",") {
            """{"item_id":$it,"package_name":"com.title.game$it","price":"0","version_code":1,"name":"Game $it"}"""
        }
        val client = DualRegionClient(StoreTransport { req, _ ->
            if (req.url.startsWith(config.storeHost)) {
                StoreResponse(200, """{"code":0,"data":{"search_list":[{"items":[$officialItems],"has_more":true,"next_id":20}]}}""")
            } else {
                val duplicate = """{"itemId":"1","packageName":"com.title.game1","price":"10","versionCode":2}"""
                val hidden = """{"itemId":"1444","name":"疯狂过山车 VR","packageName":"games.b4t.epicrollercoasters.pico.neo2","price":0,"versionCode":5765}"""
                StoreResponse(200, """{"items":[$duplicate,$hidden],"nextId":16}""")
            }
        })
        val page = client.search("疯狂过山车 VR", config)
        assertEquals(17, page.items.size)
        assertEquals("1444", page.items.first().itemId)
        assertTrue(page.items.single { it.itemId == "1" }.isFree)
        assertEquals(20, page.nextId)
        assertEquals(16, page.mirrorNextId)
        assertEquals(16, client.search("疯狂过山车 VR", config, useGlobalWebMirror = false).items.size)
    }

    @Test fun parallelSearchContinuesEachCursorAndHandsOffWhenOfficialEnds() {
        val client = DualRegionClient(StoreTransport { request, _ ->
            if (request.url.startsWith(config.storeHost)) {
                assertEquals(20, org.json.JSONObject(request.body).getJSONObject("pageable").getInt("next_id"))
                StoreResponse(200, """{"code":0,"data":{"search_list":[]}}""")
            } else {
                assertTrue(request.url.contains("nextId=16"))
                StoreResponse(200, """{"items":[$mirror],"nextId":31}""")
            }
        })
        val page = client.search("test", config, nextId = 20, mirrorNextId = 16)
        assertEquals(31, page.nextId)
        assertTrue(page.fromMirror)
        assertEquals(item.packageName, page.items.single().packageName)
    }

    @Test fun detailTimeoutCooldownExpiresAndDoesNotOverrideMirrorSwitch() {
        var clock = 0L
        var directCalls = 0
        var fail = true
        val client = DualRegionClient(StoreTransport { req, _ ->
            if (req.url.startsWith(config.storeHost)) {
                directCalls++
                if (fail) throw StoreApiException("slow", cause = java.net.SocketTimeoutException())
                direct(13)
            } else StoreResponse(200, mirror)
        }, nowMs = { clock })
        repeat(3) { assertEquals(12L, client.item(item, config).versionCode) }
        assertEquals(2, directCalls)
        fail = false
        assertEquals(13L, client.item(item, config, useGlobalWebMirror = false).versionCode)
        fail = true
        repeat(2) { client.item(item, config) }
        clock += 61_000L
        fail = false
        assertEquals(13L, client.item(item, config).versionCode)
    }
    private val mirror = """{"itemId":"100","packageName":"com.example.game","price":"20","versionCode":12}"""
    private fun direct(version: Int) = StoreResponse(200,
        """{"code":0,"data":{"item_id":"100","package_name":"com.example.game","version_code":$version,"price":20,"entitlement_status":1}}""")

    private fun scan(apps: List<InstalledAppInfo> = listOf(local), transport: StoreTransport) =
        CrossRegionUpdateChecker(DualRegionClient(transport)).scanUpdates(
            apps, PicoDevice.PICO_4, StoreRegion.CN, null, null, true,
        )

    @Test fun officialNewerThanMirror() {
        val result = scan { req, _ ->
            when {
                req.url.startsWith(config.storeHost) -> direct(12)
                req.url.startsWith(DualRegionProtocol.WEB_MIRROR_HOST) ->
                    StoreResponse(200, """{"items":[${mirror.replace("12", "10")}]}""")
                else -> direct(10)
            }
        }
        val update = result.updates.single()
        assertEquals(StoreRegion.GLOBAL, update.region)
        assertTrue(update.remote.isOwned)
    }

    @Test fun outageIsNotLatest() {
        val result = scan { req, _ ->
            if (req.url.startsWith(StoreConfig.CN_STORE_HOST)) direct(10) else throw IOException("offline")
        }
        assertTrue(result.upToDate.isEmpty())
        assertEquals(listOf(local), result.incompleteApps)
    }

    @Test fun explicitNullDataIsUnlistedAndDoesNotTripNetworkBreaker() {
        val calls = AtomicInteger()
        val apps = (1..16).map { local.copy(packageName = "example.test$it") }
        val result = scan(apps) { request, _ ->
            if (request.url.startsWith(DualRegionProtocol.WEB_MIRROR_HOST)) StoreResponse(200, """{"items":[]}""")
            else {
                calls.incrementAndGet()
                StoreResponse(200, """{"code":0,"data":null}""")
            }
        }
        assertEquals(apps, result.unmatchedInstalled)
        assertEquals(apps.size * 2, calls.get())
        assertTrue(result.incompleteApps.isEmpty())
    }

    @Test fun newerInstalledSnapshotTakesPrecedenceOverLateScan() {
        val result = scan { _, _ -> direct(12) }
        val old = result.updates.single()
        assertFalse(old.withInstalled(local.copy(versionCode = 12)).hasUpdate)
        assertTrue(old.withInstalled(local.copy(versionCode = 11)).hasUpdate)
    }

    @Test fun paidOwnedUpdateBeatsUnknownEntitlementUntilVerified() {
        val result = scan { req, _ ->
            when {
                req.url.startsWith(StoreConfig.CN_STORE_HOST) -> direct(11)
                req.url.startsWith(config.storeHost) -> throw IOException("offline")
                else -> StoreResponse(200, """{"items":[$mirror]}""")
            }
        }
        val best = result.updates.single()
        assertEquals(StoreRegion.CN, best.region)
        assertFalse(best.alternative!!.requiresPurchase)
        assertEquals(12L, best.alternative.versionCode)
    }

    @Test fun boundedReadFailsBeforeBufferingWholeFile() {
        val bytes = ByteArray(4096)
        val stream = bytes.inputStream()
        assertThrows(IOException::class.java) { stream.readBounded(512) }
        assertEquals(4096 - 513, stream.available())
        assertArrayEquals(bytes, bytes.inputStream().readBounded(bytes.size))
    }

    @Test fun offlineScanDoesNotSearchEveryLabel() {
        val calls = AtomicInteger()
        val result = scan((1..40).map { local.copy(packageName = "example.test$it") }) { _, _ ->
            calls.incrementAndGet()
            throw IOException("offline")
        }
        assertEquals(40, result.totalScanned)
        assertTrue("requests=" + calls.get(), calls.get() < 30)
    }

    @Test fun mirrorRejectsUnavailableInEveryEntryPointAndPreservesPaging() {
        for (field in listOf("\"bookingStatusSwitch\":1", "\"salesStatus\":3", "\"offerExists\":false", "\"booking_status_switch\":1")) {
            val app = mirror.dropLast(1) + ",$field}"
            val body = """{"items":[$app],"page":1,"pageTotal":2}"""
            with(DualRegionProtocol) {
                assertTrue(parseWebMirrorCatalog(body, config).isEmpty())
                assertTrue(parseWebMirrorSearchResults(body, config.region).items.isEmpty())
                val page = parseWebMirrorCatalogPage(body, config.region)
                assertTrue(page.items.isEmpty())
                assertTrue(page.hasMore)
                assertThrows(StoreApiException::class.java) { parseWebMirrorItem(app, config, item) }
            }
        }
    }

    @Test fun missingPriceOrVersionCannotBecomeFree() {
        val result = DualRegionProtocol.parseSectionPage(
            """{"code":0,"data":{"items":[{"item_id":100,"package_name":"example.game","price":0},{"item_id":101,"package_name":"example.other","version_code":10}],"has_more":true}}""",
            StoreRegion.CN,
        )
        assertTrue(result.items.isEmpty())
        assertTrue(result.hasMore)
        assertFalse(isFreePrice(""))
    }
}
