package com.fankrits.mateprint

import android.graphics.BitmapFactory
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import kotlin.math.max

actual fun exifOrientation(bytes: ByteArray): Int = try {
    val orientation = ExifInterface(ByteArrayInputStream(bytes))
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    if (orientation in 1..8) orientation else 1
} catch (_: Exception) {
    1
}

actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w <= 0 || h <= 0) return null
    // The decoder halves cheaply, by whole powers of two: stop before the long side would drop below maxSide.
    var sample = 1
    while (max(w, h) / (sample * 2) >= maxSide) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        Decoded(bitmap.width, bitmap.height, pixels, w, h)
    } finally {
        bitmap.recycle()
    }
}

internal actual val imagePickerType: io.github.vinceglb.filekit.dialogs.FileKitType = io.github.vinceglb.filekit.dialogs.FileKitType.Image
