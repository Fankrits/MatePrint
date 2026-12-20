package com.fankrits.mateprint

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt

// Text is laid out once on an A4 page in points (density 1, so 10.sp is 10 pt), then drawn scaled to whatever dpi is asked.
// ponytail: always A4 portrait; the print layout scales it onto other paper. Add a page-size choice if Letter users mind the margins.
private const val PAGE_W = 595.28f
private const val PAGE_H = 841.89f
private const val MARGIN = 54f // 19 mm
private const val MAX_TEXT_CHARS = 2_000_000 // about 600 pages of plain text
private const val CHUNK_CHARS = 20_000 // laid out a piece at a time, so a long file doesn't need one enormous layout

internal val PlainStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, textDirection = TextDirection.Content)
internal val ProseStyle = TextStyle(fontFamily = FontFamily.Default, fontSize = 11.sp, lineHeight = 15.sp, textDirection = TextDirection.Content)
internal val TableStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 8.sp, textDirection = TextDirection.Content)

/** [text] as A4 pages. Pages are found up front; each is drawn only when asked for. */
internal fun textDoc(title: String, text: AnnotatedString, style: TextStyle, fonts: FontFamily.Resolver): Doc {
    require(text.length <= MAX_TEXT_CHARS) { tr("That file is too long to print as text.") }
    // Not LocaleList(): Android's layout reads its first locale. Not LocalLocale: this runs outside composition.
    @Suppress("DEPRECATION") val measurer = TextMeasurer(fonts, LocaleList(Locale.current), Density(1f), LayoutDirection.Ltr)
    val width = Constraints(maxWidth = (PAGE_W - 2 * MARGIN).toInt())
    val room = PAGE_H - 2 * MARGIN
    val pages = mutableListOf<IntRange>()
    var pageStart = 0
    var used = 0f
    var at = 0
    while (at < text.length) {
        val nl = text.text.indexOf('\n', at + CHUNK_CHARS)
        val end = if (nl < 0) text.length else nl + 1
        // Measured without the newline that ends it, which would add an empty line of its own.
        val layout = measurer.measure(text.subSequence(at, if (end > at && text[end - 1] == '\n') end - 1 else end), style, constraints = width)
        for (line in 0 until layout.lineCount) {
            val h = layout.getLineBottom(line) - layout.getLineTop(line)
            if (used > 0 && used + h > room) {
                val lineStart = at + layout.getLineStart(line)
                pages += pageStart until lineStart
                pageStart = lineStart
                used = 0f
            }
            used += h
        }
        at = end
    }
    pages += pageStart until text.length
    val sizes = List(pages.size) { PageInfo(PAGE_W * PT_TO_MM, PAGE_H * PT_TO_MM) }
    return Doc(title, sizes, { i, dpi ->
        val r = pages[i]
        var end = r.last + 1
        while (end > r.first && text[end - 1] == '\n') end--
        val layout = measurer.measure(text.subSequence(r.first, end), style, constraints = width)
        val k = clampDpi(sizes[i].widthMm, sizes[i].heightMm, dpi) / 72f
        val w = max(1, (PAGE_W * k).roundToInt())
        val h = max(1, (PAGE_H * k).roundToInt())
        val bitmap = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(w.toFloat(), h.toFloat())) {
            drawRect(Color.White)
            scale(k, k, pivot = Offset.Zero) { drawText(layout, topLeft = Offset(MARGIN, MARGIN)) }
        }
        val pixels = IntArray(w * h).also { bitmap.readPixels(it) }
        for (p in pixels.indices) pixels[p] = pixels[p] and 0xFFFFFF
        PageImage(w, h, pixels, sizes[i].widthMm, sizes[i].heightMm)
    })
}

