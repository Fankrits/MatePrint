package com.fankrits.mateprint

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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

private fun startsWith(bytes: ByteArray, vararg head: Int) = bytes.size >= head.size && head.indices.all { (bytes[it].toInt() and 255) == head[it] }

private enum class Kind { Pdf, Word, Text, Markdown, Table, Image }

private fun kindOf(f: Picked): Kind {
    val ext = f.name.substringAfterLast('.', "").lowercase()
    return when {
        isPdf(f.bytes) -> Kind.Pdf
        startsWith(f.bytes, 0x50, 0x4B, 3, 4) && (ext == "docx" || unzipEntry(f.bytes, "word/document.xml") != null) -> Kind.Word
        // The Word of before 2007 is a binary format of its own: too much to read here.
        startsWith(f.bytes, 0xD0, 0xCF, 0x11, 0xE0) && ext in setOf("doc", "dot", "") -> throw IllegalArgumentException(tr("Old Word files (.doc) can't be opened. Save it as .docx or PDF first."))
        ext in setOf("md", "markdown") -> Kind.Markdown
        ext in setOf("csv", "tsv") -> Kind.Table
        ext in setOf("txt", "text", "log") -> Kind.Text
        else -> Kind.Image
    }
}

/**
 * Turns what the person picked into something printable: photos become one page each, in the order picked; a PDF becomes
 * its pages, rendered only when needed; text, Markdown, CSV and Word files are laid out on A4 pages with [fonts].
 * A locked PDF is opened with [password]. Throws [IllegalArgumentException] with a message fit to show ([PasswordNeeded] for a locked PDF).
 */
suspend fun openDocument(files: List<Picked>, password: String? = null, fonts: FontFamily.Resolver? = null): Doc = withContext(Dispatchers.Default) {
    require(files.isNotEmpty()) { tr("Nothing was picked.") }
    files.firstOrNull { it.bytes.size > MAX_FILE_BYTES }?.let { throw IllegalArgumentException(tr("%s is too large to open here (the limit is 100 MB).", it.name)) }
    val title = if (files.size == 1) files[0].name.substringBeforeLast('.') else tr("%s photos", files.size)
    val kinds = files.map(::kindOf)
    fun text(t: AnnotatedString, style: TextStyle) = textDoc(title, t, style, checkNotNull(fonts) { "Text needs fonts to be laid out." })

    if (kinds.any { it != Kind.Image }) require(files.size == 1) { tr("Open one document at a time.") }
    when (kinds[0]) {
        Kind.Pdf -> {
            val pdf = openPdf(files[0].bytes, password)
            Doc(title, pdf.sizes, { i, dpi -> pdf.render(i, dpi) }, pdf::close)
        }
        Kind.Word -> text(docxText(files[0].bytes), ProseStyle)
        Kind.Markdown -> text(markdown(decodeText(files[0].bytes)), ProseStyle)
        Kind.Table -> text(csvTable(csvRows(decodeText(files[0].bytes))), TableStyle)
        Kind.Text -> text(AnnotatedString(decodeText(files[0].bytes)), PlainStyle)
        Kind.Image -> {
            val side = max(MIN_PHOTO_SIDE, (SINGLE_PHOTO_SIDE / sqrt(files.size.toFloat())).toInt())
            val pages = files.map { f ->
                try {
                    decodeImage(f.bytes).fitInside(side)
                } catch (e: IllegalArgumentException) {
                    // A file called .pdf that is neither a PDF nor a picture is a broken PDF (a download cut short, say), not a bad photo.
                    if (f.name.endsWith(".pdf", ignoreCase = true)) throw IllegalArgumentException(tr("That file isn't a readable PDF."), e)
                    // A text file with a name that says nothing (no extension, or an odd one) still reads as text.
                    if (files.size == 1 && looksLikeText(f.bytes)) return@withContext text(AnnotatedString(decodeText(f.bytes)), PlainStyle)
                    // With several photos, say which one it was.
                    throw IllegalArgumentException(if (files.size > 1) "${f.name}: ${e.message}" else e.message, e)
                }
            }
            Doc(title, pages.map { it.info }, { i, _ -> pages[i] })
        }
    }
}

/** A document's name as a file name: the characters no file system accepts become underscores. */
fun fileSafe(name: String): String = name.map { if (it in "/\\:*?\"<>|" || it.code < 32) '_' else it }.joinToString("").trim().take(120).ifEmpty { "MatePrint" } // 255 is the most most file systems take, and ".pdf" goes on after this
