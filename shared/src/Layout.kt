package com.fankrits.mateprint

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Everything here is arithmetic on millimetres. The on-screen preview and the print raster both draw from sheetLayout(),
// so what you see is where things are printed.

fun pageSizeMm(c: PrintJobConfig): Pair<Float, Float> {
    val w = c.paper.widthMm
    val h = c.paper.heightMm
    return when (c.orientation) {
        Orientation.Auto -> w to h // settled() decides Auto once the document is known
        Orientation.Portrait -> min(w, h) to max(w, h)
        Orientation.Landscape -> max(w, h) to min(w, h)
    }
}

internal fun marginMm(c: PrintJobConfig, w: Float, h: Float): Float = when {
    c.imageSize == ImageSizes.FullPage -> 0f // edge to edge
    c.marginMode == MarginMode.None -> 0f
    c.marginMode == MarginMode.Custom -> max(c.customMarginMm, c.hardMarginMm)
    else -> max(6f, c.hardMarginMm)
}.coerceAtMost(min(w, h) / 2 - 1f)

/** A fixed size turned to match the cell: a landscape cell gets the landscape version. */
fun ImageSize.orientedTo(cw: Float, ch: Float): Pair<Float, Float> {
    val lo = min(widthMm, heightMm)
    val hi = max(widthMm, heightMm)
    return if (ch >= cw) lo to hi else hi to lo
}

/** The area one image may draw in ([w] × [h] mm) and the full size of the image inside it, which can spill past the area. */
class ImageLayout(val w: Float, val h: Float, val imgW: Float, val imgH: Float)

fun imageLayout(c: PrintJobConfig, cw: Float, ch: Float, page: PageInfo): ImageLayout {
    val pw = max(page.widthMm, 1f)
    val ph = max(page.heightMm, 1f)
    // A fixed size keeps its proportions but shrinks if the cell can't hold it.
    val box = if (c.imageSize.fixed) c.imageSize.orientedTo(cw, ch).let { (w, h) ->
        val k = min(1f, min(cw / w, ch / h))
        w * k to h * k
    } else null
    val bw = box?.first ?: cw
    val bh = box?.second ?: ch
    val k = when (c.scaling) {
        Scaling.Fit -> min(bw / pw, bh / ph)
        Scaling.Fill -> max(bw / pw, bh / ph)
        // Real size doesn't fit many to a sheet, so each image is shrunk by its row/column count.
        Scaling.Actual -> 1f / ceil(sqrt(max(1, c.pagesPerSheet).toFloat()))
    }
    // A fixed size is its own area; otherwise the image is, clipped to the cell.
    return if (box != null) ImageLayout(bw, bh, pw * k, ph * k) else ImageLayout(min(pw * k, cw), min(ph * k, ch), pw * k, ph * k)
}

/** A sheet divided into [cols] × [rows] cells of [cellW] × [cellH] mm, [gap] mm apart. */
class Grid(val cols: Int, val rows: Int, val gap: Float, val cellW: Float, val cellH: Float)

private fun gridOf(c: PrintJobConfig, w: Float, h: Float, cols: Int, rows: Int): Grid {
    // However big the gap is asked for, it can't swallow the cells: at most a third of one.
    val gap = min(
        max(0f, c.gapMm),
        min(if (cols > 1) w / (3f * cols) else Float.MAX_VALUE, if (rows > 1) h / (3f * rows) else Float.MAX_VALUE),
    )
    return Grid(cols, rows, gap, (w - (cols - 1) * gap) / cols, (h - (rows - 1) * gap) / rows)
}

/**
 * The cells for a [w] × [h] mm printable area. One image gets one cell. More are split into whichever columns × rows
 * lets [first] (the document's first page) come out largest; a tie goes to the grid with fewer empty cells, then to more columns.
 */
fun gridFor(c: PrintJobConfig, first: PageInfo?, w: Float, h: Float): Grid {
    val n = max(1, c.pagesPerSheet)
    if (n == 1 || first == null) return gridOf(c, w, h, 1, 1)
    var best = gridOf(c, w, h, n, 1)
    var bestScore = -1f
    var bestEmpty = 0
    for (cols in 1..n) {
        val rows = (n + cols - 1) / cols
        val g = gridOf(c, w, h, cols, rows)
        val lay = imageLayout(c, g.cellW, g.cellH, first)
        val score = lay.w * lay.h
        val empty = cols * rows - n
        val better = bestScore < 0f || score > bestScore * 1.01f ||
            (score > bestScore * 0.99f && (empty < bestEmpty || (empty == bestEmpty && cols > best.cols)))
        if (better) {
            best = g
            bestScore = score
            bestEmpty = empty
        }
    }
    return best
}

/** The size of one cell for this job, in mm. */
fun cellMm(c: PrintJobConfig, first: PageInfo?): Pair<Float, Float> {
    val (pw, ph) = pageSizeMm(c)
    val m = marginMm(c, pw, ph)
    return gridFor(c, first, pw - 2 * m, ph - 2 * m).let { it.cellW to it.cellH }
}

/** One image on a sheet, in mm from the sheet's top-left: the area it may draw in, and where the whole image sits. */
class Placed(
    /** Position in the job's page list. */
    val page: Int,
    val areaX: Float, val areaY: Float, val areaW: Float, val areaH: Float,
    val imgX: Float, val imgY: Float, val imgW: Float, val imgH: Float,
)

