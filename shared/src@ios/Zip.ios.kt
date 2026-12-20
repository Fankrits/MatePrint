@file:OptIn(ExperimentalForeignApi::class)

package com.fankrits.mateprint

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.zlib.Z_FINISH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream
import platform.zlib.zlibVersion

internal actual fun inflateRaw(data: ByteArray, size: Int): ByteArray? {
    if (size == 0) return ByteArray(0)
    if (data.isEmpty()) return null
    val out = ByteArray(size)
    memScoped {
        val s = alloc<z_stream>()
        s.zalloc = null
        s.zfree = null
        s.opaque = null
        s.next_in = null
        s.avail_in = 0u
        // -15: raw deflate, as zip stores it, with no zlib header.
        if (inflateInit2_(s.ptr, -15, zlibVersion()?.toKString(), sizeOf<z_stream>().convert()) != Z_OK) return null
        try {
            data.usePinned { input ->
                out.usePinned { output ->
                    s.next_in = input.addressOf(0).reinterpret()
                    s.avail_in = data.size.convert()
                    s.next_out = output.addressOf(0).reinterpret()
                    s.avail_out = size.convert()
                    if (inflate(s.ptr, Z_FINISH) != Z_STREAM_END || s.total_out.toLong() != size.toLong()) return null
                }
            }
        } finally {
            inflateEnd(s.ptr)
        }
    }
    return out
}
