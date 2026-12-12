package com.fankrits.mateprint

import org.jetbrains.compose.resources.decodeToImageBitmap

private const val MAX_IMAGE_SIDE = 2560
private val BAD_IMAGE_MESSAGE: String get() = tr("Couldn't read that image. Try a JPEG or PNG.")

/** An image as a platform decoder gave it: straight-alpha ARGB pixels of [width]×[height], which may be smaller than the file's own [originalWidth]×[originalHeight]. */
class Decoded(val width: Int, val height: Int, val argb: IntArray, val originalWidth: Int, val originalHeight: Int)

/**
 * Decodes [bytes] to pixels, shrinking while it decodes where the platform can (so a 50-megapixel photo never exists at
 * full size, which would not fit an Android app's memory) to something at least [maxSide] on its long side. Null when
 * [bytes] aren't an image it can read.
 */
expect fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded?

/** The plain way, for platforms with nothing better: decode everything, then read the pixels out. */
fun decodeWhole(bytes: ByteArray): Decoded? {
    val bitmap = try {
        bytes.decodeToImageBitmap()
    } catch (_: Exception) {
        return null
    }
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return null
    return Decoded(w, h, IntArray(w * h).also { bitmap.readPixels(it) }, w, h)
}

/**
 * Decodes an image file (JPEG, PNG, WebP, BMP, GIF, whatever the platform can read) into one page, upright, with
 * transparency flattened onto white and the longer side capped so a 12-megapixel photo doesn't exhaust memory.
 * Throws [IllegalArgumentException] with a message fit to show a person when the bytes aren't a readable image.
 */
fun decodeImage(bytes: ByteArray): PageImage {
    if (bytes.isEmpty()) throw IllegalArgumentException(BAD_IMAGE_MESSAGE)
    val d = try {
        decodeShrunk(bytes, MAX_IMAGE_SIDE)
    } catch (e: IllegalArgumentException) {
        throw e // already says what is wrong
    } catch (e: Exception) {
        throw IllegalArgumentException(BAD_IMAGE_MESSAGE, e)
    } ?: throw IllegalArgumentException(BAD_IMAGE_MESSAGE)
    flattenOnWhite(d.argb)
    // The physical size comes from the file's own dimensions, so shrinking while decoding doesn't shrink the 100% print size.
    val raw = PageImage(d.width, d.height, d.argb, pxToMm(d.originalWidth, IMAGE_ASSUMED_DPI), pxToMm(d.originalHeight, IMAGE_ASSUMED_DPI))
    // Cap before orienting so rotation allocates at most a 2560-px-side buffer.
    return raw.fitInside(MAX_IMAGE_SIDE).orient(exifOrientation(bytes))
}

/**
 * The EXIF orientation (1..8, 1 = upright) still to be applied to what [decodeShrunk] returned: the file's tag where the
 * platform's decoder leaves photos as stored (Android), and 1 where it already turns them upright (Skia, on desktop and iOS).
 * Applying the tag on top of a decoder that already did would turn the photo twice.
 */
expect fun exifOrientation(bytes: ByteArray): Int

/** Applies EXIF orientation 1..8 to [pixels], swapping physical dimensions for 90°/270° turns. */
fun PageImage.orient(exif: Int): PageImage {
    if (exif !in 2..8) return this
    val swaps = exif >= 5
    val outW = if (swaps) height else width
    val outH = if (swaps) width else height
    val out = IntArray(outW * outH)
    for (y in 0 until outH) {
        val rowOffset = y * outW
        for (x in 0 until outW) {
            val sx = when (exif) {
                2, 3 -> width - 1 - x
                4 -> x
                5, 6 -> y
                7, 8 -> width - 1 - y
                else -> x
            }
            val sy = when (exif) {
                2 -> y
                3, 4 -> height - 1 - y
                5, 8 -> x
                6, 7 -> height - 1 - x
                else -> y
            }
            out[rowOffset + x] = pixels[sy * width + sx]
        }
    }
    return PageImage(
        width = outW,
        height = outH,
        pixels = out,
        widthMm = if (swaps) heightMm else widthMm,
        heightMm = if (swaps) widthMm else heightMm,
    )
}

private fun flattenOnWhite(pixels: IntArray) {
    for (i in pixels.indices) {
        val p = pixels[i]
        val a = p ushr 24
        pixels[i] = when (a) {
            255 -> p and 0xFFFFFF
            0 -> 0xFFFFFF
            else -> {
                val r = 255 - ((255 - (p shr 16 and 255)) * a + 127) / 255
                val g = 255 - ((255 - (p shr 8 and 255)) * a + 127) / 255
                val b = 255 - ((255 - (p and 255)) * a + 127) / 255
                (r shl 16) or (g shl 8) or b
            }
        }
    }
}
