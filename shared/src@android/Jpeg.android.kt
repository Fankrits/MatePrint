package com.fankrits.mateprint

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

actual fun jpegOf(src: RowSource, quality: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888) // pixel memory is native, not Java heap
    try {
        val rows = minOf(64, src.height)
        val band = ByteArray(rows * src.width * 3)
        val argb = IntArray(rows * src.width)
        var y = 0
        while (y < src.height) {
            val n = minOf(rows, src.height - y)
            src.fill(y, n, false, band)
            for (i in 0 until n * src.width) {
                argb[i] = (0xFF shl 24) or ((band[i * 3].toInt() and 255) shl 16) or ((band[i * 3 + 1].toInt() and 255) shl 8) or (band[i * 3 + 2].toInt() and 255)
            }
            bitmap.setPixels(argb, 0, src.width, 0, y, src.width, n)
            y += n
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    } finally {
        bitmap.recycle()
    }
}
