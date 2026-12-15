package dev.nkanf.picostore.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import dev.nkanf.picostore.core.sdk.readBounded
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class StoreImageLoader(context: Context) {
    private val cacheDir = File(context.applicationContext.cacheDir, "spatial-store-images").apply { mkdirs() }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val memoryCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val inFlight = ConcurrentHashMap<String, MutableList<(Bitmap?) -> Unit>>()
    private val executor = Executors.newFixedThreadPool(6)
    private val diskWrites = AtomicInteger(0)

    private fun cacheKey(url: String, maxDimPx: Int): String = "$maxDimPx|$url"

    fun cached(url: String?, maxDimPx: Int = DEFAULT_THUMB_PX): Bitmap? =
        url?.takeIf { it.isNotBlank() }?.let { memoryCache.get(cacheKey(it, maxDimPx)) }

    fun load(
        url: String?,
        maxDimPx: Int = DEFAULT_THUMB_PX,
        onResult: (Bitmap?) -> Unit,
    ) {
        if (url.isNullOrBlank()) {
            deliverMain(null, onResult)
            return
        }
        val key = cacheKey(url, maxDimPx)
        memoryCache.get(key)?.let {
            deliverMain(it, onResult)
            return
        }
        val callbacks = inFlight.computeIfAbsent(key) { mutableListOf() }
        val shouldStart: Boolean
        synchronized(callbacks) {
            shouldStart = callbacks.isEmpty()
            callbacks.add(onResult)
        }
        if (!shouldStart) return

        executor.execute {
            val bitmap = runCatching { fetchOrReadDisk(url, maxDimPx) }.getOrNull()
            if (bitmap != null) memoryCache.put(key, bitmap)
            val listeners = inFlight.remove(key) ?: emptyList()
            val snapshot = synchronized(listeners) { listeners.toList() }
            mainHandler.post {
                snapshot.forEach { cb -> cb(bitmap) }
            }
        }
    }

    private fun deliverMain(bitmap: Bitmap?, onResult: (Bitmap?) -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onResult(bitmap)
        } else {
            mainHandler.post { onResult(bitmap) }
        }
    }

    private fun fetchOrReadDisk(url: String, maxDimPx: Int): Bitmap? {
        val file = File(cacheDir, sha256(url))
        if (file.isFile && file.length() > 0L) {
            val decoded = runCatching { decodeSampledFile(file, maxDimPx) }.getOrNull()
            if (decoded != null) return decoded
            runCatching { file.delete() }
        }
        repeat(2) { attempt ->
            val bytes = runCatching { downloadBytes(url) }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                val bitmap = runCatching { decodeSampledBytes(bytes, maxDimPx) }.getOrNull()
                if (bitmap != null) {
                    runCatching {
                        val tmp = File(cacheDir, "${file.name}.tmp")
                        tmp.writeBytes(bytes)
                        if (!tmp.renameTo(file)) {
                            file.writeBytes(bytes)
                            tmp.delete()
                        }
                        if (diskWrites.incrementAndGet() % 20 == 0) {
                            trimDiskCacheIfNeeded()
                        }
                    }
                    return bitmap
                }
            }
            if (attempt == 0) runCatching { Thread.sleep(350L) }
        }
        return null
    }

    private fun downloadBytes(url: String): ByteArray? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 25_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "PicoStoreVR/0.1.3")
            conn.setRequestProperty("Accept", "image/*,*/*;q=0.8")
            if (conn.responseCode !in 200..299) return null
            val maxBytes = 20 * 1024 * 1024
            if (conn.contentLengthLong > maxBytes) return null
            val bytes = conn.inputStream.use { it.readBounded(maxBytes) }
            if (bytes.isEmpty()) return null
            return bytes
        } finally {
            conn.disconnect()
        }
    }

    private fun decodeSampledFile(file: File, maxDimPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return try {
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: OutOfMemoryError) {
            opts.inSampleSize = sample * 2
            opts.inPreferredConfig = Bitmap.Config.RGB_565
            runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
        }
    }

    private fun decodeSampledBytes(bytes: ByteArray, maxDimPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: OutOfMemoryError) {
            opts.inSampleSize = sample * 2
            opts.inPreferredConfig = Bitmap.Config.RGB_565
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDimPx: Int): Int {
        if (width <= 0 || height <= 0 || maxDimPx <= 0) return 1
        var sample = 1
        val maxActual = maxOf(width, height)
        while (maxActual / (sample * 2) >= maxDimPx) {
            sample *= 2
        }
        return sample
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun diskCacheSizeBytes(): Long =
        cacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearDiskCache(): Long {
        memoryCache.evictAll()
        var freed = 0L
        cacheDir.listFiles()?.forEach { f ->
            if (f.isFile) {
                val len = f.length()
                if (runCatching { f.delete() }.getOrDefault(false)) freed += len
            }
        }
        return freed
    }

    private fun trimDiskCacheIfNeeded() {
        val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_CACHE_BYTES) return
        for (old in files.sortedBy { it.lastModified() }) {
            if (total <= TARGET_DISK_CACHE_BYTES) break
            val len = old.length()
            if (runCatching { old.delete() }.getOrDefault(false)) {
                total -= len
            }
        }
    }

    fun close() {
        executor.shutdownNow()
    }

    companion object {
        const val DEFAULT_THUMB_PX = 320
        const val DETAIL_BANNER_PX = 960
        private const val MAX_DISK_CACHE_BYTES = 80L * 1024L * 1024L
        private const val TARGET_DISK_CACHE_BYTES = 64L * 1024L * 1024L
    }
}
