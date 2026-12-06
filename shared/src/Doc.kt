package com.fankrits.mateprint

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** How big a page is on paper. Known up front, so a big PDF can be laid out without rendering any of it. */
class PageInfo(val widthMm: Float, val heightMm: Float)

/** One page as pixels, packed 0xRRGGBB with transparency already flattened onto white, and how big it prints at 100%. */
class PageImage(val width: Int, val height: Int, val pixels: IntArray, val widthMm: Float, val heightMm: Float) {
    init { require(pixels.size == width * height) { "${pixels.size} pixels can't be $width×$height" } }

    val info get() = PageInfo(widthMm, heightMm)
}

/** Rendered pages kept for reuse add up to about this many pixels (4 bytes each). */
private const val CACHE_PIXELS = 12_000_000

/** A photo carries no dependable physical size, so this is what "100%" assumes for one. */
const val IMAGE_ASSUMED_DPI = 300

fun pxToMm(px: Int, dpi: Int) = px * 25.4f / dpi

/** This page shrunk (never enlarged) so its longer side is at most [maxSide] pixels, averaging the pixels it merges. Same printed size. */
fun PageImage.fitInside(maxSide: Int): PageImage {
    val longest = max(width, height)
    if (longest <= maxSide) return this
    val k = maxSide.toFloat() / longest
    val w = max(1, (width * k).roundToInt())
    val h = max(1, (height * k).roundToInt())
    val out = IntArray(w * h)
    for (y in 0 until h) {
        val y0 = y * height / h
        val y1 = max(y0 + 1, (y + 1) * height / h)
        for (x in 0 until w) {
            val x0 = x * width / w
            val x1 = max(x0 + 1, (x + 1) * width / w)
            var r = 0
            var g = 0
            var b = 0
            for (yy in y0 until y1) for (xx in x0 until x1) {
                val p = pixels[yy * width + xx]
                r += p shr 16 and 255
                g += p shr 8 and 255
                b += p and 255
            }
            val n = (y1 - y0) * (x1 - x0)
            out[y * w + x] = ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }
    return PageImage(w, h, out, widthMm, heightMm)
}

/**
 * What gets printed: a name and pages. Page sizes are known immediately; pixels are produced on demand by [renderPage]
 * (slow for a PDF, so [page] runs it off the calling thread) and the last few are kept so dragging a slider doesn't
 * re-render the PDF every time. Calls are serialized, which Android's PdfRenderer needs anyway.
 */
class Doc(
    val name: String,
    val sizes: List<PageInfo>,
    private val renderPage: (index: Int, dpi: Int) -> PageImage,
    private val onClose: () -> Unit = {},
) {
    val count get() = sizes.size

    private val lock = Mutex()
    private val recent = ArrayDeque<Triple<Int, Int, PageImage>>()
    private val cachedPixels get() = recent.sumOf { it.third.pixels.size.toLong() }

    /** Page [index] as pixels. A PDF is rendered at about [dpi]; an image already is what it is and ignores it. */
    suspend fun page(index: Int, dpi: Int): PageImage = lock.withLock {
        recent.firstOrNull { it.first == index && it.second == dpi }?.third
            ?: withContext(Dispatchers.Default) { renderPage(index, dpi) }.also {
                recent.addLast(Triple(index, dpi, it))
                // Few pages, and not many megapixels of them: four 300 dpi A4 pages would be 140 MB of a phone's memory.
                while (recent.size > 4 || (recent.size > 1 && cachedPixels > CACHE_PIXELS)) recent.removeFirst()
            }
    }

    /** Frees whatever the document holds open (a PDF file handle). Don't use it afterwards. */
    fun close() = onClose()
}

/** Four square pages of procedural color, so there is something to preview and print before a file is picked. */
val SampleDoc: Doc by lazy {
    val pages = List(SAMPLE_PAGES) { PageImage(SAMPLE_SIZE, SAMPLE_SIZE, samplePhoto(SAMPLE_SIZE, it), 80f, 80f) }
    Doc("Sample photo", pages.map { it.info }, { i, _ -> pages[i] })
}
