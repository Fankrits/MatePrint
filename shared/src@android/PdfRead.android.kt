package com.fankrits.mateprint

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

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

/** PdfRenderer takes a password from Android 15, and on Android 11 to 14 once a system update brings it (SDK extension 13). */
private val passwordsWork: Boolean
    get() = Build.VERSION.SDK_INT >= 35 || (Build.VERSION.SDK_INT >= 30 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13)

@SuppressLint("NewApi") // LoadParams is only reached when passwordsWork says it is there
private fun openRenderer(pfd: ParcelFileDescriptor, password: String?): PdfRenderer =
    if (password != null && passwordsWork) PdfRenderer(pfd, LoadParams.Builder().setPassword(password).build()) else PdfRenderer(pfd)

actual fun openPdf(bytes: ByteArray, password: String?): PdfFile {
    val tempFile = try {
        File.createTempFile("mateprint-", ".pdf").apply { writeBytes(bytes) }
    } catch (e: IOException) {
        throw IllegalArgumentException(tr("That file isn't a readable PDF."), e)
    }

    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    try {
        pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = openRenderer(pfd, password)
        val count = renderer.pageCount
        if (count <= 0) {
            throw IllegalArgumentException(tr("This PDF has no pages."))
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
        if (!passwordsWork) throw IllegalArgumentException(tr("This PDF is password protected, and this version of Android can't open locked PDFs."), e)
        throw PasswordNeeded(wrong = password != null).initCause(e)
    } catch (e: IllegalArgumentException) {
        quietly { renderer?.close() }
        quietly { pfd?.close() }
        tempFile.delete()
        if (e.message == tr("This PDF has no pages.")) throw e
        throw IllegalArgumentException(tr("That file isn't a readable PDF."), e)
    } catch (e: IOException) {
        quietly { renderer?.close() }
        quietly { pfd?.close() }
        tempFile.delete()
        throw IllegalArgumentException(tr("That file isn't a readable PDF."), e)
    } catch (e: IllegalStateException) {
        quietly { renderer?.close() }
        quietly { pfd?.close() }
        tempFile.delete()
        throw IllegalArgumentException(tr("That file isn't a readable PDF."), e)
    }
}

/** Cleanup after a failure must not hide the failure itself. */
private inline fun quietly(block: () -> Unit) {
    try { block() } catch (_: Exception) {}
}
