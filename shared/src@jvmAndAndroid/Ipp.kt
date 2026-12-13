package com.fankrits.mateprint

import com.hp.jipp.encoding.Attribute
import com.hp.jipp.encoding.IppInputStream
import com.hp.jipp.encoding.IppOutputStream
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.KeywordOrName
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.Finishing
import com.hp.jipp.model.JobState
import com.hp.jipp.model.MediaCol
import com.hp.jipp.model.MediaSizeSupported
import com.hp.jipp.model.PrintQuality
import com.hp.jipp.model.Status
import com.hp.jipp.model.Types
import com.hp.jipp.pdl.ColorSpace
import com.hp.jipp.pdl.OutputSettings
import com.hp.jipp.pdl.RenderableDocument
import com.hp.jipp.pdl.RenderablePage
import com.hp.jipp.pdl.pwg.PwgSettings
import com.hp.jipp.pdl.pwg.PwgWriter
import com.hp.jipp.trans.IppClientTransport
import com.hp.jipp.trans.IppPacketData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val sizeInName = Regex("""_(\d+(?:\.\d+)?)x(\d+(?:\.\d+)?)(mm|in)$""")

/** "iso_a4_210x297mm" -> 210 x 297 mm. Null for names without a size (and for "custom_min_..." ranges). */
internal fun pwgSizeMm(name: String): Pair<Float, Float>? {
    if (name.startsWith("custom_")) return null
    val m = sizeInName.find(name) ?: return null
    val k = if (m.groupValues[3] == "in") 25.4f else 1f
    val w = m.groupValues[1].toFloat() * k
    val h = m.groupValues[2].toFloat() * k
    return if (w.isFinite() && h.isFinite() && w > 0f && h > 0f) w to h else null // a name like x_999…9x10mm must not become a paper size
}

/** "iso_a4_210x297mm" -> "A4", "na_index-4x6_4x6in" -> "Index 4x6", "jis_b5_182x257mm" -> "B5 (JIS)". */
internal fun paperTitle(name: String): String {
    val parts = name.split('_')
    val word = parts.getOrNull(1) ?: return name
    val title = if (word.length <= 3) word.uppercase() else word.replace('-', ' ').replaceFirstChar { it.uppercase() }
    return if (parts[0] == "jis") "$title (JIS)" else title
}

/** Real printers list a few dozen sizes; a reply with thousands is not one, and sorting them out is quadratic. */
private const val MAX_MEDIA = 500

/** Every size the printer lists, with its own name for each. Sizes this app already knows keep their names; others are named after the printer's. */
internal fun matchPapers(media: List<String>): Map<PaperSize, String> {
    val out = LinkedHashMap<PaperSize, String>()
    for (name in media.take(MAX_MEDIA)) {
        val (a, b) = pwgSizeMm(name) ?: continue
        val w = min(a, b)
        val h = max(a, b)
        fun same(p: PaperSize) = abs(p.widthMm - w) < 1.5f && abs(p.heightMm - h) < 1.5f
        if (out.keys.any(::same)) continue
        out[Papers.all.firstOrNull(::same) ?: PaperSize(paperTitle(name), w, h)] = name
    }
    return out
}

/** A printer's reply is a few kilobytes of attributes; this is far more than any real one. */
private const val MAX_REPLY_BYTES = 4_000_000

/** Stops reading, with an [IOException], once [left] bytes have gone by, so a reply that never ends can't fill the memory. */
private class CappedInput(source: InputStream, private var left: Int) : FilterInputStream(source) {
    private fun take(n: Int) {
        left -= n
        if (left < 0) throw IOException(tr("its reply was too long"))
    }

    override fun read(): Int = super.read().also { if (it >= 0) take(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, left + 1)).also { if (it > 0) take(it) }
}

/** The printer answered the HTTP request, but not with 200: [code] is the status. */
class IppHttpException(val code: Int, message: String) : IOException(message)

