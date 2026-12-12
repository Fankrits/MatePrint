package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TranslationFilesTest {
    private val holes = Regex("%(\\d+\\$)?s")

    @Test fun everyLanguageLoadsAndKeepsItsPlaceholders() = runBlocking {
        for (l in Languages.filter { it.code != "en" }) {
            val table = loadTranslations(l.code)
            assertTrue(table.isNotEmpty(), "${l.code} did not load")
            table.forEach { (en, text) -> assertEquals(holes.findAll(en).count(), holes.findAll(text).count(), "${l.code}: $en") }
        }
    }
}