/** Everything on sheet number [sheet] of a job whose pages are [pages]. */
fun sheetLayout(c: PrintJobConfig, sheet: Int, pages: List<PageInfo>): List<Placed> {
    val (pw, ph) = pageSizeMm(c)
    val m = marginMm(c, pw, ph)
    val n = max(1, c.pagesPerSheet)
    val g = gridFor(c, pages.firstOrNull(), pw - 2 * m, ph - 2 * m)
    return buildList {
        for (r in 0 until g.rows) for (col in 0 until g.cols) {
            val i = sheet * n + r * g.cols + col
            val page = pages.getOrNull(i) ?: continue
            val lay = imageLayout(c, g.cellW, g.cellH, page)
            val ax = m + col * (g.cellW + g.gap) + (g.cellW - lay.w) * c.position.x
            val ay = m + r * (g.cellH + g.gap) + (g.cellH - lay.h) * c.position.y
            add(Placed(i, ax, ay, lay.w, lay.h, ax + (lay.w - lay.imgW) / 2, ay + (lay.h - lay.imgH) / 2, lay.imgW, lay.imgH))
        }
    }
}

fun sheetCount(c: PrintJobConfig, pageCount: Int): Int = (pageCount + max(1, c.pagesPerSheet) - 1) / max(1, c.pagesPerSheet)

/** "1-3, 5, 9-" -> pages 1 2 3 5 9 10 … as zero-based numbers in document order. Null when blank or nothing in it is usable. */
fun parsePageRange(range: String, count: Int): List<Int>? {
    val on = BooleanArray(count)
    for (part in range.split(',')) {
        val t = part.trim()
        if (t.isEmpty()) continue
        val lo: Int?
        val hi: Int?
        if ('-' in t) {
            lo = t.substringBefore('-').trim().toIntOrNull()
            hi = t.substringAfter('-').trim().let { if (it.isEmpty()) count else it.toIntOrNull() }
        } else {
            lo = t.toIntOrNull()
            hi = lo
        }
        if (lo == null || hi == null) continue
        for (p in max(1, min(lo, hi))..min(count, max(lo, hi))) on[p - 1] = true
    }
    return (0 until count).filter { on[it] }.ifEmpty { null }
}

fun pageNumbers(range: String, count: Int): List<Int> = parsePageRange(range, count) ?: (0 until count).toList()

private val Rolls = setOf(Papers.Roll58, Papers.Roll80)

/**
 * Settles "Auto" orientation for a document: portrait or landscape, whichever lets its pages print larger overall, so a portrait
 * cover doesn't shrink twenty landscape slides. Rolls always feed portrait.
 * ponytail: one orientation for the whole job; per-sheet orientation would need page sizes that change mid-job.
 */
fun PrintJobConfig.settled(sizes: List<PageInfo>): PrintJobConfig {
    if (orientation != Orientation.Auto) return this
    val first = sizes.firstOrNull()
    if (first == null || paper in Rolls) return copy(orientation = Orientation.Portrait)
    fun area(o: Orientation): Float {
        val c = copy(orientation = o)
        val (pw, ph) = pageSizeMm(c)
        val m = marginMm(c, pw, ph)
        val g = gridFor(c, first, pw - 2 * m, ph - 2 * m)
        return sizes.sumOf { p -> imageLayout(c, g.cellW, g.cellH, p).let { (it.w * it.h).toDouble() } }.toFloat()
    }
    return copy(orientation = if (area(Orientation.Landscape) > area(Orientation.Portrait) * 1.01f) Orientation.Landscape else Orientation.Portrait)
}

/** A job as it will really print: printer limits applied, orientation settled, pages chosen. Preview and print both start here. */
class Job(val cfg: PrintJobConfig, val doc: Doc, /** Zero-based indexes into [doc], in print order. */ val pageNumbers: List<Int>) {
    val sizes: List<PageInfo> = pageNumbers.map { doc.sizes[it] }
    val sheets: Int get() = sheetCount(cfg, sizes.size)

    /** Indexes (into [pageNumbers]) of the pages that share sheet [sheet]. */
    fun pagesOn(sheet: Int): IntRange {
        val n = max(1, cfg.pagesPerSheet)
        return sheet * n until min(sizes.size, (sheet + 1) * n)
    }
}

fun planJob(cfg: PrintJobConfig, caps: PrinterCapabilities?, doc: Doc): Job {
    val numbers = pageNumbers(cfg.pageRange, doc.count)
    return Job(cfg.effectiveFor(caps).settled(numbers.map { doc.sizes[it] }), doc, numbers)
}

/**
 * PDF pages are drawn at no more than this many dpi (an A4 page is 8.7 megapixels at 300); the sheet raster scales them
 * to the printer's resolution. ponytail: text on a 600 dpi printer is therefore a little softer than native; vector output would fix it.
 */
const val SOURCE_DPI = 300

/**
 * Loads and filters the pages that share one sheet, then lays them out at [dpi]. A page that ends up small on the sheet
 * (many to a sheet) is loaded at a matching lower resolution, so nine pages cost about what one does.
 * Slow for a PDF: call it off the main thread.
 */
suspend fun Job.sheetRaster(sheet: Int, dpi: Int, turned: Boolean = false): SheetRaster {
    val placed = sheetLayout(cfg, sheet, sizes).associateBy { it.page }
    val images = pagesOn(sheet).associateWith { i ->
        val shown = placed.getValue(i).imgW / max(sizes[i].widthMm, 1f) // how much of its natural size the page gets on this sheet
        renderPage(cfg, doc.page(pageNumbers[i], ceil(dpi * shown).toInt().coerceIn(72, SOURCE_DPI)))
    }
    return SheetRaster(cfg, sheet, sizes, images, dpi, turned)
}