/** IPP is HTTP POST of application/ipp. jipp only encodes the packets, so the HTTP part is the JDK's. */
object HttpIpp : IppClientTransport {
    override fun sendData(uri: URI, request: IppPacketData): IppPacketData =
        IppPacketData(send(uri, request.packet) { out -> request.data?.copyTo(out) })

    /** Posts [packet], then whatever [body] writes, straight onto the wire, so a long job never has to fit in memory. */
    fun send(uri: URI, packet: IppPacket, onConnection: (HttpURLConnection) -> Unit = {}, body: (OutputStream) -> Unit = {}): IppPacket {
        val url = URI("http", null, uri.host, if (uri.port > 0) uri.port else 631, uri.path, null, null).toURL()
        val c = url.openConnection() as HttpURLConnection
        onConnection(c)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.instanceFollowRedirects = false // a printer answers for itself; being sent on to another host is never right
            c.connectTimeout = 5_000
            c.readTimeout = 60_000 // a printer can sit on a big raster for a while before answering
            c.setRequestProperty("Content-Type", "application/ipp")
            c.setChunkedStreamingMode(64 * 1024)
            c.outputStream.use { out -> IppOutputStream(out).apply { write(packet); flush() }; body(out) }
            when (c.responseCode) {
                200 -> Unit
                401, 403 -> throw IppHttpException(c.responseCode, tr("The printer wants an administrator sign-in for this"))
                else -> throw IppHttpException(c.responseCode, tr("Printer answered HTTP %s", c.responseCode))
            }
            try {
                return c.inputStream.use { IppInputStream(CappedInput(it, MAX_REPLY_BYTES)).readPacket() }
            } catch (e: IOException) {
                throw e
            } catch (e: RuntimeException) {
                throw IOException(tr("its reply was unreadable"), e) // jipp trusts the lengths in the packet; a hostile one makes it throw anything
            }
        } finally {
            c.disconnect()
        }
    }
}

/** "custom_min_3x5in" and "custom_max_8.5x14in" -> the sizes in between; for printers that give names but no media-size-supported. */
internal fun customRangeFromNames(names: List<String>): SizeRange? {
    fun size(kind: String) = names.firstOrNull { it.startsWith("custom_${kind}_") }?.let { pwgSizeMm(it.replaceFirst("custom_${kind}_", "x_")) }
    val (minW, minH) = size("min") ?: return null
    val (maxW, maxH) = size("max") ?: return null
    return SizeRange(minW, minH, maxW, maxH)
}

/** media-size-supported lists ranges (in 1/100 mm) for the sizes a printer will make up; null when it has none. */
private fun customRangeFromSizes(sizes: List<MediaSizeSupported>): SizeRange? {
    val ranged = sizes.mapNotNull { s -> s.xDimension?.let { x -> s.yDimension?.let { y -> x to y } } }.filter { (x, y) -> !x.simpleInt || !y.simpleInt }
    if (ranged.isEmpty()) return null
    fun mm(v: Int) = v / 100f
    return SizeRange(
        mm(ranged.minOf { it.first.start }), mm(ranged.minOf { it.second.start }),
        mm(ranged.maxOf { it.first.endInclusive }), mm(ranged.maxOf { it.second.endInclusive }),
    )
}

/**
 * The first value of [type] in the [group] of attributes, or null. jipp's own `IppPacket.getValue` throws "Empty list doesn't contain
 * element at index 0" for an attribute the printer sent as no-value, unknown or unsupported (Brother printers do), so it isn't used.
 */
internal fun <T : Any> IppPacket.firstValue(group: Tag, type: com.hp.jipp.encoding.AttributeType<T>): T? =
    attributeGroups.firstOrNull { it.tag == group }?.getValue(type)

