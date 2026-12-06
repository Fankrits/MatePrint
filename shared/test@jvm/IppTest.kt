package com.fankrits.mateprint

import com.hp.jipp.encoding.AttributeGroup.Companion.groupOf
import com.hp.jipp.encoding.IppInputStream
import com.hp.jipp.encoding.IppOutputStream
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.Resolution
import com.hp.jipp.encoding.ResolutionUnit
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.Operation
import com.hp.jipp.model.Status
import com.hp.jipp.model.Types
import com.hp.jipp.pdl.pwg.PwgReader
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private fun encode(p: IppPacket) = ByteArrayOutputStream().also { IppOutputStream(it).apply { write(p); flush() } }.toByteArray()

/** An IPP printer on localhost, speaking real HTTP, that keeps whatever job it is sent. */
private class FakeIppPrinter(private val formats: List<String> = listOf("image/pwg-raster", "image/jpeg")) : AutoCloseable {
    var job: IppPacket? = null
    var body = ByteArray(0)

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/ipp/print") { ex ->
            val all = ex.requestBody.readBytes()
            val req = IppInputStream(ByteArrayInputStream(all)).readPacket()
            // IppPacket.read buffers ahead, so the stream position can't say where the document starts; the packet's own length can.
            val packetLength = encode(req).size
            val resp = when (req.operation) {
                Operation.getPrinterAttributes -> IppPacket(
                    Status.successfulOk, req.requestId,
                    groupOf(
                        Tag.printerAttributes,
                        Types.printerMakeAndModel.of("Fake LaserJet"),
                        Types.colorSupported.of(true),
                        Types.sidesSupported.of("one-sided", "two-sided-long-edge"),
                        Types.mediaSupported.of("iso_a4_210x297mm", "na_letter_8.5x11in", "iso_b5_176x250mm", "custom_min_3x5in"),
                        Types.printerResolutionSupported.of(Resolution(72, 72, ResolutionUnit.dotsPerInch), Resolution(300, 300, ResolutionUnit.dotsPerInch)),
                        Types.documentFormatSupported.of(formats),
                        Types.mediaBottomMarginSupported.of(0, 423), // 0 = can print edge to edge
                    ),
                )
                Operation.printJob -> {
                    job = req
                    body = all.copyOfRange(packetLength, all.size)
                    IppPacket(Status.successfulOk, req.requestId, groupOf(Tag.jobAttributes, Types.jobId.of(7)))
                }
                else -> IppPacket(Status.serverErrorOperationNotSupported, req.requestId)
            }
            val out = encode(resp)
            ex.responseHeaders.add("Content-Type", "application/ipp")
            ex.sendResponseHeaders(200, out.size.toLong())
            ex.responseBody.use { it.write(out) }
        }
        start()
    }

    val address get() = "127.0.0.1:${server.address.port}"
    override fun close() = server.stop(0)
}

class IppTest {
    @Test
    fun `every way of typing an address becomes the same ipp uri`() {
        val want = "ipp://192.168.1.20:631/ipp/print"
        assertEquals(want, ippUri("192.168.1.20").toString())
        assertEquals(want, ippUri(" 192.168.1.20:631 ").toString())
        assertEquals(want, ippUri("ipp://192.168.1.20:631/ipp/print").toString())
        assertEquals("ipp://printer.local:631/ipp/lp", ippUri("printer.local/ipp/lp").toString())
    }

    @Test
    fun `the printer's media names map onto our paper sizes`() {
        val found = matchPapers(listOf("iso_a4_210x297mm", "na_letter_8.5x11in", "na_index-4x6_4x6in", "jis_b5_182x257mm", "custom_min_3x5in", "oddball"))
        assertEquals(listOf(Papers.A4, Papers.Letter, Papers.Photo), found.keys.toList()) // B5, custom range and junk are ignored
        assertEquals("na_index-4x6_4x6in", found[Papers.Photo])
    }

