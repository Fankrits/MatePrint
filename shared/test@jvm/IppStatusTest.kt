package com.fankrits.mateprint

import com.hp.jipp.encoding.Attribute
import com.hp.jipp.encoding.AttributeGroup.Companion.groupOf
import com.hp.jipp.encoding.IntType
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.KeyValues
import com.hp.jipp.encoding.KeywordOrName
import com.hp.jipp.encoding.KeywordType
import com.hp.jipp.encoding.NameType
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.Finishing
import com.hp.jipp.model.Operation
import com.hp.jipp.model.PrinterState
import com.hp.jipp.model.Status
import com.hp.jipp.model.Types
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IppStatusTest {
    private fun probe(vararg attrs: Attribute<*>) =
        readProbe(IppPacket(Status.successfulOk, 1, groupOf(Tag.printerAttributes, *attrs)), "x")

    @Test
    fun `identity and the listed operations are kept`() {
        val ipp = probe(
            Types.printerInfo.of("Front office"), Types.printerLocation.of("Room 2"),
            Types.printerMoreInfo.of(URI("http://192.168.1.135/")), Types.ippVersionsSupported.of("1.1", "2.0"),
            Types.operationsSupported.of(Operation.printJob, Operation.cancelJob, Operation.validateJob),
            Types.finishingsSupported.of(Finishing.none, Finishing.staple),
            Types.jobPasswordSupported.of(4),
            Types.mediaReady.of(KeywordOrName("iso_a4_210x297mm")),
        ).ipp!!
        assertEquals("Front office", ipp.info)
        assertEquals("Room 2", ipp.location)
        assertEquals("http://192.168.1.135/", ipp.moreInfo)
        assertEquals(listOf("1.1", "2.0"), ipp.ippVersions)
        assertTrue("cancel-job" in ipp.operations && "validate-job" in ipp.operations)
        assertEquals(listOf(Finishing.staple.code), ipp.finishings)
        assertTrue(ipp.pinSupported)
        assertEquals(setOf("iso_a4_210x297mm"), ipp.mediaReady)
    }

    @Test
    fun `a printer that says nothing gets empty defaults`() {
        val ipp = probe().ipp!!
        assertTrue(ipp.operations.isEmpty() && ipp.finishings.isEmpty() && !ipp.pinSupported && ipp.info == null)
    }

    private fun status(vararg attrs: Attribute<*>) =
        readStatus(IppPacket(Status.successfulOk, 1, groupOf(Tag.printerAttributes, *attrs)))

    @Test
    fun `state and reasons are turned into words`() {
        val s = status(
            Types.printerState.of(PrinterState.stopped),
            Types.printerStateReasons.of("media-empty-error", "toner-low-warning"),
            Types.printerIsAcceptingJobs.of(true),
        )
        assertEquals(PrinterPhase.Stopped, s.phase)
        assertEquals(listOf("it is out of paper", "toner or ink is low"), s.problems)
        assertEquals(true, s.accepting)
    }

    @Test
    fun `idle with only none as the reason has no problems`() {
        val s = status(Types.printerState.of(PrinterState.idle), Types.printerStateReasons.of("none"))
        assertEquals(PrinterPhase.Idle, s.phase)
        assertTrue(s.problems.isEmpty())
    }

    @Test
    fun `marker levels become supplies with colours`() {
        val s = status(
            NameType.Set("marker-names").of("Black Toner", "Cyan Toner", "Drum Unit"),
            NameType.Set("marker-colors").of("#000000", "#00FFFF", "none"),
            KeywordType.Set("marker-types").of("toner", "toner", "opc"),
            IntType.Set("marker-levels").of(62, 4, -3),
            IntType.Set("marker-low-levels").of(10, 10, 5),
        )
        assertEquals(listOf("Black Toner", "Cyan Toner", "Drum Unit"), s.supplies.map { it.name })
        assertEquals(62, s.supplies[0].percent)
        assertEquals("#00FFFF", s.supplies[1].colorHex)
        assertTrue(s.supplies[1].low && !s.supplies[0].low)
        assertEquals(null, s.supplies[2].percent) // -3 means "some remaining"
    }

    @Test
    fun `printer-supply is the fallback for printers without marker levels`() {
        val kv = KeyValues(mapOf("type" to "toner", "level" to "30", "maxcapacity" to "100", "unit" to "percent", "colorantname" to "black"), "")
        val s = status(Types.printerSupply.of(kv), Types.printerSupplyDescription.of("Black Toner Cartridge"))
        assertEquals(30, s.supplies.single().percent)
        assertEquals("Black Toner Cartridge", s.supplies.single().name)
        assertEquals("#000000", s.supplies.single().colorHex)
    }

    @Test
    fun `reason keywords turn into plain words`() {
        assertEquals("it is waiting for the PIN to be typed on the printer", reasonText("job-password-wait"))
        assertEquals("it is offline", reasonText("offline-warning"))
        assertEquals("it is paused", reasonText("paused"))
        assertEquals("it is turned off", reasonText("shutdown-report"))
        assertEquals("its memory is full", reasonText("spool-area-full-error"))
        assertEquals("a paper tray is missing", reasonText("input-tray-missing"))
        assertEquals("the output tray is full", reasonText("output-area-full"))
        assertEquals("the waste toner box is full", reasonText("marker-waste-full-warning"))
    }
}
