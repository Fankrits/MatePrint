package com.fankrits.mateprint

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.text.font.createFontFamilyResolver
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextDocTest {
    // A window does this in the app; a bare test run has none.
    init { ImageComposeScene(1, 1).close() }
    private val fonts = createFontFamilyResolver()
    private fun open(name: String, bytes: ByteArray, password: String? = null) = runBlocking { openDocument(listOf(Picked(name, bytes)), password, fonts) }
    private fun ink(p: PageImage) = p.pixels.count { (it shr 8 and 255) < 128 }

    private fun docx(body: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("[Content_Types].xml")); z.write("<Types/>".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("word/document.xml"))
            z.write("""<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="w"><w:body>$body</w:body></w:document>""".toByteArray())
            z.closeEntry()
        }
    }.toByteArray()

    private fun lockedPdf(user: String) = ByteArrayOutputStream().also { out ->
        PDDocument().use { d ->
            d.addPage(PDPage())
            d.protect(StandardProtectionPolicy("owner-$user", user, AccessPermission()).apply { encryptionKeyLength = 128 })
            d.save(out)
        }
    }.toByteArray()

    @Test
    fun `a text file becomes A4 pages with ink on them, and a long one runs over several`(): Unit = runBlocking {
        val one = open("notes.txt", "Hello\r\nสวัสดี\tworld".toByteArray())
        assertEquals("notes", one.name)
        assertEquals(1, one.count)
        assertEquals(210f, one.sizes[0].widthMm, 0.5f)
        assertTrue(ink(one.page(0, 100)) > 50)
        val long = open("long.txt", (1..500).joinToString("\n") { "line $it" }.toByteArray())
        assertTrue(long.count in 6..10, "${long.count} pages")
        assertTrue(ink(long.page(long.count - 1, 100)) > 0)
    }

    @Test
    fun `utf-16 and utf-8 with a byte order mark read as the same text`() {
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hé".toByteArray(Charsets.UTF_16LE)
        assertEquals("hé", decodeText(utf16))
        assertEquals("hé", decodeText(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "hé".toByteArray()))
    }

    @Test
    fun `markdown loses its marks but keeps the words`() {
        val md = markdown("# Title\n\nSome **bold**, *italic*, `code` and a [link](http://x).\n- one\n> quoted\n```\n# not a heading\n```")
        assertEquals("Title\n\nSome bold, italic, code and a link.\n•  one\nquoted\n# not a heading", md.text)
        assertTrue(md.spanStyles.isNotEmpty())
        assertEquals("snake_case_name", markdown("snake_case_name").text) // underscores inside words aren't italics
    }

    @Test
    fun `csv cells line up, with quotes, separators and line breaks inside them`() {
        val rows = csvRows("name,note\n\"Smith, J\",\"said \"\"hi\"\"\"\nAl,\"two\nlines\"\n")
        assertEquals(listOf(listOf("name", "note"), listOf("Smith, J", "said \"hi\""), listOf("Al", "two\nlines")), rows)
        assertEquals(listOf("a", "b"), csvRows("a;b")[0]) // semicolons, as a German Excel writes them
        val t = csvTable(rows).text.lines()
        assertEquals(t[0].indexOf("note"), t[1].indexOf("said"))
    }

    @Test
    fun `a word file opens as its text, headings and tables included`(): Unit = runBlocking {
        val doc = docx(
            """<w:p><w:pPr><w:pStyle w:val="Heading1"/><w:tabs><w:tab w:val="left" w:pos="720"/></w:tabs></w:pPr><w:r><w:t>Report &amp; plan</w:t></w:r></w:p>""" +
                """<w:p><w:r><w:rPr><w:b/></w:rPr><w:t xml:space="preserve">Bold </w:t></w:r><w:r><w:t>plain</w:t><w:tab/><w:t>after tab</w:t></w:r></w:p>""" +
                """<w:p><w:pPr><w:numPr><w:ilvl w:val="0"/></w:numPr></w:pPr><w:r><w:t>item</w:t></w:r></w:p>""" +
                """<w:tbl><w:tr><w:tc><w:p><w:r><w:t>A1</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>B1</w:t></w:r></w:p></w:tc></w:tr></w:tbl><w:p/>""",
        )
        assertEquals("Report & plan\nBold plain    after tab\n•  item\nA1     B1", docxText(doc).text.trimEnd())
        val opened = open("report.docx", doc)
        assertEquals(1, opened.count)
        assertTrue(ink(opened.page(0, 100)) > 50)
        assertFailsWith<IllegalArgumentException> { open("old.doc", byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0, 0)) }
        assertFailsWith<IllegalArgumentException> { open("broken.docx", "PK\u0003\u0004 not really".toByteArray()) }
    }

    @Test
    fun `a locked pdf asks for its password, says when it is wrong, and opens with the right one`(): Unit = runBlocking {
        val pdf = lockedPdf("secret")
        assertFalse(assertFailsWith<PasswordNeeded> { open("locked.pdf", pdf) }.wrong)
        assertTrue(assertFailsWith<PasswordNeeded> { open("locked.pdf", pdf, "nope") }.wrong)
        assertEquals(1, open("locked.pdf", pdf, "secret").count)
        assertEquals(1, open("owner-only.pdf", lockedPdf("")).count) // locked only against editing: opens without asking
    }

    @Test
    fun `a file with no extension that reads as text opens as text`() {
        assertEquals(1, open("README", "just words".toByteArray()).count)
        assertFalse(looksLikeText(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `heic and webp photos open on a mac`() {
        if (!System.getProperty("os.name").startsWith("Mac")) return
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val png = File(dir, "p.png").apply { writeBytes(png(40, 30)) }
            val heic = File(dir, "p.heic")
            check(ProcessBuilder("sips", "-s", "format", "heic", png.path, "--out", heic.path).start().waitFor() == 0)
            assertTrue(isHeic(heic.readBytes()))
            val page = runBlocking { open("p.heic", heic.readBytes()).page(0, 100) }
            assertEquals(40 to 30, page.width to page.height)
        } finally {
            dir.deleteRecursively()
        }
    }
}
