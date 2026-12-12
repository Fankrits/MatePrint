package com.fankrits.mateprint

import kotlinx.serialization.Serializable

@Serializable
enum class Transport(private val en: String) { Wifi(mark("Wi-Fi / LAN")), Usb(mark("USB OTG")), Bluetooth(mark("Bluetooth")), File(mark("This device")); val label: String get() = tr(en) }

@Serializable
enum class Protocol(private val en: String) {
    Ipp(mark("IPP / PWG-Raster")), JetDirect(mark("JetDirect raw")), EscPos(mark("ESC/POS")), Tspl(mark("TSPL")), Pdf(mark("PDF file")), System(mark("System print dialog"));

    val label: String get() = tr(en)
}

@Serializable
data class PaperSize(val name: String, val widthMm: Float, val heightMm: Float)

object Papers {
    val A4 = PaperSize("A4", 210f, 297f)
    val A5 = PaperSize("A5", 148f, 210f)
    val Letter = PaperSize("Letter", 215.9f, 279.4f)
    val Photo = PaperSize("Photo 4×6 in", 101.6f, 152.4f)
    val Roll58 = PaperSize("58 mm roll", 58f, 150f)
    val Roll80 = PaperSize("80 mm roll", 80f, 150f)
    val Label = PaperSize("Label 100×150 mm", 100f, 150f)
    val A3 = PaperSize("A3", 297f, 420f)
    val A6 = PaperSize("A6", 105f, 148f)
    val Legal = PaperSize("Legal", 215.9f, 355.6f)
    val Executive = PaperSize("Executive", 184.2f, 266.7f)
    val Tabloid = PaperSize("Tabloid", 279.4f, 431.8f)
    val Photo5x7 = PaperSize("Photo 5×7 in", 127f, 177.8f)
    val all = listOf(A4, A5, Letter, Legal, A3, A6, Executive, Tabloid, Photo, Photo5x7, Roll58, Roll80, Label)
}

/** The widths and lengths (mm) a printer accepts for a size it has no name for. */
@Serializable
data class SizeRange(val minW: Float, val minH: Float, val maxW: Float, val maxH: Float) {
    /** Half a millimetre of slack, because 8.5 in turned into mm is not exactly the 215.9 a size is listed with. */
    operator fun contains(p: PaperSize) = p.widthMm in (minW - 0.5f)..(maxW + 0.5f) && p.heightMm in (minH - 0.5f)..(maxH + 0.5f)
}

/** IPP print-quality, as the printer lists it. Not choosing one leaves the printer's own default. */
@Serializable
enum class Quality(private val en: String, val ipp: Int) { Draft(mark("Draft"), 3), Normal(mark("Normal"), 4), High(mark("High"), 5); val label: String get() = tr(en) }

/** What the printer itself does. Anything not listed here is an app-side transform or a fallback. */
@Serializable
data class PrinterCapabilities(
    val thermal: Boolean,
    val color: Boolean,
    val duplex: Boolean,
    val borderless: Boolean,
    val customMedia: Boolean,
    val paper: List<PaperSize>,
    val dpi: List<Int>,
    /** Writes a file instead of printing on paper, so duplex and copies mean nothing. */
    val file: Boolean = false,
    /** The device's own print dialog takes it from here, and asks for copies and sides itself. */
    val dialog: Boolean = false,
    // Everything below is what only a real printer reports; the defaults are what older saved printers get.
    /** [duplex] means either edge; these say which. */
    val longEdge: Boolean = true,
    val shortEdge: Boolean = false,
    val maxCopies: Int = 99,
    /** The widest unprintable edge in mm; 0 when the printer says nothing. */
    val minMarginMm: Float = 0f,
    /** With [customMedia]: the sizes it takes besides [paper]. Null means any. */
    val customRange: SizeRange? = null,
    val qualities: List<Quality> = emptyList(),
    /** IPP keywords such as "stationery" or "photographic", and the printer's input trays such as "tray-1". */
    val mediaTypes: List<String> = emptyList(),
    val trays: List<String> = emptyList(),
    /** Can sort several copies of a multi-page job (1 2 3, 1 2 3) rather than stack them (1 1, 2 2, 3 3). */
    val collate: Boolean = false,
    /** IPP finishings enum codes supported by the printer ("none" omitted). */
    val finishings: List<Int> = emptyList(),
) {
    /** Copies and sides are not the app's to set: a file has neither, and the print dialog asks. */
    val local get() = file || dialog

    /** A size the printer can print on: one it lists, or one inside its custom range. */
    fun offers(p: PaperSize) = p in paper || (customMedia && (customRange?.contains(p) ?: true))
}

/** What only an IPP printer tells us: its own names for our paper sizes, the formats it accepts, how it flips duplex. */
@Serializable
data class IppExtras(
    val media: Map<PaperSize, String>,
    val formats: Set<String>,
    val sheetBack: String = "normal",
    /** The print-color-mode values it lists; empty when it doesn't say, which means send either. */
    val colorModes: Set<String> = emptySet(),
    val operations: Set<String> = emptySet(),
    val ippVersions: List<String> = emptyList(),
    val info: String? = null,
    val location: String? = null,
    val geoLocation: String? = null,
    val moreInfo: String? = null,
    val finishings: List<Int> = emptyList(),
    val mediaReady: Set<String> = emptySet(),
    val pinSupported: Boolean = false,
    val identify: Boolean = false,
    val pinMaxLength: Int = 0,
    val pinEncryptions: List<String> = emptyList(),
)

