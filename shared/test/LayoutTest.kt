package com.fankrits.mateprint

import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LayoutTest {
    private val square = PageInfo(80f, 80f)

    // A4 portrait with the default 6 mm margin leaves 198 × 285 mm to draw in.
    private fun cfg(n: Int, gap: Float = 4f) = PrintJobConfig(orientation = Orientation.Portrait, pagesPerSheet = n, gapMm = gap)

    private fun gap(a: Placed, b: Placed): Float {
        val dx = max(b.areaX - (a.areaX + a.areaW), a.areaX - (b.areaX + b.areaW))
        val dy = max(b.areaY - (a.areaY + a.areaH), a.areaY - (b.areaY + b.areaH))
        return max(dx, dy) // negative when they overlap
    }

    @Test
    fun `the grid is whichever makes the pictures biggest`() {
        val g6 = gridFor(cfg(6), square, 198f, 285f)
        assertEquals(2 to 3, g6.cols to g6.rows)
        val g9 = gridFor(cfg(9), square, 198f, 285f)
        assertEquals(3 to 3, g9.cols to g9.rows)
        val g2 = gridFor(cfg(2), square, 198f, 285f)
        assertEquals(1 to 2, g2.cols to g2.rows) // two squares stack on a tall sheet
        val tall = gridFor(cfg(2), PageInfo(40f, 200f), 198f, 285f)
        assertEquals(2 to 1, tall.cols to tall.rows) // two tall pages stand side by side
        val one = gridFor(cfg(1), square, 198f, 285f)
        assertEquals(1 to 1, one.cols to one.rows)
    }

    @Test
    fun `any number from 1 up fits on a sheet inside the margins with the spacing asked for`() {
        for (n in listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 16, 20, 25)) for (gap in listOf(0f, 4f, 12f)) {
            val placed = sheetLayout(cfg(n, gap), 0, List(n) { square })
            assertEquals(n, placed.size, "n=$n")
            for (p in placed) {
                assertTrue(p.areaW > 1f && p.areaH > 1f, "n=$n gap=$gap: a picture shrank to nothing")
                assertTrue(p.areaX >= 6f - 0.01f && p.areaY >= 6f - 0.01f, "n=$n gap=$gap: outside the margin")
                assertTrue(p.areaX + p.areaW <= 204f + 0.01f && p.areaY + p.areaH <= 291f + 0.01f, "n=$n gap=$gap: outside the margin")
            }
            for (i in placed.indices) for (j in i + 1 until placed.size) {
                assertTrue(gap(placed[i], placed[j]) >= gap - 0.01f, "n=$n gap=$gap: pictures $i and $j are closer than that")
            }
        }
    }

    @Test
    fun `more spacing makes each picture smaller and it can't swallow them`() {
        val tight = sheetLayout(cfg(4, 0f), 0, List(4) { square }).first().areaW
        val loose = sheetLayout(cfg(4, 20f), 0, List(4) { square }).first().areaW
        assertTrue(loose < tight, "$loose should be smaller than $tight")
        val silly = sheetLayout(cfg(16, 1000f), 0, List(16) { square })
        assertTrue(silly.all { it.areaW > 5f && it.areaH > 5f })
        val negative = sheetLayout(cfg(4, -5f), 0, List(4) { square }).first().areaW
        assertEquals(tight, negative) // below zero counts as zero
    }

    @Test
    fun `sheets after the first take the next pages and the last may be part full`() {
        val job = Job(cfg(4), Doc("d", List(10) { square }, { _, _ -> error("not needed") }), (0 until 10).toList())
        assertEquals(3, job.sheets)
        assertEquals(0..3, job.pagesOn(0))
        assertEquals(8..9, job.pagesOn(2))
        val last = sheetLayout(job.cfg, 2, job.sizes)
        assertEquals(listOf(8, 9), last.map { it.page })
        assertEquals(0, sheetCount(cfg(4), 0))
        assertEquals(1, sheetCount(cfg(4), 4))
        assertEquals(2, sheetCount(cfg(4), 5))
    }

    @Test
    fun `page ranges`() {
        assertEquals(listOf(0, 1, 2, 4), parsePageRange("1-3, 5", 10))
        assertEquals(listOf(8, 9), parsePageRange("9-", 10))
        assertEquals(listOf(0, 1, 2), parsePageRange("3-1", 10)) // backwards is fine
        assertEquals(listOf(1, 3), parsePageRange(" 2 , 4,, x ", 10)) // junk and blanks are skipped
        assertEquals(listOf(8, 9), parsePageRange("9-99", 10)) // past the end is cut off
        assertNull(parsePageRange("", 10))
        assertNull(parsePageRange("0", 10))
        assertNull(parsePageRange("50", 10))
        assertNull(parsePageRange("abc", 10))
        assertEquals(listOf(0, 1, 2), pageNumbers("", 3)) // nothing usable means everything
        assertEquals(listOf(0, 1, 2), pageNumbers("40", 3))
    }

    @Test
    fun `auto orientation turns the sheet to suit the first page`() {
        val auto = PrintJobConfig()
        assertEquals(Orientation.Landscape, auto.settled(listOf(PageInfo(300f, 200f))).orientation)
        assertEquals(Orientation.Portrait, auto.settled(listOf(PageInfo(200f, 300f))).orientation)
        assertEquals(Orientation.Portrait, auto.settled(listOf(square)).orientation) // a tie stays upright
        assertEquals(Orientation.Portrait, auto.settled(emptyList()).orientation)
        assertEquals(Orientation.Portrait, auto.copy(paper = Papers.Roll58).settled(listOf(PageInfo(300f, 200f))).orientation) // rolls feed upright
        val fixed = PrintJobConfig(orientation = Orientation.Portrait)
        assertSame(fixed, fixed.settled(listOf(PageInfo(300f, 200f)))) // a choice is a choice
        // Two landscape pictures stack on a sheet turned either way; the choice follows what makes them larger.
        assertEquals(Orientation.Portrait, auto.copy(pagesPerSheet = 2).settled(List(2) { PageInfo(300f, 200f) }).orientation)
    }

    @Test
    fun `shrinking a page keeps its printed size and averages pixels and never enlarges`() {
        val row = intArrayOf(0x000000, 0xFFFFFF, 0x000000, 0xFFFFFF)
        val page = PageImage(4, 2, row + row, 40f, 20f)
        val small = page.fitInside(2)
        assertEquals(2 to 1, small.width to small.height)
        assertEquals(40f to 20f, small.widthMm to small.heightMm)
        assertContentEquals(intArrayOf(0x7F7F7F, 0x7F7F7F), small.pixels)
        assertSame(page, page.fitInside(4)) // already small enough
        assertSame(page, page.fitInside(100))
    }

    @Test
    fun `page filters leave colour alone and make black and white pure`() {
        val page = PageImage(2, 1, intArrayOf(0x202020, 0xE0E0E0), 10f, 10f)
        assertSame(page, renderPage(PrintJobConfig(), page)) // nothing to change, nothing copied
        val bw = renderPage(PrintJobConfig(color = false, dither = Dither.Threshold), page)
        assertContentEquals(intArrayOf(0x000000, 0xFFFFFF), bw.pixels)
        assertEquals(10f to 10f, bw.widthMm to bw.heightMm)
        val gray = renderPage(PrintJobConfig(color = false), PageImage(1, 1, intArrayOf(0xFF0000), 10f, 10f)).pixels.single()
        assertEquals(gray shr 16 and 255, gray and 255) // grey: all three channels the same
    }

    @Test
    fun `file names are safe to save`() {
        assertEquals("a_b_c_d", fileSafe("a/b:c\\d"))
        assertEquals("holiday 2026", fileSafe("  holiday 2026 "))
        assertEquals("MatePrint", fileSafe(""))
        assertEquals("MatePrint", fileSafe("   "))
    }

    @Test
    fun `automatic orientation goes with most of the document and not just its first page`() {
        val portrait = PageInfo(210f, 297f)
        val landscape = PageInfo(297f, 210f)
        val auto = PrintJobConfig()
        assertEquals(Orientation.Landscape, auto.settled(listOf(portrait, landscape, landscape, landscape)).orientation) // a portrait cover, then slides
        assertEquals(Orientation.Portrait, auto.settled(listOf(portrait, portrait, landscape)).orientation)
    }
}