internal fun readProbe(resp: IppPacket, address: String): Probe {
    val g = Tag.printerAttributes
    val mediaNames = resp.getValues(g, Types.mediaSupported).map { it.asString() }
    val media = matchPapers(mediaNames)
    val sides = resp.getValues(g, Types.sidesSupported)
    val formats = resp.getValues(g, Types.documentFormatSupported).toSet()
    // What we send is PWG-Raster whenever it's accepted, so the resolutions that count are the ones it lists for raster.
    val rasterDpi = if ("image/pwg-raster" in formats) resp.getValues(g, Types.pwgRasterDocumentResolutionSupported).map { it.crossFeedResolution }.filter { it > 0 } else emptyList()
    val dpi = rasterDpi.ifEmpty { resp.getValues(g, Types.printerResolutionSupported).map { it.crossFeedResolution }.filter { it > 0 } }.distinct().sorted()
    val colorModes = resp.getValues(g, Types.printColorModeSupported)
    // Margins come per side, in 1/100 mm, across all the sizes: a 0 somewhere means edge-to-edge is possible, the smallest other value is the plain unprintable edge.
    val margins = listOf(Types.mediaBottomMarginSupported, Types.mediaTopMarginSupported, Types.mediaLeftMarginSupported, Types.mediaRightMarginSupported)
        .map { resp.getValues(g, it) }.filter { it.isNotEmpty() }
    // Types, trays and made-up sizes all travel in media-col, so a printer that doesn't list its members is offered none of them.
    val col = resp.getValues(g, Types.mediaColSupported)
    val range = if ("media-size" in col) customRangeFromSizes(resp.getValues(g, Types.mediaSizeSupported)) ?: customRangeFromNames(mediaNames) else null
    val handling = resp.getValues(g, Types.multipleDocumentHandlingSupported)
    val finishings = resp.getValues(g, Types.finishingsSupported).map { it.code }.filter { it != Finishing.none.code }.distinct()
    val long = "two-sided-long-edge" in sides
    val short = "two-sided-short-edge" in sides
    val caps = PrinterCapabilities(
        thermal = false,
        color = resp.firstValue(g, Types.colorSupported) ?: ("color" in colorModes),
        duplex = long || short,
        longEdge = long || !short,
        shortEdge = short,
        borderless = margins.isNotEmpty() && margins.all { 0 in it },
        minMarginMm = (margins.maxOfOrNull { m -> m.filter { it > 0 }.minOrNull() ?: 0 } ?: 0) / 100f,
        customMedia = range != null,
        customRange = range,
        paper = media.keys.toList().ifEmpty { listOf(Papers.A4) },
        dpi = dpi.ifEmpty { listOf(300) },
        maxCopies = (resp.firstValue(g, Types.copiesSupported)?.last ?: 99).coerceIn(1, 99),
        qualities = Quality.entries.filter { q -> resp.getValues(g, Types.printQualitySupported).any { it.code == q.ipp } },
        mediaTypes = if ("media-type" in col) resp.getValues(g, Types.mediaTypeSupported).map { it.asString() }.filter { it != "auto" } else emptyList(),
        trays = if ("media-source" in col) resp.getValues(g, Types.mediaSourceSupported).map { it.asString() }.filter { it != "auto" } else emptyList(),
        collate = "separate-documents-collated-copies" in handling && "separate-documents-uncollated-copies" in handling,
        finishings = finishings,
    )
    // "Brother DCP-L3560CDW series" says more than the device's own name ("BRW…").
    val name = resp.firstValue(g, Types.printerMakeAndModel)?.asString() ?: resp.firstValue(g, Types.printerName)?.asString() ?: address
    val maxPin = (resp.firstValue(g, Types.jobPasswordSupported) ?: 0).coerceAtLeast(0)
    val encryptions = resp.getValues(g, Types.jobPasswordEncryptionSupported).map { it.asString() }
    val extras = IppExtras(
        media, formats, resp.firstValue(g, Types.pwgRasterDocumentSheetBack) ?: "normal", colorModes.toSet(),
        operations = resp.getValues(g, Types.operationsSupported).map { it.name.lowercase() }.toSet(),
        ippVersions = resp.getValues(g, Types.ippVersionsSupported),
        info = resp.firstValue(g, Types.printerInfo)?.value?.takeIf { it.isNotBlank() },
        location = resp.firstValue(g, Types.printerLocation)?.value?.takeIf { it.isNotBlank() },
        geoLocation = resp.firstValue(g, Types.printerGeoLocation)?.toString(),
        moreInfo = resp.firstValue(g, Types.printerMoreInfo)?.toString(),
        finishings = finishings,
        mediaReady = resp.getValues(g, Types.mediaReady).map { it.asString() }.toSet(),
        // Only "none" is ever sent as the encryption (see jobAttributes), so a printer that wants a hash isn't offered a PIN: it would hold the job behind a PIN nobody can type.
        pinSupported = maxPin > 0 && ("none" in encryptions || encryptions.isEmpty()),
        identify = resp.getValues(g, Types.identifyActionsSupported).isNotEmpty(),
        pinMaxLength = maxPin,
    )
    return Probe(name, caps, extras)
}

