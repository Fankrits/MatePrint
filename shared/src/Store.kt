package com.fankrits.mateprint

import com.russhwolf.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Everything that should survive closing the app. Null means "nothing saved yet, use the defaults". */
@Serializable
class Saved(
    /** Printers the person added (not Save as PDF). */
    val printers: List<Printer> = emptyList(),
    val profiles: List<Profile>? = null,
    val config: PrintJobConfig? = null,
    val themeMode: ThemeMode? = null,
    val palette: Palette? = null,
    /** A code from [Languages]; null follows the device. */
    val language: String? = null,
)

/** Reads and writes [Saved] on this device. Both must be cheap and must never throw: damaged or old data reads as null. */
object Store {
    private const val CHUNK_SIZE = 4000
    private const val KEY_COUNT = "mateprint.saved.count"
    private const val KEY_PREFIX = "mateprint.saved."

    internal val json = Json {
        allowStructuredMapKeys = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true // a theme name from another version reads as "not chosen" instead of discarding everything saved
    }

    private val defaultSettings: Settings by lazy { Settings() }

    fun load(): Saved? = load(defaultSettings)

    fun save(saved: Saved) = save(saved, defaultSettings)

    internal fun load(settings: Settings): Saved? = try {
        val count = settings.getIntOrNull(KEY_COUNT) ?: return null
        if (count <= 0) return null
        val payload = buildString {
            for (i in 0 until count) {
                append(settings.getStringOrNull("$KEY_PREFIX$i") ?: return null)
            }
        }
        json.decodeFromString<Saved>(payload)
    } catch (_: Exception) {
        null
    }

    internal fun save(saved: Saved, settings: Settings) {
        try {
            val payload = json.encodeToString(saved)
            val chunks = payload.chunked(CHUNK_SIZE)
            val oldCount = settings.getIntOrNull(KEY_COUNT) ?: 0
            for (i in chunks.indices) {
                settings.putString("$KEY_PREFIX$i", chunks[i])
            }
            // Update the count last so a reader never sees a count past the written chunks.
            settings.putInt(KEY_COUNT, chunks.size)
            for (i in chunks.size until oldCount) {
                settings.remove("$KEY_PREFIX$i")
            }
        } catch (_: Exception) {
            // Persistence is best-effort; the app continues without saved state.
        }
    }
}
