package com.fankrits.mateprint

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import ngga.ring.printer.util.escpos.ESCPosImageHelper as Raster

const val SAMPLE_SIZE = 64
const val SAMPLE_PAGES = 4 // pages in the built-in sample document
private const val SAMPLE_VARIANTS = 3 // distinct page images; page i uses variant i % 3

/** Procedural stand-in for a document page, shown until a file is picked. Packed 0xRRGGBB. */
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

fun luma(rgb: Int) = (299 * (rgb shr 16 and 255) + 587 * (rgb shr 8 and 255) + 114 * (rgb and 255)) / 1000

/**
 * [page] after the job's color / contrast / dither settings, same size on paper. The 1-bit paths call the same
 * kmp-printer routines the thermal encoder uses. Preview and print both start from these pixels.
 */
fun renderPage(cfg: PrintJobConfig, page: PageImage): PageImage {
    val src = page.pixels
    fun levels(pixels: IntArray) = Raster.adjustLevels(pixels, cfg.contrast, cfg.brightness)
    fun rgb(r: Int, g: Int, b: Int) = (r shl 16) or (g shl 8) or b

    val out = if (cfg.color) {
        if (cfg.contrast == 0 && cfg.brightness == 0) return page // nothing to change: don't copy a 12-megapixel photo
        val r = levels(IntArray(src.size) { src[it] shr 16 and 255 })
        val g = levels(IntArray(src.size) { src[it] shr 8 and 255 })
        val b = levels(IntArray(src.size) { src[it] and 255 })
        IntArray(src.size) { rgb(r[it], g[it], b[it]) }
    } else {
        val gray = levels(IntArray(src.size) { luma(src[it]) })
        val ink = when (cfg.dither) {
            Dither.Grayscale -> null
            Dither.Threshold -> BooleanArray(gray.size) { gray[it] < 128 }
            Dither.FloydSteinberg -> Raster.applyFloydSteinberg(gray, page.width, page.height)
            Dither.Atkinson -> Raster.applyAtkinson(gray, page.width, page.height)
        }
        IntArray(gray.size) { i -> if (ink == null) rgb(gray[i], gray[i], gray[i]) else if (ink[i]) 0x000000 else 0xFFFFFF }
    }
    return PageImage(page.width, page.height, out, page.widthMm, page.heightMm)
}

/** Packed 0xRRGGBB pixels as an opaque bitmap. Each platform has a fast path; this is the slow one that always works. */
fun IntArray.toImageBitmapSlowly(width: Int, height: Int): ImageBitmap {
    val out = ImageBitmap(width, height)
    val canvas = Canvas(out)
    val paint = Paint()
    for (i in indices) {
        paint.color = Color(0xFF000000.toInt() or this[i])
        canvas.drawRect((i % width).toFloat(), (i / width).toFloat(), (i % width + 1).toFloat(), (i / width + 1).toFloat(), paint)
    }
    return out
}

expect fun IntArray.toImageBitmap(width: Int, height: Int): ImageBitmap
