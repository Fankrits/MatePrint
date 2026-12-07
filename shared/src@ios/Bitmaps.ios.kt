package com.fankrits.mateprint

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

// Same Skia call as on desktop (the iOS port of Compose draws with Skia too), with the pixel order spelled out so it can't depend on the device.
actual fun IntArray.toImageBitmap(width: Int, height: Int): ImageBitmap {
    val bytes = ByteArray(size * 4) // BGRA
    for (i in indices) {
        val p = this[i]
        bytes[i * 4] = p.toByte()
        bytes[i * 4 + 1] = (p shr 8).toByte()
        bytes[i * 4 + 2] = (p shr 16).toByte()
        bytes[i * 4 + 3] = 0xFF.toByte()
    }
    return Image.makeRaster(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, width * 4).toComposeImageBitmap()
}
