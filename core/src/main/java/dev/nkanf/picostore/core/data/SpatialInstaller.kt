package dev.nkanf.picostore.core.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import dev.nkanf.picostore.core.sdk.DownloadInfo
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

internal class ApkDownloadException(
    val code: String,
    userMessage: String,
    cause: Throwable? = null,
) : IllegalStateException(userMessage, cause)

internal fun downloadWithRecovery(
    first: DownloadInfo,
    refresh: () -> DownloadInfo?,
    mirror: () -> DownloadInfo?,
    transfer: (DownloadInfo) -> File,
): Pair<DownloadInfo, File> {
    val tried = mutableSetOf<DownloadInfo>()
    var failure: ApkDownloadException? = null
    for (resolve in listOf({ first }, refresh, mirror)) {
        if (Thread.currentThread().isInterrupted) throw ApkDownloadException("apk_cancelled", "下载已取消")
        val info = try {
            resolve()
        } catch (error: Exception) {
            if (error is InterruptedException) throw error
            continue
        } ?: continue
        if (info.packageName != first.packageName || info.itemId != first.itemId || !tried.add(info)) continue
        try {
            return info to transfer(info)
        } catch (error: ApkDownloadException) {
            if (error.code !in setOf("apk_network", "apk_transfer", "apk_expired", "apk_metadata", "apk_invalid")) throw error
            failure = error
        }
    }
    throw requireNotNull(failure)
}

internal object ApkArchiveValidator {
    private const val MAX_MANIFEST_BYTES = 4 * 1024 * 1024L

    fun requireReadableApk(file: File) {
        if (!file.isFile || file.length() <= 0L) {
            throw ApkDownloadException("apk_invalid", "下载的安装包无效或为空，请重试")
        }
        try {
            ZipFile(file).use { zip ->
                val manifest = zip.getEntry("AndroidManifest.xml")
                    ?: throw ApkDownloadException("apk_invalid", "安装包缺少 AndroidManifest.xml，文件可能已损坏")
                if (manifest.size !in 1L..MAX_MANIFEST_BYTES) {
                    throw ApkDownloadException("apk_invalid", "安装包清单大小异常，文件可能已损坏")
                }
                val expectedBytes = manifest.size.toInt()
                val buffer = ByteArray(expectedBytes)
                DataInputStream(zip.getInputStream(manifest)).use { stream ->
                    stream.readFully(buffer)
                    if (stream.read() != -1) {
                        throw ApkDownloadException("apk_invalid", "安装包清单读取异常，文件可能已损坏")
                    }
                }
            }
        } catch (error: ApkDownloadException) {
            throw error
        } catch (error: Exception) {
            throw ApkDownloadException("apk_invalid", "下载的安装包结构不完整或已损坏，请重试", error)
        }
    }
}

internal object ApkPackageVerifier {
    fun sha256Fingerprints(certBytesList: List<ByteArray>): Set<String> =
        certBytesList.filter { it.isNotEmpty() }.map { cert ->
            MessageDigest.getInstance("SHA-256").digest(cert).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }.toSet()

    fun extractSignerDigests(signingInfo: SigningInfo?): Set<String> {
        if (signingInfo == null) return emptySet()
        val signers = signingInfo.apkContentsSigners
            ?.takeIf { it.isNotEmpty() }
            ?: signingInfo.signingCertificateHistory
            ?: return emptySet()
        return sha256Fingerprints(signers.map { it.toByteArray() })
    }

    fun verifyIdentity(
        actualPackageName: String?,
        expectedPackageName: String,
        requireMatchingSelfSignature: Boolean = false,
        apkSignerDigests: Set<String> = emptySet(),
        selfSignerDigests: Set<String> = emptySet(),
    ) {
        if (actualPackageName.isNullOrBlank()) {
            throw IllegalStateException("无法解析安装包清单或包名，已拦截安装")
        }
        if (actualPackageName != expectedPackageName) {
            throw IllegalStateException("安装包实际包名（$actualPackageName）与目标应用（$expectedPackageName）不一致，已拦截安装")
        }
        if (requireMatchingSelfSignature) {
            if (selfSignerDigests.isEmpty() || apkSignerDigests.isEmpty()) {
                throw IllegalStateException("无法验证更新包签名证书，已拦截安装")
            }
            if (apkSignerDigests != selfSignerDigests) {
                throw IllegalStateException("更新包签名证书与当前客户端不一致，疑似被第三方节点篡改，已拦截安装")
            }
        }
    }
}

