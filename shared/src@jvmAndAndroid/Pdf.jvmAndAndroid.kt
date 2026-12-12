package com.fankrits.mateprint

import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import kotlin.math.round

private const val HEX = "0123456789ABCDEF"
private const val BAND_ROWS = 64

// A page that Flate squeezes below this stays lossless. Above it, a photo is worth a JPEG if that is less than half the size.
private const val LOSSY_FROM = 512 * 1024
private const val JPEG_QUALITY = 90

// The file is built in memory and copied once more when it is handed over, so keep it well inside a phone's heap.
private const val MAX_PDF_BYTES = 64 * 1024 * 1024

actual fun writePdf(count: Int, title: String, color: Boolean, sheet: (Int) -> RowSource): ByteArray? {
    require(count > 0) { "PDF must have at least one page" }

    // ponytail: the whole PDF is buffered in memory as one ByteArray
    val out = ByteArrayOutputStream()
    fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))

    writeAscii("%PDF-1.4\n")
    out.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

    val infoObj = 3 + count * 3
    val totalObjects = infoObj + 1
    val offsets = IntArray(totalObjects)

    offsets[1] = out.size()
    writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

    offsets[2] = out.size()
    val kids = (0 until count).joinToString(" ") { "${3 + it * 3} 0 R" }
    writeAscii("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count $count >>\nendobj\n")

    val bpp = if (color) 3 else 1
    val colorSpace = if (color) "/DeviceRGB" else "/DeviceGray"

    for (i in 0 until count) {
        val src = sheet(i)
        require(src.width > 0 && src.height > 0 && src.dpi > 0) {
            "Sheet $i has invalid dimensions or dpi"
        }

        val pageObj = 3 + i * 3
        val imgObj = 4 + i * 3
        val contentObj = 5 + i * 3

        val wPt = formatPt(src.width, src.dpi)
        val hPt = formatPt(src.height, src.dpi)

        offsets[pageObj] = out.size()
        writeAscii(
            "$pageObj 0 obj\n" +
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $wPt $hPt] " +
                "/Resources << /XObject << /Im0 $imgObj 0 R >> >> /Contents $contentObj 0 R >>\n" +
                "endobj\n",
        )

        val compressedOut = ByteArrayOutputStream()
        val rowBytes = src.width * bpp
        val maxRows = minOf(BAND_ROWS, src.height)
        val buf = ByteArray(maxRows * rowBytes)
        DeflaterOutputStream(compressedOut).use { def ->
            var y0 = 0
            while (y0 < src.height) {
                val rows = minOf(maxRows, src.height - y0)
                src.fill(y0, rows, !color, buf)
                def.write(buf, 0, rows * rowBytes)
                y0 += rows
            }
        }
        var compressed = compressedOut.toByteArray()
        var filter = "/FlateDecode"
        // A 300 dpi photo is tens of megabytes as lossless pixels and a couple as JPEG; text and flat colour stay lossless and crisp.
        if (color && compressed.size > LOSSY_FROM) {
            val jpeg = jpegOf(src, JPEG_QUALITY)
            if (jpeg.size < compressed.size / 2) {
                compressed = jpeg
                filter = "/DCTDecode"
            }
        }

        check(out.size() + compressed.size <= MAX_PDF_BYTES) {
            tr("This PDF would be over %s MB. Export fewer pages at a time, or pick a lower resolution.", MAX_PDF_BYTES / 1_000_000)
        }
        offsets[imgObj] = out.size()
        writeAscii(
            "$imgObj 0 obj\n" +
                "<< /Type /XObject /Subtype /Image /Width ${src.width} /Height ${src.height} " +
                "/BitsPerComponent 8 /ColorSpace $colorSpace /Filter $filter " +
                "/Length ${compressed.size} >>\nstream\n",
        )
        out.write(compressed)
        writeAscii("\nendstream\nendobj\n")

        val content = "q $wPt 0 0 $hPt 0 0 cm /Im0 Do Q"
        offsets[contentObj] = out.size()
        writeAscii(
            "$contentObj 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n",
        )
    }

    offsets[infoObj] = out.size()
    writeAscii(
        "$infoObj 0 obj\n<< /Title ${formatTitle(title)} /Producer (MatePrint) >>\nendobj\n",
    )

    val xrefOffset = out.size()
    writeAscii("xref\n0 $totalObjects\n")
    writeAscii("0000000000 65535 f \n")
    for (id in 1 until totalObjects) {
        writeAscii(offsets[id].toString().padStart(10, '0') + " 00000 n \n")
    }

    writeAscii(
        "trailer\n<< /Size $totalObjects /Root 1 0 R /Info $infoObj 0 R >>\n" +
            "startxref\n$xrefOffset\n%%EOF\n",
    )

    return out.toByteArray()
}

private fun formatPt(pixels: Int, dpi: Int): String {
    val hundredths = round(pixels * 7200.0 / dpi).toLong()
    val whole = hundredths / 100
    val frac = hundredths % 100
    return when {
        frac == 0L -> whole.toString()
        frac % 10 == 0L -> "$whole.${frac / 10}"
        frac < 10L -> "$whole.0$frac"
        else -> "$whole.$frac"
    }
}

private fun formatTitle(title: String): String {
    if (title.all { it.code < 128 }) {
        return buildString(title.length + 4) {
            append('(')
            for (ch in title) {
                when (ch) {
                    '\\', '(', ')' -> {
                        append('\\')
                        append(ch)
                    }
                    '\r' -> append("\\r")
                    '\n' -> append("\\n")
                    else -> append(ch)
                }
            }
            append(')')
        }
    }
    val bytes = title.toByteArray(Charsets.UTF_16BE)
    return buildString(bytes.size * 2 + 6) {
        append("<FEFF")
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append(HEX[v ushr 4])
            append(HEX[v and 0x0F])
        }
        append('>')
    }
}
