package com.fankrits.mateprint

import com.hp.jipp.encoding.Attribute
import com.hp.jipp.encoding.AttributeGroup.Companion.groupOf
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.KeywordOrName
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.Finishing
import com.hp.jipp.model.Operation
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
}