/**
 * The paper for a job: a plain `media` name when the printer has one for the size and no type or tray was picked, otherwise a
 * `media-col` that names the size (or gives its dimensions, for a size the printer makes up) and carries the type and tray.
 */
private fun mediaOf(printer: Printer, e: PrintJobConfig): Attribute<*>? {
    val name = printer.ipp?.media?.get(e.paper)
    if (name != null && e.mediaType == null && e.tray == null) return Types.media.of(name)
    if (name == null && !printer.caps.customMedia) return null
    fun hundredths(mm: Float) = (mm * 100).roundToInt()
    return Types.mediaCol.of(
        MediaCol(
            mediaSizeName = name?.let { KeywordOrName(it) },
            mediaSize = if (name == null) MediaCol.MediaSize(hundredths(min(e.paper.widthMm, e.paper.heightMm)), hundredths(max(e.paper.widthMm, e.paper.heightMm))) else null,
            mediaType = e.mediaType?.let { KeywordOrName(it) },
            mediaSource = e.tray?.let { KeywordOrName(it) },
        ),
    )
}

/** Job-template attributes shared by Print-Job, Create-Job and Validate-Job. */
internal fun jobAttributes(printer: Printer, e: PrintJobConfig, ipp: IppExtras, pin: String? = null): List<Attribute<*>> {
    val sides = if (!e.duplex) "one-sided" else if (e.shortEdge) "two-sided-short-edge" else "two-sided-long-edge"
    val cleanPin = pin?.takeIf { ipp.pinSupported && it.isNotEmpty() }?.let {
        if (ipp.pinMaxLength > 0) it.take(ipp.pinMaxLength) else it
    }
    return listOfNotNull(
        Types.copies.of(e.copies),
        Types.sides.of(sides),
        (if (e.color) "color" else "monochrome").takeIf { ipp.colorModes.isEmpty() || it in ipp.colorModes }?.let { Types.printColorMode.of(it) },
        Types.printScaling.of("none"), // already laid out to the sheet; the printer must not rescale
        mediaOf(printer, e),
        e.quality?.let { q -> PrintQuality.all[q.ipp]?.let { Types.printQuality.of(it) } },
        if (printer.caps.collate && e.copies > 1) {
            Types.multipleDocumentHandling.of(if (e.collate) "separate-documents-collated-copies" else "separate-documents-uncollated-copies")
        } else null,
        e.finishing?.takeIf { it in ipp.finishings }?.let { Types.finishings.of(Finishing.all[it] ?: Finishing(it, "option-$it")) },
        cleanPin?.let { Types.jobPassword.of(it.encodeToByteArray()) },
        cleanPin?.let { Types.jobPasswordEncryption.of("none") }, // the PIN above is the plain text; naming a hash here would make the printer compare the wrong thing
    )
}

