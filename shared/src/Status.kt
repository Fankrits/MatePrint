package com.fankrits.mateprint

enum class PrinterPhase(val label: String) { Idle("Ready"), Busy("Printing"), Stopped("Needs attention"), Unknown("") }

/** One consumable. [percent] is null when the printer only says ok or low. [colorHex] like "#00FFFF", null when unknown. */
data class Supply(val name: String, val kind: String, val colorHex: String?, val percent: Int?, val low: Boolean)

data class PrinterStatus(val phase: PrinterPhase, val accepting: Boolean?, val problems: List<String>, val supplies: List<Supply>, val infoUri: String?)

enum class JobPhase(val label: String, val active: Boolean) {
    Pending("Waiting", true), Held("Held", true), Processing("Printing", true), Stopped("Stopped", true),
    Canceled("Canceled", false), Aborted("Failed", false), Completed("Done", false),
}

data class QueueJob(val id: Int, val name: String, val owner: String?, val phase: JobPhase, val problems: List<String>, val pages: Int?)

/** What can be asked of a printer or one of its jobs. [operation] is the keyword in operations-supported. */
enum class Control(val operation: String, val label: String, val needsJob: Boolean) {
    CancelJob("cancel-job", "Cancel", true), HoldJob("hold-job", "Hold", true), ReleaseJob("release-job", "Release", true),
    Identify("identify-printer", "Find this printer", false), Pause("pause-printer", "Pause printer", false),
    Resume("resume-printer", "Resume printer", false), PurgeJobs("purge-jobs", "Clear the queue", false),
}

fun finishingLabel(code: Int): String = when (code) {
    4 -> "Staple"
    5 -> "Punch"
    6 -> "Cover"
    7 -> "Bind"
    8 -> "Saddle stitch"
    9 -> "Edge stitch"
    10 -> "Fold"
    11 -> "Trim"
    12 -> "Bale"
    13 -> "Booklet maker"
    14 -> "Jog offset"
    20 -> "Staple (top left)"
    21 -> "Staple (bottom left)"
    22 -> "Staple (top right)"
    23 -> "Staple (bottom right)"
    else -> "Option $code"
}
