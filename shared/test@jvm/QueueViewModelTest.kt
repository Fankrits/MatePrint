package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class QueueFakeLink(
    private val jobList: Result<List<QueueJob>> = Result.success(emptyList()),
    private val controlResult: Result<String> = Result.success("Canceled job #7"),
) : PrinterLink {
    override suspend fun probe(address: String) = error("unused")
    override suspend fun discover() = emptyList<Found>()
    override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig) = "sent"
    override suspend fun jobs(printer: Printer) = jobList.getOrThrow()
    override suspend fun control(printer: Printer, action: Control, jobId: Int?) = controlResult.getOrThrow()
}

class QueueViewModelTest {
    private val caps = DemoPrinters.first { it.id == "office" }.caps
    private val ippPrinter = Printer(
        "10.0.0.5", "Office", Transport.Wifi, "10.0.0.5", Protocol.Ipp, caps,
        IppExtras(emptyMap(), setOf("image/pwg-raster"), operations = setOf("get-jobs", "cancel-job")),
    )

    @Test
    fun `jobs returns success or failure result and control returns a readable sentence`() = runBlocking {
        val sample = listOf(QueueJob(7, "Doc.pdf", null, JobPhase.Processing, emptyList(), 2))
        val okVm = PrintViewModel(saved = null, link = QueueFakeLink(Result.success(sample), Result.success("Canceled job #7")), system = null)
        assertEquals(sample, okVm.jobs(ippPrinter).getOrThrow())
        assertEquals("Canceled job #7", okVm.control(ippPrinter, Control.CancelJob, 7))

        val errVm = PrintViewModel(
            saved = null,
            link = QueueFakeLink(Result.failure(IllegalStateException("Printer offline")), Result.failure(IllegalStateException("Refused"))),
            system = null,
        )
        val jobsRes = errVm.jobs(ippPrinter)
        assertTrue(jobsRes.isFailure)
        assertEquals("Printer offline", jobsRes.exceptionOrNull()?.message)
        assertEquals("Refused", errVm.control(ippPrinter, Control.CancelJob, 7))

        val noLinkVm = PrintViewModel(saved = null, link = null, system = null)
        assertTrue(noLinkVm.jobs(ippPrinter).isFailure)
        assertTrue(noLinkVm.control(ippPrinter, Control.CancelJob, 7).isNotBlank())
    }
}
