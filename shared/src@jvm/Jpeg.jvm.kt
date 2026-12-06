package com.fankrits.mateprint

import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

actual fun jpegOf(src: RowSource, quality: Int): ByteArray {
    val image = BufferedImage(src.width, src.height, BufferedImage.TYPE_3BYTE_BGR)
    val pixels = (image.raster.dataBuffer as DataBufferByte).data // blue, green, red per pixel
    val rows = minOf(64, src.height)
    val band = ByteArray(rows * src.width * 3)
    var y = 0
    while (y < src.height) {
        val n = minOf(rows, src.height - y)
        src.fill(y, n, false, band)
        var from = 0
        var to = y * src.width * 3
        repeat(n * src.width) {
            pixels[to] = band[from + 2]
            pixels[to + 1] = band[from + 1]
            pixels[to + 2] = band[from]
            from += 3
            to += 3
        }
        y += n
    }
    val out = ByteArrayOutputStream()
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    try {
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality / 100f
            }
            writer.write(null, IIOImage(image, null, null), param)
        }
    } finally {
        writer.dispose()
    }
    return out.toByteArray()
}
