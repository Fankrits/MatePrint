package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking

/** What the built-in "Save as PDF" destination can do: everything the app can lay out, so no setting is held back. */
val PdfCaps = PrinterCapabilities(
    thermal = false, color = true, duplex = false, borderless = true, customMedia = true,
    paper = Papers.all, dpi = listOf(150, 300), file = true, maxCopies = 1,
)

/** The device's print dialog gets a finished PDF, so like a file it takes every layout setting; copies and sides are the dialog's. */
val SystemCaps = PdfCaps.copy(file = false, dialog = true)

/** Listed wherever the platform has a dialog (see [platformSystemPrint]): the way to any printer the device itself knows. */
val SystemPrinter = Printer("system", mark("System print dialog"), Transport.File, mark("Choose the printer in your device's print dialog"), Protocol.System, SystemCaps)

/** "Save as PDF" is a printer like any other (pick it, set it up, watch the preview) whose button says Export. Always listed, never stored. */
val PdfPrinter = Printer("pdf", mark("Save as PDF"), Transport.File, mark("Saves a PDF file"), Protocol.Pdf, PdfCaps)

/** [job] as a PDF, one page per sheet, or null where PDFs can't be written. Blocks while the pages render: call it off the main thread. */
fun renderPdf(job: Job, dpi: Int): ByteArray? =
    writePdf(job.sheets, job.doc.name, job.cfg.color) { sheet -> runBlocking { job.sheetRaster(sheet, dpi) } }