/** Text from a file: UTF-8 (with or without its mark) or UTF-16 with its mark, line ends made "\n" and tabs spaces. */
internal fun decodeText(b: ByteArray): String {
    fun at(i: Int) = b[i].toInt() and 255
    val s = when {
        b.size >= 3 && at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> b.decodeToString(3, b.size)
        b.size >= 2 && (at(0) == 0xFF && at(1) == 0xFE || at(0) == 0xFE && at(1) == 0xFF) -> {
            val little = at(0) == 0xFF
            CharArray((b.size - 2) / 2) { i -> val lo = at(2 + 2 * i + if (little) 0 else 1); val hi = at(2 + 2 * i + if (little) 1 else 0); (hi shl 8 or lo).toChar() }.concatToString()
        }
        else -> b.decodeToString()
    }
    return s.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ")
}

/** True for bytes that read as UTF-8 text without control characters, so a text file with no known extension still opens. */
internal fun looksLikeText(b: ByteArray): Boolean {
    if (b.isEmpty()) return false
    val s = try { b.decodeToString(throwOnInvalidSequence = true) } catch (_: CharacterCodingException) { return false }
    return s.none { it < ' ' && it != '\n' && it != '\r' && it != '\t' && it != '\u000C' }
}

private val heading = Regex("^(#{1,6})\\s+(.*?)\\s*#*$")
private val bullet = Regex("^(\\s*)[-*+]\\s+(.*)")
private val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
private val inline = Regex("(\\*\\*|__)(.+?)\\1|(?<![\\w*])[*_](?![\\s*_])(.+?)(?<!\\s)[*_](?![\\w*])|`([^`]+)`|!?\\[([^\\]]*)]\\([^)]*\\)")
private val headingSizes = listOf(20, 17, 14, 12, 11, 11)

/** Markdown with its marks turned into looks: headings, bold, italic, code, lists, quotes. Tables and HTML stay as written. */
internal fun markdown(src: String): AnnotatedString = buildAnnotatedString {
    fun inlineText(s: String) {
        var last = 0
        for (m in inline.findAll(s)) {
            append(s.substring(last, m.range.first))
            val g = m.groupValues
            when {
                g[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inlineText(g[2]) }
                g[3].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inlineText(g[3]) }
                g[4].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(g[4]) }
                else -> append(g[5]) // a link or picture: its words
            }
            last = m.range.last + 1
        }
        append(s.substring(last))
    }
    var code = false
    val lines = src.split('\n')
    lines.forEachIndexed { i, line ->
        if (line.trimStart().startsWith("```")) {
            code = !code
            return@forEachIndexed
        }
        val h = heading.find(line)
        val b = bullet.find(line)
        when {
            code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 9.sp)) { append(line) }
            h != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = headingSizes[h.groupValues[1].length - 1].sp)) { inlineText(h.groupValues[2]) }
            rule.matches(line) -> append("―".repeat(20))
            b != null -> { append(b.groupValues[1]); append("•  "); inlineText(b.groupValues[2]) }
            line.startsWith(">") -> withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = Color(0xFF555555))) { inlineText(line.trimStart('>', ' ')) }
            else -> inlineText(line)
        }
        if (i < lines.lastIndex) append('\n')
    }
}.trimEndLines()

/** Without the empty lines at the end, which would only print as blank space. */
private fun AnnotatedString.trimEndLines() = subSequence(0, text.trimEnd('\n').length)

