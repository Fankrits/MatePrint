package com.fankrits.mateprint

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LangTest {
    @AfterTest fun reset() { I18n.table = emptyMap() }

    @Test fun missingTextShowsEnglishAndFormats() {
        assertEquals("Sent to Brother as job #7", tr("Sent to %s as job #%s", "Brother", 7))
        assertEquals("100%", tr("100%"))
        assertEquals("50% of 3", tr("%s%% of %s", 50, 3))
    }

    @Test fun translationIsUsedAndMayReorderArguments() {
        I18n.table = mapOf("%s of %s" to "%2\$s ของ %1\$s", "Print" to "พิมพ์")
        assertEquals("พิมพ์", tr("Print"))
        assertEquals("3 ของ 1", tr("%s of %s", 1, 3))
        assertEquals("Cancel", tr("Cancel")) // not in the table
    }

    @Test fun languageFollowsTheDeviceUnlessChosen() {
        assertEquals("th", resolveLanguage(null, "th"))
        assertEquals("en", resolveLanguage(null, "tlh")) // unsupported device language
        assertEquals("es", resolveLanguage("es", "th"))
        assertEquals("th", resolveLanguage("xx", "th")) // a removed language falls back to the device
    }

    @Test fun chosenLanguageSurvivesRestart() {
        val back = Store.json.decodeFromString(Saved.serializer(), Store.json.encodeToString(Saved.serializer(), Saved(language = "es")))
        assertEquals("es", testViewModel(back).language)
        assertNull(testViewModel(Saved(language = "klingon")).language)
        assertNull(testViewModel().language)
    }
}
