package com.fankrits.mateprint

import com.hp.jipp.encoding.AttributeGroup.Companion.groupOf
import com.hp.jipp.encoding.IppInputStream
import com.hp.jipp.encoding.IppOutputStream
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.KeywordOrName
import com.hp.jipp.encoding.Resolution
import com.hp.jipp.encoding.ResolutionUnit
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.JobState
import com.hp.jipp.model.Operation
import com.hp.jipp.model.PrintQuality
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
private class FakeIppPrinter(
    private val formats: List<String> = listOf("image/pwg-raster", "image/jpeg"),
    /** What the printer says about the job it just took, then each time it is asked: the last one repeats. */
    private val states: List<Pair<JobState, List<String>>> = emptyList(),
) : AutoCloseable {
    var asked = 0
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
                        Types.sidesSupported.of("one-sided", "two-sided-long-edge", "two-sided-short-edge"),
                        Types.mediaSupported.of("iso_a4_210x297mm", "na_letter_8.5x11in", "iso_b5_176x250mm", "custom_min_3x5in", "custom_max_8.5x14in"),
                        Types.copiesSupported.of(1..30),
                        Types.mediaColSupported.of("media-size", "media-size-name", "media-type", "media-source"),
                        Types.mediaTypeSupported.of(KeywordOrName("auto"), KeywordOrName("stationery"), KeywordOrName("photographic")),
                        Types.mediaSourceSupported.of(KeywordOrName("auto"), KeywordOrName("tray-1"), KeywordOrName("manual")),
                        Types.printQualitySupported.of(PrintQuality.draft, PrintQuality.normal, PrintQuality.high),
                        Types.multipleDocumentHandlingSupported.of("separate-documents-collated-copies", "separate-documents-uncollated-copies"),
                        Types.mediaTopMarginSupported.of(0, 423),
                        Types.printerResolutionSupported.of(Resolution(72, 72, ResolutionUnit.dotsPerInch), Resolution(300, 300, ResolutionUnit.dotsPerInch)),
                        Types.documentFormatSupported.of(formats),
                        Types.mediaBottomMarginSupported.of(0, 423), // 0 = can print edge to edge
                    ),
                )
                Operation.printJob -> {
                    job = req
                    body = all.copyOfRange(packetLength, all.size)
                    val first = states.firstOrNull()
                    IppPacket(
                        Status.successfulOk, req.requestId,
                        groupOf(Tag.jobAttributes, listOfNotNull(Types.jobId.of(7), first?.let { Types.jobState.of(it.first) }, first?.let { Types.jobStateReasons.of(it.second.ifEmpty { listOf("none") }) })),
                    )
                }
                Operation.getJobAttributes -> {
                    val (state, why) = states[minOf(++asked, states.lastIndex)]
                    IppPacket(Status.successfulOk, req.requestId, groupOf(Tag.jobAttributes, Types.jobState.of(state), Types.jobStateReasons.of(why.ifEmpty { listOf("none") })))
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
        val found = matchPapers(listOf("iso_a4_210x297mm", "na_letter_8.5x11in", "na_index-4x6_4x6in", "jis_b5_182x257mm", "iso_a4_210x297mm", "custom_min_3x5in", "oddball"))
        assertEquals(listOf(Papers.A4, Papers.Letter, Papers.Photo), found.keys.toList().take(3))
        assertEquals("na_index-4x6_4x6in", found[Papers.Photo])
        // A size the app has no name for is added under the printer's, in portrait; custom ranges and junk are not sizes.
        assertEquals(PaperSize("B5 (JIS)", 182f, 257f), found.keys.toList()[3])
        assertEquals(4, found.size)
    }

    @Test
    fun `asks the printer what it can do`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val p = IppLink().probe(fake.address)
            assertEquals("Fake LaserJet", p.name)
            assertTrue(p.caps.color && p.caps.duplex && p.caps.borderless && p.caps.customMedia)
            assertEquals(listOf("A4", "Letter", "B5"), p.caps.paper.map { it.name }) // B5 isn't one of the app's own sizes, so it's added under the printer's name
            assertEquals(listOf(72, 300), p.caps.dpi)
            assertEquals("iso_a4_210x297mm", p.ipp!!.media[Papers.A4])
        }
    }

    @Test
    fun `reads everything else the printer offers, so the settings can match it`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val c = IppLink().probe(fake.address).caps
            assertTrue(c.longEdge && c.shortEdge)
            assertEquals(30, c.maxCopies)
            assertEquals(4.23f, c.minMarginMm, 0.001f) // the plain edge; the 0 in the list is for borderless
            assertEquals(listOf(Quality.Draft, Quality.Normal, Quality.High), c.qualities)
            assertEquals(listOf("stationery", "photographic"), c.mediaTypes) // "auto" is what choosing nothing means
            assertEquals(listOf("tray-1", "manual"), c.trays)
            assertTrue(c.collate)
            // Custom sizes only inside the printer's own limits: a label fits, a 58 mm roll and A3 don't.
            assertTrue(c.offers(Papers.Label) && !c.offers(Papers.Roll58) && !c.offers(Papers.A3))
        }
    }

    @Test
    fun `sends the paper type, tray, quality, collation and duplex edge that were chosen`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            link.print(
                printer, SampleDoc,
                PrintJobConfig(
                    printerId = "t", copies = 2, collate = false, duplex = true, shortEdge = true, quality = Quality.High,
                    mediaType = "photographic", tray = "tray-1", color = false, dpi = 72,
                ),
            )
            val job = fake.job!!
            assertEquals("two-sided-short-edge", job.getValue(Tag.jobAttributes, Types.sides))
            assertEquals(PrintQuality.high, job.getValue(Tag.jobAttributes, Types.printQuality))
            assertEquals("separate-documents-uncollated-copies", job.getValue(Tag.jobAttributes, Types.multipleDocumentHandling))
            assertEquals(null, job.getValue(Tag.jobAttributes, Types.media)) // the size travels inside media-col with its type and tray
            val col = job.getValue(Tag.jobAttributes, Types.mediaCol)!!
            assertEquals("iso_a4_210x297mm", col.mediaSizeName?.asString())
            assertEquals("photographic", col.mediaType?.asString())
            assertEquals("tray-1", col.mediaSource?.asString())

            // A size the printer has no name for goes out as dimensions (1/100 mm).
            link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", paper = Papers.Label, color = false, dpi = 72))
            val size = fake.job!!.getValue(Tag.jobAttributes, Types.mediaCol)!!.mediaSize!!
            assertEquals(10000 to 15000, size.xDimension to size.yDimension)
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

    private suspend fun send(fake: FakeIppPrinter, link: IppLink = IppLink(pollMs = 5, waitMs = 100)): String {
        val probe = link.probe(fake.address)
        val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
        return link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", color = false, dpi = 72))
    }

    @Test
    fun `says so when the printer finishes the job, drops it, or is stuck on it`() = runBlocking {
        val done = listOf(JobState.pending to emptyList<String>(), JobState.processing to emptyList(), JobState.completed to listOf("job-completed-successfully"))
        FakeIppPrinter(states = done).use { assertEquals("Sent to Fake LaserJet as job #7", send(it)) }

        val dropped = listOf(JobState.processing to emptyList<String>(), JobState.aborted to listOf("media-empty-error", "none"))
        FakeIppPrinter(states = dropped).use { fake ->
            val e = assertFailsWith<IllegalStateException> { send(fake) }
            assertEquals("Fake LaserJet stopped the job: it is out of paper.", e.message)
        }

        val stuck = listOf(JobState.pending to emptyList<String>(), JobState.processingStopped to listOf("media-jam-warning"))
        FakeIppPrinter(states = stuck).use { assertEquals("Sent to Fake LaserJet as job #7 — but it is waiting: paper is jammed.", send(it)) }

        val slow = listOf(JobState.processing to emptyList<String>())
        FakeIppPrinter(states = slow).use { assertEquals("Sent to Fake LaserJet as job #7 (still printing)", send(it)) }
    }

    @Test
    fun `a landscape job is sent upright, because the paper is fed upright`() = runBlocking {
        FakeIppPrinter().use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", orientation = Orientation.Landscape, color = false, dpi = 72))
            val pages = PwgReader(ByteArrayInputStream(fake.body)).readDocument().toList()
            assertEquals(595 to 842, pages[0].widthPixels to pages[0].heightPixels)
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

class ProbeTest {
    private fun probe(vararg attrs: com.hp.jipp.encoding.Attribute<*>) =
        readProbe(IppPacket(Status.successfulOk, 1, groupOf(Tag.printerAttributes, *attrs)), "x")

    @Test
    fun `raster resolutions win over the general ones, and nothing is offered that media-col can't carry`() {
        val p = probe(
            Types.documentFormatSupported.of("image/pwg-raster"),
            Types.printerResolutionSupported.of(Resolution(1200, 1200, ResolutionUnit.dotsPerInch)),
            Types.pwgRasterDocumentResolutionSupported.of(Resolution(300, 300, ResolutionUnit.dotsPerInch), Resolution(600, 600, ResolutionUnit.dotsPerInch)),
            Types.mediaSupported.of("iso_a4_210x297mm", "custom_min_3x5in", "custom_max_8.5x14in"),
            Types.mediaTypeSupported.of(KeywordOrName("stationery")),
            Types.mediaSourceSupported.of(KeywordOrName("tray-1")),
            Types.printColorModeSupported.of("monochrome"),
        )
        assertEquals(listOf(300, 600), p.caps.dpi)
        assertTrue(p.caps.trays.isEmpty() && p.caps.mediaTypes.isEmpty() && !p.caps.customMedia) // no media-col-supported: it wouldn't understand them
        assertEquals(setOf("monochrome"), p.ipp!!.colorModes)
    }
}
