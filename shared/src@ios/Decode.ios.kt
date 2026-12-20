@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.fankrits.mateprint

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringRef
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSNumber
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import kotlin.math.max
import kotlin.math.min

// ImageIO reads whatever the phone's own photos are (HEIC included), shrinks while it decodes, and turns the photo upright by its tag, so nothing is left to apply.
actual fun exifOrientation(bytes: ByteArray): Int = 1

/** A Core Foundation string constant as a Kotlin string, which is what an NSDictionary key from it equals. */
private fun CFStringRef?.text(): String = CFBridgingRelease(CFRetain(this)) as String

actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? {
    val data = CFBridgingRetain(bytes.toNSData())
    val source = CGImageSourceCreateWithData(data?.reinterpret(), null)
    CFBridgingRelease(data) // the source keeps its own hold on the bytes
    if (source == null) return null
    try {
        val props = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0u, null)) as? Map<*, *>
        fun number(key: CFStringRef?) = (props?.get(key.text()) as? NSNumber)?.intValue
        val w = number(kCGImagePropertyPixelWidth) ?: return null
        val h = number(kCGImagePropertyPixelHeight) ?: return null
        if (w <= 0 || h <= 0) return null
        val turned = (number(kCGImagePropertyOrientation) ?: 1) in 5..8 // a sideways photo's upright width is its stored height

        val options = mapOf<Any?, Any?>(
            kCGImageSourceCreateThumbnailFromImageAlways.text() to true,
            kCGImageSourceCreateThumbnailWithTransform.text() to true, // turns it upright
            kCGImageSourceThumbnailMaxPixelSize.text() to NSNumber(int = min(maxSide, max(w, h))),
        )
        val opts = CFBridgingRetain(options)
        val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, opts?.reinterpret())
        CFBridgingRelease(opts)
        if (image == null) return null
        try {
            val dw = CGImageGetWidth(image).toInt()
            val dh = CGImageGetHeight(image).toInt()
            val pixels = IntArray(dw * dh)
            val space = CGColorSpaceCreateDeviceRGB()
            pixels.usePinned { pin ->
                // B, G, R and a byte to skip per pixel: one Int of 0xXXRRGGBB. White first, so transparency is already flattened.
                val ctx = CGBitmapContextCreate(
                    pin.addressOf(0), dw.convert(), dh.convert(), 8u, (dw * 4).convert(), space,
                    CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little,
                )
                CGContextSetRGBFillColor(ctx, 1.0, 1.0, 1.0, 1.0)
                CGContextFillRect(ctx, CGRectMake(0.0, 0.0, dw.toDouble(), dh.toDouble()))
                CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, dw.toDouble(), dh.toDouble()), image)
                CGContextRelease(ctx)
            }
            CGColorSpaceRelease(space)
            for (i in pixels.indices) pixels[i] = pixels[i] or (0xFF shl 24)
            return if (turned) Decoded(dw, dh, pixels, h, w) else Decoded(dw, dh, pixels, w, h)
        } finally {
            CGImageRelease(image)
        }
    } finally {
        platform.CoreFoundation.CFRelease(source)
    }
}

internal actual val imagePickerType: io.github.vinceglb.filekit.dialogs.FileKitType = io.github.vinceglb.filekit.dialogs.FileKitType.Image
