package com.fankrits.mateprint

import com.hp.jipp.encoding.*
import com.hp.jipp.model.JobState
import com.hp.jipp.model.Operation
import com.hp.jipp.model.PrinterState
import com.hp.jipp.model.Types
import java.net.URI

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
    if (v.startsWith("#") && v.length >= 7 && v.substring(1, 7).all { it in '0'..'9' || it in 'a'..'f' }) v.take(7).uppercase() else colorNames[v]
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
        val pct = if (level != null && level >= 0 && max != null && max > 0) (level.toLong() * 100 / max).toInt().coerceIn(0, 100) else null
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
    val phase = when (resp.firstValue(g, Types.printerState)) {
        PrinterState.idle -> PrinterPhase.Idle
        PrinterState.processing -> PrinterPhase.Busy
        PrinterState.stopped -> PrinterPhase.Stopped
        else -> PrinterPhase.Unknown
    }
    return PrinterStatus(
        phase = phase,
        accepting = resp.firstValue(g, Types.printerIsAcceptingJobs),
        problems = resp.getValues(g, Types.printerStateReasons).map(::reasonText).filter { it.isNotEmpty() }.distinct(),
        supplies = readSupplies(resp),
        infoUri = resp.firstValue(g, Types.printerSupplyInfoUri)?.toString(),
    )
}

internal fun readJobs(resp: IppPacket): List<QueueJob> =
    resp.attributeGroups.filter { it.tag == Tag.jobAttributes }.mapNotNull { g ->
        val id = g.getValue(Types.jobId) ?: return@mapNotNull null
        val name = g.getValue(Types.jobName)?.value?.takeIf { it.isNotBlank() } ?: tr("Job #%s", id)
        val owner = g.getValue(Types.jobOriginatingUserName)?.value?.takeIf { it.isNotBlank() }
        val phase = when (g.getValue(Types.jobState)) {
            JobState.pending -> JobPhase.Pending
            JobState.pendingHeld -> JobPhase.Held
            JobState.processing -> JobPhase.Processing
            JobState.processingStopped -> JobPhase.Stopped
            JobState.canceled -> JobPhase.Canceled
            JobState.aborted -> JobPhase.Aborted
            JobState.completed -> JobPhase.Completed
            else -> JobPhase.Pending
        }
        val problems = g.getValues(Types.jobStateReasons).map(::reasonText).filter { it.isNotEmpty() }.distinct()
        val pages = (g.getValue(Types.jobImpressionsCompleted) ?: g.getValue(Types.jobMediaSheetsCompleted))?.takeIf { it >= 0 }
        QueueJob(id, name, owner, phase, problems, pages)
    }

internal fun controlPacket(uri: URI, action: Control, jobId: Int?): IppPacket {
    fun op(o: Operation, vararg extra: Attribute<*>): IppPacket = IppPacket.Builder(o)
        .putOperationAttributes(
            Types.attributesCharset.of("utf-8"),
            Types.attributesNaturalLanguage.of("en"),
            Types.printerUri.of(uri),
            Types.requestingUserName.of("MatePrint"),
            *extra,
        )
        .build()
    return when (action) {
        Control.CancelJob -> IppPacket.cancelJob(uri, checkNotNull(jobId) { "Missing job id." }).build()
        Control.HoldJob -> op(Operation.holdJob, Types.jobId.of(checkNotNull(jobId) { "Missing job id." }))
        Control.ReleaseJob -> op(Operation.releaseJob, Types.jobId.of(checkNotNull(jobId) { "Missing job id." }))
        Control.Pause -> op(Operation.pausePrinter)
        Control.Resume -> op(Operation.resumePrinter)
        Control.PurgeJobs -> op(Operation.purgeJobs)
        Control.Identify -> op(Operation.identifyPrinter, Types.identifyActions.of("sound", "flash"))
    }
}