@Serializable
data class Printer(
    val id: String,
    val name: String,
    val transport: Transport,
    /** IP:port, USB VID:PID, or Bluetooth MAC. */
    val address: String,
    val protocol: Protocol,
    val caps: PrinterCapabilities,
    val ipp: IppExtras? = null,
) {
    val isPdf get() = protocol == Protocol.Pdf

    /** Save as PDF and the system print dialog are always listed, never stored, never removed. */
    val builtIn get() = protocol == Protocol.Pdf || protocol == Protocol.System

    /** Name and address as shown: the built-in destinations are translated, a printer you added is shown as it is. */
    val title: String get() = if (builtIn) tr(name) else name
    val subtitle: String get() = if (builtIn) tr(address) else address
}

@Serializable
enum class Orientation(private val en: String) { Auto(mark("Auto")), Portrait(mark("Portrait")), Landscape(mark("Landscape")); val label: String get() = tr(en) }
@Serializable
enum class MarginMode(private val en: String) { Default(mark("Default")), None(mark("None")), Custom(mark("Custom")); val label: String get() = tr(en) }
@Serializable
enum class Scaling(private val en: String) { Fit(mark("Fit")), Fill(mark("Fill")), Actual(mark("100%")); val label: String get() = tr(en) }

/** Printed size of the image on the sheet. Auto and FullPage have no fixed size; the rest are photo / ID sizes. */
@Serializable
data class ImageSize(val name: String, val widthMm: Float = 0f, val heightMm: Float = 0f) {
    val fixed get() = widthMm > 0f
}

object ImageSizes {
    val Auto = ImageSize(mark("Automatic"))
    val FullPage = ImageSize(mark("Full page")) // edge to edge, so it needs a borderless printer
    val all = listOf(
        Auto, FullPage,
        ImageSize("20×30 cm", 200f, 300f), ImageSize("20×25 cm", 200f, 250f), ImageSize("15×20 cm", 150f, 200f),
        ImageSize("13×18 cm", 130f, 180f), ImageSize("10×15 cm", 100f, 150f), ImageSize("9×13 cm", 90f, 130f),
        ImageSize("6×9 cm", 60f, 90f), ImageSize("54×86 mm", 54f, 86f), ImageSize("51×51 mm", 51f, 51f),
        ImageSize("35×45 mm", 35f, 45f),
    )
}

/** Where the image sits in its cell when it doesn't fill it. x / y: 0 = left / top, 1 = right / bottom. */
@Serializable
enum class Position(private val en: String, val x: Float, val y: Float) {
    TopLeft(mark("Top left"), 0f, 0f), Top(mark("Top"), .5f, 0f), TopRight(mark("Top right"), 1f, 0f),
    Left(mark("Left"), 0f, .5f), Center(mark("Center"), .5f, .5f), Right(mark("Right"), 1f, .5f),
    BottomLeft(mark("Bottom left"), 0f, 1f), Bottom(mark("Bottom"), .5f, 1f), BottomRight(mark("Bottom right"), 1f, 1f);

    val label: String get() = tr(en)
}

/** Grayscale = no halftoning (page printers do their own). The rest produce 1-bit output. */
@Serializable
enum class Dither(private val en: String) {
    Grayscale(mark("Grayscale")), Threshold(mark("Threshold")), FloydSteinberg(mark("Floyd–Steinberg")), Atkinson(mark("Atkinson"));

    val label: String get() = tr(en)
}

/** The most images the settings let you put on one sheet: past this they would be too small to see anyway. */
const val MAX_PAGES_PER_SHEET = 99

/** Single source of truth: the preview and (later) the encoders both read exactly this. */
@Serializable
data class PrintJobConfig(
    val printerId: String? = null,
    val paper: PaperSize = Papers.A4,
    val orientation: Orientation = Orientation.Auto,
    val marginMode: MarginMode = MarginMode.Default,
    val customMarginMm: Float = 10f,
    val scaling: Scaling = Scaling.Fit,
    val imageSize: ImageSize = ImageSizes.Auto,
    val position: Position = Position.Center,
    /** Images on one sheet: any count from 1 up (the settings offer up to [MAX_PAGES_PER_SHEET]). The grid is chosen to suit the sheet. */
    val pagesPerSheet: Int = 1,
    /** Space between neighbouring images when more than one share a sheet. */
    val gapMm: Float = 4f,
    val pageRange: String = "",
    val copies: Int = 1,
    val duplex: Boolean = false,
    /** Which edge a two-sided sheet flips on; only matters while [duplex] is on. */
    val shortEdge: Boolean = false,
    val color: Boolean = true,
    val dither: Dither = Dither.Grayscale,
    /** -100..100, same scale as kmp-printer's ESCPosImageHelper.adjustLevels. */
    val contrast: Int = 0,
    val brightness: Int = 0,
    val dpi: Int = 300,
    /** Null leaves it to the printer. */
    val quality: Quality? = null,
    /** IPP keywords from the printer's own lists; null leaves it to the printer. */
    val mediaType: String? = null,
    val tray: String? = null,
    val collate: Boolean = true,
    /** IPP finishings enum code from the printer's own list; null leaves it to the printer. */
    val finishing: Int? = null,
    /** Set by the printer's limits, never by the person: the edge it can't print on, in mm. */
    val hardMarginMm: Float = 0f,
    val density: Int = 4,
    val cutAfter: Boolean = true,
)

/** Config carries its own printerId, so a profile is just a named config. */
@Serializable
data class Profile(val name: String, val config: PrintJobConfig)
