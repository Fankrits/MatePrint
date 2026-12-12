package com.fankrits.mateprint

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/** MainActivity sets this while it is on screen: the system print dialog needs an activity to appear over. */
var printManager: PrintManager? = null

actual fun platformSystemPrint(): SystemPrint? = SystemPrint { job, pdf ->
    withContext(Dispatchers.Main) {
        val manager = checkNotNull(printManager) { tr("The print service isn't ready. Bring MatePrint to the front and try again.") }
        // Ask for the paper the pages are laid out on; the person can still change it in the dialog.
        val (w, h) = pageSizeMm(job.cfg)
        fun mils(mm: Float) = (mm / 25.4f * 1000).roundToInt()
        val upright = PrintAttributes.MediaSize("mateprint", "MatePrint", mils(minOf(w, h)), mils(maxOf(w, h)))
        val attributes = PrintAttributes.Builder().setMediaSize(if (w > h) upright.asLandscape() else upright).build()
        manager.print(job.doc.name, PdfAdapter(job.doc.name, pdf), attributes)
    }
    tr("Choose a printer in the print dialog") // the person finishes in Android's own screen, so there is nothing more to wait for here
}

private class PdfAdapter(private val name: String, private val pdf: ByteArray) : PrintDocumentAdapter() {
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, signal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
        if (signal?.isCanceled == true) return callback.onLayoutCancelled()
        callback.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
    }

    override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, signal: CancellationSignal?, callback: WriteResultCallback) {
        try {
            FileOutputStream(destination.fileDescriptor).use { it.write(pdf) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message)
        }
    }
}
