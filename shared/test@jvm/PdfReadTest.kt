package com.fankrits.mateprint

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.awt.Color
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PdfReadTest {

    private fun buildPdf(block: (PDDocument) -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            block(doc)
            doc.save(out)
        }
        return out.toByteArray()
    }

    @Test
    fun `reads A4, US Letter landscape, and rotated page sizes`() {
        val bytes = buildPdf { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            doc.addPage(PDPage(PDRectangle(PDRectangle.LETTER.height, PDRectangle.LETTER.width)))
            doc.addPage(PDPage(PDRectangle.A4).apply { rotation = 90 })
        }

        val pdf = openPdf(bytes)
        try {
            assertEquals(3, pdf.sizes.size)

            val a4 = pdf.sizes[0]
            assertTrue(abs(a4.widthMm - 210f) < 0.5f, "A4 width was ${a4.widthMm}")
            assertTrue(abs(a4.heightMm - 297f) < 0.5f, "A4 height was ${a4.heightMm}")

            val letterLandscape = pdf.sizes[1]
            assertTrue(abs(letterLandscape.widthMm - 279.4f) < 0.5f, "Letter landscape width was ${letterLandscape.widthMm}")
            assertTrue(abs(letterLandscape.heightMm - 215.9f) < 0.5f, "Letter landscape height was ${letterLandscape.heightMm}")

            val rotated = pdf.sizes[2]
            assertTrue(abs(rotated.widthMm - 297f) < 0.5f, "Rotated A4 width was ${rotated.widthMm}")
            assertTrue(abs(rotated.heightMm - 210f) < 0.5f, "Rotated A4 height was ${rotated.heightMm}")
        } finally {
            pdf.close()
        }
    }

    @Test
    fun `renders onto white background with black rectangle and no alpha`() {
        val bytes = buildPdf { doc ->
            val page = PDPage(PDRectangle(200f, 200f))
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.setNonStrokingColor(Color.BLACK)
                cs.addRect(20f, 20f, 60f, 60f)
                cs.fill()
            }
        }

        val pdf = openPdf(bytes)
        try {
            val img = pdf.render(0, 72)
            assertEquals(200, img.width)
            assertEquals(200, img.height)
            assertTrue(img.pixels.all { (it ushr 24) == 0 }, "Expected no alpha bits set")

            // Top-left is outside the rectangle -> white
            assertEquals(0xFFFFFF, img.pixels[10 * img.width + 10])
            // PDF y=20..80 from bottom maps to y=120..180 from top in a 200px image
            assertEquals(0x000000, img.pixels[150 * img.width + 50])
        } finally {
            pdf.close()
        }
    }

    @Test
    fun `clamps dpi for huge poster pages to stay under 16 megapixels`() {
        val ptSize = 5000f * 72f / 25.4f
        val bytes = buildPdf { doc ->
            doc.addPage(PDPage(PDRectangle(ptSize, ptSize)))
        }

        val pdf = openPdf(bytes)
        try {
            val img = pdf.render(0, 300)
            val pixelCount = img.width.toLong() * img.height.toLong()
            assertTrue(pixelCount <= 16_000_000L, "Pixel count $pixelCount exceeded 16 MP")
        } finally {
            pdf.close()
        }
    }

    @Test
    fun `password protected PDF throws expected message`() {
        val bytes = buildPdf { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            doc.protect(StandardProtectionPolicy("owner", "user", AccessPermission()))
        }

        val ex = assertFailsWith<IllegalArgumentException> { openPdf(bytes) }
        assertEquals("This PDF is password protected.", ex.message)
    }

    @Test
    fun `garbage bytes and empty bytes throw not readable message`() {
        val garbageEx = assertFailsWith<IllegalArgumentException> {
            openPdf("not a pdf at all".encodeToByteArray())
        }
        assertEquals("That file isn't a readable PDF.", garbageEx.message)

        val emptyEx = assertFailsWith<IllegalArgumentException> {
            openPdf(ByteArray(0))
        }
        assertEquals("That file isn't a readable PDF.", emptyEx.message)
    }

    @Test
    fun `zero page PDF throws no pages message`() {
        val bytes = buildPdf { }
        val ex = assertFailsWith<IllegalArgumentException> { openPdf(bytes) }
        assertEquals("This PDF has no pages.", ex.message)
    }

    @Test
    fun `close is idempotent`() {
        val bytes = buildPdf { doc -> doc.addPage(PDPage(PDRectangle.A4)) }
        val pdf = openPdf(bytes)
        pdf.close()
        pdf.close()
    }
}
