package com.fankrits.mateprint

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.Operation
import com.hp.jipp.model.Types
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PinTest {
    private suspend fun send(
        fake: FakeIppPrinter,
        pin: String? = null,
        link: IppLink = IppLink(pollMs = 5, waitMs = 100),
    ): String {
        val probe = link.probe(fake.address)
        val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
        return link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", color = false, dpi = 72), pin)
    }

    private fun pinViewModel(
        printers: List<Printer> = emptyList(),
        link: PrinterLink? = null,
    ): PrintViewModel {
        val saved = if (printers.isEmpty()) null else Saved(printers, config = PrintJobConfig(printerId = printers.first().id))
        return PrintViewModel(saved, link = link, system = null)
    }

    private fun pinPrinter(id: String, pinSupported: Boolean, maxLength: Int = 4): Printer {
        val caps = DemoPrinters.first { it.id == "office" }.caps
        val ipp = IppExtras(
            media = mapOf(Papers.A4 to "iso_a4_210x297mm"),
            formats = setOf("image/pwg-raster"),
            pinSupported = pinSupported,
            pinMaxLength = maxLength,
        )
        return Printer(id, "Printer $id", Transport.Wifi, id, Protocol.Ipp, caps, ipp)
    }

    @Test
    fun `a PIN is sent as job-password and nothing else about it is kept`() = runBlocking {
        FakeIppPrinter(extra = listOf(Types.jobPasswordSupported.of(4), Types.jobPasswordEncryptionSupported.of("none"))).use { fake ->
            send(fake, pin = "1234")
            assertEquals("1234", fake.job!!.getValue(Tag.jobAttributes, Types.jobPassword)!!.decodeToString())
            assertEquals("none", fake.job!!.getValue(Tag.jobAttributes, Types.jobPasswordEncryption)!!.asString())
        }
    }

    @Test
    fun `a PIN is not sent to a printer that has no PIN printing`() = runBlocking {
        FakeIppPrinter().use { fake ->
            send(fake, pin = "1234")
            assertNull(fake.job!!.getValue(Tag.jobAttributes, Types.jobPassword))
            assertNull(fake.job!!.getValue(Tag.jobAttributes, Types.jobPasswordEncryption))
        }
    }

    @Test
    fun `Validate-Job and Create-Job both carry the PIN`() = runBlocking {
        FakeIppPrinter(
            extra = listOf(
                Types.operationsSupported.of(Operation.printJob, Operation.createJob, Operation.sendDocument, Operation.validateJob),
                Types.jobPasswordSupported.of(4),
                Types.jobPasswordEncryptionSupported.of("none"),
            ),
        ).use { fake ->
            send(fake, pin = "5678")
            val validate = fake.seen.first { it.operation == Operation.validateJob }
            val create = fake.seen.first { it.operation == Operation.createJob }
            assertEquals("5678", validate.getValue(Tag.jobAttributes, Types.jobPassword)!!.decodeToString())
            assertEquals("none", validate.getValue(Tag.jobAttributes, Types.jobPasswordEncryption)!!.asString())
            assertEquals("5678", create.getValue(Tag.jobAttributes, Types.jobPassword)!!.decodeToString())
            assertEquals("none", create.getValue(Tag.jobAttributes, Types.jobPasswordEncryption)!!.asString())
        }
    }

    @Test
    fun `the PIN goes as plain text, so none is the only encryption ever named, and a printer that wants a hash isn't offered PINs`() = runBlocking {
        FakeIppPrinter(extra = listOf(Types.jobPasswordSupported.of(6), Types.jobPasswordEncryptionSupported.of("sha2-256", "none"))).use { fake ->
            send(fake, pin = "2468")
            assertEquals("none", fake.job!!.getValue(Tag.jobAttributes, Types.jobPasswordEncryption)!!.asString())
            assertEquals("2468", fake.job!!.getValue(Tag.jobAttributes, Types.jobPassword)!!.decodeToString())
        }

        // Nothing listed: plain too.
        FakeIppPrinter(extra = listOf(Types.jobPasswordSupported.of(6))).use { fake ->
            send(fake, pin = "2468")
            assertEquals("none", fake.job!!.getValue(Tag.jobAttributes, Types.jobPasswordEncryption)!!.asString())
        }

        // Hashes only: the PIN field is not shown, and nothing is held back.
        FakeIppPrinter(extra = listOf(Types.jobPasswordSupported.of(6), Types.jobPasswordEncryptionSupported.of("sha2-256"))).use { fake ->
            assertEquals(false, IppLink().probe(fake.address).ipp!!.pinSupported)
            send(fake, pin = "2468")
            assertNull(fake.job!!.getValue(Tag.jobAttributes, Types.jobPassword))
        }
    }

    @Test
    fun `a PIN longer than job-password-supported is cut before sending`() = runBlocking {
        FakeIppPrinter(extra = listOf(Types.jobPasswordSupported.of(4))).use { fake ->
            send(fake, pin = "123456")
            assertEquals("1234", fake.job!!.getValue(Tag.jobAttributes, Types.jobPassword)!!.decodeToString())
        }
    }

    @Test
    fun `the saved state never holds the PIN`() {
        val vm = pinViewModel()
        vm.pin = "1234"
        assertTrue("1234" !in Store.json.encodeToString(vm.saved()))
    }

    @Test
    fun `the PIN clears after a print attempt and when the printer changes`() = runBlocking {
        var sentPin: String? = null
        var shouldFail = false
        val link = object : PrinterLink {
            override suspend fun probe(address: String) = error("unused")
            override suspend fun discover() = emptyList<Found>()
            override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig) = "sent"
            override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig, pin: String?): String {
                sentPin = pin
                if (shouldFail) throw IllegalStateException("Printer busy")
                return "sent"
            }
        }
        val p1 = pinPrinter("p1", pinSupported = true)
        val p2 = pinPrinter("p2", pinSupported = false)
        val vm = pinViewModel(listOf(p1, p2), link = link)
        vm.open(listOf(Picked("photo.png", png(8, 8))))

        vm.pin = "4321"
        vm.config = vm.config.copy(copies = 2)
        assertEquals("4321", vm.pin)

        vm.print()
        assertEquals("4321", sentPin)
        assertEquals("", vm.pin)

        shouldFail = true
        vm.pin = "9876"
        val err = assertFailsWith<IllegalStateException> { vm.print() }
        assertTrue("9876" !in (err.message ?: ""))
        assertEquals("", vm.pin)

        vm.pin = "1111"
        vm.config = vm.config.copy(printerId = p2.id)
        assertEquals("", vm.pin)
    }

    @Test
    fun `the PIN field is shown only for PIN-capable printers and limits digits`() = runComposeUiTest {
        val withPin = pinPrinter("p1", pinSupported = true, maxLength = 4)
        val withoutPin = pinPrinter("p2", pinSupported = false, maxLength = 0)
        val vm = pinViewModel(listOf(withoutPin, withPin))
        setContent { MaterialTheme { SettingsPanel(vm) } }

        onNodeWithText("PIN to release at the printer").assertDoesNotExist()

        runOnIdle { vm.config = vm.config.copy(printerId = withPin.id) }
        waitForIdle()
        val field = onNodeWithText("PIN to release at the printer")
        field.performScrollTo()
        field.assertIsDisplayed()
        onNodeWithText("The job waits on the printer until you type this PIN there.").assertIsDisplayed()

        field.performTextInput("12a345")
        waitForIdle()
        assertEquals("1234", vm.pin)
    }
}
