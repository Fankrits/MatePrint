package com.fankrits.mateprint

/** One sheet's pixels, handed out a few rows at a time so a 300 dpi page never exists as one big bitmap. */
interface RowSource {
    val width: Int
    val height: Int
    val dpi: Int

    /** Fills [rows] rows starting at row [y0] of [out]: 3 bytes per pixel (sRGB), or 1 (luminance) when [gray]. */
    fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray)
}

/**
 * A PDF with one page per sheet ([count] sheets, numbered from 0), each embedded as one image and sized
 * `pixels * 72 / dpi` points. [title] goes in the document info. Returns null where PDFs can't be written (iOS).
 */
expect fun writePdf(count: Int, title: String, color: Boolean, sheet: (Int) -> RowSource): ByteArray?

/** [src] as an RGB JPEG at [quality] (1..100), read a band at a time. Only called where [writePdf] exists. */
expect fun jpegOf(src: RowSource, quality: Int): ByteArray
