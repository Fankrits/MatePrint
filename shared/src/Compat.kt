package com.fankrits.mateprint

import kotlin.math.abs

enum class Support(val label: String) { Native("Printer"), AppSide("App-side"), Unsupported("Not available") }

data class FeatureRow(val name: String, val support: Support, val note: String)

/** The job as it will really print once the printer's limits are applied. Preview and hints both use this. */
fun PrintJobConfig.effectiveFor(caps: PrinterCapabilities?): PrintJobConfig {
    if (caps == null) return this
    val dpiFixed = if (dpi in caps.dpi) dpi else caps.dpi.minByOrNull { abs(it - dpi) } ?: dpi
    val e = copy(
        color = color && caps.color,
        duplex = duplex && caps.duplex,
        marginMode = if (marginMode == MarginMode.None && !caps.borderless) MarginMode.Default else marginMode,
        paper = if (paper in caps.paper || caps.customMedia) paper else caps.paper.first(),
        dpi = dpiFixed,
        imageSize = if (imageSize == ImageSizes.FullPage && !caps.borderless) ImageSizes.Auto else imageSize,
    )
    // Thermal heads are 1-bit, so "Grayscale" has to become a halftone.
    return if (caps.thermal && e.dither == Dither.Grayscale) e.copy(dither = Dither.FloydSteinberg) else e
}

fun PrintJobConfig.summary(): String = buildString {
    if (copies > 1) append("$copies× ")
    append(paper.name)
    if (imageSize != ImageSizes.Auto) append(" · ${imageSize.name}")
    append(if (color) " · Color" else if (dither == Dither.Grayscale) " · Grayscale" else " · B&W ${dither.label}")
    if (duplex) append(" · Duplex")
    if (pagesPerSheet > 1) append(" · $pagesPerSheet-up")
}

/** One line per setting the printer can't honour, saying what will happen instead. */
fun preflightHints(cfg: PrintJobConfig, caps: PrinterCapabilities?, doc: Doc): List<String> {
    if (caps == null) return emptyList()
    val job = planJob(cfg, caps, doc)
    val e = job.cfg
    return buildList {
        if (cfg.color && !e.color) {
            add(if (caps.thermal) "Thermal printers print one color — output becomes black & white." else "This printer is monochrome — color is converted to grayscale.")
        }
        if (cfg.duplex && !e.duplex && !caps.file) add("No duplex unit — prints single-sided.")
        // Full page is edge to edge too, so both settings fall back for the same reason.
        if (cfg.marginMode != e.marginMode || cfg.imageSize != e.imageSize) add("Borderless isn't supported — the printer's default margins apply.")
        if (cfg.paper != e.paper) add("${cfg.paper.name} isn't offered by this printer — it will print on ${e.paper.name}.")
        if (e.imageSize.fixed) {
            val (cw, ch) = cellMm(e, job.sizes.firstOrNull())
            val (w, h) = e.imageSize.orientedTo(cw, ch)
            if (w > cw + 0.5f || h > ch + 0.5f) add("${e.imageSize.name} doesn't fit on ${e.paper.name} — it will be scaled down to fit.")
        }
        if (cfg.dpi != e.dpi) add("${cfg.dpi} dpi isn't supported — using ${e.dpi} dpi.")
        if (cfg.dither != e.dither) add("Thermal heads are 1-bit — grayscale is dithered with Floyd–Steinberg.")
        if (cfg.pageRange.isNotBlank() && parsePageRange(cfg.pageRange, doc.count) == null) {
            add("\"${cfg.pageRange.trim()}\" doesn't match any of this document's ${doc.count} pages — every page will print.")
        }
    }
}

/** Rows for the per-printer inspector: what the hardware does vs. what the app emulates. */
fun featureRows(c: PrinterCapabilities): List<FeatureRow> = buildList {
    fun hw(name: String, on: Boolean, yes: String, no: String) =
        add(FeatureRow(name, if (on) Support.Native else Support.Unsupported, if (on) yes else no))
    hw("Color", c.color, "Full-color output", "Converted to black & white")
    if (!c.file) hw("Duplex", c.duplex, "Two-sided printing", "Prints single-sided")
    hw("Borderless", c.borderless, "Edge-to-edge output", "Default margins apply")
    hw("Custom media size", c.customMedia, "Any size within printer limits", "Listed sizes only")
    add(FeatureRow("Resolution", Support.Native, c.dpi.joinToString(" / ") + " dpi"))
    if (c.thermal) add(FeatureRow("Density, cut & feed", Support.Native, "Sent as printer commands"))
    add(FeatureRow("Monochrome dithering", Support.AppSide, if (c.thermal) "Required — thermal heads are 1-bit" else "Optional — rasterized by the app"))
    add(FeatureRow("Fit / Fill / 100% scaling", Support.AppSide, "Applied while rasterizing"))
    add(FeatureRow("Image size & position", Support.AppSide, "Sized and placed on the sheet by the app"))
    add(FeatureRow("Pages per sheet & spacing", Support.AppSide, "Any number per sheet, laid out in a grid by the app"))
}
