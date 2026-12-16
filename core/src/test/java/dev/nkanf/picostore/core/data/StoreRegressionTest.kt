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

    @Test fun elevenAppsKeepFastUpdatesWhenOneRegionStalls() {
        val apps = (1..11).map { local.copy(packageName = "com.example.app$it") }
        val waiting = java.util.concurrent.CountDownLatch(1)
        val interrupted = java.util.concurrent.CountDownLatch(1)
        val client = DualRegionClient(StoreTransport { request, _ ->
            val pkg = org.json.JSONObject(request.body).getString("package_name")
            val global = request.url.startsWith(config.storeHost)
            if (global && pkg == apps.first().packageName) {
                try {
                    waiting.await(5, java.util.concurrent.TimeUnit.SECONDS)
                } finally {
                    interrupted.countDown()
                }
            }
            direct(if (global) 10 else 12).let { it.copy(body = it.body.replace(item.packageName, pkg)) }
        })
        val first = mutableSetOf<String>()
        val result = CrossRegionUpdateChecker(client, scanTimeoutMs = 650).scanUpdates(
            apps, PicoDevice.PICO_4, StoreRegion.CN, null, null, false,
            onUpdate = { candidate ->
                assertEquals(1L, interrupted.count)
                first += candidate.installed.packageName
            },
        )
        assertTrue(interrupted.await(2, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(11, first.size)
        assertEquals(11, result.updates.size)
        assertEquals(apps.first(), result.updates.single { it.incomplete }.installed)
    }

    @Test fun lateGlobalReplyUpdatesForegroundResultWithoutRepeatingEitherLookup() {
        val release = java.util.concurrent.CountDownLatch(1)
        val calls = AtomicInteger()
        val client = DualRegionClient(StoreTransport { req, _ ->
            calls.incrementAndGet()
            if (req.url.startsWith(config.storeHost)) {
                check(release.await(3, java.util.concurrent.TimeUnit.SECONDS))
                direct(13)
            } else direct(11)
        })
        val versions = mutableListOf<Long>()
        val result = CrossRegionUpdateChecker(client, scanTimeoutMs = 250, totalTimeoutMs = 2_000)
            .scanUpdates(listOf(local), PicoDevice.PICO_4, StoreRegion.CN, null, null, false,
                onBackground = { foreground ->
                    val initial = foreground.updates.single()
                    assertEquals(StoreRegion.CN, initial.region)
                    assertTrue(initial.incomplete)
                    release.countDown()
                }, onUpdate = { versions += it.remote.versionCode })
        assertEquals(2, calls.get())
        assertEquals(listOf(11L, 13L), versions)
        assertEquals(StoreRegion.GLOBAL, result.updates.single().region)
        assertFalse(result.updates.single().incomplete)
    }

    @Test fun onlyRetryFailedRegionAndDoNotMisclassifyInternalError() {
        val cn = AtomicInteger()
        val global = AtomicInteger()
        val checker = CrossRegionUpdateChecker(DualRegionClient(StoreTransport { request, _ ->
            if (request.url.startsWith(config.storeHost)) {
                if (global.incrementAndGet() == 1) StoreResponse(200, """{"code":10000,"msg":"internal error"}""")
                else direct(14)
            } else {
                cn.incrementAndGet()
                direct(10)
            }
        }))
        val result = checker.scanUpdates(listOf(local), PicoDevice.PICO_4, StoreRegion.CN, null, null, false,
            onBackground = { snapshot -> assertEquals(listOf(local), snapshot.incompleteApps) })
        assertEquals(1, cn.get())
        assertEquals(2, global.get())
        assertEquals(14L, result.updates.single().remote.versionCode)
    }

    @Test fun backgroundDeadlinePreservesVerifiedResultAndInterruptsStuckWorker() {
        val interrupted = java.util.concurrent.CountDownLatch(1)
        val checker = CrossRegionUpdateChecker(DualRegionClient(StoreTransport { req, _ ->
            if (req.url.startsWith(config.storeHost)) {
                try {
                    Thread.sleep(5_000)
                } catch (e: InterruptedException) {
                    interrupted.countDown()
                    throw e
                }
            }
            direct(12)
        }), scanTimeoutMs = 100, totalTimeoutMs = 400)
        val phases = AtomicInteger()
        val result = checker.scanUpdates(listOf(local), PicoDevice.PICO_4, StoreRegion.CN, null, null, false,
            onBackground = { phases.incrementAndGet() })
        assertEquals(1, phases.get())
        assertTrue(result.updates.single().incomplete)
        assertTrue(interrupted.await(1, java.util.concurrent.TimeUnit.SECONDS))
    }

    @Test fun deferOnlyRepeatedFailuresAndAlwaysAllowManualRefresh() {
        val global = AtomicInteger()
        val cn = AtomicInteger()
        val checker = CrossRegionUpdateChecker(DualRegionClient(StoreTransport { req, _ ->
            if (req.url.startsWith(config.storeHost)) {
                global.incrementAndGet()
                throw IOException("offline")
            }
            cn.incrementAndGet()
            direct(10)
        }))
        fun run(force: Boolean = false) = checker.scanUpdates(
            listOf(local), PicoDevice.PICO_4, StoreRegion.CN, null, null, false, forceRefresh = force,
        )
        repeat(3) { assertEquals(listOf(local), run().incompleteApps) }
        assertEquals(3, cn.get())
        assertEquals(2, global.get())
        run(force = true)
        assertEquals(3, global.get())
    }

    @Test fun historyExpiresAndIsScopedToPackageVersionDeviceAndRegion() {
        var time = 10L
        val history = RegionScanHistory(now = { time })
        val global = StoreRegion.GLOBAL
        val device = PicoDevice.PICO_4
        repeat(2) { history.record(local, device, global, found = false, failed = true) }
        assertEquals(RegionScanHistory.Route.DEFERRED, history.route(local, device, global, false))
        assertEquals(RegionScanHistory.Route.NORMAL, history.route(local, device, StoreRegion.CN, false))
        assertEquals(RegionScanHistory.Route.NORMAL, history.route(local, PicoDevice.SPACE_PRO, global, false))
        assertEquals(RegionScanHistory.Route.NORMAL, history.route(local.copy(versionCode = 11), device, global, false))
        time += 15 * 60_000L
        assertEquals(RegionScanHistory.Route.NORMAL, history.route(local, device, global, false))
        history.record(local, device, global, found = false, failed = false)
        assertEquals(RegionScanHistory.Route.UNLISTED, history.route(local, device, global, false))
        time += 30 * 60_000L
        assertEquals(RegionScanHistory.Route.NORMAL, history.route(local, device, global, false))
        history.record(local, device, global, found = true, failed = false)
        assertEquals(RegionScanHistory.Route.PRIORITY, history.route(local, device, global, false))
        history.clear()
        assertEquals(RegionScanHistory.Route.NORMAL, history.route(local, device, global, false))
    }

    @Test fun backoffCapsAtTwoHoursAndRecoveryResetsFailures() {
        var time = 1L
        val history = RegionScanHistory(now = { time })
        val device = PicoDevice.PICO_4
        val region = StoreRegion.GLOBAL
        fun fail() = history.record(local, device, region, found = false, failed = true)
        fun route() = history.route(local, device, region, false)
        fail()
        for (minutes in listOf(15, 30, 60, 120, 120)) {
            fail()
            time += minutes * 60_000L - 1
            assertEquals(RegionScanHistory.Route.DEFERRED, route())
            time++
            assertEquals(RegionScanHistory.Route.NORMAL, route())
        }
        history.record(local, device, region, found = true, failed = false)
        assertEquals(RegionScanHistory.Route.PRIORITY, route())
        fail()
        assertEquals(RegionScanHistory.Route.NORMAL, route())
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
