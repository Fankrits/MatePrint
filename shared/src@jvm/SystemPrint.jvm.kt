package com.fankrits.mateprint

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.pdfbox.Loader
import org.apache.pdfbox.printing.PDFPageable
import java.awt.print.PrinterJob

actual fun platformSystemPrint(): SystemPrint? = SystemPrint { job, pdf -> withContext(Dispatchers.IO) { printWithDialog(job.doc.name, pdf) } }

/** The operating system's own dialog (it lists every printer installed on this computer), then the PDF's pages as they are. */
internal fun printWithDialog(name: String, pdf: ByteArray, job: PrinterJob = PrinterJob.getPrinterJob()): String =
    Loader.loadPDF(pdf).use { doc ->
        job.jobName = name
        job.setPageable(PDFPageable(doc))
        if (!job.printDialog()) tr("Cancelled") else { job.print(); job.printService?.name?.let { tr("Sent to %s", it) } ?: tr("Sent to the printer") }
    }
