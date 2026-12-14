package dev.nkanf.picostore.spatial.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class StoreImageLoader(context: Context) {
    private val cacheDir = File(context.applicationContext.cacheDir, "spatial-store-images").apply { mkdirs() }
    private val memoryCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val inFlight = ConcurrentHashMap<String, MutableList<(Bitmap?) -> Unit>>()
    private val executor = Executors.newFixedThreadPool(4)

    fun cached(url: String?): Bitmap? = url?.let { memoryCache.get(it) }

    fun load(url: String?, onResult: (Bitmap?) -> Unit) {
        if (url.isNullOrBlank()) {
            onResult(null)
            return
        }
        memoryCache.get(url)?.let {
            onResult(it)
            return
        }
        val callbacks = inFlight.computeIfAbsent(url) { mutableListOf() }
        val shouldStart: Boolean
        synchronized(callbacks) {
            shouldStart = callbacks.isEmpty()
            callbacks.add(onResult)
        }
        if (!shouldStart) return

        executor.execute {
            val bitmap = runCatching { fetchOrReadDisk(url) }.getOrNull()
            if (bitmap != null) memoryCache.put(url, bitmap)
            val listeners = inFlight.remove(url) ?: emptyList()
            synchronized(listeners) {
                listeners.forEach { cb -> cb(bitmap) }
            }
        }
    }

    private fun fetchOrReadDisk(url: String): Bitmap? {
        val file = File(cacheDir, sha256(url))
        if (file.isFile && file.length() > 0L) {
            BitmapFactory.decodeFile(file.absolutePath)?.let { return it }
            file.delete()
        }
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty() || bytes.size > 10 * 1024 * 1024) return null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            runCatching { file.writeBytes(bytes) }
            return bitmap
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun close() {
        executor.shutdownNow()
    }
}
