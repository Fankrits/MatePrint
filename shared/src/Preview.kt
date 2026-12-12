package com.fankrits.mateprint

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.compose.material3.Surface

/** One sheet is drawn from pages rendered at about this size; a sheet with many images gets less each, since each is smaller on screen. */
private const val PREVIEW_SIDE = 1400
private const val PREVIEW_DPI = 110

/** What the preview knows about a sheet's pictures, and which document they are from: still loading, ready, or why they couldn't be. */
private class Pictures(val doc: Doc? = null, val bitmaps: Map<Int, ImageBitmap> = emptyMap(), val problem: String? = null)

/**
 * One printed sheet: orientation, margins, the grid of images with the gap between them, scaling, and the raster filters.
 * Only the pages on this sheet are loaded, off the main thread, and the previous picture stays up until the new one is
 * ready, so dragging a slider doesn't flicker. A page that can't be drawn leaves its place blank and says why.
 */
@Composable
fun SheetPreview(job: Job, sheet: Int, height: Dp = 340.dp, modifier: Modifier = Modifier) {
    val cfg = job.cfg
    val n = max(1, cfg.pagesPerSheet)
    val loaded by produceState(Pictures(), job.doc, job.pageNumbers, sheet, n, cfg.color, cfg.dither, cfg.contrast, cfg.brightness) {
        val shrink = ceil(sqrt(n.toFloat())).toInt()
        value = try {
            Pictures(
                job.doc,
                job.pagesOn(sheet).associateWith { i ->
                    val page = job.doc.page(job.pageNumbers[i], max(40, PREVIEW_DPI / shrink))
                    withContext(Dispatchers.Default) {
                        renderPage(cfg, page.fitInside(max(256, PREVIEW_SIDE / shrink))).let { it.pixels.toImageBitmap(it.width, it.height) }
                    }
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) { // a damaged page or an out-of-memory render must not take the app down
            // Keep what was showing for this document; never another document's pictures.
            Pictures(job.doc, if (value.doc === job.doc) value.bitmaps else emptyMap(), e.message ?: tr("This page couldn't be drawn."))
        }
    }
    val pictures = if (loaded.doc === job.doc) loaded else Pictures() // a new document starts blank rather than showing the old one's pages

    val (pw, ph) = pageSizeMm(cfg)
    val margin = marginMm(cfg, pw, ph)
    val outline = MaterialTheme.colorScheme.outline
    val guide = Color(0xFF6750A4) // Material's baseline purple: the paper is white in a dark theme too, so the margin guide can't take the theme's light primary
    val smooth = cfg.color || cfg.dither == Dither.Grayscale // 1-bit output stays crisp

    Box(modifier.size((height.value * pw / ph).dp, height)) {
    Canvas(Modifier.fillMaxSize()) {
        val k = size.width / pw
        drawRect(Color.White)
        val m = margin * k
        for (p in sheetLayout(cfg, sheet, job.sizes)) {
            val img = pictures.bitmaps[p.page] ?: continue
            clipRect(p.areaX * k, p.areaY * k, (p.areaX + p.areaW) * k, (p.areaY + p.areaH) * k) {
                drawImage(
                    img,
                    dstOffset = IntOffset((p.imgX * k).roundToInt(), (p.imgY * k).roundToInt()),
                    dstSize = IntSize(max(1, (p.imgW * k).roundToInt()), max(1, (p.imgH * k).roundToInt())),
                    filterQuality = if (smooth) FilterQuality.Low else FilterQuality.None,
                )
            }
        }
        drawRect(
            guide.copy(alpha = 0.5f), Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m),
            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
        )
        drawRect(outline, style = Stroke(1.dp.toPx()))
    }
    pictures.problem?.let {
        // On a card of its own: the theme's error colour is pale in dark mode and would vanish on the white page.
        Surface(Modifier.align(Alignment.Center).padding(8.dp), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
            Text(it, Modifier.padding(12.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
    }
}
