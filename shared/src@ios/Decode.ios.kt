package com.fankrits.mateprint

// Skia decodes here too, and turns photos upright by their EXIF tag as it does (same as on desktop), so nothing is left to apply. Untried: iOS can't be built here.
actual fun exifOrientation(bytes: ByteArray): Int = 1

// ponytail: decodes at full size. A 50-megapixel photo is 200 MB here; downsample through ImageIO (CGImageSourceCreateThumbnailAtIndex) when iOS can be built and tried.
actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? = decodeWhole(bytes)
