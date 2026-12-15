package dev.nkanf.picostore.core.data

import dev.nkanf.picostore.core.sdk.readBounded

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

enum class UpdateMirrorMode(val wireName: String, val labelZh: String) {
    CHINA_MIRROR_FIRST("china_mirror", "大陆加速优先"),
    GITHUB_DIRECT("github_direct", "GitHub 直连优先");

    companion object {
        fun fromWireName(value: String?): UpdateMirrorMode =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: CHINA_MIRROR_FIRST
    }
}

data class SelfUpdateRelease(
    val tag: String,
    val versionName: String,
    val versionCode: Int,
    val notes: String,
    val publishedAt: String,
    val releaseUrl: String,
    val fileName: String,
    val downloadUrl: String,
    val sha256: String?,
    val sizeBytes: Long,
    val sourceLabel: String,
)

data class SelfUpdateCheckResult(
    val currentVersionName: String,
    val currentVersionCode: Int,
    val latest: SelfUpdateRelease,
    val hasUpdate: Boolean,
)

internal data class MirrorEndpoint(
    val label: String,
    val url: String,
    val isGitHubApi: Boolean = false,
)

class AppSelfUpdater(
    private val directory: File,
    private val editionKey: String = "p4",
    private val assetPrefix: String = "pico-store-p4-series-os5-",
    private val repoSlug: String = DEFAULT_REPO_SLUG,
    private val openConnection: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection },
    private val availableBytes: (File) -> Long = { it.usableSpace },
) {
    fun checkForUpdate(
        currentVersionName: String,
        currentVersionCode: Int,
        mirrorMode: UpdateMirrorMode = UpdateMirrorMode.CHINA_MIRROR_FIRST,
    ): SelfUpdateCheckResult {
        val candidates = manifestEndpoints(mirrorMode)
        var lastError: Exception? = null
        for (endpoint in candidates) {
            try {
                val body = fetchText(endpoint.url, accept = if (endpoint.isGitHubApi) "application/vnd.github+json" else "application/json")
                val release = if (endpoint.isGitHubApi) {
                    parseGitHubReleaseApi(body, endpoint.label)
                } else {
                    parseVrManifest(body, endpoint.label)
                }
                if (release != null) {
                    val hasUpdate = isNewer(
                        latestCode = release.versionCode,
                        latestName = release.versionName,
                        currentCode = currentVersionCode,
                        currentName = currentVersionName,
                    )
                    return SelfUpdateCheckResult(
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode,
                        latest = release,
                        hasUpdate = hasUpdate,
                    )
                }
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw IllegalStateException(
            "检查更新失败（已尝试 ${candidates.size} 个大陆加速与直连源）：${lastError?.message ?: "网络不可达"}",
            lastError,
        )
    }

    fun downloadUpdateApk(
        release: SelfUpdateRelease,
        mirrorMode: UpdateMirrorMode = UpdateMirrorMode.CHINA_MIRROR_FIRST,
        onProgress: (mirrorLabel: String, receivedBytes: Long, totalBytes: Long?) -> Unit,
    ): File {
        require(isAllowedReleaseDownloadUrl(release.downloadUrl)) { "更新包链接不属于官方发布仓库，已拒绝下载" }
        val expectedSha = release.sha256?.trim()?.lowercase()?.takeIf { SHA256_REGEX.matches(it) }
            ?: throw ApkDownloadException("apk_sha_missing", "更新清单缺少有效 SHA-256 校验值，已拒绝下载")
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IllegalStateException("无法创建更新缓存目录，请检查存储空间")
        }

        val safeName = release.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "${assetPrefix}${release.versionName}.apk" }
        val finalFile = File(directory, safeName)
        if (finalFile.isFile && isCachedUpdateValid(finalFile, release)) {
            onProgress("本地缓存", finalFile.length(), finalFile.length())
            return finalFile
        }

        val partialFile = File(directory, "$safeName.part")
        val mirrors = downloadEndpoints(release.downloadUrl, mirrorMode)
        var lastError: Exception? = null

        for (mirror in mirrors) {
            try {
                if (partialFile.exists()) partialFile.delete()
                onProgress(mirror.label, 0L, release.sizeBytes.takeIf { it > 0L })

                val conn = openConnection(mirror.url)
                var received = 0L
                var expectedContentLength = -1L
                val sha256 = MessageDigest.getInstance("SHA-256")
                try {
                    conn.connectTimeout = 15_000
                    conn.readTimeout = 45_000
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("Accept-Encoding", "identity")
                    conn.setRequestProperty("User-Agent", USER_AGENT)
                    val status = conn.responseCode
                    if (status != HttpURLConnection.HTTP_OK) {
                        throw IOException("HTTP $status")
                    }
                    expectedContentLength = conn.contentLengthLong
                    val apkSize = expectedContentLength.takeIf { it > 0L } ?: release.sizeBytes
                    val requiredSpace = ApkDownloadEngine.requiredStorageBytes(apkSize)
                    if (requiredSpace > 0L && availableBytes(directory) < requiredSpace) {
                        throw ApkDownloadException("apk_space", "设备可用存储空间不足（升级需预留约 2 倍安装包空间），无法下载客户端更新")
                    }
                    val total = expectedContentLength.takeIf { it > 0L } ?: release.sizeBytes.takeIf { it > 0L }
                    FileOutputStream(partialFile).use { output ->
                        conn.inputStream.use { input ->
                            val buf = ByteArray(65_536)
                            var lastEmit = 0L
                            while (true) {
                                if (Thread.currentThread().isInterrupted) {
                                    throw ApkDownloadException("apk_cancelled", "已取消下载更新")
                                }
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                sha256.update(buf, 0, n)
                                received += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L || (total != null && received == total)) {
                                    lastEmit = now
                                    onProgress(mirror.label, received, total)
                                }
                            }
                        }
                        output.fd.sync()
                    }
                } finally {
                    conn.disconnect()
                }

                if (expectedContentLength > 0L && received != expectedContentLength) {
                    throw IOException("下载截断（$received / $expectedContentLength 字节）")
                }

                ApkArchiveValidator.requireReadableApk(partialFile)

                val actualSha = sha256.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (actualSha != expectedSha) {
                    throw IOException("镜像文件 SHA-256 校验不一致，自动切换下一节点")
                }

                moveAtomically(partialFile, finalFile)
                directory.listFiles()
                    ?.filter { it != finalFile && it.name.endsWith(".apk") }
                    ?.forEach { runCatching { it.delete() } }
                onProgress(mirror.label, received, received)
                return finalFile
            } catch (error: ApkDownloadException) {
                runCatching { if (partialFile.exists()) partialFile.delete() }
                if (error.code == "apk_space" || error.code == "apk_cancelled" || error.code == "apk_sha_missing") throw error
                lastError = error
            } catch (error: Exception) {
                runCatching { if (partialFile.exists()) partialFile.delete() }
                lastError = error
            }
        }
        throw IllegalStateException(
            "更新包下载失败（已尝试 ${mirrors.size} 个加速与直连节点）：${lastError?.message ?: "网络异常"}",
            lastError,
        )
    }

    fun cacheSizeBytes(): Long =
        directory.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearCache(): Long {
        var freed = 0L
        directory.listFiles()?.forEach { f ->
            if (f.isFile) {
                val len = f.length()
                if (runCatching { f.delete() }.getOrDefault(false)) freed += len
            }
        }
        return freed
    }

    internal fun manifestEndpoints(mode: UpdateMirrorMode): List<MirrorEndpoint> {
        val bust = System.currentTimeMillis() / 60_000L
        val rawManifest = "https://raw.githubusercontent.com/$repoSlug/main/$MANIFEST_PATH"
        val rawNoCache = "$rawManifest?_t=$bust"
        // Real-time GitHub raw proxies come first to avoid jsDelivr @main 12-24h stale CDN cache.
        val chinaFirst = listOf(
            MirrorEndpoint("gh-proxy.com 实时", "https://gh-proxy.com/$rawNoCache"),
            MirrorEndpoint("ghfast.top 实时", "https://ghfast.top/$rawNoCache"),
            MirrorEndpoint("hk.gh-proxy.com 实时", "https://hk.gh-proxy.com/$rawNoCache"),
            MirrorEndpoint("jsDelivr Gcore", "https://gcore.jsdelivr.net/gh/$repoSlug@main/$MANIFEST_PATH"),
            MirrorEndpoint("jsDelivr Fastly", "https://fastly.jsdelivr.net/gh/$repoSlug@main/$MANIFEST_PATH"),
        )
        val direct = listOf(
            MirrorEndpoint("GitHub Raw 直连", rawNoCache),
            MirrorEndpoint("GitHub Releases API", "https://api.github.com/repos/$repoSlug/releases/latest", isGitHubApi = true),
        )
        return when (mode) {
            UpdateMirrorMode.CHINA_MIRROR_FIRST -> chinaFirst + direct
            UpdateMirrorMode.GITHUB_DIRECT -> direct + chinaFirst
        }
    }

    internal fun downloadEndpoints(canonicalGithubUrl: String, mode: UpdateMirrorMode): List<MirrorEndpoint> {
        val chinaMirrors = listOf(
            MirrorEndpoint("gh-proxy.com 加速", "https://gh-proxy.com/$canonicalGithubUrl"),
            MirrorEndpoint("ghfast.top 加速", "https://ghfast.top/$canonicalGithubUrl"),
            MirrorEndpoint("hk.gh-proxy.com 香港", "https://hk.gh-proxy.com/$canonicalGithubUrl"),
            MirrorEndpoint("v6.gh-proxy.com 节点", "https://v6.gh-proxy.com/$canonicalGithubUrl"),
        )
        val direct = listOf(MirrorEndpoint("GitHub 直连", canonicalGithubUrl))
        return when (mode) {
            UpdateMirrorMode.CHINA_MIRROR_FIRST -> chinaMirrors + direct
            UpdateMirrorMode.GITHUB_DIRECT -> direct + chinaMirrors
        }
    }

    internal fun isAllowedReleaseDownloadUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.host.equals("github.com", ignoreCase = true)) return false
        if (!uri.userInfo.isNullOrEmpty() || uri.port != -1) return false
        val path = uri.rawPath.orEmpty()
        if (path.contains("..")) return false
        return path.startsWith("/$repoSlug/releases/download/", ignoreCase = false)
    }

    internal fun parseVrManifest(text: String, sourceLabel: String): SelfUpdateRelease? {
        val root = JSONObject(text)
        val tag = root.optString("tag").trim()
        val versionName = root.optString("versionName").trim()
        val versionCode = root.optInt("versionCode", 0)
        val assets = root.optJSONObject("assets") ?: return null
        val asset = assets.optJSONObject(editionKey) ?: return null
        val downloadUrl = asset.optString("url").trim()
        val sha = asset.optString("sha256").trim().lowercase().takeIf { SHA256_REGEX.matches(it) } ?: return null
        if (tag.isEmpty() || versionName.isEmpty() || !isAllowedReleaseDownloadUrl(downloadUrl)) return null
        return SelfUpdateRelease(
            tag = tag,
            versionName = versionName,
            versionCode = versionCode,
            notes = root.optString("notes").trim(),
            publishedAt = root.optString("publishedAt").trim(),
            releaseUrl = root.optString("releaseUrl").trim()
                .ifBlank { "https://github.com/$repoSlug/releases/tag/$tag" },
            fileName = asset.optString("fileName").trim().ifBlank { downloadUrl.substringAfterLast('/') },
            downloadUrl = downloadUrl,
            sha256 = sha,
            sizeBytes = asset.optLong("size", 0L),
            sourceLabel = sourceLabel,
        )
    }

    internal fun parseGitHubReleaseApi(text: String, sourceLabel: String): SelfUpdateRelease? {
        val root = JSONObject(text)
        val tag = root.optString("tag_name").trim()
        if (tag.isEmpty()) return null
        val assets = root.optJSONArray("assets") ?: return null
        var matched: JSONObject? = null
        for (i in 0 until assets.length()) {
            val item = assets.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (name.startsWith(assetPrefix, ignoreCase = true) && name.endsWith(".apk", ignoreCase = true)) {
                matched = item
                break
            }
        }
        val asset = matched ?: return null
        val downloadUrl = asset.optString("browser_download_url").trim()
        if (!isAllowedReleaseDownloadUrl(downloadUrl)) return null
        val rawDigest = asset.optString("digest").trim()
        val sha = rawDigest.removePrefix("sha256:").lowercase().takeIf { SHA256_REGEX.matches(it) } ?: return null
        val versionName = normalizeVersion(tag)
        return SelfUpdateRelease(
            tag = tag,
            versionName = versionName,
            versionCode = 0,
            notes = root.optString("body").trim().take(600),
            publishedAt = root.optString("published_at").trim(),
            releaseUrl = root.optString("html_url").trim()
                .ifBlank { "https://github.com/$repoSlug/releases/tag/$tag" },
            fileName = asset.optString("name").trim(),
            downloadUrl = downloadUrl,
            sha256 = sha,
            sizeBytes = asset.optLong("size", 0L),
            sourceLabel = sourceLabel,
        )
    }

    private fun fetchText(url: String, accept: String): String {
        val conn = openConnection(url)
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 10_000
            conn.readTimeout = 12_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept", accept)
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.setRequestProperty("User-Agent", USER_AGENT)
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            return conn.inputStream.use { it.readBounded(2 * 1024 * 1024).toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }

    private fun isCachedUpdateValid(file: File, release: SelfUpdateRelease): Boolean {
        if (release.sizeBytes > 0L && file.length() != release.sizeBytes) return false
        val expectedSha = release.sha256?.takeIf { SHA256_REGEX.matches(it) } ?: return false
        val actualSha = sha256Of(file)
        if (!actualSha.equals(expectedSha, ignoreCase = true)) return false
        return runCatching { ApkArchiveValidator.requireReadableApk(file); true }.getOrDefault(false)
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65_536)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val DEFAULT_REPO_SLUG = "lumia1998/pico-store-lab"
        const val MANIFEST_PATH = "releases/vr-latest.json"
        private const val USER_AGENT = "PicoStoreVR/0.1.1"
        private val SHA256_REGEX = Regex("^[a-f0-9]{64}$")

        fun normalizeVersion(raw: String): String =
            raw.trim()
                .removePrefix("vr-")
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')

        fun compareVersions(a: String, b: String): Int {
            val pa = normalizeVersion(a).split('.').map { it.toIntOrNull() ?: 0 }
            val pb = normalizeVersion(b).split('.').map { it.toIntOrNull() ?: 0 }
            val len = maxOf(pa.size, pb.size)
            for (i in 0 until len) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        fun isNewer(
            latestCode: Int,
            latestName: String,
            currentCode: Int,
            currentName: String,
        ): Boolean {
            if (latestCode > 0 && currentCode > 0 && latestCode != currentCode) {
                return latestCode > currentCode
            }
            return compareVersions(latestName, currentName) > 0
        }
    }
}
