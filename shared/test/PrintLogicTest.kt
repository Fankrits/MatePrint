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
        assertTrue(preflightHints(cfg, office, SampleDoc).isEmpty())
    }

    @Test
    fun `settings the printer doesn't list are dropped and its own limits are applied`() {
        val caps = office.copy(
            maxCopies = 5, shortEdge = true, longEdge = false, qualities = listOf(Quality.Normal), mediaTypes = listOf("stationery"),
            trays = listOf("tray-1"), minMarginMm = 8f, customMedia = true, customRange = SizeRange(76f, 127f, 216f, 356f),
        )
        val cfg = PrintJobConfig(
            copies = 20, duplex = true, quality = Quality.High, mediaType = "glossy", tray = "tray-9", marginMode = MarginMode.Custom,
            customMarginMm = 2f, paper = Papers.Roll58,
        )
        val e = cfg.effectiveFor(caps)
        assertEquals(5, e.copies)
        assertEquals(true, e.duplex && e.shortEdge) // it only flips on the short edge
        assertEquals(null, e.quality)
        assertEquals(null, e.mediaType)
        assertEquals(null, e.tray)
        assertEquals(8f, e.customMarginMm)
        assertEquals(Papers.A4, e.paper) // a 58 mm roll is outside its custom range
        assertEquals(Papers.Label, PrintJobConfig(paper = Papers.Label).effectiveFor(caps).paper) // inside it
        assertEquals(Quality.Normal, cfg.copy(quality = Quality.Normal).effectiveFor(caps).quality)
        assertEquals(8f, marginMm(PrintJobConfig(hardMarginMm = 8f), 210f, 297f)) // the plain 6 mm margin can't be smaller than the printer's edge
    }

    @Test
    fun `thermal printer falls back quietly`() {
        val cfg = PrintJobConfig(duplex = true, marginMode = MarginMode.None, dpi = 600)
        val e = cfg.effectiveFor(receipt)
        assertEquals(false, e.color)
        assertEquals(false, e.duplex)
        assertEquals(203, e.dpi)
        assertEquals(Papers.Roll58, e.paper) // A4 isn't a roll size
        assertEquals(Dither.FloydSteinberg, e.dither)
        assertTrue(preflightHints(cfg, receipt, SampleDoc).isEmpty()) // the panel only offers what it can do, so no warnings
    }

    @Test
    fun `back returns to the screen you came from and home clears the stack`() {
        val vm = testViewModel()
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
    fun `fixed image size gets its own area and shrinks when too big and says so`() {
        val size = { n: String -> ImageSizes.all.first { it.name == n } }
        val square = SampleDoc.sizes.first()
        val a4 = PrintJobConfig(imageSize = size("10×15 cm"), scaling = Scaling.Fill)
        val (cw, ch) = cellMm(a4, square)
        val lay = imageLayout(a4, cw, ch, square)
        assertEquals(100f to 150f, lay.w to lay.h)
        assertEquals(150f, lay.imgW) // Fill crops the square sample to the 10×15 area
        assertEquals(150f, lay.imgH)

        val big = a4.copy(imageSize = size("20×30 cm"), paper = Papers.A5)
        val (bw, bh) = cellMm(big, square)
        val l = imageLayout(big, bw, bh, square)
        assertTrue(l.w <= bw + 0.01f && l.h <= bh + 0.01f)
        assertEquals(2f / 3f, l.w / l.h, 0.001f) // proportions kept
        assertTrue(preflightHints(big, office, SampleDoc).any { "scaled down" in it })
        assertTrue(preflightHints(a4, office, SampleDoc).isEmpty())
    }

    @Test
    fun `full page needs borderless or margins come back`() {
        val cfg = PrintJobConfig(imageSize = ImageSizes.FullPage)
        val photo = DemoPrinters.first { it.id == "photo" }.caps
        assertEquals(ImageSizes.Auto, cfg.effectiveFor(office).imageSize)
        assertTrue(preflightHints(cfg, office, SampleDoc).isEmpty())
        assertEquals(ImageSizes.FullPage, cfg.effectiveFor(photo).imageSize)
        assertTrue(preflightHints(cfg, photo, SampleDoc).isEmpty())
    }

    @Test
    fun `a page range that matches nothing is called out instead of silently printing everything`() {
        assertTrue(preflightHints(PrintJobConfig(pageRange = "1-2"), office, SampleDoc).isEmpty())
        val hint = preflightHints(PrintJobConfig(pageRange = "40"), office, SampleDoc).single()
        assertTrue("40" in hint && "4 pages" in hint, hint)
    }

    @Test
    fun `saved printers and profiles and settings come back but the page range doesn't`() {
        val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
        val mine = Profile("Mine", PrintJobConfig(color = false))
        val vm = testViewModel(Saved(listOf(added), listOf(mine), PrintJobConfig(printerId = "10.0.0.5", pagesPerSheet = 9, pageRange = "2-3")))
        assertEquals(listOf("10.0.0.5", "pdf"), vm.printers.take(2).map { it.id }) // yours first, then Save as PDF
        assertEquals(2, vm.printers.size)
        assertEquals(listOf(added), vm.saved().printers) // the built-in destinations are never stored
        assertEquals(listOf(mine), vm.profiles.toList())
        assertEquals(9, vm.config.pagesPerSheet)
        assertEquals("", vm.config.pageRange)
        assertEquals(added, vm.printer)
    }

    @Test
    fun `a saved choice of a printer that no longer exists falls back to one that does`() {
        val vm = testViewModel(Saved(config = PrintJobConfig(printerId = "gone")))
        assertEquals(PdfPrinter.id, vm.config.printerId)
    }

    @Test
    fun `Save as PDF is selected at first and takes every setting except duplex and copies`() {
        val vm = testViewModel()
        assertEquals(PdfPrinter, vm.printer)

        val cfg = PrintJobConfig(duplex = true, copies = 3, pagesPerSheet = 6, gapMm = 8f, marginMode = MarginMode.None, paper = Papers.Roll58, dpi = 600)
        val e = cfg.effectiveFor(PdfCaps)
        assertEquals(false, e.duplex)
        assertEquals(6, e.pagesPerSheet)
        assertEquals(8f, e.gapMm)
        assertEquals(MarginMode.None, e.marginMode) // a file has no unprintable edge
        assertEquals(Papers.Roll58, e.paper) // any size at all
        assertEquals(300, e.dpi) // the nearest resolution the PDF offers
        assertTrue(preflightHints(cfg, PdfCaps, SampleDoc).isEmpty())
        assertTrue(featureRows(PdfCaps).none { it.name == "Duplex" })
    }

    @Test
    fun `a profile moves you to its printer only while that printer exists`() {
        val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
        val draft = Profile("Draft", PrintJobConfig(printerId = "10.0.0.5", color = false))
        val vm = testViewModel(Saved(listOf(added), listOf(draft)))
        vm.config = vm.config.copy(printerId = PdfPrinter.id, pageRange = "2")
        val applied = vm.settingsOf(draft)
        assertEquals("10.0.0.5", applied.printerId) // its printer is there, so it switches
        assertEquals(false, applied.color) // and takes the settings
        assertEquals("2", applied.pageRange) // but leaves the document's page range alone

        vm.config = applied
        assertEquals(true, vm.settingsOf(draft) == vm.config) // so its chip shows as the active one

        vm.deselectProfile() // the chip's X
        assertEquals(false, vm.settingsOf(draft) == vm.config) // no longer the active one
        assertEquals("10.0.0.5", vm.config.printerId) // same printer
        assertEquals("2", vm.config.pageRange) // same page range
        assertEquals(true, vm.config.color) // settings back to the defaults
        assertEquals(1, vm.profiles.size) // and nothing was deleted

        vm.removePrinter(added)
        assertEquals(PdfPrinter.id, vm.settingsOf(draft).printerId) // once it is gone, the profile can't strand you on it
    }

    @Test
    fun `a printer you added can be removed but the built-in ones can't`() {
        val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
        val vm = testViewModel(Saved(listOf(added), config = PrintJobConfig(printerId = "10.0.0.5")))
        vm.removePrinter(PdfPrinter)
        assertEquals(2, vm.printers.size) // Save as PDF stays

        vm.removePrinter(added)
        assertEquals(1, vm.printers.size)
        assertEquals(PdfPrinter.id, vm.config.printerId) // it was the selected one, so Save as PDF takes over
        assertEquals(emptyList(), vm.saved().printers)
    }

    @Test
    fun `paper that is not loaded gets a hint`() {
        val names = mapOf(Papers.A4 to "iso_a4_210x297mm", Papers.Letter to "na_letter_8.5x11in")
        val hints = preflightHints(
            cfg = PrintJobConfig(paper = Papers.A4),
            caps = office,
            doc = SampleDoc,
            loaded = setOf("na_letter_8.5x11in"),
            names = names,
        )
        assertTrue(hints.any { "isn't loaded" in it })
        assertTrue(preflightHints(PrintJobConfig(paper = Papers.Letter), office, SampleDoc, setOf("na_letter_8.5x11in"), names).isEmpty())
        assertTrue(preflightHints(PrintJobConfig(paper = Papers.A4), office, SampleDoc, emptySet(), names).isEmpty())
    }

    @Test
    fun `finishing not offered by the printer is cleared by effectiveFor`() {
        assertEquals(null, PrintJobConfig(finishing = 4).effectiveFor(office).finishing)
        val withStaple = office.copy(finishings = listOf(4))
        assertEquals(4, PrintJobConfig(finishing = 4).effectiveFor(withStaple).finishing)
        assertEquals(null, PrintJobConfig(finishing = 5).effectiveFor(withStaple).finishing)
    }
}
