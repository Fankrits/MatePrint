package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RasterTest {
    private fun black(n: Int) = Doc("black", List(n) { PageInfo(80f, 80f) }, { _, _ -> PageImage(8, 8, IntArray(64), 80f, 80f) })

    private fun gray(r: SheetRaster) = ByteArray(r.width * r.height).also { r.fill(0, r.height, true, it) }

    @Test
    fun `print raster matches the layout and can be produced in slices`() = runBlocking {
        val r = planJob(PrintJobConfig(), null, SampleDoc).sheetRaster(0, 72) // A4, margins, centred, Fit
        assertEquals(595 to 842, r.width to r.height) // A4 at 72 dpi
        val whole = ByteArray(r.width * r.height * 3).also { r.fill(0, r.height, false, it) }
        fun px(x: Int, y: Int) = (0 until 3).map { whole[(y * r.width + x) * 3 + it].toInt() and 255 }
        assertEquals(listOf(255, 255, 255), px(2, 2)) // inside the margin: paper
        assertTrue(px(r.width / 2, r.height / 2) != listOf(255, 255, 255)) // the image
        val sliced = ByteArray(whole.size)
        val half = r.height / 2
        val buf = ByteArray(half * r.width * 3)
        r.fill(0, half, false, buf); buf.copyInto(sliced, 0, 0, buf.size)
        r.fill(half, r.height - half, false, buf); buf.copyInto(sliced, half * r.width * 3, 0, (r.height - half) * r.width * 3)
        assertContentEquals(whole, sliced)
    }

    @Test
    fun `a turned sheet is the laid-out one rotated a quarter counter-clockwise`() = runBlocking {
        val job = planJob(PrintJobConfig(orientation = Orientation.Landscape), null, SampleDoc)
        val plain = job.sheetRaster(0, 30)
        val turned = job.sheetRaster(0, 30, turned = true)
        assertEquals(plain.width to plain.height, turned.height to turned.width) // 297 x 210 mm becomes 210 x 297
        fun all(r: SheetRaster) = ByteArray(r.width * r.height * 3).also { r.fill(0, r.height, false, it) }
        val a = all(plain)
        val b = all(turned)
        var inked = 0
        for (y in 0 until plain.height) for (x in 0 until plain.width) {
            val from = (y * plain.width + x) * 3
            val to = ((plain.width - 1 - x) * turned.width + y) * 3 // laid-out (x, y) lands at output (y, W-1-x)
            for (c in 0 until 3) assertEquals(a[from + c], b[to + c], "pixel $x,$y channel $c")
            if (a[from] != 0xFF.toByte()) inked++
        }
        assertTrue(inked > 100, "the picture is on the sheet, so this compares something")
        // And in slices, as the printer's writer asks for it.
        val slice = ByteArray(10 * turned.width * 3)
        turned.fill(5, 10, false, slice)
        assertContentEquals(b.copyOfRange(5 * turned.width * 3, 15 * turned.width * 3), slice)
    }

    @Test
    fun `the spacing between pictures is really left blank on paper`() = runBlocking {
        suspend fun blankBetween(gapMm: Float): Int {
            val cfg = PrintJobConfig(orientation = Orientation.Portrait, marginMode = MarginMode.None, pagesPerSheet = 2, gapMm = gapMm)
            val r = planJob(cfg, null, black(2)).sheetRaster(0, 72)
            val px = gray(r)
            val x = r.width / 2
            fun ink(y: Int) = (px[y * r.width + x].toInt() and 255) < 128
            val first = (0 until r.height).first { ink(it) }
            val last = (0 until r.height).last { ink(it) }
            var run = 0
            var longest = 0
            for (y in first..last) if (ink(y)) run = 0 else longest = max(longest, ++run)
            return longest
        }
        assertEquals(0, blankBetween(0f)) // touching
        assertTrue(blankBetween(20f) in 54..60, "20 mm is about 57 pixels at 72 dpi")
    }

    @Test
    fun `a page that is small on the sheet is loaded at a matching resolution`() = runBlocking {
        val asked = mutableListOf<Int>()
        val a4 = Doc("pdf", List(9) { PageInfo(210f, 297f) }, { _, dpi -> asked += dpi; PageImage(4, 4, IntArray(16), 210f, 297f) })
        planJob(PrintJobConfig(orientation = Orientation.Portrait), null, a4).sheetRaster(0, 300)
        assertEquals(1, asked.size)
        assertTrue(asked.single() in 270..300, "$asked") // about its natural size
        asked.clear()
        planJob(PrintJobConfig(orientation = Orientation.Portrait, pagesPerSheet = 9), null, a4).sheetRaster(0, 300)
        assertEquals(9, asked.size)
        assertTrue(asked.all { it < 100 }, "$asked") // nine to a sheet cost about what one does
    }

    @Test
    fun `a document keeps a few rendered pages and gives memory back`() = runBlocking {
        var calls = 0
        val doc = Doc("d", List(5) { PageInfo(1f, 1f) }, { _, _ -> calls++; PageImage(3000, 1500, IntArray(4_500_000), 1f, 1f) })
        doc.page(0, 100)
        doc.page(0, 100)
        assertEquals(1, calls) // the second came from the cache
        doc.page(1, 100)
        doc.page(2, 100) // 3 × 4.5 megapixels is over what the cache may hold, so page 0 went
        assertEquals(3, calls)
        doc.page(1, 100)
        assertEquals(3, calls) // still there
        doc.page(0, 100)
        assertEquals(4, calls) // drawn again
    }

    @Test
    fun `exporting lays pages out like printing does and produces a readable pdf`() = runBlocking {
        val cfg = PrintJobConfig(pagesPerSheet = 2, color = false, orientation = Orientation.Portrait)
        val bytes = assertNotNull(renderPdf(planJob(cfg, PdfCaps, SampleDoc), 72))
        assertEquals("%PDF-", bytes.decodeToString(0, 5))
        val pdf = openPdf(bytes)
        assertEquals(2, pdf.sizes.size) // four pages, two to a sheet
        assertEquals(210f, pdf.sizes[0].widthMm, 1f)
        assertEquals(297f, pdf.sizes[0].heightMm, 1f)
        pdf.close()
    }
}
