package com.fankrits.mateprint

/** What a printer told us about itself when asked. */
class Probe(val name: String, val caps: PrinterCapabilities, val ipp: IppExtras?)

/** A printer that announced itself on the network; [address] is what [PrinterLink.probe] takes. */
class Found(val name: String, val address: String)

/** Talks to real printers. The transport differs per platform; callers only see this. */
interface PrinterLink {
    /** Asks the printer at [address] who it is and what it can do. Throws with a readable message if it can't be reached. */
    suspend fun probe(address: String): Probe

    /** The one text every spelling of [address] ("192.168.1.20", "ipp://192.168.1.20:631/ipp/print") turns into, so a printer isn't added twice. Throws with a readable message for an address that can't be one. */
    fun canonical(address: String): String = address.trim()

    /** Looks for printers on the connected Wi-Fi / LAN (mDNS) for a few seconds. Never throws; finding nothing is an empty list. */
    suspend fun discover(): List<Found>

    /** Sends [doc], laid out as [cfg] says, to [printer]. Returns a short message for the user; throws with a readable one on failure. */
    suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig): String = print(printer, doc, cfg, null)

    /** Sends [doc], laid out as [cfg] says, to [printer], optionally holding it with [pin] when the printer supports PIN printing. */
    suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig, pin: String?): String = print(printer, doc, cfg)

    suspend fun status(printer: Printer): PrinterStatus = throw UnsupportedOperationException()

    suspend fun jobs(printer: Printer): List<QueueJob> = throw UnsupportedOperationException()

    suspend fun control(printer: Printer, action: Control, jobId: Int? = null): String = throw UnsupportedOperationException()
}

/** null where no transport exists yet (iOS). */
expect fun platformPrinterLink(): PrinterLink?
