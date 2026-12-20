package com.fankrits.mateprint

import java.util.zip.DataFormatException
import java.util.zip.Inflater

internal actual fun inflateRaw(data: ByteArray, size: Int): ByteArray? {
    val inflater = Inflater(true)
    try {
        inflater.setInput(data.copyOf(data.size + 1)) // without the zlib header, Inflater wants one spare byte after the data
        val out = ByteArray(size)
        var n = 0
        while (n < size) {
            val got = inflater.inflate(out, n, size - n)
            if (got == 0 && (inflater.finished() || inflater.needsInput() || inflater.needsDictionary())) break
            n += got
        }
        return out.takeIf { n == size }
    } catch (_: DataFormatException) {
        return null
    } finally {
        inflater.end()
    }
}
