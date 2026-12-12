package com.fankrits.mateprint

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * At most [max] bytes of the stream. A longer one comes back exactly [max] bytes long, which is one over what [openDocument]
 * accepts, so it reports "too large" instead of the whole thing filling the memory first.
 */
fun InputStream.readCapped(max: Int = MAX_FILE_BYTES + 1): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < max) {
        val n = read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
