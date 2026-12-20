package com.fankrits.mateprint

/** Inflates raw deflate [data] (no zlib header) that should come out [size] bytes long; null if it is damaged or comes out another size. */
internal expect fun inflateRaw(data: ByteArray, size: Int): ByteArray?

/** An entry this big can't be a document's text: refusing it keeps a zip bomb from filling the memory. */
private const val MAX_ENTRY_BYTES = 50_000_000

/** The bytes of entry [name] in the zip archive [zip], or null when it isn't there or can't be read. Stored and deflated entries; no ZIP64. */
internal fun unzipEntry(zip: ByteArray, name: String): ByteArray? {
    fun u16(i: Int) = if (i < 0 || i + 2 > zip.size) -1 else (zip[i].toInt() and 255) or ((zip[i + 1].toInt() and 255) shl 8)
    fun u32(i: Int): Long = if (i < 0 || i + 4 > zip.size) -1 else u16(i).toLong() or (u16(i + 2).toLong() shl 16)
    // The end record is the last 22 bytes, unless an archive comment (up to 64 KB) follows it.
    var end = zip.size - 22
    val stop = maxOf(0, zip.size - 22 - 65_535)
    while (end >= stop && u32(end) != 0x06054b50L) end--
    if (end < stop) return null
    var p = u32(end + 16).toInt()
    repeat(u16(end + 10)) {
        if (u32(p) != 0x02014b50L) return null
        val nameLen = u16(p + 28)
        if (p + 46 + nameLen > zip.size) return null
        if (zip.decodeToString(p + 46, p + 46 + nameLen) == name) {
            val method = u16(p + 10)
            val packed = u32(p + 20)
            val size = u32(p + 24)
            val local = u32(p + 42).toInt()
            if (size > MAX_ENTRY_BYTES || u32(local) != 0x04034b50L) return null
            val start = local + 30 + u16(local + 26) + u16(local + 28)
            if (start + packed > zip.size) return null
            val data = zip.copyOfRange(start, start + packed.toInt())
            return when (method) {
                0 -> data.takeIf { it.size.toLong() == size }
                8 -> inflateRaw(data, size.toInt())
                else -> null
            }
        }
        p += 46 + nameLen + u16(p + 30) + u16(p + 32)
    }
    return null
}
