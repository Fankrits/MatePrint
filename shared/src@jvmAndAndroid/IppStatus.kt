package com.fankrits.mateprint

import com.hp.jipp.encoding.*
import com.hp.jipp.model.PrinterState
import com.hp.jipp.model.Types

// jipp 0.7.18 has no marker-* attributes (they come from CUPS and PWG 5100.13), so they are declared by name.
internal val MarkerNames = NameType.Set("marker-names")
internal val MarkerColors = NameType.Set("marker-colors")
internal val MarkerTypes = KeywordType.Set("marker-types")
internal val MarkerLevels = IntType.Set("marker-levels")
internal val MarkerLowLevels = IntType.Set("marker-low-levels")

internal val statusAttributes: List<AttributeType<*>> = listOf(
    Types.printerState, Types.printerStateReasons, Types.printerIsAcceptingJobs, Types.printerAlert,
    Types.printerSupply, Types.printerSupplyDescription, Types.printerSupplyInfoUri,
    MarkerNames, MarkerColors, MarkerTypes, MarkerLevels, MarkerLowLevels,
)

private val colorNames = mapOf("black" to "#000000", "cyan" to "#00FFFF", "magenta" to "#FF00FF", "yellow" to "#FFFF00")

private fun hex(c: String?): String? = c?.trim()?.lowercase()?.let { v ->
    if (v.startsWith("#") && v.length >= 7) v.take(7).uppercase() else colorNames[v]
}

/** marker-levels: 0 to 100 is a percentage; -1 and -2 mean unknown; -3 means some is left. */
private fun percent(level: Int?) = level?.takeIf { it in 0..100 }

internal fun readSupplies(resp: IppPacket): List<Supply> {
    val g = Tag.printerAttributes
    val names = resp.getValues(g, MarkerNames)
    if (names.isNotEmpty()) {
        val colors = resp.getValues(g, MarkerColors)
        val types = resp.getValues(g, MarkerTypes)
        val levels = resp.getValues(g, MarkerLevels)
        val lows = resp.getValues(g, MarkerLowLevels)
        return names.mapIndexed { i, name ->
            val pct = percent(levels.getOrNull(i))
            Supply(
                name = name.value,
                kind = types.getOrNull(i).orEmpty(),
                colorHex = hex(colors.getOrNull(i)?.value),
                percent = pct,
                low = (pct != null && lows.getOrNull(i)?.let { pct <= it } == true) || levels.getOrNull(i) == 0,
            )
        }
    }
    val described = resp.getValues(g, Types.printerSupplyDescription)
    return resp.getValues(g, Types.printerSupply).mapIndexed { i, kv ->
        val level = kv["level"]?.toIntOrNull()
        val max = kv["maxcapacity"]?.toIntOrNull()
        val pct = if (level != null && level >= 0 && max != null && max > 0) (level * 100 / max).coerceIn(0, 100) else null
        val kind = kv["type"].orEmpty()
        Supply(
            name = described.getOrNull(i)?.value ?: kv["colorantname"]?.replaceFirstChar { it.uppercase() }?.plus(" $kind") ?: kind,
            kind = kind,
            colorHex = hex(kv["colorantname"]),
            percent = pct,
            low = pct != null && pct <= 10,
        )
    }
}

internal fun readStatus(resp: IppPacket): PrinterStatus {
    val g = Tag.printerAttributes
    val phase = when (resp.getValue(g, Types.printerState)) {
        PrinterState.idle -> PrinterPhase.Idle
        PrinterState.processing -> PrinterPhase.Busy
        PrinterState.stopped -> PrinterPhase.Stopped
        else -> PrinterPhase.Unknown
    }
    return PrinterStatus(
        phase = phase,
        accepting = resp.getValue(g, Types.printerIsAcceptingJobs),
        problems = resp.getValues(g, Types.printerStateReasons).map(::reasonText).filter { it.isNotEmpty() }.distinct(),
        supplies = readSupplies(resp),
        infoUri = resp.getValue(g, Types.printerSupplyInfoUri)?.toString(),
    )
}
