@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.fankrits.mateprint

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.readValue
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFRetain
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGPDFContextTitle
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSMutableData
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import kotlin.math.min

/** One sheet as an image, read a band at a time. */
private fun sheetImage(src: RowSource): UIImage {
    val w = src.width
    val h = src.height
    val pixels = IntArray(w * h)
    val rows = min(64, h)
    val band = ByteArray(rows * w * 3)
    var y = 0
    while (y < h) {
        val n = min(rows, h - y)
        src.fill(y, n, false, band)
        for (i in 0 until n * w) {
            pixels[y * w + i] = (0xFF shl 24) or ((band[i * 3].toInt() and 255) shl 16) or ((band[i * 3 + 1].toInt() and 255) shl 8) or (band[i * 3 + 2].toInt() and 255)
        }
        y += n
    }
    val space = CGColorSpaceCreateDeviceRGB()
    val cg = pixels.usePinned { pin ->
        val ctx = CGBitmapContextCreate(
            pin.addressOf(0), w.convert(), h.convert(), 8u, (w * 4).convert(), space,
            CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little,
        )
        CGBitmapContextCreateImage(ctx).also { CGContextRelease(ctx) }
    }
    CGColorSpaceRelease(space)
    return UIImage.imageWithCGImage(cg).also { CGImageRelease(cg) }
}

// ponytail: every sheet goes in as a JPEG (quality 90), so a page of text or a dithered black-and-white page is a little soft
// and 1-bit output is not exact. The Android and desktop writer keeps those lossless; port its Flate path if that matters.
actual fun jpegOf(src: RowSource, quality: Int): ByteArray =
    checkNotNull(UIImageJPEGRepresentation(sheetImage(src), quality / 100.0)) { tr("Couldn't encode the page.") }.toByteArray()

actual fun writePdf(count: Int, title: String, color: Boolean, sheet: (Int) -> RowSource): ByteArray? {
    require(count > 0) { "PDF must have at least one page" }
    val out = NSMutableData()
    UIGraphicsBeginPDFContextToData(out, CGRectZero.readValue(), mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCGPDFContextTitle)) as String to title))
    try {
        for (i in 0 until count) {
            val src = sheet(i)
            require(src.width > 0 && src.height > 0 && src.dpi > 0) { "Sheet $i has invalid dimensions or dpi" }
            val page = CGRectMake(0.0, 0.0, src.width * 72.0 / src.dpi, src.height * 72.0 / src.dpi) // points
            UIGraphicsBeginPDFPageWithInfo(page, null)
            UIImage(data = jpegOf(src, 90).toNSData()).drawInRect(page)
        }
    } finally {
        UIGraphicsEndPDFContext()
    }
    return out.toByteArray()
}
