package com.fankrits.mateprint

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val PT_TO_MM = 25.4f / 72f
private const val MAX_PIXELS = 15_990_000.0

private fun clampDpi(widthMm: Float, heightMm: Float, dpi: Int): Float {
    val safeDpi = dpi.coerceAtLeast(1).toDouble()
    val w = widthMm / 25.4 * safeDpi
    val h = heightMm / 25.4 * safeDpi
    val pixels = w * h
    if (pixels <= MAX_PIXELS) return safeDpi.toFloat()
    return (safeDpi * sqrt(MAX_PIXELS / pixels)).toFloat()
}

private class AndroidPdfFile(
    private val tempFile: File,
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    override val sizes: List<PageInfo>,
) : PdfFile {
    private var closed = false

    @Synchronized
    override fun render(index: Int, dpi: Int): PageImage {
        check(!closed) { "PDF is closed" }
        val info = sizes[index]
        val effectiveDpi = clampDpi(info.widthMm, info.heightMm, dpi)
        val page = renderer.openPage(index)
        try {
            val w = max(1, (page.width * effectiveDpi / 72f).roundToInt())
            val h = max(1, (page.height * effectiveDpi / 72f).roundToInt())
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                for (i in pixels.indices) pixels[i] = pixels[i] and 0xFFFFFF
                return PageImage(w, h, pixels, info.widthMm, info.heightMm)
            } finally {
                bitmap.recycle()
            }
        } finally {
            page.close()
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        try {
            renderer.close()
        } finally {
            try {
                pfd.close()
            } catch (_: IOException) {
            } finally {
                tempFile.delete()
            }
        }
    }
}

actual fun openPdf(bytes: ByteArray): PdfFile {
    val tempFile = try {
        File.createTempFile("mateprint-", ".pdf").apply { writeBytes(bytes) }
    } catch (e: IOException) {
        throw IllegalArgumentException("That file isn't a readable PDF.", e)
    }

    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    try {
        pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
        val count = renderer.pageCount
        if (count <= 0) {
            throw IllegalArgumentException("This PDF has no pages.")
        }
        val sizes = List(count) { i ->
            val page = renderer.openPage(i)
            try {
                PageInfo(page.width * PT_TO_MM, page.height * PT_TO_MM)
            } finally {
                page.close()
            }
        }
        return AndroidPdfFile(tempFile, pfd, renderer, sizes)
    } catch (e: SecurityException) {
        quietly { renderer?.close() }
        quietly { pfd?.close() }
        tempFile.delete()
        throw IllegalArgumentException("This PDF is password protected.", e)
    } catch (e: IllegalArgumentException) {
        quietly { renderer?.close() }
        quietly { pfd?.close() }
        tempFile.delete()
        if (e.message == "This PDF has no pages.") throw e
        throw IllegalArgumentException("That file isn't a readable PDF.", e)
    } catch (e: IOException) {
        quietly { renderer?.close() }
        quietly { pfd?.close() }
        tempFile.delete()
        throw IllegalArgumentException("That file isn't a readable PDF.", e)
    } catch (e: IllegalStateException) {
        quietly { renderer?.close() }
        quietly { pfd?.close() }
        tempFile.delete()
        throw IllegalArgumentException("That file isn't a readable PDF.", e)
    }
}

/** Cleanup after a failure must not hide the failure itself. */
private inline fun quietly(block: () -> Unit) {
    try { block() } catch (_: Exception) {}
}