    @Test
    fun `asks the printer what it can do`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val p = IppLink().probe(fake.address)
            assertEquals("Fake LaserJet", p.name)
            assertTrue(p.caps.color && p.caps.duplex && p.caps.borderless && p.caps.customMedia)
            assertEquals(listOf(Papers.A4, Papers.Letter), p.caps.paper)
            assertEquals(listOf(72, 300), p.caps.dpi)
            assertEquals("iso_a4_210x297mm", p.ipp!!.media[Papers.A4])
        }
    }

    @Test
    fun `sends the sheets as pwg raster with the chosen settings`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            val msg = link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", copies = 2, duplex = true, color = false, dpi = 72))

            assertEquals("Sent to Fake LaserJet as job #7", msg)
            val job = fake.job!!
            assertEquals(2, job.getValue(Tag.jobAttributes, Types.copies))
            assertEquals("two-sided-long-edge", job.getValue(Tag.jobAttributes, Types.sides))
            assertEquals("monochrome", job.getValue(Tag.jobAttributes, Types.printColorMode))
            assertEquals("iso_a4_210x297mm", job.getValue(Tag.jobAttributes, Types.media)?.asString())
            assertEquals("image/pwg-raster", job.getValue(Tag.operationAttributes, Types.documentFormat))
            assertEquals("MatePrint", job.getValue(Tag.operationAttributes, Types.requestingUserName)?.asString())
            assertEquals(SampleDoc.name, job.getValue(Tag.operationAttributes, Types.jobName)?.asString()) // the printer's queue shows what is printing

            val pages = PwgReader(ByteArrayInputStream(fake.body)).readDocument().toList()
            assertEquals(4, pages.size) // the sample document has 4 pages, 1 per sheet
            assertEquals(595 to 842, pages[0].widthPixels to pages[0].heightPixels) // A4 at 72 dpi
        }
    }

    @Test
    fun `pages per sheet and the page range decide how many sheets are sent`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", pagesPerSheet = 2, pageRange = "1-3", color = false, dpi = 72))
            // Pages 1 to 3, two to a sheet: a full sheet and a half one.
            assertEquals(2, PwgReader(ByteArrayInputStream(fake.body)).readDocument().toList().size)

            link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", pagesPerSheet = 9, gapMm = 10f, color = false, dpi = 72))
            assertEquals(1, PwgReader(ByteArrayInputStream(fake.body)).readDocument().toList().size) // all four fit on one
        }
    }

    @Test
    fun `a printer that takes only PDF is sent the sheets as a PDF`() = runBlocking {
        FakeIppPrinter(formats = listOf("application/pdf")).use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            val msg = link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", pagesPerSheet = 2, copies = 2, color = false, dpi = 72))

            assertEquals("Sent to Fake LaserJet as job #7", msg)
            val job = fake.job!!
            assertEquals("application/pdf", job.getValue(Tag.operationAttributes, Types.documentFormat))
            assertEquals(2, job.getValue(Tag.jobAttributes, Types.copies))
            assertEquals("%PDF-", fake.body.decodeToString(0, 5))
            val pdf = openPdf(fake.body)
            assertEquals(2, pdf.sizes.size) // four pages, two to a sheet
            pdf.close()
        }
    }

    @Test
    fun `says why it won't print instead of failing quietly`() = runBlocking {
        val link = IppLink()
        FakeIppPrinter(formats = listOf("image/urf", "image/jpeg")).use { fake -> // AirPrint only
            val probe = link.probe(fake.address)
            val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            val e = assertFailsWith<IllegalStateException> { link.print(printer, SampleDoc, PrintJobConfig(dpi = 72)) }
            assertTrue("PWG-Raster" in e.message!! && "PDF" in e.message!! && "image/urf" in e.message!!)
        }

        val gone = assertFailsWith<IllegalStateException> { link.probe("127.0.0.1:1") } // nothing listens on port 1
        assertTrue("Couldn't reach" in gone.message!!)
    }
}

class DiscoverTest {
    @Test
    fun `a discovered service becomes an address ippUri reads back`() {
        assertEquals("192.168.1.20", ippAddress("192.168.1.20", 631, "ipp/print"))
        assertEquals("192.168.1.20", ippAddress("192.168.1.20", 631, ""))
        assertEquals("192.168.1.20:8631/ipp/lp", ippAddress("192.168.1.20", 8631, "/ipp/lp"))
        assertEquals("ipp://192.168.1.20:8631/ipp/lp", ippUri(ippAddress("192.168.1.20", 8631, "ipp/lp")).toString())
    }
}
