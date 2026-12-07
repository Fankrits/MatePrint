package com.fankrits.mateprint

private const val SAMPLE_SIZE = 64
private const val SAMPLE_PAGES = 4 // pages in the built-in sample document
private const val SAMPLE_VARIANTS = 3 // distinct page images; page i uses variant i % 3

/** Procedural stand-in for a document page. Packed 0xRRGGBB. */
fun samplePhoto(n: Int = SAMPLE_SIZE, variant: Int = 0): IntArray = IntArray(n * n) { i ->
    val x = (i % n) / (n - 1f)
    val y = (i / n) / (n - 1f)
    val dx = x - 0.65f
    val dy = y - 0.35f
    val sun = if (dx * dx + dy * dy < 0.03f) 1f else 0f
    val r = (x * 200 + sun * 55).toInt().coerceIn(0, 255)
    val g = ((1 - y) * 170 + sun * 85).toInt().coerceIn(0, 255)
    val b = ((1 - x) * 220 * (1 - y * 0.5f) + sun * 35).toInt().coerceIn(0, 255)
    val (c1, c2, c3) = when (variant % SAMPLE_VARIANTS) { 0 -> Triple(r, g, b); 1 -> Triple(g, b, r); else -> Triple(b, r, g) }
    (c1 shl 16) or (c2 shl 8) or c3
}

/** Four square pages of procedural color. */
val SampleDoc: Doc by lazy {
    val pages = List(SAMPLE_PAGES) { PageImage(SAMPLE_SIZE, SAMPLE_SIZE, samplePhoto(SAMPLE_SIZE, it), 80f, 80f) }
    Doc("Sample photo", pages.map { it.info }, { i, _ -> pages[i] })
}

/** Stand-in printers with known capabilities, for tests. */
val DemoPrinters = listOf(
    Printer(
        "office", "Office laser", Transport.Wifi, "192.168.1.20:631", Protocol.Ipp,
        PrinterCapabilities(
            thermal = false, color = true, duplex = true, borderless = false, customMedia = false,
            paper = listOf(Papers.A4, Papers.A5, Papers.Letter), dpi = listOf(300, 600),
        ),
    ),
    Printer(
        "photo", "Photo inkjet", Transport.Wifi, "192.168.1.31:631", Protocol.Ipp,
        PrinterCapabilities(
            thermal = false, color = true, duplex = false, borderless = true, customMedia = true,
            paper = listOf(Papers.Photo, Papers.A4, Papers.A5), dpi = listOf(300, 600, 1200),
        ),
    ),
    Printer(
        "receipt", "Receipt 58 mm", Transport.Bluetooth, "00:11:22:33:44:55", Protocol.EscPos,
        PrinterCapabilities(
            thermal = true, color = false, duplex = false, borderless = true, customMedia = false,
            paper = listOf(Papers.Roll58, Papers.Roll80), dpi = listOf(203),
        ),
    ),
    Printer(
        "label", "Label printer", Transport.Usb, "VID 0x0483 · PID 0x5740", Protocol.Tspl,
        PrinterCapabilities(
            thermal = true, color = false, duplex = false, borderless = true, customMedia = true,
            paper = listOf(Papers.Label), dpi = listOf(203, 300),
        ),
    ),
)

/** A view model that knows no way to reach a printer or open a print dialog, so a test sees only the built-in Save as PDF and what it adds itself. */
fun testViewModel(saved: Saved? = null) = PrintViewModel(saved, link = null, system = null)
