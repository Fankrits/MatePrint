@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.fankrits.mateprint

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextConcatCTM
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGDataProviderCreateWithCFData
import platform.CoreGraphics.CGDataProviderRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGPDFDocumentCreateWithProvider
import platform.CoreGraphics.CGPDFDocumentGetNumberOfPages
import platform.CoreGraphics.CGPDFDocumentGetPage
import platform.CoreGraphics.CGPDFDocumentIsEncrypted
import platform.CoreGraphics.CGPDFDocumentIsUnlocked
import platform.CoreGraphics.CGPDFDocumentRef
import platform.CoreGraphics.CGPDFDocumentRelease
import platform.CoreGraphics.CGPDFDocumentUnlockWithPassword
import platform.CoreGraphics.CGPDFPageGetBoxRect
import platform.CoreGraphics.CGPDFPageGetDrawingTransform
import platform.CoreGraphics.CGPDFPageGetRotationAngle
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGPDFCropBox
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import kotlin.math.max
import kotlin.math.roundToInt

private class IosPdfFile(private val doc: CGPDFDocumentRef) : PdfFile {
    private var closed = false

    // Page numbers in Core Graphics start at 1.
    private fun page(index: Int) = checkNotNull(CGPDFDocumentGetPage(doc, (index + 1).convert()))

    override val sizes: List<PageInfo> = List(CGPDFDocumentGetNumberOfPages(doc).toInt()) { i ->
        val p = page(i)
        val (w, h) = CGPDFPageGetBoxRect(p, kCGPDFCropBox).useContents { size.width.toFloat() to size.height.toFloat() }
        val sideways = CGPDFPageGetRotationAngle(p) % 180 != 0
        if (sideways) PageInfo(h * PT_TO_MM, w * PT_TO_MM) else PageInfo(w * PT_TO_MM, h * PT_TO_MM)
    }

    override fun render(index: Int, dpi: Int): PageImage {
        check(!closed) { "PDF is closed" }
        val info = sizes[index]
        val k = clampDpi(info.widthMm, info.heightMm, dpi) / 25.4f
        val w = max(1, (info.widthMm * k).roundToInt())
        val h = max(1, (info.heightMm * k).roundToInt())
        val pixels = IntArray(w * h)
        val space = CGColorSpaceCreateDeviceRGB()
        pixels.usePinned { pin ->
            val ctx = CGBitmapContextCreate(
                pin.addressOf(0), w.convert(), h.convert(), 8u, (w * 4).convert(), space,
                CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little,
            )
            CGContextSetRGBFillColor(ctx, 1.0, 1.0, 1.0, 1.0)
            val whole = CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble())
            CGContextFillRect(ctx, whole)
            val p = page(index)
            CGContextConcatCTM(ctx, CGPDFPageGetDrawingTransform(p, kCGPDFCropBox, whole, 0, true)) // fits the crop box to the bitmap, rotation included
            CGContextDrawPDFPage(ctx, p)
            CGContextRelease(ctx)
        }
        CGColorSpaceRelease(space)
        for (i in pixels.indices) pixels[i] = pixels[i] and 0xFFFFFF
        return PageImage(w, h, pixels, info.widthMm, info.heightMm)
    }

    override fun close() {
        if (closed) return
        closed = true
        CGPDFDocumentRelease(doc)
    }
}

actual fun openPdf(bytes: ByteArray, password: String?): PdfFile {
    val data = CFBridgingRetain(bytes.toNSData())
    val provider = CGDataProviderCreateWithCFData(data?.reinterpret())
    CFBridgingRelease(data) // the provider keeps its own hold on the bytes
    val doc = CGPDFDocumentCreateWithProvider(provider)
    CGDataProviderRelease(provider)
    if (doc == null) throw IllegalArgumentException(tr("That file isn't a readable PDF."))
    if (CGPDFDocumentIsEncrypted(doc) && !CGPDFDocumentIsUnlocked(doc) && !CGPDFDocumentUnlockWithPassword(doc, password.orEmpty())) {
        CGPDFDocumentRelease(doc)
        throw PasswordNeeded(wrong = password != null)
    }
    if (CGPDFDocumentGetNumberOfPages(doc) == 0uL) {
        CGPDFDocumentRelease(doc)
        throw IllegalArgumentException(tr("This PDF has no pages."))
    }
    return IosPdfFile(doc)
}
