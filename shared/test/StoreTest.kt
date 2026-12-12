package com.fankrits.mateprint

import com.russhwolf.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class InMemorySettings(private val maxStringLength: Int = 8192) : Settings {
    private val data = mutableMapOf<String, Any>()

    override val keys: Set<String> get() = data.keys.toSet()
    override val size: Int get() = data.size

    override fun clear() = data.clear()
    override fun remove(key: String) {
        data.remove(key)
    }

    override fun hasKey(key: String): Boolean = key in data

    override fun putInt(key: String, value: Int) { data[key] = value }
    override fun getInt(key: String, defaultValue: Int): Int = data[key] as? Int ?: defaultValue
    override fun getIntOrNull(key: String): Int? = data[key] as? Int

    override fun putLong(key: String, value: Long) { data[key] = value }
    override fun getLong(key: String, defaultValue: Long): Long = data[key] as? Long ?: defaultValue
    override fun getLongOrNull(key: String): Long? = data[key] as? Long

    override fun putString(key: String, value: String) {
        require(value.length <= maxStringLength) { "Value too long: ${value.length}" }
        data[key] = value
    }

    override fun getString(key: String, defaultValue: String): String = data[key] as? String ?: defaultValue
    override fun getStringOrNull(key: String): String? = data[key] as? String

    override fun putFloat(key: String, value: Float) { data[key] = value }
    override fun getFloat(key: String, defaultValue: Float): Float = data[key] as? Float ?: defaultValue
    override fun getFloatOrNull(key: String): Float? = data[key] as? Float

    override fun putDouble(key: String, value: Double) { data[key] = value }
    override fun getDouble(key: String, defaultValue: Double): Double = data[key] as? Double ?: defaultValue
    override fun getDoubleOrNull(key: String): Double? = data[key] as? Double

    override fun putBoolean(key: String, value: Boolean) { data[key] = value }
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = data[key] as? Boolean ?: defaultValue
    override fun getBooleanOrNull(key: String): Boolean? = data[key] as? Boolean
}

class StoreTest {
    @Test
    fun `round trip of printers profiles and non-default config`() {
        val settings = InMemorySettings()
        val ippPrinter = Printer(
            id = "p-ipp",
            name = "Studio Laser",
            transport = Transport.Wifi,
            address = "192.168.1.50:631",
            protocol = Protocol.Ipp,
            caps = PrinterCapabilities(
                thermal = false,
                color = true,
                duplex = true,
                borderless = true,
                customMedia = true,
                paper = listOf(Papers.A4, Papers.Photo),
                dpi = listOf(300, 600),
            ),
            ipp = IppExtras(
                media = mapOf(Papers.A4 to "iso_a4_210x297mm", Papers.Photo to "na_index-4x6_4x6in"),
                formats = setOf("image/pwg-raster", "application/pdf"),
                sheetBack = "rotated",
            ),
        )
        val usbPrinter = Printer(
            id = "p-usb",
            name = "Desk Label",
            transport = Transport.Usb,
            address = "0483:5740",
            protocol = Protocol.Tspl,
            caps = PrinterCapabilities(
                thermal = true,
                color = false,
                duplex = false,
                borderless = true,
                customMedia = false,
                paper = listOf(Papers.Label),
                dpi = listOf(203),
            ),
            ipp = null,
        )
        val fullConfig = PrintJobConfig(
            printerId = "p-ipp",
            paper = Papers.Photo,
            orientation = Orientation.Landscape,
            marginMode = MarginMode.Custom,
            customMarginMm = 6.5f,
            scaling = Scaling.Fill,
            imageSize = ImageSizes.FullPage,
            position = Position.BottomRight,
            pagesPerSheet = 4,
            gapMm = 2.5f,
            pageRange = "1-3,5",
            copies = 3,
            duplex = true,
            color = false,
            dither = Dither.Atkinson,
            contrast = 25,
            brightness = -15,
            dpi = 600,
            density = 7,
            cutAfter = false,
        )
        val profiles = listOf(
            Profile("Borderless Photo", fullConfig),
            Profile("Draft A4", PrintJobConfig(printerId = "p-ipp", paper = Papers.A4, dither = Dither.FloydSteinberg)),
        )
        val original = Saved(
            printers = listOf(ippPrinter, usbPrinter),
            profiles = profiles,
            config = fullConfig,
        )

        Store.save(original, settings)
        val decoded = Store.load(settings)
        assertNotNull(decoded)

        assertEquals(original.printers, decoded.printers)
        assertEquals(original.profiles, decoded.profiles)
        assertEquals(original.config, decoded.config)
        assertEquals("rotated", decoded.printers[0].ipp?.sheetBack)
        assertEquals(ImageSizes.FullPage, decoded.config?.imageSize)
        assertTrue(Papers.A4 in decoded.printers[0].caps.paper)
    }

    @Test
    fun `payload from future with unknown field still loads`() {
        val settings = InMemorySettings()
        val futureJson = """
            {
              "printers": [],
              "profiles": [{"name": "Test", "config": {"printerId": "p1", "futureSetting": 42}}],
              "config": {"printerId": "p1", "newFlag": true},
              "futureTopLevel": "hello"
            }
        """.trimIndent()
        settings.putString("mateprint.saved.0", futureJson)
        settings.putInt("mateprint.saved.count", 1)

        val decoded = Store.load(settings)
        assertNotNull(decoded)
        assertEquals("p1", decoded.config?.printerId)
        assertEquals("Test", decoded.profiles?.single()?.name)
    }

