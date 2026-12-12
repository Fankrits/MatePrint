package com.fankrits.mateprint

import org.jetbrains.skia.Image

// Skia, which decodes on desktop, already turns a photo upright by its EXIF tag (ExifTest checks this), so nothing is left to apply.
actual fun exifOrientation(bytes: ByteArray): Int = 1

/** About 64 MB of pixels at 4 bytes each is held twice while decoding; past this a small file (a few kilobytes of one colour, say) would take gigabytes. */
private const val MAX_PIXELS = 64_000_000L

actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? {
    // Skia reads only the header for the size; the pixels are decoded later, on demand.
    val pixels = try {
        Image.makeFromEncoded(bytes).use { it.width.toLong() * it.height }
    } catch (_: Exception) {
        return null
    }
    if (pixels > MAX_PIXELS) throw IllegalArgumentException(tr("That image is too large to open here (the limit is %s megapixels).", MAX_PIXELS / 1_000_000))
    return decodeWhole(bytes)
}
