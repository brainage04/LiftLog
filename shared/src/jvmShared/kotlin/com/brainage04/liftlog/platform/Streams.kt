package com.brainage04.liftlog.platform

import java.io.ByteArrayOutputStream
import java.io.InputStream

private const val COPY_BUFFER_BYTES = 8192

/** Counts at most [limit] + 1 bytes and drops them, so a caller can tell a stream longer than [limit] without holding any of it. */
fun InputStream.discardAtMost(limit: Int): Long {
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var remaining = limit.toLong() + 1
    while (remaining > 0) {
        val n = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (n < 0) break
        remaining -= n
    }
    return limit.toLong() + 1 - remaining
}

/** Reads at most [limit] + 1 bytes, so a caller can tell a stream longer than [limit] without holding all of it. */
fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var remaining = limit.toLong() + 1
    while (remaining > 0) {
        val n = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (n < 0) break
        out.write(buffer, 0, n)
        remaining -= n
    }
    return out.toByteArray()
}
