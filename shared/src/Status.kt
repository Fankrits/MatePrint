package com.fankrits.mateprint

enum class PrinterPhase(private val en: String) { Idle(mark("Ready")), Busy(mark("Printing")), Stopped(mark("Needs attention")), Unknown(""); val label: String get() = tr(en) }

/** One consumable. [percent] is null when the printer only says ok or low. [colorHex] like "#00FFFF", null when unknown. */
data class Supply(val name: String, val kind: String, val colorHex: String?, val percent: Int?, val low: Boolean)

data class PrinterStatus(val phase: PrinterPhase, val accepting: Boolean?, val problems: List<String>, val supplies: List<Supply>, val infoUri: String?)

enum class JobPhase(private val en: String, val active: Boolean) {
    Pending(mark("Waiting"), true), Held(mark("Held"), true), Processing(mark("Printing"), true), Stopped(mark("Stopped"), true),
    Canceled(mark("Canceled"), false), Aborted(mark("Failed"), false), Completed(mark("Done"), false);

    val label: String get() = tr(en)
}

data class QueueJob(val id: Int, val name: String, val owner: String?, val phase: JobPhase, val problems: List<String>, val pages: Int?)

/** What can be asked of a printer or one of its jobs. [operation] is the keyword in operations-supported. */
enum class Control(val operation: String, private val en: String, val needsJob: Boolean) {
    CancelJob("cancel-job", mark("Cancel"), true), HoldJob("hold-job", mark("Hold"), true), ReleaseJob("release-job", mark("Release"), true),
    Identify("identify-printer", mark("Find this printer"), false), Pause("pause-printer", mark("Pause printer"), false),
    Resume("resume-printer", mark("Resume printer"), false), PurgeJobs("purge-jobs", mark("Clear the queue"), false);

    val label: String get() = tr(en)
}

fun finishingLabel(code: Int): String = when (code) {
    4 -> tr("Staple")
    5 -> tr("Punch")
    6 -> tr("Cover")
    7 -> tr("Bind")
    8 -> tr("Saddle stitch")
    9 -> tr("Edge stitch")
    10 -> tr("Fold")
    11 -> tr("Trim")
    12 -> tr("Bale")
    13 -> tr("Booklet maker")
    14 -> tr("Jog offset")
    20 -> tr("Staple (top left)")
    21 -> tr("Staple (bottom left)")
    22 -> tr("Staple (top right)")
    23 -> tr("Staple (bottom right)")
    else -> tr("Option %s", code)
}
