package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeLink(var answer: Probe? = null) : PrinterLink {
    override suspend fun probe(address: String) = answer ?: error("Couldn't reach $address")
    override suspend fun discover() = emptyList<Found>()
    override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig) = "sent"
}

class ViewModelTest {
    private val office = DemoPrinters.first { it.id == "office" }.caps

    @Test
    fun `the print dialog is listed before Save as PDF where the device has one, and never stored`() {
        val withDialog = PrintViewModel(saved = null, link = null, system = SystemPrint { _, _ -> "ok" })
        assertEquals(listOf("system", "pdf"), withDialog.printers.map { it.id })
        assertEquals(emptyList(), withDialog.saved().printers)
        assertFalse(withDialog.canAddPrinters) // no way to reach a printer by address here
        assertEquals(listOf("pdf"), PrintViewModel(saved = null, link = null, system = null).printers.map { it.id })
    }

    @Test
    fun `printing to the print dialog hands it this document as a PDF`() = runBlocking {
        var name = ""
        var pdf = ByteArray(0)
        val vm = PrintViewModel(saved = null, link = null, system = SystemPrint { job, b -> name = job.doc.name; pdf = b; "Cancelled" })
        vm.open(listOf(Picked("holiday.png", png(8, 8))))
        vm.config = vm.config.copy(printerId = "system", copies = 3)
        assertEquals("Cancelled", vm.print())
        assertEquals("holiday", name)
        assertEquals("%PDF-", pdf.decodeToString(0, 5))
        assertFalse(vm.busy)
        assertEquals(1, vm.job!!.cfg.copies) // copies are the dialog's to ask
    }

    @Test
    fun `asking a printer again updates what it can do, and an unreachable one keeps what it had`() = runBlocking {
        val old = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
        val newer = office.copy(maxCopies = 7, trays = listOf("tray-1"))
        val link = FakeLink(Probe("Brother DCP", newer, null))
        val vm = PrintViewModel(Saved(listOf(old)), link, null)
        vm.refresh(old)
        assertEquals(7, vm.printers.first { it.id == "10.0.0.5" }.caps.maxCopies)
        assertEquals("Brother DCP", vm.printers.first { it.id == "10.0.0.5" }.name)

        link.answer = null // switched off
        vm.refresh(vm.printers.first { it.id == "10.0.0.5" })
        assertEquals(7, vm.printers.first { it.id == "10.0.0.5" }.caps.maxCopies)
        vm.refresh(PdfPrinter) // built in: nothing to ask
        assertTrue(vm.printers.any { it.id == "pdf" })
    }

    @Test
    fun `status is null for built-in printers and when the link throws`() = runBlocking {
        val failing = object : PrinterLink {
            override suspend fun probe(address: String) = error("no")
            override suspend fun discover() = emptyList<Found>()
            override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig) = "no"
        }
        val vm = PrintViewModel(saved = null, link = failing, system = null)
        assertNull(vm.status(PdfPrinter))
        assertNull(vm.status(Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)))
    }
}