/** CSV (or semicolon / tab separated) rows. Quoted cells may hold the separator, quotes ("") and line breaks. */
internal fun csvRows(src: String): List<List<String>> {
    val first = src.substringBefore('\n')
    val sep = listOf(',', ';', '\t').maxBy { c -> first.count { it == c } }
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    while (i < src.length) {
        val c = src[i]
        when {
            quoted && c == '"' && src.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
            c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
            !quoted && c == sep -> { row += cell.toString(); cell.clear() }
            !quoted && c == '\n' -> { row += cell.toString(); cell.clear(); rows += row; row = mutableListOf() }
            else -> cell.append(c)
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
    return rows
}

/** Rows as a table in a fixed-width font: columns padded to line up (up to 40 characters wide), the first row bold. */
internal fun csvTable(rows: List<List<String>>): AnnotatedString = buildAnnotatedString {
    val cols = rows.maxOfOrNull { it.size } ?: 0
    val widths = List(cols) { c -> minOf(40, rows.maxOf { it.getOrNull(c)?.length ?: 0 }) }
    rows.forEachIndexed { r, row ->
        val line = row.mapIndexed { c, v -> v.replace('\n', ' ').padEnd(widths[c]) }.joinToString("  ").trimEnd()
        if (r == 0 && rows.size > 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(line) } else append(line)
        if (r < rows.lastIndex) append('\n')
    }
}

private val xmlToken = Regex("<[^>]*>|[^<]+")
private val tagName = Regex("^</?([\\w:]+)")
private val valAttr = Regex("""w:val="([^"]*)"""")

private fun xmlText(s: String): String = s.replace(Regex("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos);")) { m ->
    when (val e = m.groupValues[1]) {
        "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"
        else -> (if (e[1] == 'x') e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())?.let { cp ->
            if (cp > 0xFFFF) { val v = cp - 0x10000; charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString() } else cp.toChar().toString()
        } ?: m.value
    }
}

/**
 * The words of a Word (.docx) file, with headings, bold, italic and list bullets; table cells side by side.
 * ponytail: text only. Pictures, columns, headers and footers are left out; render through a real word processor if that matters.
 */
internal fun docxText(bytes: ByteArray): AnnotatedString {
    val xml = try { unzipEntry(bytes, "word/document.xml") } catch (_: Exception) { null }
        ?: throw IllegalArgumentException(tr("That Word file couldn't be read."))
    val body = xml.decodeToString()
    return buildAnnotatedString {
        var inText = false
        var bold = false
        var italic = false
        var level = 0 // heading level of this paragraph, 0 for body text
        var tables = 0
        var bulletDue = false
        var tabStops = false // inside <w:tabs>, where <w:tab> defines a stop instead of being one
        for (m in xmlToken.findAll(body)) {
            val t = m.value
            if (!t.startsWith("<")) {
                if (inText) {
                    if (bulletDue) { append("•  "); bulletDue = false }
                    val size = if (level > 0) headingSizes[(level - 1).coerceIn(0, 5)].sp else TextUnit.Unspecified
                    withStyle(SpanStyle(fontWeight = if (bold || level > 0) FontWeight.Bold else null, fontStyle = if (italic) FontStyle.Italic else null, fontSize = size)) { append(xmlText(t)) }
                }
                continue
            }
            val name = tagName.find(t)?.groupValues?.get(1) ?: continue
            val closing = t.startsWith("</")
            val on = valAttr.find(t)?.groupValues?.get(1).let { it == null || it !in setOf("0", "false", "none") }
            when (name) {
                "w:p" -> if (closing || t.endsWith("/>")) append(if (tables > 0) " " else "\n") else { level = 0; bulletDue = false }
                "w:pStyle" -> valAttr.find(t)?.groupValues?.get(1)?.let { v ->
                    level = if (v.equals("Title", true)) 1 else Regex("(?i)heading\\s*(\\d)").find(v)?.groupValues?.get(1)?.toInt() ?: level
                }
                "w:numPr" -> if (!closing) bulletDue = true
                "w:r" -> if (!closing) { bold = false; italic = false }
                "w:b" -> if (!closing) bold = on
                "w:i" -> if (!closing) italic = on
                "w:t" -> inText = !closing && !t.endsWith("/>")
                "w:tabs" -> tabStops = !closing
                "w:tab" -> if (!tabStops) append("    ")
                "w:br", "w:cr" -> if (!closing) append('\n')
                "w:tbl" -> if (closing) tables-- else tables++
                "w:tc" -> if (closing) append("    ")
                "w:tr" -> if (closing) append('\n')
            }
        }
    }.trimEndLines()
}
