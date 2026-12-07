package com.fankrits.mateprint

import com.hp.jipp.encoding.Attribute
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
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal fun encode(p: IppPacket) = ByteArrayOutputStream().also { IppOutputStream(it).apply { write(p); flush() } }.toByteArray()

/** An IPP printer on localhost, speaking real HTTP, that keeps whatever job it is sent. */
internal class FakeIppPrinter(
    private val formats: List<String> = listOf("image/pwg-raster", "image/jpeg"),
    /** What the printer says about the job it just took, then each time it is asked: the last one repeats. */
    private val states: List<Pair<JobState, List<String>>> = emptyList(),
    /** More printer attributes to answer Get-Printer-Attributes with (state, supplies, finishings, ...). */
    private val extra: List<Attribute<*>> = emptyList(),
    /** What Get-Jobs answers with: one group per job. */
    private val jobs: List<List<Attribute<*>>> = emptyList(),
    /** The status to answer these operations with instead of success, e.g. forbidden for Pause-Printer. */
    private val reject: Map<Operation, Status> = emptyMap(),
    /** Hold Send-Document open until [close] is called, so a test can cancel while uploading. */
    private val hold: Boolean = false,
    /** Unsupported attributes to include when rejecting Validate-Job. */
    private val unsupported: List<Attribute<*>> = emptyList(),
) : AutoCloseable {
    var asked = 0
    var job: IppPacket? = null
    var body = ByteArray(0)
    val seen: MutableList<IppPacket> = Collections.synchronizedList(mutableListOf())
    private val holding = CountDownLatch(1)
    private val release = CountDownLatch(1)
    private val pool = Executors.newCachedThreadPool()

    fun waitUntilHolding() { check(holding.await(5, TimeUnit.SECONDS)) { "Send-Document was not held" } }

    private fun jobResponse(requestId: Int): IppPacket {
        val first = states.firstOrNull()
        return IppPacket(
            Status.successfulOk, requestId,
            groupOf(Tag.jobAttributes, listOfNotNull(Types.jobId.of(7), first?.let { Types.jobState.of(it.first) }, first?.let { Types.jobStateReasons.of(it.second.ifEmpty { listOf("none") }) })),
        )
    }

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/ipp/print") { ex ->
            val all = ex.requestBody.readBytes()
            val req = IppInputStream(ByteArrayInputStream(all)).readPacket()
            seen += req
            // IppPacket.read buffers ahead, so the stream position can't say where the document starts; the packet's own length can.
            val packetLength = encode(req).size
            val resp = reject[req.operation]?.let { s ->
                if (req.operation == Operation.validateJob && unsupported.isNotEmpty()) {
                    IppPacket(s, req.requestId, groupOf(Tag.unsupportedAttributes, unsupported))
                } else {
                    IppPacket(s, req.requestId)
                }
            } ?: when (req.operation) {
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
                        *extra.toTypedArray(),
                    ),
                )
                Operation.printJob -> {
                    job = req
                    body = all.copyOfRange(packetLength, all.size)
                    jobResponse(req.requestId)
                }
                Operation.createJob -> {
                    job = req
                    IppPacket(Status.successfulOk, req.requestId, groupOf(Tag.jobAttributes, Types.jobId.of(7)))
                }
                Operation.sendDocument -> {
                    body = all.copyOfRange(packetLength, all.size)
                    if (hold) {
                        holding.countDown()
                        release.await()
                    }
                    jobResponse(req.requestId)
                }
                Operation.getJobAttributes -> {
                    val (state, why) = states[minOf(++asked, states.lastIndex)]
                    IppPacket(Status.successfulOk, req.requestId, groupOf(Tag.jobAttributes, Types.jobState.of(state), Types.jobStateReasons.of(why.ifEmpty { listOf("none") })))
                }
                Operation.getJobs -> IppPacket(Status.successfulOk, req.requestId, *jobs.map { groupOf(Tag.jobAttributes, it) }.toTypedArray())
                Operation.cancelJob, Operation.holdJob, Operation.releaseJob, Operation.pausePrinter, Operation.resumePrinter,
                Operation.purgeJobs, Operation.identifyPrinter, Operation.validateJob -> IppPacket(Status.successfulOk, req.requestId)
                else -> IppPacket(Status.serverErrorOperationNotSupported, req.requestId)
            }
            val out = encode(resp)
            try {
                ex.responseHeaders.add("Content-Type", "application/ipp")
                ex.sendResponseHeaders(200, out.size.toLong())
                ex.responseBody.use { it.write(out) }
            } catch (_: IOException) {
            }
        }
        start()
    }

    val address get() = "127.0.0.1:${server.address.port}"
    override fun close() {
        release.countDown()
        server.stop(0)
        pool.shutdownNow()
    }
}
