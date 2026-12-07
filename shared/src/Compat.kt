package com.fankrits.mateprint

import kotlin.math.abs
import kotlin.math.max

enum class Support(val label: String) { Native("Printer"), AppSide("App-side"), Unsupported("Not available") }

data class FeatureRow(val name: String, val support: Support, val note: String)

/** The job as it will really print once the printer's limits are applied. Preview and hints both use this. */
fun PrintJobConfig.effectiveFor(caps: PrinterCapabilities?): PrintJobConfig {
    if (caps == null) return this
    val dpiFixed = if (dpi in caps.dpi) dpi else caps.dpi.minByOrNull { abs(it - dpi) } ?: dpi
    val twoSided = duplex && caps.duplex
    val e = copy(
        color = color && caps.color,
        duplex = twoSided,
        shortEdge = twoSided && caps.shortEdge && (shortEdge || !caps.longEdge),
        copies = copies.coerceIn(1, caps.maxCopies),
        quality = quality?.takeIf { it in caps.qualities },
        mediaType = mediaType?.takeIf { it in caps.mediaTypes },
        tray = tray?.takeIf { it in caps.trays },
        finishing = finishing?.takeIf { it in caps.finishings },
        hardMarginMm = caps.minMarginMm,
        customMarginMm = max(customMarginMm, caps.minMarginMm),
        marginMode = if (marginMode == MarginMode.None && !caps.borderless) MarginMode.Default else marginMode,
        paper = if (caps.offers(paper)) paper else caps.paper.firstOrNull() ?: Papers.A4,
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

/** Notes about the document itself. Printer limits aren't listed: the settings panel only offers what the printer can do. */
fun preflightHints(
    cfg: PrintJobConfig,
    caps: PrinterCapabilities?,
    doc: Doc,
    loaded: Set<String> = emptySet(),
    names: Map<PaperSize, String> = emptyMap(),
): List<String> {
    if (caps == null) return emptyList()
    val job = planJob(cfg, caps, doc)
    val e = job.cfg
    return buildList {
        if (e.imageSize.fixed) {
            val (cw, ch) = cellMm(e, job.sizes.firstOrNull())
            val (w, h) = e.imageSize.orientedTo(cw, ch)
            if (w > cw + 0.5f || h > ch + 0.5f) add("${e.imageSize.name} doesn't fit on ${e.paper.name} — it will be scaled down to fit.")
        }
        if (cfg.pageRange.isNotBlank() && parsePageRange(cfg.pageRange, doc.count) == null) {
            add("\"${cfg.pageRange.trim()}\" doesn't match any of this document's ${doc.count} pages — every page will print.")
        }
        if (loaded.isNotEmpty()) {
            names[e.paper]?.let { mediaName ->
                if (mediaName !in loaded) add("${e.paper.name} isn't loaded: the printer will wait for it, or print on what is in the tray.")
            }
        }
    }
}

/** Rows for the per-printer inspector: what the hardware does vs. what the app emulates. */
fun featureRows(c: PrinterCapabilities, ipp: IppExtras? = null): List<FeatureRow> = buildList {
    fun hw(name: String, on: Boolean, yes: String, no: String) =
        add(FeatureRow(name, if (on) Support.Native else Support.Unsupported, if (on) yes else no))
    hw("Color", c.color, "Full-color output", "Converted to black & white")
    if (!c.local) hw("Duplex", c.duplex, "Two-sided printing", "Prints single-sided")
    hw("Borderless", c.borderless, "Edge-to-edge output", "Default margins apply")
    hw("Custom media size", c.customMedia, "Any size within printer limits", "Listed sizes only")
    add(FeatureRow("Resolution", Support.Native, c.dpi.joinToString(" / ") + " dpi"))
    if (c.thermal) add(FeatureRow("Density, cut & feed", Support.Native, "Sent as printer commands"))
    add(FeatureRow("Monochrome dithering", Support.AppSide, if (c.thermal) "Required — thermal heads are 1-bit" else "Optional — rasterized by the app"))
    add(FeatureRow("Fit / Fill / 100% scaling", Support.AppSide, "Applied while rasterizing"))
    add(FeatureRow("Image size & position", Support.AppSide, "Sized and placed on the sheet by the app"))
    add(FeatureRow("Pages per sheet & spacing", Support.AppSide, "Any number per sheet, laid out in a grid by the app"))
    if (ipp != null) {
        fun can(op: String) = op in ipp.operations
        add(FeatureRow("Cancel a job", if (can("cancel-job")) Support.Native else Support.Unsupported, if (can("cancel-job")) "From the print queue" else "Cancel it on the printer"))
        add(FeatureRow("Check settings first", if (can("validate-job")) Support.Native else Support.Unsupported, if (can("validate-job")) "The printer vets the job before it is sent" else "Settings are sent with the job"))
        if (ipp.finishings.isNotEmpty()) add(FeatureRow("Finishing", Support.Native, "Staple, punch, fold and more"))
        add(FeatureRow("PIN printing", if (ipp.pinSupported) Support.Native else Support.Unsupported, if (ipp.pinSupported) "Held until the PIN is typed on the printer" else "Prints at once"))
        add(FeatureRow("Page range", Support.AppSide, "Only the pages asked for are sent"))
    }
}
