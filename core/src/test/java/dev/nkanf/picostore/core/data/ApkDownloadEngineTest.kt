package dev.nkanf.picostore.core.data

import dev.nkanf.picostore.core.sdk.DownloadInfo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkDownloadEngineTest {
    private val validApkBytes: ByteArray = buildMinimalApkBytes()
    private val validMd5: String = md5Hex(validApkBytes)
    private val baseInfo = DownloadInfo(
        itemId = "12345",
        packageName = "com.example.vrapp",
        version = "1.0.0",
        versionCode = 10L,
        size = validApkBytes.size.toLong(),
        md5 = validMd5,
        url = "https://cdn.picoxr.com/app.apk",
    )

    @Test
    fun staleMd5AndSizeNeverPromotedToVerifiedApk() = inTempDir { dir ->
        val events = mutableListOf<String>()
        var requestedIdentityEncoding = false
        val staleInfo = baseInfo.copy(
            size = baseInfo.size + 1234L,
            md5 = "0".repeat(32),
        )
        val engine = ApkDownloadEngine(
            directory = dir,
            openConnection = {
                fakeConnection(
                    body = validApkBytes,
                    contentLength = validApkBytes.size.toLong(),
                    onHeader = { k, v ->
                        if (k.equals("Accept-Encoding", ignoreCase = true) && v == "identity") {
                            requestedIdentityEncoding = true
                        }
                    },
                )
            },
            pauseMs = {},
            onDiagnostic = { event, _ -> events += event },
        )

        val failure = runCatching { engine.download(staleInfo) { _, _ -> } }.exceptionOrNull()
        assertEquals("apk_metadata", (failure as ApkDownloadException).code)
        assertTrue(requestedIdentityEncoding)
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        assertTrue("Expected metadata_difference diagnostic", "metadata_difference" in events)
    }

    @Test fun refreshedMetadataForSameUrlCanRecoverWithoutRelaxingChecks() = inTempDir { dir ->
        val engine = ApkDownloadEngine(dir, openConnection = {
            fakeConnection(validApkBytes, contentLength = validApkBytes.size.toLong())
        }, pauseMs = {})
        for (stale in listOf(baseInfo.copy(md5 = "0".repeat(32)), baseInfo.copy(size = baseInfo.size + 1))) {
            var refreshes = 0
            val (verified, apk) = downloadWithRecovery(stale, { refreshes++; baseInfo }, { error("unexpected mirror") }) {
                engine.download(it) { _, _ -> }
            }
            assertEquals(1, refreshes)
            assertEquals(baseInfo, verified)
            assertArrayEquals(validApkBytes, apk.readBytes())
            assertTrue(apk.delete())
        }
    }

    @Test fun persistentWrongDigestNeverInstallsOrLoops() = inTempDir { dir ->
        val stale = baseInfo.copy(md5 = "0".repeat(32))
        var transfers = 0
        val engine = ApkDownloadEngine(dir, openConnection = {
            transfers++
            fakeConnection(validApkBytes, contentLength = validApkBytes.size.toLong())
        }, pauseMs = {})
        val failure = runCatching {
            downloadWithRecovery(stale, { stale }, { stale.copy(url = "https://cdn.picoxr.com/other.apk") }) {
                engine.download(it) { _, _ -> }
            }
        }.exceptionOrNull()
        assertEquals("apk_metadata", (failure as ApkDownloadException).code)
        assertEquals(2, transfers)
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test fun expiredUrlRefreshesOnceThenUsesDistinctFallback() = inTempDir { dir ->
        val urls = mutableListOf<String>()
        val fallback = baseInfo.copy(url = "https://cdn.picoxr.com/new.apk")
        val engine = ApkDownloadEngine(dir, openConnection = { url ->
            urls += url
            fakeConnection(validApkBytes, contentLength = validApkBytes.size.toLong(), status = if (url == baseInfo.url) 403 else 200)
        }, pauseMs = {})
        var refreshed = 0
        val result = downloadWithRecovery(baseInfo, { refreshed++; baseInfo }, { fallback }) {
            engine.download(it) { _, _ -> }
        }
        assertEquals(1, refreshed)
        assertEquals(listOf(baseInfo.url, fallback.url), urls)
        assertArrayEquals(validApkBytes, result.second.readBytes())
    }

    @Test fun storageOrCancellationNeverRetriesOtherSources() {
        for (code in listOf("apk_space", "apk_cancelled", "apk_storage")) {
            val failure = runCatching {
                downloadWithRecovery(baseInfo, { error("unexpected refresh") }, { error("unexpected fallback") }) {
                    throw ApkDownloadException(code, "stop")
                }
            }.exceptionOrNull()
            assertEquals(code, (failure as ApkDownloadException).code)
        }
    }

    @Test
    fun truncatedTransferRetriesAndRecoversWithoutCorruptApk() = inTempDir { dir ->
        var attempts = 0
        val truncated = validApkBytes.copyOf(validApkBytes.size / 2)
        val engine = ApkDownloadEngine(
            directory = dir,
            openConnection = {
                attempts++
                if (attempts == 1) {
                    fakeConnection(body = truncated, contentLength = validApkBytes.size.toLong())
                } else {
                    fakeConnection(body = validApkBytes, contentLength = validApkBytes.size.toLong())
                }
            },
            pauseMs = {},
        )

        val downloaded = engine.download(baseInfo) { _, _ -> }
        assertEquals(2, attempts)
        assertArrayEquals(validApkBytes, downloaded.readBytes())
        assertFalse(File(dir, "${downloaded.name}.part").exists())
    }

    @Test
    fun corruptedArchiveWithoutManifestFailsAfterRetriesAndKeepsPreviousCache() = inTempDir { dir ->
        val existing = ApkDownloadEngine(
            directory = dir,
            openConnection = { fakeConnection(validApkBytes, validApkBytes.size.toLong()) },
            pauseMs = {},
        ).download(baseInfo) { _, _ -> }

        var attempts = 0
        val corruptBytes = "not-a-valid-zip-apk".toByteArray()
        val engine = ApkDownloadEngine(
            directory = dir,
            openConnection = {
                attempts++
                fakeConnection(corruptBytes, corruptBytes.size.toLong())
            },
            pauseMs = {},
        )

        val nextVersion = baseInfo.copy(versionCode = baseInfo.versionCode + 1L)
        try {
            engine.download(nextVersion) { _, _ -> }
            fail("Expected apk_invalid for corrupted archive")
        } catch (error: ApkDownloadException) {
            assertEquals("apk_invalid", error.code)
        }
        assertEquals(3, attempts)
        assertTrue(existing.isFile)
        assertArrayEquals(validApkBytes, existing.readBytes())
    }

    @Test
    fun insufficientStorageFailsImmediatelyWithoutRetriesOrDeletingOldVersion() = inTempDir { dir ->
        val older = File(dir, "${baseInfo.packageName}-1-${"a".repeat(32)}.apk").apply { writeText("old") }
        var attempts = 0
        val engine = ApkDownloadEngine(
            directory = dir,
            openConnection = {
                attempts++
                fakeConnection(validApkBytes, validApkBytes.size.toLong())
            },
            availableBytes = { 16L },
            pauseMs = {},
        )

        try {
            engine.download(baseInfo) { _, _ -> }
            fail("Expected apk_space")
        } catch (error: ApkDownloadException) {
            assertEquals("apk_space", error.code)
        }
        assertEquals(1, attempts)
        assertEquals("old", older.readText())
    }

    @Test
    fun verifiedCacheReusedWithoutNetworkAndSupersededVersionCleanedUp() = inTempDir { dir ->
        val older = File(dir, "${baseInfo.packageName}-1-${"b".repeat(32)}.apk").apply { writeText("old") }
        val first = ApkDownloadEngine(
            directory = dir,
            openConnection = { fakeConnection(validApkBytes, validApkBytes.size.toLong()) },
            pauseMs = {},
        ).download(baseInfo) { _, _ -> }

        assertFalse("Older APK for same package should be cleaned after successful replacement", older.exists())

        val cached = ApkDownloadEngine(
            directory = dir,
            openConnection = { fail("Cached APK should not hit network"); fakeConnection(validApkBytes) },
            availableBytes = { 0L },
            pauseMs = {},
        ).download(baseInfo) { _, _ -> }

        assertEquals(first, cached)
    }

    @Test
    fun truncatedTransferWithStrongEtagResumesViaHttp206Range() = inTempDir { dir ->
        val split = validApkBytes.size / 2
        val firstHalf = validApkBytes.copyOfRange(0, split)
        val secondHalf = validApkBytes.copyOfRange(split, validApkBytes.size)
        var attempts = 0
        var seenRange: String? = null
        var seenIfRange: String? = null
        val engine = ApkDownloadEngine(
            directory = dir,
            openConnection = {
                attempts++
                if (attempts == 1) {
                    fakeConnection(
                        body = firstHalf,
                        contentLength = validApkBytes.size.toLong(),
                        status = 200,
                        responseHeaders = mapOf("ETag" to "\"etag-v1\""),
                    )
                } else {
                    fakeConnection(
                        body = secondHalf,
                        contentLength = secondHalf.size.toLong(),
                        status = 206,
                        responseHeaders = mapOf(
                            "ETag" to "\"etag-v1\"",
                            "Content-Range" to "bytes $split-${validApkBytes.size - 1}/${validApkBytes.size}",
                        ),
                        onHeader = { k, v ->
                            if (k.equals("Range", ignoreCase = true)) seenRange = v
                            if (k.equals("If-Range", ignoreCase = true)) seenIfRange = v
                        },
                    )
                }
            },
            pauseMs = {},
        )

        val downloaded = engine.download(baseInfo) { _, _ -> }
        assertEquals(2, attempts)
        assertEquals("bytes=$split-", seenRange)
        assertEquals("\"etag-v1\"", seenIfRange)
        assertArrayEquals(validApkBytes, downloaded.readBytes())
        assertFalse(File(dir, "${downloaded.name}.part").exists())
    }

    @Test
    fun storagePrecheckRequiresDoubleApkHeadroomForDownloadPlusUnpack() = inTempDir { dir ->
        val size = validApkBytes.size.toLong()
        assertEquals(size * 2L, ApkDownloadEngine.requiredStorageBytes(size, alreadyDownloadedBytes = 0L))
        assertEquals(size + (size / 2L), ApkDownloadEngine.requiredStorageBytes(size, alreadyDownloadedBytes = size - (size / 2L)))

        val engine = ApkDownloadEngine(
            directory = dir,
            openConnection = { fakeConnection(validApkBytes, size) },
            availableBytes = { size + (size / 2L) }, // 1.5x is enough for raw download, not enough for 2x unpack headroom
            pauseMs = {},
        )
        val err = runCatching { engine.download(baseInfo) { _, _ -> } }.exceptionOrNull()
        assertTrue(err is ApkDownloadException && err.code == "apk_space")
    }

    private fun fakeConnection(
        body: ByteArray,
        contentLength: Long = body.size.toLong(),
        status: Int = 200,
        responseHeaders: Map<String, String> = emptyMap(),
        onHeader: (String, String) -> Unit = { _, _ -> },
    ): HttpURLConnection = object : HttpURLConnection(URL(baseInfo.url)) {
        override fun setRequestProperty(key: String?, value: String?) {
            if (key != null && value != null) onHeader(key, value)
            super.setRequestProperty(key, value)
        }

        override fun getHeaderField(name: String?): String? =
            responseHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = status
        override fun getContentLengthLong(): Long = contentLength
        override fun getInputStream(): InputStream = body.inputStream()
    }

    private fun inTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("pico-apk-test-").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun buildMinimalApkBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write(byteArrayOf(0x03, 0x00, 0x08, 0x00, 0x10, 0x00, 0x00, 0x00))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write(ByteArray(256) { (it and 0xff).toByte() })
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
