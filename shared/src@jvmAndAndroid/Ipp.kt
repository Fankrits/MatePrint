package com.fankrits.mateprint

import com.hp.jipp.encoding.IppInputStream
import com.hp.jipp.encoding.IppOutputStream
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.Types
import com.hp.jipp.pdl.ColorSpace
import com.hp.jipp.pdl.OutputSettings
import com.hp.jipp.pdl.RenderableDocument
import com.hp.jipp.pdl.RenderablePage
import com.hp.jipp.pdl.pwg.PwgSettings
import com.hp.jipp.pdl.pwg.PwgWriter
import com.hp.jipp.trans.IppClientTransport
import com.hp.jipp.trans.IppPacketData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import kotlin.math.abs
import kotlin.math.min

/** "192.168.1.20", "host:631" or a full "ipp://host:631/ipp/print" all become the same kind of URI. */
fun ippUri(address: String): URI {
    val a = address.trim().removePrefix("ipp://").removePrefix("http://")
    val hostPort = a.substringBefore('/')
    val path = a.substringAfter('/', "ipp/print")
    return URI("ipp://${hostPort.substringBefore(':')}:${hostPort.substringAfter(':', "631")}/$path")
}

/** "iso_a4_210x297mm" -> 210 x 297 mm. Null for names without a size (and for "custom_min_..." ranges). */
internal fun pwgSizeMm(name: String): Pair<Float, Float>? {
    if (name.startsWith("custom_")) return null
    val m = Regex("""_(\d+(?:\.\d+)?)x(\d+(?:\.\d+)?)(mm|in)$""").find(name) ?: return null
    val k = if (m.groupValues[3] == "in") 25.4f else 1f
    return m.groupValues[1].toFloat() * k to m.groupValues[2].toFloat() * k
}

/** The sizes this app knows that the printer also offers, with the printer's own name for each. */
internal fun matchPapers(media: List<String>): Map<PaperSize, String> {
    val out = LinkedHashMap<PaperSize, String>()
    for (name in media) {
        val (w, h) = pwgSizeMm(name) ?: continue
        Papers.all.firstOrNull { abs(it.widthMm - w) < 1.5f && abs(it.heightMm - h) < 1.5f }?.let { out.putIfAbsent(it, name) }
    }
    return out
}

/** IPP is HTTP POST of application/ipp. jipp only encodes the packets, so the HTTP part is the JDK's. */
object HttpIpp : IppClientTransport {
    override fun sendData(uri: URI, request: IppPacketData): IppPacketData =
        IppPacketData(send(uri, request.packet) { out -> request.data?.copyTo(out) })

    /** Posts [packet], then whatever [body] writes, straight onto the wire, so a long job never has to fit in memory. */
    fun send(uri: URI, packet: IppPacket, body: (OutputStream) -> Unit = {}): IppPacket {
        val url = URI("http", null, uri.host, if (uri.port > 0) uri.port else 631, uri.path, null, null).toURL()
        val c = url.openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 5_000
            c.readTimeout = 60_000 // a printer can sit on a big raster for a while before answering
            c.setRequestProperty("Content-Type", "application/ipp")
            c.setChunkedStreamingMode(64 * 1024)
            c.outputStream.use { out -> IppOutputStream(out).apply { write(packet); flush() }; body(out) }
            if (c.responseCode != 200) throw IOException("Printer answered HTTP ${c.responseCode}")
            return c.inputStream.use { IppInputStream(it).readPacket() }
        } finally {
            c.disconnect()
        }
    }
}

internal fun readProbe(resp: IppPacket, address: String): Probe {
    val g = Tag.printerAttributes
    val mediaNames = resp.getValues(g, Types.mediaSupported).map { it.asString() }
    val media = matchPapers(mediaNames)
    val sides = resp.getValues(g, Types.sidesSupported)
    val dpi = resp.getValues(g, Types.printerResolutionSupported).map { it.crossFeedResolution }.distinct().sorted()
    val formats = resp.getValues(g, Types.documentFormatSupported).toSet()
    val colorModes = resp.getValues(g, Types.printColorModeSupported)
    val caps = PrinterCapabilities(
        thermal = false,
        color = resp.getValue(g, Types.colorSupported) ?: ("color" in colorModes),
        duplex = "two-sided-long-edge" in sides,
        borderless = 0 in resp.getValues(g, Types.mediaBottomMarginSupported),
        customMedia = mediaNames.any { it.startsWith("custom_") },
        paper = media.keys.toList().ifEmpty { listOf(Papers.A4) },
        dpi = dpi.ifEmpty { listOf(300) },
    )
    // "Brother DCP-L3560CDW series" says more than the device's own name ("BRW…").
    val name = resp.getValue(g, Types.printerMakeAndModel)?.asString() ?: resp.getValue(g, Types.printerName)?.asString() ?: address
    return Probe(name, caps, IppExtras(media, formats, resp.getValue(g, Types.pwgRasterDocumentSheetBack) ?: "normal"))
}

