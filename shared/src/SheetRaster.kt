package com.fankrits.mateprint

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One sheet at print resolution, produced a few rows at a time so a 300 dpi A4 never exists as one big bitmap.
 * Placement comes from [sheetLayout], the same function the on-screen preview draws from. [images] are the already
 * filtered pages on this sheet, keyed by their position in the job (what [Placed.page] says).
 */
class SheetRaster(cfg: PrintJobConfig, sheet: Int, sizes: List<PageInfo>, images: Map<Int, PageImage>, override val dpi: Int, private val turned: Boolean = false) : RowSource {
    private class Cell(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val ix: Float, val iy: Float, val iw: Float, val ih: Float, val img: PageImage)

    private val pxPerMm = dpi / 25.4f

    /** The sheet as laid out; [width] and [height] are these swapped when [turned]. */
    private val sheetW: Int
    private val sheetH: Int
    override val width get() = if (turned) sheetH else sheetW
    override val height get() = if (turned) sheetW else sheetH
    private val cells: List<Cell>

    /** 1-bit output (a dithered or thresholded page) must stay 1-bit, so it is sampled as is; everything else is smoothed. */
    private val smooth = cfg.color || cfg.dither == Dither.Grayscale

    init {
        val (pw, ph) = pageSizeMm(cfg)
        sheetW = (pw * pxPerMm).roundToInt()
        sheetH = (ph * pxPerMm).roundToInt()
        cells = sheetLayout(cfg, sheet, sizes).mapNotNull { p ->
            val img = images[p.page] ?: return@mapNotNull null
            Cell(
                (p.areaX * pxPerMm).roundToInt().coerceIn(0, sheetW), (p.areaY * pxPerMm).roundToInt().coerceIn(0, sheetH),
                ((p.areaX + p.areaW) * pxPerMm).roundToInt().coerceIn(0, sheetW), ((p.areaY + p.areaH) * pxPerMm).roundToInt().coerceIn(0, sheetH),
                p.imgX * pxPerMm, p.imgY * pxPerMm, p.imgW * pxPerMm, p.imgH * pxPerMm, img,
            )
        }
    }

    override fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) {
        val bpp = if (gray) 1 else 3
        out.fill(0xFF.toByte(), 0, rows * width * bpp) // paper white
        for (cell in cells) {
            if (!turned) {
                for (y in max(y0, cell.y0) until min(y0 + rows, cell.y1)) {
                    for (x in cell.x0 until cell.x1) put(cell, x, y, out, ((y - y0) * width + x) * bpp, gray)
                }
            } else {
                // A quarter turn counter-clockwise: output row Y is laid-out column sheetW-1-Y, output column X is laid-out row X.
                for (row in y0 until y0 + rows) {
                    val x = sheetW - 1 - row
                    if (x < cell.x0 || x >= cell.x1) continue
                    for (y in cell.y0 until cell.y1) put(cell, x, y, out, ((row - y0) * width + y) * bpp, gray)
                }
            }
        }
    }

    /** Samples the picture in [cell] for laid-out pixel ([x], [y]) into [out] at [o], leaving it alone where the picture doesn't reach. */
    private fun put(cell: Cell, x: Int, y: Int, out: ByteArray, o: Int, gray: Boolean) {
        val img = cell.img
        val sy = (y + 0.5f - cell.iy) / cell.ih * img.height // where this pixel falls in the source, in source rows
        val sx = (x + 0.5f - cell.ix) / cell.iw * img.width
        if (sy < 0f || sy >= img.height || sx < 0f || sx >= img.width) return
        val rgb = if (smooth) bilinear(img, sx, sy) else img.pixels[floor(sy).toInt() * img.width + floor(sx).toInt()]
        if (gray) out[o] = luma(rgb).toByte()
        else {
            out[o] = (rgb shr 16).toByte()
            out[o + 1] = (rgb shr 8).toByte()
            out[o + 2] = rgb.toByte()
        }
    }

    /** Blends the four source pixels around ([sx], [sy]); at the edges the nearest pixel is repeated. */
    private fun bilinear(img: PageImage, sx: Float, sy: Float): Int {
        val u = sx - 0.5f
        val v = sy - 0.5f
        val x0 = floor(u).toInt()
        val y0 = floor(v).toInt()
        val fx = u - x0
        val fy = v - y0
        val xa = x0.coerceIn(0, img.width - 1)
        val xb = (x0 + 1).coerceIn(0, img.width - 1)
        val ya = y0.coerceIn(0, img.height - 1) * img.width
        val yb = (y0 + 1).coerceIn(0, img.height - 1) * img.width
        val p00 = img.pixels[ya + xa]
        val p10 = img.pixels[ya + xb]
        val p01 = img.pixels[yb + xa]
        val p11 = img.pixels[yb + xb]
        fun channel(shift: Int): Int {
            val top = (p00 shr shift and 255) * (1 - fx) + (p10 shr shift and 255) * fx
            val bottom = (p01 shr shift and 255) * (1 - fx) + (p11 shr shift and 255) * fx
            return (top * (1 - fy) + bottom * fy + 0.5f).toInt()
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
