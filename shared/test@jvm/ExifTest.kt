package com.fankrits.mateprint

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A real JPEG, red on its left half and blue on its right, with an EXIF orientation tag spliced in the way a camera writes it. */
private fun jpegWithOrientation(w: Int, h: Int, orientation: Int): ByteArray {
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).apply {
        for (y in 0 until h) for (x in 0 until w) setRGB(x, y, if (x < w / 2) 0xFF0000 else 0x0000FF)
    }
    val jpeg = ByteArrayOutputStream().also { ImageIO.write(img, "jpg", it) }.toByteArray()
    val tiff = byteArrayOf(
        0x49, 0x49, 0x2A, 0, 8, 0, 0, 0, // little-endian TIFF header; the first directory is at offset 8
        1, 0, // one entry
        0x12, 0x01, 3, 0, 1, 0, 0, 0, orientation.toByte(), 0, 0, 0, // tag 0x0112 Orientation, SHORT, count 1, value
        0, 0, 0, 0, // no further directory
    )
    val body = "Exif".encodeToByteArray() + byteArrayOf(0, 0) + tiff
    val length = body.size + 2
    val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + body
    return jpeg.copyOfRange(0, 2) + app1 + jpeg.copyOfRange(2, jpeg.size) // right after the start-of-image marker
}

class ExifTest {
    @Test
    fun `the desktop decoder already turns a sideways photo upright, so nothing is left to apply`() {
        val d = decodeWhole(jpegWithOrientation(30, 20, 6))!!
        assertEquals(20 to 30, d.width to d.height, "if Skia stops doing this, exifOrientation on desktop must start reading the tag")
        assertEquals(1, exifOrientation(jpegWithOrientation(30, 20, 6)))
    }

    @Test
    fun `a photo taken sideways is turned upright exactly once`() {
        val upright = decodeImage(jpegWithOrientation(30, 20, 1))
        assertEquals(30 to 20, upright.width to upright.height)

        // Orientation 6 means "turn 90° clockwise to view": 30×20 becomes 20×30, and the left (red) half ends up on top.
        val turned = decodeImage(jpegWithOrientation(30, 20, 6))
        assertEquals(20 to 30, turned.width to turned.height, "decoded twice or not at all")
        assertEquals(upright.heightMm to upright.widthMm, turned.widthMm to turned.heightMm) // the physical size turns too
        fun red(p: Int) = p shr 16 and 255
        fun blue(p: Int) = p and 255
        val top = turned.pixels[2 * turned.width + 10]
        val bottom = turned.pixels[27 * turned.width + 10]
        assertTrue(red(top) > blue(top) + 100, "top should be red, was ${top.toString(16)}")
        assertTrue(blue(bottom) > red(bottom) + 100, "bottom should be blue, was ${bottom.toString(16)}")
    }
}