class IppLink : PrinterLink {

    /** Runs [block] off the main thread and turns network failures into something a person can act on. */
    private suspend fun <T> network(address: String, block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: IOException) {
            throw IllegalStateException("Couldn't reach $address (${e.message}). Is the printer on, and on the same network?", e)
        }
    }

    override suspend fun probe(address: String): Probe = network(address) {
        val uri = ippUri(address)
        val resp = HttpIpp.send(uri, IppPacket.getPrinterAttributes(uri).build())
        check(resp.code < 0x100) { "Printer refused the request (${resp.status})" }
        readProbe(resp, address)
    }

    override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig): String = network(printer.address) {
        check(!printer.demo) { "${printer.name} is sample data. Add your real printer by its address." }
        val ipp = checkNotNull(printer.ipp) { "${printer.name} isn't an IPP printer." }
        // PWG-Raster streams one sheet at a time, so it comes first. A printer that only takes PDF gets the same sheets as a PDF.
        // ponytail: printers that take only Apple Raster (URF) or JPEG would need another encoder.
        val raster = "image/pwg-raster" in ipp.formats
        check(raster || "application/pdf" in ipp.formats) { "${printer.name} accepts neither PWG-Raster nor PDF (it takes ${ipp.formats.joinToString()})." }

        val job = planJob(cfg, printer.caps, doc)
        val e = job.cfg
        val space = if (e.color) ColorSpace.Rgb else ColorSpace.Grayscale
        val pages = object : RenderableDocument() {
            override val dpi = e.dpi

            // Each sheet is built only when jipp reaches it, so memory holds one sheet's pages rather than the whole document.
            override fun iterator() = (0 until job.sheets).asSequence().map { s ->
                val sheet = runBlocking { job.sheetRaster(s, e.dpi) }
                object : RenderablePage(sheet.width, sheet.height) {
                    override fun render(yOffset: Int, swathHeight: Int, colorSpace: ColorSpace, byteArray: ByteArray) =
                        sheet.fill(yOffset, swathHeight, colorSpace == ColorSpace.Grayscale, byteArray)
                } as RenderablePage
            }.iterator()
        }
        val sides = if (e.duplex) "two-sided-long-edge" else "one-sided"
        // Built before connecting, so a problem with the pages shows up as itself and not as a dropped connection.
        val pdf = if (raster) null else renderPdf(job, min(e.dpi, SOURCE_DPI)) ?: error("Sending PDFs isn't available on this platform yet.")
        val uri = ippUri(printer.address)
        val request = IppPacket.printJob(uri)
            .putOperationAttributes(
                Types.requestingUserName.of("MatePrint"), // deliberately not the person's name
                Types.jobName.of(job.doc.name),
                Types.documentFormat.of(if (raster) "image/pwg-raster" else "application/pdf"),
            )
            .putJobAttributes(
                listOfNotNull(
                    Types.copies.of(e.copies),
                    Types.sides.of(sides),
                    Types.printColorMode.of(if (e.color) "color" else "monochrome"),
                    Types.printScaling.of("none"), // already laid out to the sheet; the printer must not rescale
                    ipp.media[e.paper]?.let { Types.media.of(it) },
                ),
            )
            .build()
        var sending = false
        val resp = try {
            HttpIpp.send(uri, request) { out ->
                sending = true
                if (pdf != null) out.write(pdf)
                else {
                    // PwgWriter closes what it writes to; the request must stay open until its last byte, so hand it a stream that won't.
                    val keepOpen = object : FilterOutputStream(out) { override fun close() = flush() }
                    PwgWriter(keepOpen, PwgSettings(OutputSettings(space, sides), ipp.sheetBack)).use { it.write(pages) }
                }
            }
        } catch (ex: IOException) {
            if (!sending) throw ex
            throw IllegalStateException(
                "The connection to ${printer.name} dropped while sending the pages. Check the printer for a paper or toner message, then try again.", ex,
            )
        }
        check(resp.code < 0x100) { "${printer.name} refused the job (${resp.status})" }
        "Sent to ${printer.name}" + (resp.getValue(Tag.jobAttributes, Types.jobId)?.let { " as job #$it" } ?: "")
    }
}
