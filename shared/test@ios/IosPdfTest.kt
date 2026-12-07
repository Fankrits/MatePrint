package com.fankrits.mateprint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class IosPdfTest {
    /** A flat grey sheet: what is checked is the file, not the picture. */
    private class Grey(override val width: Int, override val height: Int, override val dpi: Int) : RowSource {
        override fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) = out.fill(0x80.toByte(), 0, rows * width * if (gray) 1 else 3)
    }

    @Test
    fun `a PDF written here reads back with the same pages and sizes`() {
        val bytes = assertNotNull(writePdf(2, "Test", true) { Grey(595, 842, 72) }) // A4 at 72 dpi
        assertEquals("%PDF-", bytes.decodeToString(0, 5))
        val pdf = openPdf(bytes)
        try {
            assertEquals(2, pdf.sizes.size)
            assertEquals(210f, pdf.sizes[0].widthMm, 1f)
            assertEquals(297f, pdf.sizes[0].heightMm, 1f)
        } finally {
            pdf.close()
        }
    }

    @Test
    fun `something that is not a PDF is refused with a message`() {
        assertFailsWith<IllegalArgumentException> { openPdf("not a pdf".encodeToByteArray()) }
    }
}
