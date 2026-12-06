package com.fankrits.mateprint

/** What the built-in "Save as PDF" destination can do: everything the app can lay out, so no setting is held back. */
val PdfCaps = PrinterCapabilities(
    thermal = false, color = true, duplex = false, borderless = true, customMedia = true,
    paper = Papers.all, dpi = listOf(150, 300), file = true,
)

/** "Save as PDF" is a printer like any other (pick it, set it up, watch the preview) whose button says Export. Always listed, never stored. */
val PdfPrinter = Printer("pdf", "Save as PDF", Transport.File, "Saves a PDF file", Protocol.Pdf, PdfCaps)

/** [job] as a PDF, one page per sheet, or null where PDFs can't be written (iOS). Blocks while the pages render: call it off the main thread. */
expect fun renderPdf(job: Job, dpi: Int): ByteArray?
