package com.fankrits.mateprint

import java.util.zip.Inflater
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PdfWriteTest {
    private class GradientSource(
        override val width: Int,
        override val height: Int,
        override val dpi: Int,
    ) : RowSource {
        override fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) {
            assertTrue(y0 >= 0, "y0=$y0 must be >= 0")
            assertTrue(rows > 0, "rows=$rows must be > 0")
            assertTrue(y0 + rows <= height, "y0+rows=${y0 + rows} exceeds height=$height")
            val bpp = if (gray) 1 else 3
            assertTrue(rows * width * bpp <= out.size, "rows*width*bpp exceeds out.size=${out.size}")

            var idx = 0
            for (y in y0 until y0 + rows) {
                for (x in 0 until width) {
                    if (gray) {
                        out[idx++] = ((x + y) and 0xFF).toByte()
                    } else {
                        out[idx++] = (x and 0xFF).toByte()
                        out[idx++] = (y and 0xFF).toByte()
                        out[idx++] = ((x xor y) and 0xFF).toByte()
                    }
                }
            }
        }
    }

    private fun expectedPixels(src: RowSource, gray: Boolean): ByteArray {
        val bpp = if (gray) 1 else 3
        val all = ByteArray(src.width * src.height * bpp)
        src.fill(0, src.height, gray, all)
        return all
    }

    private fun inflate(compressed: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = ByteArray(1024 * 1024)
        val total = java.io.ByteArrayOutputStream()
        while (!inflater.finished()) {
            val n = inflater.inflate(out)
            if (n == 0 && inflater.needsInput()) break
            total.write(out, 0, n)
        }
        inflater.end()
        return total.toByteArray()
    }

    private fun extractImageStreams(pdf: ByteArray): List<ByteArray> {
        val text = pdf.toString(Charsets.ISO_8859_1)
        val streams = mutableListOf<ByteArray>()
        var searchFrom = 0
        while (true) {
            val imgIdx = text.indexOf("/Subtype /Image", searchFrom)
            if (imgIdx < 0) break
            val streamMarker = "stream\n"
            val streamStart = text.indexOf(streamMarker, imgIdx) + streamMarker.length
            val streamEnd = text.indexOf("\nendstream", streamStart)
            streams += pdf.copyOfRange(streamStart, streamEnd)
            searchFrom = streamEnd
        }
        return streams
    }

    /** Smooth colour with a little grain: what a photo looks like to a lossless compressor (it can't squeeze it much). */
    private class PhotoSource(override val width: Int, override val height: Int, override val dpi: Int) : RowSource {
        fun rgb(x: Int, y: Int): Triple<Int, Int, Int> {
            val grain = ((x * 73856093) xor (y * 19349663)) and 3
            fun level(v: Double) = (128 + 100 * v).toInt() + grain
            return Triple(level(Math.sin(x / 37.0) * Math.cos(y / 53.0)), level(Math.sin((x + y) / 61.0)), level(Math.cos(x / 29.0 - y / 41.0)))
        }

        override fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) {
            var i = 0
            for (y in y0 until y0 + rows) for (x in 0 until width) {
                val (r, g, b) = rgb(x, y)
                if (gray) out[i++] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
                else { out[i++] = r.toByte(); out[i++] = g.toByte(); out[i++] = b.toByte() }
            }
        }
    }

    /** White page, black bars. */
    private class TextSource(override val width: Int, override val height: Int, override val dpi: Int) : RowSource {
        override fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) {
            val bpp = if (gray) 1 else 3
            var i = 0
            for (y in y0 until y0 + rows) for (x in 0 until width) {
                val ink = y % 40 in 10..16 && x in 100 until width - 100
                repeat(bpp) { out[i++] = if (ink) 0 else 0xFF.toByte() }
            }
        }
    }

    /** Random bytes: nothing compresses them, so this is the worst a page can be. */
    private class NoiseSource(override val width: Int, override val height: Int, override val dpi: Int) : RowSource {
        private val random = java.util.Random(1)
        override fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) = random.nextBytes(out)
    }

    @Test
    fun `a PDF too big to build in memory says so instead of running out of it`() {
        val e = assertFailsWith<IllegalStateException> { writePdf(8, "Huge", color = false) { NoiseSource(3000, 3000, 300) } } // 8 × 9 MB
        assertTrue("MB" in e.message!! && "fewer pages" in e.message!!, e.message)
    }

    @Test
    fun `a photo page is stored as JPEG and reads back close to the original, a text page stays lossless`() {
        val photo = PhotoSource(1240, 1754, 150) // A4 at 150 dpi
        val text = TextSource(1240, 1754, 150)
        val pdf = assertNotNull(writePdf(2, "Mixed", color = true) { if (it == 0) photo else text })
        val s = pdf.toString(Charsets.ISO_8859_1)
        assertEquals(1, Regex("/DCTDecode").findAll(s).count())
        assertEquals(1, Regex("/FlateDecode").findAll(s).count())
        assertTrue(pdf.size < 1_500_000, "the photo page alone is about 4 MB lossless, the PDF is ${pdf.size}")

        val doc = openPdf(pdf)
        val page = doc.render(0, 150)
        assertTrue(kotlin.math.abs(page.width - 1240) <= 2 && kotlin.math.abs(page.height - 1754) <= 2, "${page.width}×${page.height}") // a renderer may round the page size by a pixel
        var worst = 0
        for (y in 100 until 1700 step 97) for (x in 100 until 1200 step 89) {
            val (r, g, b) = photo.rgb(x, y)
            val got = page.pixels[y * page.width + x]
            worst = maxOf(worst, kotlin.math.abs((got shr 16 and 255) - r), kotlin.math.abs((got shr 8 and 255) - g), kotlin.math.abs((got and 255) - b))
        }
        assertTrue(worst < 14, "JPEG at this quality should stay within a few levels, was off by $worst")
        doc.close()
    }

    @Test
    fun `writes valid multi-page color pdf with exact xref and streams`() {
        val sheets = listOf(
            GradientSource(width = 60, height = 80, dpi = 72),
            GradientSource(width = 100, height = 50, dpi = 150),
        )
        val pdf = assertNotNull(writePdf(sheets.size, "Sample Print", color = true) { sheets[it] })
        val text = pdf.toString(Charsets.ISO_8859_1)

        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))

        val pagesMatches = Regex("/Type /Pages\\b").findAll(text).count()
        val pageMatches = Regex("/Type /Page\\b").findAll(text).count()
        assertEquals(1, pagesMatches)
        assertEquals(2, pageMatches)

        assertTrue(text.contains("/MediaBox [0 0 60 80]"))
        assertTrue(text.contains("/MediaBox [0 0 48 24]"))
        assertTrue(text.contains("/Title (Sample Print)"))
        assertTrue(text.contains("/Producer (MatePrint)"))

        // Verify xref offsets point to "<n> 0 obj"
        val startxrefIdx = text.lastIndexOf("startxref\n")
        val xrefOffset = text.substring(startxrefIdx + "startxref\n".length).lineSequence().first().toInt()
        val xrefLines = text.substring(xrefOffset).lines()
        assertEquals("xref", xrefLines[0])
        val count = xrefLines[1].split(" ")[1].toInt()
        assertEquals(1 + 1 + 1 + sheets.size * 3 + 1, count)
        for (id in 1 until count) {
            val entry = xrefLines[2 + id]
            val offset = entry.substring(0, 10).toInt()
            val expectedPrefix = "$id 0 obj"
            assertEquals(expectedPrefix, text.substring(offset, offset + expectedPrefix.length))
        }

        // Verify image streams inflate to exact pixel bytes
        val streams = extractImageStreams(pdf)
        assertEquals(2, streams.size)
        for (i in sheets.indices) {
            val inflated = inflate(streams[i])
            assertContentEquals(expectedPixels(sheets[i], gray = false), inflated)
        }
    }

    @Test
    fun `writes grayscale pdf with DeviceGray`() {
        val src = GradientSource(width = 60, height = 80, dpi = 72)
        val pdf = assertNotNull(writePdf(1, "Gray", color = false) { src })
        val text = pdf.toString(Charsets.ISO_8859_1)

        assertTrue(text.contains("/ColorSpace /DeviceGray"))
        val streams = extractImageStreams(pdf)
        assertEquals(1, streams.size)
        assertContentEquals(expectedPixels(src, gray = true), inflate(streams[0]))
    }

    @Test
    fun `escapes ascii parens and encodes non-ascii title as utf16be hex`() {
        val src = GradientSource(width = 60, height = 80, dpi = 72)

        val asciiPdf = assertNotNull(writePdf(1, "Doc (1) \\ test", color = true) { src })
        val asciiText = asciiPdf.toString(Charsets.ISO_8859_1)
        assertTrue(asciiText.contains("/Title (Doc \\(1\\) \\\\ test)"))

        val unicodePdf = assertNotNull(writePdf(1, "Café", color = true) { src })
        val unicodeText = unicodePdf.toString(Charsets.ISO_8859_1)
        assertTrue(unicodeText.contains("/Title <FEFF00430061006600E9>"))
    }

    @Test
    fun `rejects non-positive sheet count`() {
        assertFailsWith<IllegalArgumentException> {
            writePdf(0, "Empty", color = true) { GradientSource(10, 10, 72) }
        }
    }
}
