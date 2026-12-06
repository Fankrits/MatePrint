package com.fankrits.mateprint

// ponytail: PDFKit would render these; until then iOS can print images but not open PDFs.
actual fun openPdf(bytes: ByteArray): PdfFile = throw IllegalArgumentException("Opening PDFs isn't available on iOS yet.")
