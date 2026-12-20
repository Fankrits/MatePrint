package com.fankrits.mateprint

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A PDF's own unit is the point, 1/72 inch. */
internal const val PT_TO_MM = 25.4f / 72f

/** A page is never rendered bigger than this many pixels (a bitmap that size is 64 MB). */
private const val MAX_PIXELS = 15_990_000.0

/** Nor longer than this on one side: a one-point-high page a mile wide is under the pixel limit but still a bitmap too wide to hold. */
private const val MAX_SIDE_PIXELS = 20_000.0

/** [dpi], lowered if a page of [widthMm] x [heightMm] at that resolution would be more than [MAX_PIXELS] pixels, or [MAX_SIDE_PIXELS] on a side. */
internal fun clampDpi(widthMm: Float, heightMm: Float, dpi: Int): Float {
    val safeDpi = dpi.coerceAtLeast(1).toDouble()
    val pixels = widthMm / 25.4 * safeDpi * (heightMm / 25.4 * safeDpi)
    val side = max(widthMm, heightMm) / 25.4 * safeDpi
    val scale = min(if (pixels <= MAX_PIXELS) 1.0 else sqrt(MAX_PIXELS / pixels), if (side <= MAX_SIDE_PIXELS) 1.0 else MAX_SIDE_PIXELS / side)
    return (safeDpi * scale).toFloat()
}

/** An open PDF. Rendering blocks; [Doc] serializes the calls, but implementations should still guard their own state. */
interface PdfFile {
    /** Every page's size on paper (in mm, with the page's rotation applied), known without rendering anything. */
    val sizes: List<PageInfo>

    /** Page [index] rendered onto white at about [dpi]. Implementations clamp [dpi] so the bitmap stays under ~16 megapixels. */
    fun render(index: Int, dpi: Int): PageImage

    fun close()
}

/** The PDF is locked: ask for its password and open it again with it. [wrong] when a password was given and didn't unlock it. */
class PasswordNeeded(val wrong: Boolean) : IllegalArgumentException(if (wrong) tr("That password isn't right.") else tr("This PDF is password protected."))

/**
 * Opens a PDF held in memory, unlocking it with [password] if it is locked. Throws [PasswordNeeded] when it is locked and
 * [password] doesn't open it, otherwise [IllegalArgumentException] with a message fit to show a person: not a PDF, damaged, no pages.
 */
expect fun openPdf(bytes: ByteArray, password: String? = null): PdfFile