internal class ApkDownloadEngine(
    private val directory: File,
    private val openConnection: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection },
    private val availableBytes: (File) -> Long = { it.usableSpace },
    private val pauseMs: (Long) -> Unit = { Thread.sleep(it) },
    private val onDiagnostic: (String, Map<String, String>) -> Unit = { _, _ -> },
) {
    fun download(
        info: DownloadInfo,
        onProgress: (receivedBytes: Long, totalBytes: Long?) -> Unit,
    ): File = synchronized(downloadLock) { downloadLocked(info, onProgress) }

    private fun downloadLocked(
        info: DownloadInfo,
        onProgress: (receivedBytes: Long, totalBytes: Long?) -> Unit,
    ): File {
        require(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+").matches(info.packageName)) { "无效的应用包名" }
        require(info.versionCode > 0L && info.size > 0L && Regex("[a-fA-F0-9]{32}").matches(info.md5)) {
            "下载地址元数据不完整"
        }
        require(info.url.startsWith("https://")) { "仅支持 HTTPS 下载链接" }

        if (!directory.isDirectory && !directory.mkdirs()) {
            throw ApkDownloadException("apk_storage", "无法创建安装包缓存目录，请检查存储权限")
        }

        val normalizedMd5 = info.md5.lowercase()
        val finalFile = File(directory, "${info.packageName}-${info.versionCode}-$normalizedMd5.apk")
        if (finalFile.isFile && matchesMetadata(finalFile, info)) {
            try {
                ApkArchiveValidator.requireReadableApk(finalFile)
                onProgress(finalFile.length(), finalFile.length())
                return finalFile
            } catch (_: ApkDownloadException) {
                // Keep existing file untouched until replacement succeeds.
            }
        }

        val partialFile = File(directory, "${finalFile.name}.part")
        runCatching { if (partialFile.exists()) partialFile.delete() }
        var lastError: Exception? = null
        var resumeEtag: String? = null
        var knownTotalBytes = -1L
        repeat(MAX_ATTEMPTS) { attempt ->
            var preservePartialForResume = false
            try {
                onDiagnostic("download_attempt", mapOf("attempt" to (attempt + 1).toString()))
                if (Thread.currentThread().isInterrupted) {
                    throw ApkDownloadException("apk_cancelled", "下载已取消")
                }

                val existingPartial = partialFile.takeIf { it.isFile && it.length() > 0L }?.length() ?: 0L
                val canAttemptResume = existingPartial > 0L && !resumeEtag.isNullOrBlank()
                var received = 0L
                var expectedTotalBytes = -1L
                var resuming = false

                val conn = openConnection(info.url)
                try {
                    conn.connectTimeout = 60_000
                    conn.readTimeout = 60_000
                    conn.setRequestProperty("Accept-Encoding", "identity")
                    if (canAttemptResume) {
                        conn.setRequestProperty("Range", "bytes=$existingPartial-")
                        conn.setRequestProperty("If-Range", resumeEtag)
                    }
                    val statusCode = conn.responseCode
                    if (statusCode in listOf(401, 403, 404, 410)) {
                        throw ApkDownloadException("apk_expired", "下载链接已失效（HTTP $statusCode）")
                    }
                    onDiagnostic("cdn_response", mapOf("httpStatus" to statusCode.toString()))
                    val responseEtag = conn.getHeaderField("ETag")?.trim()?.takeIf { STRONG_ETAG_REGEX.matches(it) }
                    if (statusCode == HttpURLConnection.HTTP_PARTIAL && canAttemptResume) {
                        if (responseEtag != null && responseEtag != resumeEtag) {
                            throw ApkDownloadException("apk_transfer", "安装包远端文件已变更，重新完整下载")
                        }
                        resuming = true
                        received = existingPartial
                        val rangeLen = conn.contentLengthLong
                        expectedTotalBytes = parseTotalFromContentRange(conn.getHeaderField("Content-Range"))
                            ?: if (rangeLen > 0L) existingPartial + rangeLen else knownTotalBytes
                    } else if (statusCode == HttpURLConnection.HTTP_OK) {
                        resuming = false
                        received = 0L
                        resumeEtag = responseEtag
                        expectedTotalBytes = conn.contentLengthLong
                        if (expectedTotalBytes > 0L) knownTotalBytes = expectedTotalBytes
                    } else {
                        throw ApkDownloadException("apk_network", "下载服务器返回 HTTP $statusCode，请稍后重试")
                    }

                    val apkTotal = expectedTotalBytes.takeIf { it > 0L } ?: info.size
                    val requiredSpace = requiredStorageBytes(apkTotal, if (resuming) existingPartial else 0L)
                    if (requiredSpace > 0L && availableBytes(directory) < requiredSpace) {
                        throw ApkDownloadException(
                            "apk_space",
                            "设备可用存储空间不足（下载与解包安装至少需预留 ${formatStorageSize(requiredSpace)}），请清理空间后重试",
                        )
                    }

                    val totalForProgress = expectedTotalBytes.takeIf { it > 0L } ?: info.size
                    onProgress(received, totalForProgress)

                    val destination = try {
                        FileOutputStream(partialFile, resuming)
                    } catch (error: IOException) {
                        throw ApkDownloadException("apk_storage", "无法写入本地安装包缓存，请检查存储空间", error)
                    }

                    destination.use { output ->
                        conn.inputStream.use { input ->
                            val buffer = ByteArray(65_536)
                            var lastEmit = 0L
                            while (true) {
                                if (Thread.currentThread().isInterrupted) {
                                    throw ApkDownloadException("apk_cancelled", "下载已取消")
                                }
                                val count = input.read(buffer)
                                if (count < 0) break
                                try {
                                    output.write(buffer, 0, count)
                                } catch (error: IOException) {
                                    throw ApkDownloadException("apk_storage", "写入安装包失败，请检查设备存储空间", error)
                                }
                                received += count
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L || received == totalForProgress) {
                                    lastEmit = now
                                    onProgress(received, totalForProgress)
                                }
                            }
                        }
                        try {
                            output.fd.sync()
                        } catch (error: IOException) {
                            throw ApkDownloadException("apk_storage", "同步安装包到存储失败", error)
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                if (expectedTotalBytes > 0L && received != expectedTotalBytes) {
                    preservePartialForResume = !resumeEtag.isNullOrBlank() && attempt < MAX_ATTEMPTS - 1
                    throw ApkDownloadException(
                        "apk_transfer",
                        "下载连接中断（已接收 $received / $expectedTotalBytes 字节），正在${if (preservePartialForResume) "断点续传" else "重试"}",
                    )
                }

                ApkArchiveValidator.requireReadableApk(partialFile)

                val actualMd5 = computeMd5(partialFile)
                val metadataMismatch = received != info.size || !actualMd5.equals(info.md5, ignoreCase = true)
                onDiagnostic(
                    if (metadataMismatch) "metadata_difference" else "download_complete",
                    mapOf(
                        "expectedSize" to info.size.toString(),
                        "actualSize" to received.toString(),
                        "expectedMd5" to normalizedMd5,
                        "actualMd5" to actualMd5,
                    ),
                )

                if (metadataMismatch) {
                    throw ApkDownloadException("apk_metadata", "安装包大小或校验值不匹配")
                }
                try {
                    moveAtomically(partialFile, finalFile)
                } catch (error: IOException) {
                    throw ApkDownloadException("apk_storage", "保存安装包失败，请检查存储空间", error)
                }

                cleanupSupersededApks(info.packageName, finalFile)
                onProgress(received, received)
                return finalFile
            } catch (error: ApkDownloadException) {
                lastError = error
                if (error.code == "apk_invalid") {
                    preservePartialForResume = false
                    resumeEtag = null
                }
                if (error.code !in RETRYABLE_CODES || attempt == MAX_ATTEMPTS - 1) throw error
                onDiagnostic("retrying_download", mapOf("reason" to error.code))
                sleepOrCancel((attempt + 1) * 1_000L)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ApkDownloadException("apk_cancelled", "下载已取消", error)
            } catch (error: Exception) {
                lastError = error
                preservePartialForResume = !resumeEtag.isNullOrBlank() && partialFile.isFile && partialFile.length() > 0L && attempt < MAX_ATTEMPTS - 1
                if (attempt < MAX_ATTEMPTS - 1) {
                    onDiagnostic("retrying_download", mapOf("reason" to "apk_transfer"))
                    sleepOrCancel((attempt + 1) * 1_000L)
                }
            } finally {
                if (!preservePartialForResume) {
                    runCatching { if (partialFile.exists()) partialFile.delete() }
                }
            }
        }
        throw ApkDownloadException(
            "apk_transfer",
            "APK 下载失败：${lastError?.message ?: "网络连接中断，请重试"}",
            lastError,
        )
    }

    private fun sleepOrCancel(delayMs: Long) {
        try {
            pauseMs(delayMs)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ApkDownloadException("apk_cancelled", "下载已取消", interrupted)
        }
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

    private fun cleanupSupersededApks(packageName: String, keep: File) {
        val pattern = Regex("${Regex.escape(packageName)}-[0-9]+-[a-f0-9]{8,32}\\.apk")
        directory.listFiles()
            ?.filter { it != keep && pattern.matches(it.name) }
            ?.forEach { runCatching { it.delete() } }
    }

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.lastIndexOf('/')
        if (slash <= 0 || slash >= header.lastIndex) return null
        return header.substring(slash + 1).trim().toLongOrNull()?.takeIf { it > 0L }
    }

    fun computeMd5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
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

    private fun matchesMetadata(file: File, info: DownloadInfo): Boolean {
        if (file.length() != info.size) return false
        return computeMd5(file).equals(info.md5, ignoreCase = true)
    }

    internal companion object {
        private const val MAX_ATTEMPTS = 3
        private val RETRYABLE_CODES = setOf("apk_network", "apk_transfer", "apk_invalid")
        private val STRONG_ETAG_REGEX = Regex("^\"[\\x21\\x23-\\x7e\\x80-\\xff]+\"$")
        private val downloadLock = Any()

        /**
         * Android APK installation needs both the remaining download bytes and roughly 1x APK
         * unpack/dexopt headroom (2x total for a fresh download, 1.5x when resuming from 50%).
         */
        fun requiredStorageBytes(totalApkBytes: Long, alreadyDownloadedBytes: Long = 0L): Long {
            if (totalApkBytes <= 0L) return 0L
            val remaining = (totalApkBytes - alreadyDownloadedBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
            return remaining + totalApkBytes
        }

        private fun formatStorageSize(bytes: Long): String = when {
            bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))
            else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
        }
    }
}

class SpatialInstaller(
    private val context: Context,
    private val onInstalled: (packageName: String) -> Unit,
    private val onStatus: (String, Boolean) -> Unit,
    private val onConflict: (packageName: String, statusMessage: String) -> Unit = { _, _ -> },
) {
    private val action = "${context.packageName}.SPATIAL_INSTALL_RESULT"
    private val downloadDir: File = File(
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
        "pico-store-apks",
    )
    private val engine = ApkDownloadEngine(
        directory = downloadDir,
        onDiagnostic = { event, fields ->
            if (event == "metadata_difference" || event == "retrying_download") {
                Log.w("SpatialInstaller", "$event: $fields")
            }
        },
    )

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty().trim()
            val pkgName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
            val detailSuffix = if (statusMessage.isNotBlank()) "（$statusMessage）" else ""
            when (status) {
                PackageInstaller.STATUS_SUCCESS -> {
                    onInstalled(pkgName)
                }
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    confirmation?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (confirmation != null) {
                        runCatching { ctx.startActivity(confirmation) }.onFailure {
                            onStatus("无法拉起系统安装确认窗口，请在系统设置中允许安装未知应用", true)
                        }
                    } else {
                        onStatus("系统未返回安装确认窗口", true)
                    }
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> onStatus("已取消安装", false)
                PackageInstaller.STATUS_FAILURE_STORAGE -> onStatus("设备存储空间不足，安装失败$detailSuffix", true)
                PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    val other = intent.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME)
                    onStatus("安装包与已有应用冲突$detailSuffix", true)
                    if (pkgName.isNotBlank() && (other.isNullOrBlank() || other == pkgName)) onConflict(pkgName, statusMessage)
                }
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> onStatus("该安装包与当前头显系统/设备不兼容$detailSuffix", true)
                PackageInstaller.STATUS_FAILURE_INVALID -> onStatus("安装包无效或已损坏$detailSuffix", true)
                else -> onStatus("安装失败（状态码 $status${if (statusMessage.isNotBlank()) "：$statusMessage" else ""}）", true)
            }
        }
    }

    init {
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun close() {
        runCatching { context.unregisterReceiver(receiver) }
    }

    fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun requestUninstall(packageName: String): Boolean {
        val deleteIntent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(deleteIntent)
            true
        }.getOrElse {
            @Suppress("DEPRECATION")
            val fallback = Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }

    fun downloadVerifiedApk(
        info: DownloadInfo,
        onProgress: (receivedBytes: Long, totalBytes: Long?) -> Unit,
    ): File = engine.download(info, onProgress)

    fun cacheSizeBytes(): Long =
        downloadDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearCache(): Long {
        var freed = 0L
        downloadDir.listFiles()?.forEach { f ->
            if (f.isFile) {
                val len = f.length()
                if (runCatching { f.delete() }.getOrDefault(false)) freed += len
            }
        }
        return freed
    }

    fun cachedApk(name: String): File {
        require(name == File(name).name && name.endsWith(".apk"))
        return File(downloadDir, name)
    }

    fun cleanupInstalledPackageApks(packageName: String, installedVersion: Long) {
        val pattern = Regex("${Regex.escape(packageName)}-([0-9]+)-[a-f0-9]{32}\\.apk")
        downloadDir.listFiles()?.forEach { file ->
            val version = pattern.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull()
            if (version != null && version <= installedVersion) file.delete()
        }
    }

    @Suppress("DEPRECATION")
    fun confirmedSignerConflict(apk: File, pkg: String): Boolean = runCatching {
        if (pkg == context.packageName) return false
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(pkg, flags)
        if ((installed.applicationInfo?.flags ?: 0) and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0) return false
        val incoming = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
        if (incoming.packageName != pkg || incoming.longVersionCode < installed.longVersionCode) return false
        fun lineage(info: SigningInfo?): Set<String> {
            val signers = info?.signingCertificateHistory ?: info?.apkContentsSigners ?: return emptySet()
            return ApkPackageVerifier.sha256Fingerprints(signers.map { it.toByteArray() })
        }
        val old = lineage(installed.signingInfo)
        val next = lineage(incoming.signingInfo)
        old.isNotEmpty() && next.isNotEmpty() && old.intersect(next).isEmpty()
    }.getOrDefault(false)

    fun verifyCached(apk: File, pkg: String, version: Long) {
        require(apk.parentFile == downloadDir && apk.isFile && version > 0L &&
            apk.name == "$pkg-$version-${engine.computeMd5(apk)}.apk") { "缓存安装包已变化，请重新下载" }
        verifyApkBeforeInstall(apk, pkg, expectedVersion = version)
    }

    fun verifyApkBeforeInstall(
        apk: File,
        expectedPackageName: String,
        requireMatchingSelfSignature: Boolean = false,
        expectedVersion: Long? = null,
    ) {
        val pm = context.packageManager
        val archiveFlags = if (requireMatchingSelfSignature) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val archiveInfo: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.PackageInfoFlags.of(archiveFlags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apk.absolutePath, archiveFlags)
        }
        require(expectedVersion == null || archiveInfo?.longVersionCode == expectedVersion) { "安装包版本与下载信息不一致" }
        val apkDigests = if (requireMatchingSelfSignature) {
            ApkPackageVerifier.extractSignerDigests(archiveInfo?.signingInfo)
        } else {
            emptySet()
        }
        val selfDigests = if (requireMatchingSelfSignature) {
            val selfInfo: PackageInfo? = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }
            }.getOrNull()
            ApkPackageVerifier.extractSignerDigests(selfInfo?.signingInfo)
        } else {
            emptySet()
        }
        ApkPackageVerifier.verifyIdentity(
            actualPackageName = archiveInfo?.packageName,
            expectedPackageName = expectedPackageName,
            requireMatchingSelfSignature = requireMatchingSelfSignature,
            apkSignerDigests = apkDigests,
            selfSignerDigests = selfDigests,
        )
    }

    fun installApk(apk: File, packageName: String, requireMatchingSelfSignature: Boolean = false, expectedVersion: Long? = null) {
        verifyApkBeforeInstall(apk, packageName, requireMatchingSelfSignature, expectedVersion)
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apk.length())
            setAppPackageName(packageName)
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val callbackIntent = Intent(action)
                .setPackage(context.packageName)
                .putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, packageName)
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                callbackIntent,
                piFlags,
            )
            session.commit(pendingIntent.intentSender)
        } catch (error: Exception) {
            session.abandon()
            throw error
        } finally {
            session.close()
        }
    }
}
