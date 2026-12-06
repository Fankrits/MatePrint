package com.fankrits.mateprint

// Skia, which decodes on desktop, already turns a photo upright by its EXIF tag (ExifTest checks this), so nothing is left to apply.
actual fun exifOrientation(bytes: ByteArray): Int = 1

actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? = decodeWhole(bytes)
