package com.fankrits.mateprint

/** The device's own print dialog, handed a finished PDF. It finds printers the app can't (USB, vendor drivers, AirPrint). */
fun interface SystemPrint {
    /** Shows the dialog for [job], whose sheets are [pdf], and waits. Returns what to tell the person ("Cancelled" included); throws a readable error if it couldn't be shown. */
    suspend fun print(job: Job, pdf: ByteArray): String
}

/** Null where this platform has no dialog to drive. */
expect fun platformSystemPrint(): SystemPrint?
