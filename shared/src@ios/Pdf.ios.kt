package com.fankrits.mateprint

// ponytail: no PDF writer on iOS yet (PDFKit / UIGraphicsPDFRenderer would do it). The Export action reports it.
actual fun writePdf(count: Int, title: String, color: Boolean, sheet: (Int) -> RowSource): ByteArray? = null

actual fun jpegOf(src: RowSource, quality: Int): ByteArray = error("No PDF writer on iOS yet.")
