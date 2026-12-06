package com.fankrits.mateprint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PrintLogicTest {
    private val office = DemoPrinters.first { it.id == "office" }.caps
    private val receipt = DemoPrinters.first { it.id == "receipt" }.caps

    @Test
    fun `page printer honours a supported job unchanged`() {
        val cfg = PrintJobConfig(duplex = true)
        assertEquals(cfg, cfg.effectiveFor(office))
        assertTrue(preflightHints(cfg, office).isEmpty())
    }

    @Test
    fun `thermal printer falls back and says so`() {
        val cfg = PrintJobConfig(duplex = true, marginMode = MarginMode.None, dpi = 600)
        val e = cfg.effectiveFor(receipt)
        assertEquals(false, e.color)
        assertEquals(false, e.duplex)
        assertEquals(203, e.dpi)
        assertEquals(Papers.Roll58, e.paper) // A4 isn't a roll size
        assertEquals(Dither.FloydSteinberg, e.dither)
        // color, duplex, paper, dpi, dither (borderless IS supported on this printer)
        assertEquals(5, preflightHints(cfg, receipt).size)
    }

    @Test
    fun `back returns to the screen you came from, home clears the stack`() {
        val vm = PrintViewModel()
        assertEquals(Dest.Home, vm.dest)
        vm.go(Dest.Preview)
        vm.go(Dest.Preview) // same screen again must not stack up
        vm.go(Dest.Printers) // e.g. tapped the printer card on Preview
        vm.back()
        assertEquals(Dest.Preview, vm.dest)
        vm.back()
        assertEquals(Dest.Home, vm.dest)
        vm.back() // nothing below Home
        assertEquals(Dest.Home, vm.dest)
        vm.go(Dest.Preview)
        vm.go(Dest.Printers)
        vm.go(Dest.Home)
        assertEquals(listOf(Dest.Home), vm.backStack.toList())
    }

    @Test
    fun `fixed image size gets its own area, shrinks when too big, and says so`() {
        val size = { n: String -> ImageSizes.all.first { it.name == n } }
        val a4 = PrintJobConfig(imageSize = size("10×15 cm"), scaling = Scaling.Fill)
        val (cw, ch) = cellMm(a4)
        val lay = imageLayout(a4, cw, ch)
        assertEquals(100f to 150f, lay.w to lay.h)
        assertEquals(150f, lay.side) // Fill crops the square sample to the 10×15 area

        val big = a4.copy(imageSize = size("20×30 cm"), paper = Papers.A5)
        val (bw, bh) = cellMm(big)
        val l = imageLayout(big, bw, bh)
        assertTrue(l.w <= bw + 0.01f && l.h <= bh + 0.01f)
        assertEquals(2f / 3f, l.w / l.h, 0.001f) // proportions kept
        assertTrue(preflightHints(big, office).any { "scaled down" in it })
        assertTrue(preflightHints(a4, office).isEmpty())
    }

    @Test
    fun `full page needs borderless, otherwise margins come back`() {
        val cfg = PrintJobConfig(imageSize = ImageSizes.FullPage)
        val photo = DemoPrinters.first { it.id == "photo" }.caps
        assertEquals(ImageSizes.Auto, cfg.effectiveFor(office).imageSize)
        assertEquals(1, preflightHints(cfg, office).size)
        assertEquals(ImageSizes.FullPage, cfg.effectiveFor(photo).imageSize)
        assertTrue(preflightHints(cfg, photo).isEmpty())
    }

    @Test
    fun `print raster matches the layout and can be produced in slices`() {
        val cfg = PrintJobConfig() // A4, margins, centered, Fit
        val pages = List(SAMPLE_VARIANTS) { renderPixels(cfg, it) }
        val r = SheetRaster(cfg, 0, pages, dpi = 72)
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
        assertTrue(whole.contentEquals(sliced))
    }
}
