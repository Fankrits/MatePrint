package com.fankrits.mateprint

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fankrits.mateprint.resources.Res
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.serialization.json.Json

// Translation in one idea: the code keeps its English text, `tr("English text")` looks it up in the language in use, and a missing
// entry just shows the English. A language is one JSON file, composeResources/files/i18n/<code>.json, mapping English text to its
// translation. To add one: add the file and one line to [Languages]. scripts/i18n.py lists what a language still lacks.

/** A language people can pick. [name] is written in that language, so it is never translated. */
class Language(val code: String, val name: String, val rtl: Boolean = false)

/** Layouts mirror for right-to-left languages. The device's own direction can't be used: the language can be chosen inside the app. */
fun layoutDirectionOf(code: String) = if (Languages.firstOrNull { it.code == code }?.rtl == true) LayoutDirection.Rtl else LayoutDirection.Ltr

/** English first; the rest are the files in composeResources/files/i18n. */
val Languages = listOf(
    Language("en", "English"),
    Language("th", "ไทย"),
    Language("es", "Español"),
    Language("zh", "简体中文"),
    Language("hi", "हिन्दी"),
    Language("ar", "العربية", rtl = true),
    Language("fr", "Français"),
    Language("pt", "Português"),
    Language("ru", "Русский"),
    Language("id", "Bahasa Indonesia"),
    Language("de", "Deutsch"),
    Language("ja", "日本語"),
    Language("ko", "한국어"),
    Language("vi", "Tiếng Việt"),
    Language("tr", "Türkçe"),
    Language("it", "Italiano"),
)

object I18n {
    /** English text -> text in the language in use; empty means English. Reading it from a composable makes that composable follow language changes. */
    var table by mutableStateOf<Map<String, String>>(emptyMap())
        internal set
}

/**
 * [en] in the language in use. Each `%s` (or `%1$s`, `%2$s` when a language needs another order) in it is replaced by the matching
 * entry of [args]; `%%` is a percent sign. Without [args] the text is returned as it is, so a plain "100%" needs no escaping.
 */
fun tr(en: String, vararg args: Any?): String {
    val text = I18n.table[en] ?: en
    return if (args.isEmpty()) text else formatMessage(text, args)
}

/** Marks English text that is stored now and shown later (an enum label, say) so scripts/i18n.py still finds it; show it with [tr]. */
fun mark(en: String) = en

internal fun formatMessage(text: String, args: Array<out Any?>): String {
    val out = StringBuilder()
    var next = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c != '%' || i + 1 >= text.length) { out.append(c); i++; continue }
        if (text[i + 1] == '%') { out.append('%'); i += 2; continue }
        // %s or %1$s
        var j = i + 1
        while (j < text.length && text[j].isDigit()) j++
        val positional = j > i + 1 && j < text.length && text[j] == '$'
        val index = if (positional) text.substring(i + 1, j).toInt() - 1 else next++
        val end = if (positional) j + 1 else i + 1
        if (end < text.length && text[end] == 's') {
            out.append(args.getOrNull(index)?.toString().orEmpty())
            i = end + 1
        } else { out.append(c); i++ }
    }
    return out.toString()
}

/** The language to show: the person's choice, else the device's if there is a file for it, else English. */
fun resolveLanguage(chosen: String?, device: String): String =
    Languages.firstOrNull { it.code == chosen }?.code ?: Languages.firstOrNull { it.code == device }?.code ?: "en"

/** The device's language code ("th", "es"…), as it is now. */
expect fun deviceLanguage(): String

private val json = Json { ignoreUnknownKeys = true }

/** The translations for [code]; empty (English) for English or when the file can't be read, so a broken file never blocks the app. */
suspend fun loadTranslations(code: String): Map<String, String> =
    if (code == "en") emptyMap()
    else runCatching { json.decodeFromString<Map<String, String>>(Res.readBytes("files/i18n/$code.json").decodeToString()) }.getOrDefault(emptyMap())
