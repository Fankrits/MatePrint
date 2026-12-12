package com.fankrits.mateprint

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint

fun luma(rgb: Int) = (299 * (rgb shr 16 and 255) + 587 * (rgb shr 8 and 255) + 114 * (rgb and 255)) / 1000

/**
 * [page] after the job's color / contrast / dither settings, same size on paper. Preview and print both start from these pixels.
 */
fun renderPage(cfg: PrintJobConfig, page: PageImage): PageImage {
    val src = page.pixels
    fun levels(pixels: IntArray) = adjustLevels(pixels, cfg.contrast, cfg.brightness)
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
            Dither.FloydSteinberg -> floydSteinberg(gray, page.width, page.height)
            Dither.Atkinson -> atkinson(gray, page.width, page.height)
        }
        IntArray(gray.size) { i -> if (ink == null) rgb(gray[i], gray[i], gray[i]) else if (ink[i]) 0x000000 else 0xFFFFFF }
    }
    return PageImage(page.width, page.height, out, page.widthMm, page.heightMm)
}

/** [contrast] and [brightness] are -100..100. Brightness shifts every value, contrast scales it around mid-grey. */
internal fun adjustLevels(values: IntArray, contrast: Int, brightness: Int): IntArray {
    val factor = 259.0 * (contrast + 255.0) / (255.0 * (259.0 - contrast))
    return IntArray(values.size) { (factor * (values[it] + brightness - 128) + 128).toInt().coerceIn(0, 255) }
}

/** Floyd-Steinberg error diffusion on 0..255 grey: true where the page gets ink. Errors are kept in 1/16ths. */
internal fun floydSteinberg(gray: IntArray, w: Int, h: Int): BooleanArray {
    val px = IntArray(gray.size) { gray[it] shl 4 }
    val ink = BooleanArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        val old = px[i]
        val new = if (old < 2048) 0 else 4080
        ink[i] = new == 0
        val err = old - new
        if (x + 1 < w) px[i + 1] += err * 7 shr 4
        if (y + 1 < h) {
            if (x > 0) px[i + w - 1] += err * 3 shr 4
            px[i + w] += err * 5 shr 4
            if (x + 1 < w) px[i + w + 1] += err shr 4
        }
    }
    return ink
}

/** Atkinson dithering: only 6/8 of the error is passed on, so highlights and shadows stay clean. Errors are kept in 1/8ths. */
internal fun atkinson(gray: IntArray, w: Int, h: Int): BooleanArray {
    val px = IntArray(gray.size) { gray[it] shl 3 }
    val ink = BooleanArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        val old = px[i]
        val new = if (old < 1024) 0 else 2040
        ink[i] = new == 0
        val e = (old - new) shr 3
        if (x + 1 < w) px[i + 1] += e
        if (x + 2 < w) px[i + 2] += e
        if (y + 1 < h) {
            if (x > 0) px[i + w - 1] += e
            px[i + w] += e
            if (x + 1 < w) px[i + w + 1] += e
        }
        if (y + 2 < h) px[i + 2 * w] += e
    }
    return ink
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
