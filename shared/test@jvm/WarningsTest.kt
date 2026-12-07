package com.fankrits.mateprint

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeStatusLink(
    var reply: (Printer) -> PrinterStatus? = { null },
) : PrinterLink {
    var statusCalls = 0
    override suspend fun probe(address: String) = error("unused")
    override suspend fun discover() = emptyList<Found>()
    override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig) = "sent"
    override suspend fun status(printer: Printer): PrinterStatus {
        statusCalls++
        return reply(printer) ?: error("unreachable")
    }
}

private val officeCaps = DemoPrinters.first { it.id == "office" }.caps

private fun ippPrinter(id: String = "10.0.0.5", name: String = "Brother") =
    Printer(id, name, Transport.Wifi, id, Protocol.Ipp, officeCaps)

private fun warningsViewModel(
    printers: List<Printer> = listOf(ippPrinter()),
    selected: String = printers.first().id,
    link: PrinterLink? = null,
) = PrintViewModel(Saved(printers, config = PrintJobConfig(printerId = selected)), link, system = null)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalTestApi::class)
class WarningsTest {
    @Test
    fun `a printer that needs attention is flagged before printing`() = runBlocking {
        val link = FakeStatusLink {
            PrinterStatus(
                phase = PrinterPhase.Stopped,
                accepting = false,
                problems = listOf("it is out of paper"),
                supplies = listOf(
                    Supply("Black Toner", "toner", "#000000", 0, low = true),
                    Supply("Cyan Toner", "toner", "#00FFFF", 5, low = true),
                    Supply("Drum Unit", "opc", null, null, low = true),
                ),
                infoUri = null,
            )
        }
        val vm = warningsViewModel(link = link)
        vm.checkPrinter()
        assertEquals(
            listOf(
                "The printer says it is out of paper.",
                "It isn't accepting jobs.",
                "A supply is empty: Black Toner.",
            ),
            vm.warnings,
        )
    }

    @Test
    fun `a ready printer has no warnings and a failed check is silent`() = runBlocking {
        val ok = warningsViewModel(link = FakeStatusLink { PrinterStatus(PrinterPhase.Idle, true, emptyList(), emptyList(), null) })
        ok.checkPrinter()
        assertTrue(ok.warnings.isEmpty())

        val down = warningsViewModel(link = FakeStatusLink { null })
        down.checkPrinter()
        assertTrue(down.warnings.isEmpty())
    }

    @Test
    fun `switching to an unreachable or built-in printer clears earlier warnings`() = runBlocking {
        val p1 = ippPrinter("10.0.0.5", "Brother")
        val p2 = ippPrinter("10.0.0.6", "Canon")
        val link = FakeStatusLink { p ->
            if (p.id == p1.id) PrinterStatus(PrinterPhase.Stopped, true, listOf("paper is jammed"), emptyList(), null) else null
        }
        val vm = warningsViewModel(listOf(p1, p2), selected = p1.id, link = link)
        vm.checkPrinter()
        assertEquals(listOf("The printer says paper is jammed."), vm.warnings)

        vm.config = vm.config.copy(printerId = p2.id)
        vm.checkPrinter()
        assertTrue(vm.warnings.isEmpty())

        vm.config = vm.config.copy(printerId = p1.id)
        vm.checkPrinter()
        assertEquals(1, vm.warnings.size)
        vm.config = vm.config.copy(printerId = PdfPrinter.id)
        vm.checkPrinter()
        assertTrue(vm.warnings.isEmpty())
    }

    @Test
    fun `preview checks the printer on open and when the printer changes without blocking print`() = runComposeUiTest {
        val p1 = ippPrinter("10.0.0.5", "Brother")
        val p2 = ippPrinter("10.0.0.6", "Canon")
        val link = FakeStatusLink { p ->
            when (p.id) {
                p1.id -> PrinterStatus(PrinterPhase.Stopped, true, listOf("it is out of paper"), emptyList(), null)
                p2.id -> PrinterStatus(PrinterPhase.Idle, false, emptyList(), emptyList(), null)
                else -> null
            }
        }
        val vm = warningsViewModel(listOf(p1, p2), selected = p1.id, link = link)
        runBlocking { vm.open(listOf(Picked("page.png", png(8, 8)))) }

        setContent {
            MaterialTheme {
                val sheet = rememberBottomSheetScaffoldState(
                    rememberBottomSheetState(SheetValue.PartiallyExpanded, enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded)),
                )
                PreviewScreen(vm, sheet, wide = true, onPrinters = {}, onPrint = {})
            }
        }
        waitForIdle()

        assertEquals(1, link.statusCalls)
        onNodeWithText("The printer says it is out of paper.").assertExists()
        onNodeWithText("Print").assertIsEnabled()

        // Unrelated config edits recompose Preview without re-querying the printer.
        vm.config = vm.config.copy(contrast = 15)
        waitForIdle()
        assertEquals(1, link.statusCalls)

        // Changing the selected printer triggers a fresh check and updates the warnings card.
        vm.config = vm.config.copy(printerId = p2.id)
        waitForIdle()
        assertEquals(2, link.statusCalls)
        onNodeWithText("It isn't accepting jobs.").assertExists()
        onNodeWithText("Print").assertIsEnabled()
    }
}
