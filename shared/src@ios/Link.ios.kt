package com.fankrits.mateprint

// ponytail: iOS has no transport yet. IPP needs a non-JVM client (Ktor + jipp's wire format), or the system print dialog.
actual fun platformPrinterLink(): PrinterLink? = null
