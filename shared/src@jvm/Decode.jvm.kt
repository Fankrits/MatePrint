package com.fankrits.mateprint

import io.github.vinceglb.filekit.dialogs.FileKitType
import org.jetbrains.skia.Image
import java.nio.file.Files
import java.util.concurrent.TimeUnit

// Skia, which decodes on desktop, already turns a photo upright by its EXIF tag (ExifTest checks this), so nothing is left to apply.
actual fun exifOrientation(bytes: ByteArray): Int = 1

internal actual val imagePickerType: FileKitType = FileKitType.File("png", "jpg", "jpeg", "gif", "bmp", "webp", "heic", "heif")

/** About 64 MB of pixels at 4 bytes each is held twice while decoding; past this a small file (a few kilobytes of one colour, say) would take gigabytes. */
private const val MAX_PIXELS = 64_000_000L

/** HEIC / HEIF (what iPhones take photos in): an ISO media file whose brand says so. */
internal fun isHeic(b: ByteArray) = b.size >= 12 && b.decodeToString(4, 8) == "ftyp" && b.decodeToString(8, 12) in setOf("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1")

actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? {
    // Skia reads only the header for the size; the pixels are decoded later, on demand.
    val pixels = try {
        Image.makeFromEncoded(bytes).use { it.width.toLong() * it.height }
    } catch (_: Exception) {
        return if (isHeic(bytes)) decodeShrunk(heicToJpeg(bytes) ?: return null, maxSide) else null
    }
    if (pixels > MAX_PIXELS) throw IllegalArgumentException(tr("That image is too large to open here (the limit is %s megapixels).", MAX_PIXELS / 1_000_000))
    return decodeWhole(bytes)
}

/**
 * Skia on desktop can't read HEIC, but every Mac has `sips`, which can. JPEG keeps the photo's orientation tag, which Skia then applies.
 * ponytail: Windows and Linux have no such tool; a pure-Java HEVC decoder is a big dependency, so those ask for a JPEG instead.
 */
private fun heicToJpeg(bytes: ByteArray): ByteArray? {
    if (!System.getProperty("os.name").orEmpty().startsWith("Mac")) throw IllegalArgumentException(tr("HEIC photos can't be opened on this computer. Save it as a JPEG first."))
    val dir = Files.createTempDirectory("mateprint-heic")
    try {
        val input = dir.resolve("in.heic").also { Files.write(it, bytes) }
        val output = dir.resolve("out.jpg")
        val p = ProcessBuilder("/usr/bin/sips", "-s", "format", "jpeg", "-s", "formatOptions", "best", input.toString(), "--out", output.toString())
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        if (!p.waitFor(30, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return null
        }
        return if (p.exitValue() == 0 && Files.exists(output)) Files.readAllBytes(output) else null
    } finally {
        dir.toFile().deleteRecursively()
    }
}
