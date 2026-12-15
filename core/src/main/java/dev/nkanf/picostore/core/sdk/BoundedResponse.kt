package dev.nkanf.picostore.core.sdk

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Enforce the limit while reading, including responses with no Content-Length. */
internal fun InputStream.readBounded(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val count = read(buffer, 0, minOf(buffer.size, limit - output.size() + 1))
        if (count < 0) return output.toByteArray()
        if (count > limit - output.size()) throw IOException("响应过大，请稍后重试")
        output.write(buffer, 0, count)
    }
}
