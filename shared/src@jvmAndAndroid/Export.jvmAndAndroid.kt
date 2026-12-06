package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking

actual fun renderPdf(job: Job, dpi: Int): ByteArray? =
    writePdf(job.sheets, job.doc.name, job.cfg.color) { sheet -> runBlocking { job.sheetRaster(sheet, dpi) } }