    @Test
    fun `older saved printers and profiles without finishing fields still load`() {
        val settings = InMemorySettings()
        val oldJson = """
            {
              "printers": [
                {
                  "id": "p-old",
                  "name": "Old Laser",
                  "transport": "Wifi",
                  "address": "192.168.1.99:631",
                  "protocol": "Ipp",
                  "caps": {
                    "thermal": false,
                    "color": true,
                    "duplex": false,
                    "borderless": false,
                    "customMedia": false,
                    "paper": [{"name": "A4", "widthMm": 210.0, "heightMm": 297.0}],
                    "dpi": [300]
                  }
                }
              ],
              "profiles": [{"name": "Plain", "config": {"printerId": "p-old"}}],
              "config": {"printerId": "p-old"}
            }
        """.trimIndent()
        settings.putString("mateprint.saved.0", oldJson)
        settings.putInt("mateprint.saved.count", 1)

        val decoded = Store.load(settings)
        assertNotNull(decoded)
        assertEquals(emptyList(), decoded.printers.single().caps.finishings)
        assertNull(decoded.profiles?.single()?.config?.finishing)
        assertNull(decoded.config?.finishing)
    }

    @Test
    fun `garbage string returns null`() {
        val settings = InMemorySettings()
        settings.putString("mateprint.saved.0", "not valid json {{{")
        settings.putInt("mateprint.saved.count", 1)

        assertNull(Store.load(settings))
    }

    @Test
    fun `missing chunk returns null`() {
        val settings = InMemorySettings()
        settings.putString("mateprint.saved.0", """{"printers":[]}""")
        settings.putInt("mateprint.saved.count", 2)

        assertNull(Store.load(settings))
    }

    @Test
    fun `missing count returns null`() {
        val settings = InMemorySettings()
        assertNull(Store.load(settings))
    }

    @Test
    fun `large payload over 20000 chars round trips and shorter save removes stale chunks`() {
        val settings = InMemorySettings(maxStringLength = 8192)
        val manyPrinters = (1..80).map { i ->
            Printer(
                id = "printer-$i",
                name = "Long Printer Name Number $i With Extra Details",
                transport = Transport.Wifi,
                address = "192.168.1.$i:631",
                protocol = Protocol.Ipp,
                caps = PrinterCapabilities(
                    thermal = false,
                    color = true,
                    duplex = true,
                    borderless = false,
                    customMedia = false,
                    paper = listOf(Papers.A4, Papers.Letter),
                    dpi = listOf(300, 600),
                ),
            )
        }
        val largeSaved = Saved(printers = manyPrinters)
        val encodedLength = Store.json.encodeToString(largeSaved).length
        assertTrue(encodedLength > 20_000, "Expected >20000 chars, got $encodedLength")

        Store.save(largeSaved, settings)
        val largeChunkCount = settings.getIntOrNull("mateprint.saved.count") ?: 0
        assertTrue(largeChunkCount >= 6)

        val decodedLarge = Store.load(settings)
        assertNotNull(decodedLarge)
        assertEquals(manyPrinters, decodedLarge.printers)

        // Now save a much smaller payload and ensure stale chunks are removed.
        val smallSaved = Saved(printers = listOf(manyPrinters.first()))
        Store.save(smallSaved, settings)
        assertEquals(1, settings.getIntOrNull("mateprint.saved.count"))
        for (i in 1 until largeChunkCount) {
            assertFalse(settings.hasKey("mateprint.saved.$i"), "Stale chunk $i should be removed")
        }

        val decodedSmall = Store.load(settings)
        assertNotNull(decodedSmall)
        assertEquals(listOf(manyPrinters.first()), decodedSmall.printers)
    }

    @Test
    fun `theme choice round trips and an unknown palette keeps everything else`() {
        val settings = InMemorySettings()
        Store.save(Saved(themeMode = ThemeMode.Dark, palette = Palette.Teal), settings)
        val back = Store.load(settings)
        assertNotNull(back)
        assertEquals(ThemeMode.Dark, back.themeMode)
        assertEquals(Palette.Teal, back.palette)

        // A palette from a newer version must not throw away the printers saved beside it.
        settings.putString("mateprint.saved.0", """{"printers": [], "config": {"printerId": "p1"}, "palette": "Neon"}""")
        settings.putInt("mateprint.saved.count", 1)
        val future = Store.load(settings)
        assertNotNull(future)
        assertNull(future.palette)
        assertEquals("p1", future.config?.printerId)
    }

    @Test
    fun `view model restores the saved theme and saves a changed one`() {
        val vm = testViewModel(Saved(themeMode = ThemeMode.Dark, palette = Palette.Teal))
        assertEquals(ThemeMode.Dark, vm.themeMode)
        assertEquals(Palette.Teal, vm.palette)

        vm.palette = Palette.Rose
        assertEquals(Palette.Rose, vm.saved().palette)
        assertEquals(ThemeMode.Dark, vm.saved().themeMode)

        // Nothing saved yet: Material's own look, following the device.
        val fresh = testViewModel()
        assertEquals(ThemeMode.System, fresh.themeMode)
        assertEquals(Palette.Material, fresh.palette)
    }
}
