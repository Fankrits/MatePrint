package com.fankrits.mateprint

import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.io.IOException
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

private class JvmPdfFile(private val doc: PDDocument) : PdfFile {
    private val renderer = PDFRenderer(doc)
    private var closed = false

    override val sizes: List<PageInfo> = List(doc.numberOfPages) { i ->
        val page = doc.getPage(i)
        val box = page.cropBox ?: page.mediaBox
        val wPt = box?.width ?: 0f
        val hPt = box?.height ?: 0f
        val rot = ((page.rotation % 360) + 360) % 360
        val (w, h) = if (rot == 90 || rot == 270) hPt to wPt else wPt to hPt
        PageInfo(w * PT_TO_MM, h * PT_TO_MM)
    }

    @Synchronized
    override fun render(index: Int, dpi: Int): PageImage {
        check(!closed) { "PDF is closed" }
        val info = sizes[index]
        val effectiveDpi = clampDpi(info.widthMm, info.heightMm, dpi)
        val image = renderer.renderImageWithDPI(index, effectiveDpi, ImageType.RGB)
        val w = image.width
        val h = image.height
        val pixels = image.getRGB(0, 0, w, h, null, 0, w)
        for (i in pixels.indices) pixels[i] = pixels[i] and 0xFFFFFF
        return PageImage(w, h, pixels, info.widthMm, info.heightMm)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        doc.close()
    }
}

actual fun openPdf(bytes: ByteArray): PdfFile {
    val doc = try {
        Loader.loadPDF(bytes)
    } catch (e: InvalidPasswordException) {
        throw IllegalArgumentException("This PDF is password protected.", e)
    } catch (e: IOException) {
        throw IllegalArgumentException("That file isn't a readable PDF.", e)
    }
    if (doc.numberOfPages <= 0) {
        doc.close()
        throw IllegalArgumentException("This PDF has no pages.")
    }
    return JvmPdfFile(doc)
}
