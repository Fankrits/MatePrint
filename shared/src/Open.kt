package com.fankrits.mateprint

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

const val MAX_FILE_BYTES = 100_000_000

/** Total decoded pixels stay roughly constant however many photos share the job, so a dozen photos can't exhaust a phone's memory. */
private const val SINGLE_PHOTO_SIDE = 2560
private const val MIN_PHOTO_SIDE = 900

// The spec allows a little junk before the header, so look through the first kilobyte.
private fun isPdf(bytes: ByteArray) = "%PDF-" in bytes.copyOfRange(0, min(bytes.size, 1024)).decodeToString()

/**
 * Turns what the person picked into something printable: photos become one page each, in the order picked; a PDF becomes
 * its pages, rendered only when needed. Throws [IllegalArgumentException] with a message fit to show.
 */
suspend fun openDocument(files: List<Picked>): Doc = withContext(Dispatchers.Default) {
    require(files.isNotEmpty()) { tr("Nothing was picked.") }
    files.firstOrNull { it.bytes.size > MAX_FILE_BYTES }?.let { throw IllegalArgumentException(tr("%s is too large to open here (the limit is 100 MB).", it.name)) }
    val title = if (files.size == 1) files[0].name.substringBeforeLast('.') else tr("%s photos", files.size)

    if (files.any { isPdf(it.bytes) }) {
        require(files.size == 1) { tr("Open one PDF at a time.") }
        val pdf = openPdf(files[0].bytes)
        Doc(title, pdf.sizes, { i, dpi -> pdf.render(i, dpi) }, pdf::close)
    } else {
        val side = max(MIN_PHOTO_SIDE, (SINGLE_PHOTO_SIDE / sqrt(files.size.toFloat())).toInt())
        val pages = files.map { f ->
            try {
                decodeImage(f.bytes).fitInside(side)
            } catch (e: IllegalArgumentException) {
                // A file called .pdf that is neither a PDF nor a picture is a broken PDF (a download cut short, say), not a bad photo.
                if (f.name.endsWith(".pdf", ignoreCase = true)) throw IllegalArgumentException(tr("That file isn't a readable PDF."), e)
                // With several photos, say which one it was.
                throw IllegalArgumentException(if (files.size > 1) "${f.name}: ${e.message}" else e.message, e)
            }
        }
        Doc(title, pages.map { it.info }, { i, _ -> pages[i] })
    }
}

/** A document's name as a file name: the characters no file system accepts become underscores. */
fun fileSafe(name: String): String = name.map { if (it in "/\\:*?\"<>|" || it.code < 32) '_' else it }.joinToString("").trim().take(120).ifEmpty { "MatePrint" } // 255 is the most most file systems take, and ".pdf" goes on after this