/** What a job-state-reasons keyword means to a person: "media-empty-error" -> tr("it is out of paper"). Unknown ones are shown as they are. */
internal fun reasonText(keyword: String): String = when (keyword.removeSuffix("-error").removeSuffix("-warning").removeSuffix("-report")) {
    "media-empty", "media-needed" -> tr("it is out of paper")
    "media-jam" -> tr("paper is jammed")
    "toner-empty", "marker-supply-empty" -> tr("it is out of toner or ink")
    "toner-low", "marker-supply-low" -> tr("toner or ink is low")
    "cover-open", "door-open", "interlock-open" -> tr("a cover is open")
    "document-format-error", "document-unprintable", "document-format-not-supported" -> tr("it couldn't read what was sent")
    "job-password-wait" -> tr("it is waiting for the PIN to be typed on the printer")
    "offline" -> tr("it is offline")
    "paused" -> tr("it is paused")
    "shutdown" -> tr("it is turned off")
    "spool-area-full" -> tr("its memory is full")
    "input-tray-missing" -> tr("a paper tray is missing")
    "output-area-full" -> tr("the output tray is full")
    "marker-waste-full" -> tr("the waste toner box is full")
    "none" -> ""
    else -> keyword
}

/** Reasons worth telling someone, in words, without the "none" every idle printer reports. */
private fun reasons(keywords: List<String>) = keywords.map(::reasonText).filter { it.isNotEmpty() }.distinct().joinToString(", ")

