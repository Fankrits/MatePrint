package com.fankrits.mateprint

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The Add printer dialog as a person uses it: type an address, press Enter. A real printer on localhost answers; discovery is switched off so no network is searched. */
@OptIn(ExperimentalTestApi::class)
class AddPrinterDialogTest {
    private fun quietLink() = object : PrinterLink by IppLink() {
        override suspend fun discover() = emptyList<Found>()
    }

    @Test
    fun enter_adds_the_printer_typed_in() = FakeIppPrinter().use { fake ->
        runComposeUiTest {
            val vm = PrintViewModel(saved = null, link = quietLink(), system = null)
            var added: Printer? = null
            var closed = false
            setContent { MaterialTheme { AddPrinterDialog(vm) { added = it; closed = true } } }
            onNode(hasSetTextAction()).performTextInput("  ipp://${fake.address}  ")
            onNode(hasSetTextAction()).performImeAction()
            waitUntil("done", 10_000L) { closed }
            assertEquals(fake.address, assertNotNull(added).id)
            assertEquals(fake.address, vm.config.printerId)
        }
    }

    @Test
    fun a_typo_is_explained_and_the_dialog_stays_open() = runComposeUiTest {
        val vm = PrintViewModel(saved = null, link = quietLink(), system = null)
        var closed = false
        setContent { MaterialTheme { AddPrinterDialog(vm) { closed = true } } }
        onNode(hasSetTextAction()).performTextInput("not a host")
        onNode(hasSetTextAction()).performImeAction()
        waitUntil("done", 5_000L) { runCatching { onNodeWithText("doesn't look like an address", substring = true).assertExists() }.isSuccess }
        assertEquals(false, closed)
        assertNull(vm.printers.firstOrNull { !it.builtIn })
    }

    @Test
    fun cancel_works_even_while_the_printer_is_being_asked() = runComposeUiTest {
        val real = IppLink()
        val vm = PrintViewModel(saved = null, link = object : PrinterLink by real {
            override suspend fun discover() = emptyList<Found>()
            override suspend fun probe(address: String): Probe { kotlinx.coroutines.delay(60_000); return real.probe(address) }
        }, system = null)
        var closed = false
        setContent { MaterialTheme { AddPrinterDialog(vm) { closed = true } } }
        onNode(hasSetTextAction()).performTextInput("192.168.1.20")
        onNode(hasSetTextAction()).performImeAction()
        waitUntil("done", 5_000L) { vm.busy }
        onNodeWithText("Cancel").performClick()
        waitUntil("done", 5_000L) { closed }
        waitUntil("done", 5_000L) { !vm.busy }
        assertNull(vm.printers.firstOrNull { !it.builtIn })
    }
}
