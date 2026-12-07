package com.fankrits.mateprint

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.Finishing
import com.hp.jipp.model.Types
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FinishingTest {
    private suspend fun send(
        fake: FakeIppPrinter,
        cfg: PrintJobConfig = PrintJobConfig(printerId = "t", color = false, dpi = 72),
    ): String {
        val link = IppLink(pollMs = 5, waitMs = 100)
        val probe = link.probe(fake.address)
        val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
        return link.print(printer, SampleDoc, cfg)
    }

    @Test
    fun `the chosen finishing is sent`() = runBlocking {
        FakeIppPrinter(extra = listOf(Types.finishingsSupported.of(Finishing.none, Finishing.staple))).use { fake ->
            send(fake, cfg = PrintJobConfig(printerId = "t", color = false, dpi = 72, finishing = Finishing.staple.code))
            assertEquals(listOf(Finishing.staple), fake.job!!.getValues(Tag.jobAttributes, Types.finishings))
        }
    }

    @Test
    fun `a finishing the printer does not list is not sent`() = runBlocking {
        FakeIppPrinter().use { fake ->
            send(fake, cfg = PrintJobConfig(printerId = "t", color = false, dpi = 72, finishing = Finishing.staple.code))
            assertTrue(fake.job!!.getValues(Tag.jobAttributes, Types.finishings).isEmpty())
        }
    }

    @Test
    fun `an unlisted finishing code reported by the printer is still sent`() = runBlocking {
        FakeIppPrinter(extra = listOf(Types.finishingsSupported.of(Finishing(99, "vendor-staple")))).use { fake ->
            send(fake, cfg = PrintJobConfig(printerId = "t", color = false, dpi = 72, finishing = 99))
            assertEquals(listOf(99), fake.job!!.getValues(Tag.jobAttributes, Types.finishings).map { it.code })
        }
    }

    @Test
    fun `finishingLabel turns IPP codes into plain words`() {
        assertEquals("Staple", finishingLabel(4))
        assertEquals("Punch", finishingLabel(5))
        assertEquals("Cover", finishingLabel(6))
        assertEquals("Bind", finishingLabel(7))
        assertEquals("Saddle stitch", finishingLabel(8))
        assertEquals("Edge stitch", finishingLabel(9))
        assertEquals("Fold", finishingLabel(10))
        assertEquals("Trim", finishingLabel(11))
        assertEquals("Bale", finishingLabel(12))
        assertEquals("Booklet maker", finishingLabel(13))
        assertEquals("Jog offset", finishingLabel(14))
        assertEquals("Staple (top left)", finishingLabel(20))
        assertEquals("Staple (bottom left)", finishingLabel(21))
        assertEquals("Staple (top right)", finishingLabel(22))
        assertEquals("Staple (bottom right)", finishingLabel(23))
        assertEquals("Option 99", finishingLabel(99))
    }

    @Test
    fun `settings show finishing choices only when the printer supports them`() = runComposeUiTest {
        val base = DemoPrinters.first { it.id == "office" }
        val finisher = base.copy(id = "finisher", caps = base.caps.copy(finishings = listOf(Finishing.staple.code, Finishing.punch.code)))
        val plain = base.copy(id = "plain")
        val vm = testViewModel(Saved(listOf(finisher, plain), config = PrintJobConfig(printerId = finisher.id)))

        setContent { MaterialTheme { SettingsPanel(vm) } }
        onNodeWithText("Finishing").performScrollTo().assertExists()
        onNodeWithText("None").assertExists()
        onNodeWithText("Staple").performScrollTo().performClick()
        waitForIdle()
        assertEquals(Finishing.staple.code, vm.config.finishing)

        onNodeWithText("None").performScrollTo().performClick()
        waitForIdle()
        assertNull(vm.config.finishing)

        vm.config = vm.config.copy(printerId = plain.id)
        waitForIdle()
        onNodeWithText("Finishing").assertDoesNotExist()
    }
}
