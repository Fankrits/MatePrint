package com.fankrits.mateprint

/** An open PDF. Rendering blocks; [Doc] serializes the calls, but implementations should still guard their own state. */
interface PdfFile {
    /** Every page's size on paper (in mm, with the page's rotation applied), known without rendering anything. */
    val sizes: List<PageInfo>

    /** Page [index] rendered onto white at about [dpi]. Implementations clamp [dpi] so the bitmap stays under ~16 megapixels. */
    fun render(index: Int, dpi: Int): PageImage

    fun close()
}

/** Opens a PDF held in memory. Throws [IllegalArgumentException] with a message fit to show a person: not a PDF, damaged, password protected, no pages. */
expect fun openPdf(bytes: ByteArray): PdfFile
