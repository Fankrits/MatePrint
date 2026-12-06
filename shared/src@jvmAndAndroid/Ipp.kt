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
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlin.math.abs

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
    override fun sendData(uri: URI, request: IppPacketData): IppPacketData {
        val url = URI("http", null, uri.host, if (uri.port > 0) uri.port else 631, uri.path, null, null).toURL()
        val c = url.openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 5_000
            c.readTimeout = 60_000 // a printer can sit on a big raster for a while before answering
            c.setRequestProperty("Content-Type", "application/ipp")
            c.setChunkedStreamingMode(64 * 1024)
            c.outputStream.use { out -> IppOutputStream(out).apply { write(request.packet); flush() }; request.data?.copyTo(out) }
            if (c.responseCode != 200) throw IOException("Printer answered HTTP ${c.responseCode}")
            return IppPacketData(c.inputStream.use { IppInputStream(it).readPacket() })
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

class IppLink(private val transport: IppClientTransport = HttpIpp) : PrinterLink {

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
        val resp = transport.sendData(uri, IppPacketData(IppPacket.getPrinterAttributes(uri).build())).use { it.packet }
        check(resp.code < 0x100) { "Printer refused the request (${resp.status})" }
        readProbe(resp, address)
    }

    override suspend fun print(printer: Printer, cfg: PrintJobConfig): String = network(printer.address) {
        check(!printer.demo) { "${printer.name} is sample data. Add your real printer by its address." }
        val ipp = checkNotNull(printer.ipp) { "${printer.name} isn't an IPP printer." }
        // ponytail: PWG-Raster only. Printers that accept just PDF / URF / JPEG need another encoder.
        check("image/pwg-raster" in ipp.formats) { "${printer.name} doesn't accept PWG-Raster (it takes ${ipp.formats.joinToString()})." }

        val e = cfg.effectiveFor(printer.caps)
        val images = List(SAMPLE_VARIANTS) { renderPixels(e, it) }
        val sheets = List(sheetCount(e)) { SheetRaster(e, it, images, e.dpi) }
        val space = if (e.color) ColorSpace.Rgb else ColorSpace.Grayscale
        val doc = object : RenderableDocument() {
            override val dpi = e.dpi
            override fun iterator() = sheets.map { s ->
                object : RenderablePage(s.width, s.height) {
                    override fun render(yOffset: Int, swathHeight: Int, colorSpace: ColorSpace, byteArray: ByteArray) =
                        s.fill(yOffset, swathHeight, colorSpace == ColorSpace.Grayscale, byteArray)
                } as RenderablePage
            }.iterator()
        }
        val raster = ByteArrayOutputStream()
        val sides = if (e.duplex) "two-sided-long-edge" else "one-sided"
        PwgWriter(raster, PwgSettings(OutputSettings(space, sides), ipp.sheetBack)).use { it.write(doc) }

        val uri = ippUri(printer.address)
        val request = IppPacket.printJob(uri)
            .putOperationAttributes(
                Types.requestingUserName.of("MatePrint"), // deliberately not the person's name
                Types.jobName.of(e.documentName),
                Types.documentFormat.of("image/pwg-raster"),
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
        val resp = transport.sendData(uri, IppPacketData(request, ByteArrayInputStream(raster.toByteArray()))).use { it.packet }
        check(resp.code < 0x100) { "${printer.name} refused the job (${resp.status})" }
        "Sent to ${printer.name}" + (resp.getValue(Tag.jobAttributes, Types.jobId)?.let { " as job #$it" } ?: "")
    }
}
