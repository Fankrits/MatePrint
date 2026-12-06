package com.fankrits.mateprint

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val ACTUAL_SIZE_MM = 80f // the sample photo's physical size at 100%

fun pageSizeMm(c: PrintJobConfig): Pair<Float, Float> {
    val w = c.paper.widthMm
    val h = c.paper.heightMm
    return when (c.orientation) {
        Orientation.Auto -> w to h
        Orientation.Portrait -> min(w, h) to max(w, h)
        Orientation.Landscape -> max(w, h) to min(w, h)
    }
}

private fun marginMm(c: PrintJobConfig, w: Float, h: Float): Float = when {
    c.imageSize == ImageSizes.FullPage -> 0f // edge to edge
    c.marginMode == MarginMode.None -> 0f
    c.marginMode == MarginMode.Custom -> c.customMarginMm
    else -> 6f
}.coerceAtMost(min(w, h) / 2 - 1f)

/** One N-up cell of the printable area, in mm. */
fun cellMm(c: PrintJobConfig): Pair<Float, Float> {
    val (w, h) = pageSizeMm(c)
    val m = marginMm(c, w, h)
    return (w - 2 * m) / (if (c.pagesPerSheet == 1) 1 else 2) to (h - 2 * m) / (if (c.pagesPerSheet == 4) 2 else 1)
}

/** A fixed size turned to match the cell: a landscape cell gets the landscape version. */
fun ImageSize.orientedTo(cw: Float, ch: Float): Pair<Float, Float> {
    val lo = min(widthMm, heightMm)
    val hi = max(widthMm, heightMm)
    return if (ch >= cw) lo to hi else hi to lo
}

/** The area one image occupies in its cell ([w] × [h] mm) and the side of the square sample drawn into it. */
class ImageLayout(val w: Float, val h: Float, val side: Float)

fun imageLayout(c: PrintJobConfig, cw: Float, ch: Float): ImageLayout {
    // A fixed size keeps its proportions but shrinks if the cell can't hold it.
    val box = if (c.imageSize.fixed) c.imageSize.orientedTo(cw, ch).let { (w, h) ->
        val k = min(1f, min(cw / w, ch / h))
        w * k to h * k
    } else null
    val bw = box?.first ?: cw
    val bh = box?.second ?: ch
    val side = when (c.scaling) {
        Scaling.Fit -> min(bw, bh)
        Scaling.Fill -> max(bw, bh)
        Scaling.Actual -> ACTUAL_SIZE_MM * if (c.pagesPerSheet == 1) 1f else 0.5f
    }
    // A fixed size is its own area; otherwise the image is, clipped to the cell.
    return if (box != null) ImageLayout(bw, bh, side) else ImageLayout(min(side, cw), min(side, ch), side)
}

/** One image on a sheet, in mm from the sheet's top-left: the area it may draw in, and where the image itself sits. */
class Placed(
    val page: Int,
    val areaX: Float, val areaY: Float, val areaW: Float, val areaH: Float,
    val imgX: Float, val imgY: Float, val side: Float,
)

/** Everything on sheet number [sheet]. The preview canvas and the print raster both draw from this, so they can't disagree. */
fun sheetLayout(c: PrintJobConfig, sheet: Int): List<Placed> {
    val (pw, ph) = pageSizeMm(c)
    val m = marginMm(c, pw, ph)
    val (cw, ch) = cellMm(c)
    val cols = if (c.pagesPerSheet == 1) 1 else 2
    val rows = if (c.pagesPerSheet == 4) 2 else 1
    val lay = imageLayout(c, cw, ch)
    return buildList {
        for (r in 0 until rows) for (col in 0 until cols) {
            val page = sheet * c.pagesPerSheet + r * cols + col
            if (page >= SAMPLE_PAGES) continue
            val ax = m + col * cw + (cw - lay.w) * c.position.x
            val ay = m + r * ch + (ch - lay.h) * c.position.y
            add(Placed(page, ax, ay, lay.w, lay.h, ax + (lay.w - lay.side) / 2, ay + (lay.h - lay.side) / 2, lay.side))
        }
    }
}

fun sheetCount(c: PrintJobConfig) = (SAMPLE_PAGES + c.pagesPerSheet - 1) / c.pagesPerSheet

/**
 * Rasterizes the sample pages off the main thread, once for all sheets. The previous images stay up
 * until the new ones are ready, so dragging a slider doesn't flicker.
 */
@Composable
fun rememberSampleImages(cfg: PrintJobConfig): List<ImageBitmap> {
    val images by produceState(emptyList<ImageBitmap>(), cfg.color, cfg.dither, cfg.contrast, cfg.brightness) {
        value = withContext(Dispatchers.Default) { List(SAMPLE_VARIANTS) { renderSample(cfg, it) } }
    }
    return images
}

/** One printed sheet: orientation, margins, N-up grid (pages sheet*N …), scaling, and the raster filters. */
@Composable
fun SheetPreview(cfg: PrintJobConfig, sheet: Int, images: List<ImageBitmap>, height: Dp = 340.dp, modifier: Modifier = Modifier) {
    val (pw, ph) = pageSizeMm(cfg)
    val margin = marginMm(cfg, pw, ph)
    val outline = MaterialTheme.colorScheme.outline
    val guide = MaterialTheme.colorScheme.primary

    Canvas(modifier.size((height.value * pw / ph).dp, height)) {
        val k = size.width / pw
        drawRect(Color.White)
        val m = margin * k
        val cw = size.width - 2 * m
        val ch = size.height - 2 * m
        for (p in sheetLayout(cfg, sheet)) {
            val img = images.getOrNull(p.page % SAMPLE_VARIANTS) ?: continue
            clipRect(p.areaX * k, p.areaY * k, (p.areaX + p.areaW) * k, (p.areaY + p.areaH) * k) {
                drawImage(
                    img,
                    dstOffset = IntOffset((p.imgX * k).roundToInt(), (p.imgY * k).roundToInt()),
                    dstSize = IntSize((p.side * k).roundToInt(), (p.side * k).roundToInt()),
                    filterQuality = FilterQuality.None,
                )
            }
        }
        drawRect(
            guide.copy(alpha = 0.5f), Offset(m, m), Size(cw, ch),
            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
        )
        drawRect(outline, style = Stroke(1.dp.toPx()))
    }
}
