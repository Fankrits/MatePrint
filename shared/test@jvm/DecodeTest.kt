package com.fankrits.mateprint

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private fun pngBytes(width: Int, height: Int, argbPixels: IntArray): ByteArray {
    val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    img.setRGB(0, 0, width, height, argbPixels, 0, width)
    return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
}

class DecodeTest {
    @Test
    fun `decodes png pixels and flattens transparency onto white`() {
        val bytes = pngBytes(
            width = 2,
            height = 2,
            argbPixels = intArrayOf(
                0xFFFF0000.toInt(), // opaque red
                0x00000000,         // fully transparent -> white
                0xFF00FF00.toInt(), // opaque green
                0x80000000.toInt(), // ~50% black -> ~mid gray (127, 127, 127)
            ),
        )
        val page = decodeImage(bytes)
        assertEquals(2, page.width)
        assertEquals(2, page.height)
        assertEquals(0xFF0000, page.pixels[0])
        assertEquals(0xFFFFFF, page.pixels[1])
        assertEquals(0x00FF00, page.pixels[2])
        assertEquals(0x7F7F7F, page.pixels[3])
    }

    @Test
    fun `caps oversized image to 2560 px while keeping original physical size`() {
        val bytes = pngBytes(5000, 10, IntArray(5000 * 10) { 0xFF123456.toInt() })
        val page = decodeImage(bytes)
        assertTrue(page.width <= 2560)
        assertTrue(page.height <= 2560)
        assertEquals(2560, page.width)
        assertEquals(pxToMm(5000, IMAGE_ASSUMED_DPI), page.widthMm)
        assertEquals(pxToMm(10, IMAGE_ASSUMED_DPI), page.heightMm)
    }

    @Test
    fun `empty and garbage bytes throw IllegalArgumentException with user message`() {
        val expected = "Couldn't read that image. Try a JPEG or PNG."
        val emptyErr = assertFailsWith<IllegalArgumentException> { decodeImage(ByteArray(0)) }
        assertEquals(expected, emptyErr.message)

        val garbageErr = assertFailsWith<IllegalArgumentException> {
            decodeImage(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        }
        assertEquals(expected, garbageErr.message)
    }

    @Test
    fun `orient handles all 8 EXIF values and swaps physical dimensions on 90 degree turns`() {
        val src = PageImage(
            width = 2,
            height = 3,
            pixels = intArrayOf(1, 2, 3, 4, 5, 6),
            widthMm = 20f,
            heightMm = 30f,
        )

        val cases = listOf(
            Triple(1, 2 to 3, intArrayOf(1, 2, 3, 4, 5, 6)),
            Triple(2, 2 to 3, intArrayOf(2, 1, 4, 3, 6, 5)),
            Triple(3, 2 to 3, intArrayOf(6, 5, 4, 3, 2, 1)),
            Triple(4, 2 to 3, intArrayOf(5, 6, 3, 4, 1, 2)),
            Triple(5, 3 to 2, intArrayOf(1, 3, 5, 2, 4, 6)),
            Triple(6, 3 to 2, intArrayOf(5, 3, 1, 6, 4, 2)),
            Triple(7, 3 to 2, intArrayOf(6, 4, 2, 5, 3, 1)),
            Triple(8, 3 to 2, intArrayOf(2, 4, 6, 1, 3, 5)),
        )

        for ((exif, dims, expectedPixels) in cases) {
            val out = src.orient(exif)
            assertEquals(dims.first, out.width, "width for exif=$exif")
            assertEquals(dims.second, out.height, "height for exif=$exif")
            assertContentEquals(expectedPixels, out.pixels, "pixels for exif=$exif")
            if (exif >= 5) {
                assertEquals(30f, out.widthMm, "widthMm for exif=$exif")
                assertEquals(20f, out.heightMm, "heightMm for exif=$exif")
            } else {
                assertEquals(20f, out.widthMm, "widthMm for exif=$exif")
                assertEquals(30f, out.heightMm, "heightMm for exif=$exif")
            }
        }
    }
}
