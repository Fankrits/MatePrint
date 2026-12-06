package com.fankrits.mateprint

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One sheet at print resolution, produced a few rows at a time so a 300 dpi A4 never exists as one big bitmap.
 * Placement comes from [sheetLayout], the same function the on-screen preview draws from.
 */
class SheetRaster(cfg: PrintJobConfig, sheet: Int, images: List<IntArray>, val dpi: Int) {
    private class Cell(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val ix: Float, val iy: Float, val side: Float, val img: IntArray)

    private val pxPerMm = dpi / 25.4f
    val width: Int
    val height: Int
    private val cells: List<Cell>

    init {
        val (pw, ph) = pageSizeMm(cfg)
        width = (pw * pxPerMm).roundToInt()
        height = (ph * pxPerMm).roundToInt()
        cells = sheetLayout(cfg, sheet).mapNotNull { p ->
            val img = images.getOrNull(p.page % SAMPLE_VARIANTS) ?: return@mapNotNull null
            Cell(
                (p.areaX * pxPerMm).roundToInt().coerceIn(0, width), (p.areaY * pxPerMm).roundToInt().coerceIn(0, height),
                ((p.areaX + p.areaW) * pxPerMm).roundToInt().coerceIn(0, width), ((p.areaY + p.areaH) * pxPerMm).roundToInt().coerceIn(0, height),
                p.imgX * pxPerMm, p.imgY * pxPerMm, p.side * pxPerMm, img,
            )
        }
    }

    /** Fills [rows] rows starting at row [y0] of [out]: 3 bytes per pixel (sRGB), or 1 (luminance) when [gray]. */
    fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) {
        val bpp = if (gray) 1 else 3
        out.fill(0xFF.toByte(), 0, rows * width * bpp) // paper white
        for (cell in cells) {
            for (y in max(y0, cell.y0) until min(y0 + rows, cell.y1)) {
                val v = floor((y + 0.5f - cell.iy) / cell.side * SAMPLE_SIZE).toInt()
                if (v !in 0 until SAMPLE_SIZE) continue
                for (x in cell.x0 until cell.x1) {
                    val u = floor((x + 0.5f - cell.ix) / cell.side * SAMPLE_SIZE).toInt()
                    if (u !in 0 until SAMPLE_SIZE) continue
                    val rgb = cell.img[v * SAMPLE_SIZE + u]
                    val o = ((y - y0) * width + x) * bpp
                    if (gray) out[o] = luma(rgb).toByte()
                    else {
                        out[o] = (rgb shr 16).toByte()
                        out[o + 1] = (rgb shr 8).toByte()
                        out[o + 2] = rgb.toByte()
                    }
                }
            }
        }
    }
}
