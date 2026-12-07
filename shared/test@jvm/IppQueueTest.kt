package com.fankrits.mateprint

import com.hp.jipp.encoding.AttributeGroup.Companion.groupOf
import com.hp.jipp.encoding.IppInputStream
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.JobState
import com.hp.jipp.model.Operation
import com.hp.jipp.model.Status
import com.hp.jipp.model.Types
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IppQueueTest {
    @Test
    fun `jobs are read with their state and page count`() {
        val resp = IppPacket(
            Status.successfulOk, 1,
            groupOf(
                Tag.jobAttributes,
                Types.jobId.of(7),
                Types.jobName.of("Holiday.pdf"),
                Types.jobOriginatingUserName.of("alex"),
                Types.jobState.of(JobState.processing),
                Types.jobStateReasons.of("none"),
                Types.jobImpressionsCompleted.of(2),
            ),
            groupOf(
                Tag.jobAttributes,
                Types.jobId.of(8),
                Types.jobName.of("Tickets.pdf"),
                Types.jobState.of(JobState.pendingHeld),
                Types.jobStateReasons.of("job-password-wait"),
            ),
            groupOf(
                Tag.jobAttributes,
                Types.jobId.of(9),
                Types.jobName.of(""),
                Types.jobState.of(JobState.completed),
                Types.jobMediaSheetsCompleted.of(4),
            ),
        )
        val jobs = readJobs(resp)
        assertEquals(listOf(7, 8, 9), jobs.map { it.id })
        assertEquals("Holiday.pdf", jobs[0].name)
        assertEquals("alex", jobs[0].owner)
        assertEquals(JobPhase.Processing, jobs[0].phase)
        assertEquals(2, jobs[0].pages)
        assertEquals(JobPhase.Held, jobs[1].phase)
        assertEquals(listOf("it is waiting for the PIN to be typed on the printer"), jobs[1].problems)
        assertEquals("Job #9", jobs[2].name)
        assertEquals(JobPhase.Completed, jobs[2].phase)
        assertEquals(4, jobs[2].pages)
    }

    @Test
    fun `jobs asks for not-completed jobs and parses the answer`() = runBlocking {
        FakeIppPrinter(
            jobs = listOf(
                listOf(
                    Types.jobId.of(12),
                    Types.jobName.of("Report.pdf"),
                    Types.jobState.of(JobState.pending),
                    Types.jobStateReasons.of("none"),
                ),
            ),
        ).use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val printer = Printer("p", "Fake", Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            val jobs = link.jobs(printer)
            assertEquals(1, jobs.size)
            assertEquals(12, jobs[0].id)
            assertEquals("Report.pdf", jobs[0].name)
            assertEquals(JobPhase.Pending, jobs[0].phase)
            val req = fake.seen.last()
            assertEquals(Operation.getJobs, req.operation)
            assertEquals("not-completed", req.getValue(Tag.operationAttributes, Types.whichJobs))
        }
    }

    @Test
    fun `cancelling a job sends Cancel-Job with its id and is refused without the operation`(): Unit = runBlocking {
        FakeIppPrinter(extra = listOf(Types.operationsSupported.of(Operation.cancelJob))).use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val printer = Printer("p", "Fake", Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            assertEquals("Canceled job #7", link.control(printer, Control.CancelJob, 7))
            assertEquals(Operation.cancelJob, fake.seen.last().operation)
            assertEquals(7, fake.seen.last().getValue(Tag.operationAttributes, Types.jobId))
            assertFailsWith<IllegalStateException> { link.control(printer, Control.Pause) }
        }
    }

    @Test
    fun `finished job reports pages and sheets the printer counted`() = runBlocking {
        var jobCalls = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/ipp/print") { ex ->
                val req = IppInputStream(ByteArrayInputStream(ex.requestBody.readBytes())).readPacket()
                val resp = when (req.operation) {
                    Operation.getPrinterAttributes -> IppPacket(
                        Status.successfulOk, req.requestId,
                        groupOf(
                            Tag.printerAttributes,
                            Types.printerMakeAndModel.of("Fake Counter"),
                            Types.documentFormatSupported.of("image/pwg-raster"),
                        ),
                    )
                    Operation.printJob -> IppPacket(
                        Status.successfulOk, req.requestId,
                        groupOf(Tag.jobAttributes, Types.jobId.of(7), Types.jobState.of(JobState.processing), Types.jobStateReasons.of("none")),
                    )
                    Operation.getJobAttributes -> {
                        jobCalls++
                        if (jobCalls == 1) {
                            IppPacket(
                                Status.successfulOk, req.requestId,
                                groupOf(Tag.jobAttributes, Types.jobState.of(JobState.completed), Types.jobStateReasons.of("job-completed-successfully")),
                            )
                        } else {
                            IppPacket(
                                Status.successfulOk, req.requestId,
                                groupOf(
                                    Tag.jobAttributes,
                                    Types.jobImpressionsCompleted.of(3),
                                    Types.jobMediaSheetsCompleted.of(2),
                                ),
                            )
                        }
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
        try {
            val addr = "127.0.0.1:${server.address.port}"
            val link = IppLink(pollMs = 5, waitMs = 500)
            val probe = link.probe(addr)
            val printer = Printer("p", probe.name, Transport.Wifi, addr, Protocol.Ipp, probe.caps, probe.ipp)
            val msg = link.print(printer, SampleDoc, PrintJobConfig(printerId = "p", color = false, dpi = 72))
            assertEquals("Sent to Fake Counter as job #7 — printed 3 pages on 2 sheets", msg)
            assertTrue(jobCalls >= 2)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `each control sends its own operation`(): Unit = runBlocking {
        val all = listOf(
            Types.operationsSupported.of(
                Operation.holdJob, Operation.releaseJob, Operation.pausePrinter,
                Operation.resumePrinter, Operation.purgeJobs, Operation.identifyPrinter,
            ),
        )
        FakeIppPrinter(extra = all).use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val p = Printer("p", "Fake", Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            link.control(p, Control.HoldJob, 7)
            link.control(p, Control.ReleaseJob, 7)
            link.control(p, Control.Pause)
            link.control(p, Control.Resume)
            link.control(p, Control.PurgeJobs)
            link.control(p, Control.Identify)
            assertEquals(
                listOf(
                    Operation.holdJob, Operation.releaseJob, Operation.pausePrinter,
                    Operation.resumePrinter, Operation.purgeJobs, Operation.identifyPrinter,
                ),
                fake.seen.map { it.operation }.takeLast(6),
            )
            assertEquals(7, fake.seen[fake.seen.size - 6].getValue(Tag.operationAttributes, Types.jobId))
            assertEquals(7, fake.seen[fake.seen.size - 5].getValue(Tag.operationAttributes, Types.jobId))
            assertEquals(listOf("sound", "flash"), fake.seen.last().getValues(Tag.operationAttributes, Types.identifyActions))
        }
    }

    @Test
    fun `a printer that wants an administrator says so`(): Unit = runBlocking {
        FakeIppPrinter(
            extra = listOf(Types.operationsSupported.of(Operation.pausePrinter, Operation.purgeJobs)),
            reject = mapOf(
                Operation.pausePrinter to Status.clientErrorNotAuthorized,
                Operation.purgeJobs to Status.clientErrorForbidden,
            ),
        ).use { fake ->
            val link = IppLink()
            val probe = link.probe(fake.address)
            val p = Printer("p", "Fake", Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
            val e1 = assertFailsWith<IllegalStateException> { link.control(p, Control.Pause) }
            assertEquals("Fake needs an administrator to do that.", e1.message)
            val e2 = assertFailsWith<IllegalStateException> { link.control(p, Control.PurgeJobs) }
            assertEquals("Fake needs an administrator to do that.", e2.message)
        }
    }
}
