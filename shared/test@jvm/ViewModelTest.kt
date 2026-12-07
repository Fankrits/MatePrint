package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeLink(var answer: Probe? = null) : PrinterLink {
    override suspend fun probe(address: String) = answer ?: error("Couldn't reach $address")
    override suspend fun discover() = emptyList<Found>()
    override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig) = "sent"
}

class ViewModelTest {
    private val office = DemoPrinters.first { it.id == "office" }.caps

    @Test
    fun `asking a printer again updates what it can do, and an unreachable one keeps what it had`() = runBlocking {
        val old = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
        val newer = office.copy(maxCopies = 7, trays = listOf("tray-1"))
        val link = FakeLink(Probe("Brother DCP", newer, null))
        val vm = PrintViewModel(Saved(listOf(old)), link)
        vm.refresh(old)
        assertEquals(7, vm.printers.first { it.id == "10.0.0.5" }.caps.maxCopies)
        assertEquals("Brother DCP", vm.printers.first { it.id == "10.0.0.5" }.name)

        link.answer = null // switched off
        vm.refresh(vm.printers.first { it.id == "10.0.0.5" })
        assertEquals(7, vm.printers.first { it.id == "10.0.0.5" }.caps.maxCopies)
        vm.refresh(PdfPrinter) // built in: nothing to ask
        assertTrue(vm.printers.any { it.id == "pdf" })
    }
}