class IppLink(
    /** How often to ask the printer about the job, and for how long, after sending it. */
    private val pollMs: Long = 1_000,
    private val waitMs: Long = 20_000,
) : PrinterLink {

    /** Runs [block] off the main thread and turns network failures into something a person can act on. */
    private suspend fun <T> network(address: String, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: IppHttpException) {
            // 401/403 already say what to do; any other status means something answered, so "is it on?" would point the wrong way.
            throw IllegalStateException(if (e.code == 401 || e.code == 403) e.message else tr("%s answered with an error (HTTP %s). Check the address, or try again in a moment.", address, e.code), e)
        } catch (e: UnknownHostException) {
            throw IllegalStateException(tr("Couldn't find %s on this network. Check the name, or use the printer's IP address.", address), e)
        } catch (e: SocketTimeoutException) {
            throw IllegalStateException(tr("%s didn't answer in time. Is the printer on, and on the same network?", address), e)
        } catch (e: IOException) {
            throw IllegalStateException(tr("Couldn't reach %s (%s). Is the printer on, and on the same network?", address, e.message ?: e.javaClass.simpleName), e)
        }
    }

    private fun cancelQuietly(uri: URI, id: Int) {
        try {
            HttpIpp.send(uri, IppPacket.cancelJob(uri, id).build())
        } catch (_: Throwable) {
        }
    }

    private suspend fun sendHttp(uri: URI, packet: IppPacket, body: (OutputStream) -> Unit = {}): IppPacket =
        suspendCancellableCoroutine { cont ->
            val conn = AtomicReference<HttpURLConnection?>()
            cont.invokeOnCancellation { conn.get()?.disconnect() }
            Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                if (cont.isCancelled) return@dispatch
                try {
                    val resp = HttpIpp.send(
                        uri,
                        packet,
                        onConnection = { c ->
                            conn.set(c)
                            if (cont.isCancelled) c.disconnect()
                        },
                        body = body,
                    )
                    if (cont.isActive) cont.resume(resp)
                } catch (t: Throwable) {
                    if (cont.isActive) cont.resumeWithException(t)
                }
            }
        }

    private suspend fun sendDocument(
        uri: URI,
        printerName: String,
        packet: IppPacket,
        cancelId: Int?,
        pdf: ByteArray?,
        pages: RenderableDocument,
        space: ColorSpace,
        sides: String,
        sheetBack: String,
    ): IppPacket {
        var sending = false
        try {
            return sendHttp(uri, packet) { out ->
                sending = true
                if (pdf != null) out.write(pdf)
                else {
                    // PwgWriter closes what it writes to; the request must stay open until its last byte, so hand it a stream that won't.
                    val keepOpen = object : FilterOutputStream(out) { override fun close() = flush() }
                    PwgWriter(keepOpen, PwgSettings(OutputSettings(space, sides), sheetBack)).use { it.write(pages) }
                }
            }
        } catch (ex: CancellationException) {
            cancelId?.let { cancelQuietly(uri, it) }
            throw ex
        } catch (ex: IOException) {
            cancelId?.let { cancelQuietly(uri, it) }
            if (!sending) throw ex
            throw IllegalStateException(
                tr("The connection to %s dropped while sending the pages. Check the printer for a paper or toner message, then try again.", printerName), ex,
            )
        } catch (ex: Throwable) {
            cancelId?.let { cancelQuietly(uri, it) }
            throw ex
        }
    }

    override suspend fun discover(): List<Found> = discoverIpp()

    override fun canonical(address: String) = normalizeAddress(address)

    /**
     * Watches the job for a few seconds so a printer that takes the job and then drops it (wrong paper, a jam, data it can't read)
     * is reported instead of "Sent". Returns text to add to the "Sent to" message; throws if the printer gave the job up.
     * A printer that doesn't report a job state is believed.
     */
    private fun followJob(uri: URI, name: String, id: Int?, first: JobState?, firstReasons: List<String>): String {
        var state = first ?: return ""
        var why = firstReasons
        val deadline = System.currentTimeMillis() + waitMs
        while (state == JobState.pending || state == JobState.processing) {
            if (id == null || System.currentTimeMillis() >= deadline) return tr(" (still printing)")
            Thread.sleep(pollMs)
            val r = HttpIpp.send(uri, IppPacket.getJobAttributes(uri, id, Types.jobState, Types.jobStateReasons).build())
            state = r.firstValue(Tag.jobAttributes, Types.jobState) ?: return ""
            why = r.getValues(Tag.jobAttributes, Types.jobStateReasons)
        }
        val detail = reasons(why)
        return when (state) {
            JobState.aborted, JobState.canceled -> throw IllegalStateException(if (detail.isEmpty()) tr("%s stopped the job.", name) else tr("%s stopped the job: %s.", name, detail))
            JobState.processingStopped, JobState.pendingHeld -> if (detail.isEmpty()) tr(" — but it is waiting.") else tr(" — but it is waiting: %s.", detail)
            JobState.completed -> if (id != null) jobCountsSummary(uri, id) else ""
            else -> ""
        }
    }

    private fun jobCountsSummary(uri: URI, id: Int): String {
        val resp = runCatching {
            HttpIpp.send(uri, IppPacket.getJobAttributes(uri, id, Types.jobImpressionsCompleted, Types.jobMediaSheetsCompleted, Types.copiesActual).build())
        }.getOrNull()?.takeIf { it.code < 0x100 } ?: return ""
        val pages = resp.firstValue(Tag.jobAttributes, Types.jobImpressionsCompleted)?.takeIf { it > 0 }
        val sheets = resp.firstValue(Tag.jobAttributes, Types.jobMediaSheetsCompleted)?.takeIf { it > 0 }
        val copies = resp.getValues(Tag.jobAttributes, Types.copiesActual).firstOrNull()?.takeIf { it > 1 }
        if (pages == null && sheets == null && copies == null) return ""
        return buildString {
            append(tr(" — printed"))
            if (pages != null) append(" ").append(pagesText(pages))
            if (sheets != null) append(" ").append(tr("on %s", if (sheets == 1) tr("%s sheet", sheets) else tr("%s sheets", sheets)))
            if (copies != null) append(if (pages == null && sheets == null) " ${tr("%s copies", copies)}" else " (${tr("%s copies", copies)})")
        }
    }

    override suspend fun probe(address: String): Probe = network(address) {
        val uri = ippUri(address)
        // Whatever answers on this address gets 10 s, not a print job's minute: the person is looking at a dialog.
        val resp = HttpIpp.send(uri, IppPacket.getPrinterAttributes(uri).build(), onConnection = { it.readTimeout = 10_000 })
        check(resp.code < 0x100) { tr("Printer refused the request (%s)", resp.status) }
        readProbe(resp, address)
    }

    override suspend fun status(printer: Printer): PrinterStatus = network(printer.address) {
        val uri = ippUri(printer.address)
        val resp = HttpIpp.send(uri, IppPacket.getPrinterAttributes(uri, statusAttributes).build())
        check(resp.code < 0x100) { tr("%s refused the request (%s)", printer.title, resp.status) }
        readStatus(resp)
    }

    override suspend fun jobs(printer: Printer): List<QueueJob> = network(printer.address) {
        val uri = ippUri(printer.address)
        val packet = IppPacket.getJobs(
            uri,
            Types.jobId, Types.jobName, Types.jobState, Types.jobStateReasons,
            Types.jobOriginatingUserName, Types.jobImpressionsCompleted, Types.jobMediaSheetsCompleted,
        ).putOperationAttributes(Types.whichJobs.of("not-completed")).build()
        val resp = HttpIpp.send(uri, packet)
        check(resp.code < 0x100) { tr("%s refused the request (%s)", printer.title, resp.status) }
        readJobs(resp)
    }

    override suspend fun control(printer: Printer, action: Control, jobId: Int?): String = network(printer.address) {
        val ipp = checkNotNull(printer.ipp) { tr("%s isn't an IPP printer.", printer.title) }
        check(action.operation in ipp.operations) { tr("%s doesn't offer \"%s\".", printer.title, action.label) }
        val uri = ippUri(printer.address)
        val resp = HttpIpp.send(uri, controlPacket(uri, action, jobId))
        check(resp.code < 0x100) {
            if (resp.status in listOf(Status.clientErrorNotAuthorized, Status.clientErrorNotAuthenticated, Status.clientErrorForbidden)) {
                tr("%s needs an administrator to do that.", printer.title)
            } else {
                tr("%s refused: %s", printer.title, resp.status)
            }
        }
        when (action) {
            Control.CancelJob -> tr("Canceled job #%s", jobId)
            Control.HoldJob -> tr("Held job #%s", jobId)
            Control.ReleaseJob -> tr("Released job #%s", jobId)
            Control.Identify -> tr("Sent find signal to %s", printer.title)
            Control.Pause -> tr("Paused %s", printer.title)
            Control.Resume -> tr("Resumed %s", printer.title)
            Control.PurgeJobs -> tr("Cleared the queue on %s", printer.title)
        }
    }

    override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig, pin: String?): String = network(printer.address) {
        val ipp = checkNotNull(printer.ipp) { tr("%s isn't an IPP printer.", printer.title) }
        // PWG-Raster streams one sheet at a time, so it comes first. A printer that only takes PDF gets the same sheets as a PDF.
        // ponytail: printers that take only Apple Raster (URF) or JPEG would need another encoder.
        val raster = "image/pwg-raster" in ipp.formats
        check(raster || "application/pdf" in ipp.formats) { tr("%s accepts neither PWG-Raster nor PDF (it takes %s).", printer.title, ipp.formats.joinToString()) }

        val job = planJob(cfg, printer.caps, doc)
        val e = job.cfg
        val uri = ippUri(printer.address)
        val format = if (raster) "image/pwg-raster" else "application/pdf"
        val attrs = jobAttributes(printer, e, ipp, pin)
        if ("validate-job" in ipp.operations) {
            val v = sendHttp(
                uri,
                IppPacket.validateJob(uri)
                    .putOperationAttributes(Types.requestingUserName.of("MatePrint"), Types.documentFormat.of(format))
                    .putJobAttributes(attrs)
                    .build(),
            )
            if (v.code >= 0x100) {
                val bad = v.attributeGroups.filter { it.tag == Tag.unsupportedAttributes }.flatMap { g -> g.map { it.name } }
                error(if (bad.isEmpty()) tr("%s won't take these settings (%s).", printer.title, v.status) else tr("%s won't take these settings: %s.", printer.title, bad.joinToString()))
            }
        }
        val space = if (e.color) ColorSpace.Rgb else ColorSpace.Grayscale
        // Paper is fed upright, so a landscape sheet goes out turned a quarter: the raster must match the media, not the reading direction.
        val turned = e.orientation == Orientation.Landscape
        val pages = object : RenderableDocument() {
            override val dpi = e.dpi

            // Each sheet is built only when jipp reaches it, so memory holds one sheet's pages rather than the whole document.
            override fun iterator() = (0 until job.sheets).asSequence().map { s ->
                val sheet = runBlocking { job.sheetRaster(s, e.dpi, turned) }
                object : RenderablePage(sheet.width, sheet.height) {
                    override fun render(yOffset: Int, swathHeight: Int, colorSpace: ColorSpace, byteArray: ByteArray) =
                        sheet.fill(yOffset, swathHeight, colorSpace == ColorSpace.Grayscale, byteArray)
                } as RenderablePage
            }.iterator()
        }
        val sides = if (!e.duplex) "one-sided" else if (e.shortEdge) "two-sided-short-edge" else "two-sided-long-edge"
        // Built before connecting, so a problem with the pages shows up as itself and not as a dropped connection.
        val pdf = if (raster) null else renderPdf(job, min(e.dpi, SOURCE_DPI)) ?: error(tr("Sending PDFs isn't available on this platform yet."))
        val twoStep = "create-job" in ipp.operations && "send-document" in ipp.operations
        var createdId: Int? = null
        val resp = if (twoStep) {
            val created = HttpIpp.send(
                uri,
                IppPacket.createJob(uri)
                    .putOperationAttributes(Types.requestingUserName.of("MatePrint"), Types.jobName.of(job.doc.name))
                    .putJobAttributes(attrs)
                    .build(),
            )
            check(created.code < 0x100) { tr("%s refused the job (%s)", printer.title, created.status) }
            val id = created.firstValue(Tag.jobAttributes, Types.jobId) ?: error(tr("%s refused the job.", printer.title))
            createdId = id
            val docPacket = IppPacket.sendDocument(uri, id)
                .putOperationAttributes(
                    Types.requestingUserName.of("MatePrint"),
                    Types.documentFormat.of(format),
                    Types.lastDocument.of(true),
                )
                .build()
            sendDocument(uri, printer.name, docPacket, id, pdf, pages, space, sides, ipp.sheetBack)
        } else {
            val request = IppPacket.printJob(uri)
                .putOperationAttributes(
                    Types.requestingUserName.of("MatePrint"), // deliberately not the person's name
                    Types.jobName.of(job.doc.name),
                    Types.documentFormat.of(format),
                )
                .putJobAttributes(attrs)
                .build()
            sendDocument(uri, printer.name, request, null, pdf, pages, space, sides, ipp.sheetBack)
        }
        check(resp.code < 0x100) {
            createdId?.let { cancelQuietly(uri, it) }
            tr("%s refused the job (%s)", printer.title, resp.status)
        }
        val id = createdId ?: resp.firstValue(Tag.jobAttributes, Types.jobId)
        val sent = if (id != null) tr("Sent to %s as job #%s", printer.title, id) else tr("Sent to %s", printer.title)
        sent + followJob(uri, printer.name, id, resp.firstValue(Tag.jobAttributes, Types.jobState), resp.getValues(Tag.jobAttributes, Types.jobStateReasons))
    }
}
