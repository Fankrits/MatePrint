package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ExportTest {
    @Test
    fun `the PDF follows the settings chosen while Save as PDF is selected`() = runBlocking {
        val vm = testViewModel()
        assertEquals(PdfPrinter, vm.printer)
        assertFailsWith<IllegalStateException> { vm.exportPdf() } // nothing open yet
        vm.open(List(4) { Picked("p$it.png", png(40, 40)) })
        // Four pages, three to a sheet: two sheets, on A5 landscape, as small as the first resolution offered.
        vm.config = vm.config.copy(pagesPerSheet = 3, gapMm = 6f, paper = Papers.A5, orientation = Orientation.Landscape, dpi = 150, color = false)

        val pdf = openPdf(vm.exportPdf())
        assertEquals(vm.job!!.sheets, pdf.sizes.size)
        assertEquals(2, pdf.sizes.size)
        assertEquals(210f, pdf.sizes[0].widthMm, 1f) // A5 turned on its side
        assertEquals(148f, pdf.sizes[0].heightMm, 1f)
        pdf.close()
    }

    @Test
    fun `the page range limits the PDF, and a PDF is exported rather than printed`() = runBlocking {
        val vm = PrintViewModel(saved = null, system = null) // with the real IPP link, which says what it can't do
        vm.open(List(4) { Picked("p$it.png", png(40, 40)) })
        vm.config = vm.config.copy(pageRange = "2-3", dpi = 150)
        val pdf = openPdf(vm.exportPdf())
        assertEquals(2, pdf.sizes.size)
        pdf.close()
        assertEquals(false, vm.busy) // free again, so the next export may start
        val e = assertFailsWith<IllegalStateException> { vm.print() } // a PDF is exported, not printed
        assertTrue("isn't an IPP printer" in e.message!!)
    }
}
