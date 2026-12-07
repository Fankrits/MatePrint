# IPP Status and Control Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make MatePrint show everything the PWG IPP guide says a printer can report (state, supplies, identity, capabilities, loaded paper, the job queue, page counts) and use the controls it offers (cancel, validate, finishings, PIN printing, identify, pause/resume, hold/release), on every platform that can speak IPP.

**Architecture:** One new common file, `Status.kt`, holds plain data (`PrinterStatus`, `Supply`, `QueueJob`, `Control`) and the words for it. One new JVM+Android file, `IppStatus.kt`, turns jipp packets into those types and back (pure functions, tested without a network). `PrinterLink` (common) gets three methods with a "not available" default: `status`, `jobs`, `control`; `IppLink` implements them. Static facts (identity, operations the printer lists, finishings, loaded paper) are read by the existing probe into `IppExtras`; live facts (state, supplies, queue) are fetched when a screen opens and never saved. The UI asks the view model, and hides what the printer doesn't report. **iOS has no IPP client (jipp is JVM-only), so none of this appears there; AirPrint shows its own status in the system dialog.**

**Tech Stack:** Kotlin 2.5 Multiplatform, Compose Multiplatform 1.13 (Material 3), jipp 0.7.18 (`jipp-core`), the Kotlin Toolchain (`./kotlin`).

## Global Constraints

- Never scan the owner's network, send a page to their real printer (a Brother DCP-L3560CDW at 192.168.1.135), or send any *control* operation (cancel, hold, pause, purge) to it unless they ask. All tests use `FakeIppPrinter` on localhost. The one real-printer step is read-only and is Task 12; it needs a yes.
- Reuse libraries and the standard library over custom code. Plain Material 3, no navigation dock, no "Web pages" source. "Save as PDF" stays a printer like any other.
- Pages per sheet keeps 1, 2, 4, 8, 16 plus Custom (1 to 99).
- `androidApp/module.yaml` keeps `targetSdk: 36`. `versionCode` goes up with every Android release.
- The release signing key is never committed. Never put the keystore password anywhere but the Keychain.
- Test names contain no commas (the Kotlin/Native compiler rejects them in common tests, and the JVM-only IPP tests already follow the same rule).
- Everything is built and tested through `./kotlin ...`. macOS `sed -i ''`; prefer the Edit tool. Quote zsh globs.
- UI changes are checked with the Compose Hot Reload MCP server (see `AGENTS.md`): start `./kotlin run -m desktopApp --compose-hot-reload` in the background, call `status` until `connected: true`, then `reload` and `take_screenshot`. Do not poll the log or sleep in a loop.
- Commits: one per task, ending with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Commit and push only when the owner says so; ask once at the start of execution.
- Anything the printer doesn't report is hidden, not shown as "unknown". A request the printer refuses becomes a plain sentence, never a status code.
- A PIN is never saved: not in `PrintJobConfig`, not in a profile, not in the store.

## What is in and out

| From the IPP guide | Where it lands |
| --- | --- |
| `printer-state`, `printer-state-reasons`, `printer-is-accepting-jobs` | Task 3 and 4: Status in the Details sheet |
| `printer-supply`, `printer-supply-description`, `printer-supply-info-uri`, `printer-alert`, and the `marker-*` family (not in jipp, defined by hand) | Task 3 and 4: toner and ink bars |
| `printer-info`, `printer-location`, `printer-geo-location`, `printer-more-info`, `printer-uri-supported`, `printer-name`, `printer-make-and-model` | Task 2: About rows |
| `operations-supported`, `ipp-versions-supported`, `job-creation-attributes-supported` | Task 2: gate every control below; shown as feature rows |
| `media-ready` | Task 8: "loaded in the printer" and a warning |
| `finishings-supported`, `finishings-ready`, `finishings` | Task 8: finishing choice |
| `copies-supported`, `sides`, `print-quality`, `print-color-mode`, `print-scaling`, `printer-resolution`, `media`, `media-col` | Already done |
| `page-ranges` | Stays app-side on purpose (the app only rasterizes the pages asked for, and printers ignore `page-ranges` for raster). Shown as an "App-side" row in Task 2 |
| `job-state` 3 to 9, `job-state-reasons`, `job-impressions-completed`, `job-media-sheets-completed`, `job-pages-completed`, `copies-actual` | Task 5 |
| Get-Jobs, Get-Job-Attributes, Cancel-Job | Task 5: Print queue sheet |
| Create-Job + Send-Document, cancel while uploading | Task 6 |
| Validate-Job (not on the page, RFC 8011) | Task 7: checks the settings before the big upload |
| `job-password`, `job-password-encryption` (PIN printing) | Task 9 |
| Pre-print warnings (out of paper, toner empty, stopped) | Task 10 |
| Identify-Printer, Pause-Printer, Resume-Printer, Purge-Jobs, Hold-Job, Release-Job | Task 11, only when the printer lists them; many need an administrator and say so |

**Left out, on purpose:** Restart-Job and Set-Printer-Attributes (need a printer that keeps finished jobs, or admin rights, and nobody asked); IPPS (TLS) and HTTP authentication (a separate, bigger feature; a 401/403 is turned into "this needs an administrator"); subscriptions and notifications (polling on open is enough); an IPP client for iOS (see the last section).

## File Structure

- Create `shared/src/Status.kt`: `PrinterPhase`, `Supply`, `PrinterStatus`, `JobPhase`, `QueueJob`, `Control`, and the sentence helpers. Common code, so every platform can show it.
- Create `shared/src@jvmAndAndroid/IppStatus.kt`: `marker-*` attribute types, `readStatus`, `readSupplies`, `readJobs`, the request builders. Pure functions over `IppPacket`.
- Modify `shared/src@jvmAndAndroid/Ipp.kt`: `readProbe` reads more; `print` uses the shared `jobAttributes`; `IppLink` gets `status`, `jobs`, `control`; `HttpIpp` explains 401/403.
- Modify `shared/src/Model.kt`: `IppExtras` gets the static facts; `PrintJobConfig` gets `finishing`.
- Modify `shared/src/Link.kt`: three new `PrinterLink` methods.
- Modify `shared/src/App.kt`: `PrintViewModel` gets `status`, `jobs`, `control`, a transient `pin`, and a cancellable `print`.
- Modify `shared/src/Screens.kt`, `shared/src/Settings.kt`, `shared/src/Compat.kt`: the Details sheet, a new Queue sheet, the settings, the feature rows and hints.
- Create `shared/test@jvm/FakeIppPrinter.kt` (moved out of `IppTest.kt`), and `shared/test@jvm/IppStatusTest.kt`.
- Modify `shared/test@jvm/ViewModelTest.kt`: `FakeLink` follows the interface.

## Order

Task 1 comes first (a test helper everything else uses). Tasks 2 to 4 give the read side. Task 5 and 6 need Task 4's view-model methods. Task 6 and 7 both need the `jobAttributes` function that Task 6 extracts. Task 8 needs Task 2. Task 9 needs Task 6. Task 10 needs Task 4. Task 11 needs Task 5. Task 12 is last and needs the owner.

## How this plan was checked

The jipp 0.7.18 API was inspected with `javap` on the jar this project resolves: `Types.printerSupply` is a `KeyValuesType.Set` whose values are `KeyValues` (a `Map<String, String>`), `Types.printerState`, `printerStateReasons`, `printerIsAcceptingJobs`, `printerInfo`, `printerLocation`, `printerMoreInfo`, `printerGeoLocation`, `operationsSupported`, `mediaReady`, `finishingsSupported`, `jobPassword` (octets), `jobPasswordSupported`, `jobPasswordEncryption`, `identifyActions`, `copiesActual`, `jobImpressionsCompleted`, `jobMediaSheetsCompleted` exist, and `IppPacket.cancelJob`, `validateJob`, `createJob`, `sendDocument`, `getJobs`, `getPrinterAttributes(uri, vararg types)` exist. `marker-levels`, `marker-names`, `marker-colors`, `marker-types` and `marker-low-levels` do **not** exist in jipp, hence the hand-made types in Task 3. Pause, Resume, Purge, Hold, Release and Identify have `Operation` constants but no packet helpers, so Task 11 builds them with `IppPacket.Builder(Operation.x)`.

**The code below has not been compiled or run.** It is written against those signatures. Expect small fixes (an import, a nullable) when a step first compiles, and fix them in that step.

---

### Task 1: Move the fake printer into its own file and let tests shape it

**Files:**
- Create: `shared/test@jvm/FakeIppPrinter.kt`
- Modify: `shared/test@jvm/IppTest.kt` (delete the private class and `encode`, keep the tests)

**Interfaces:**
- Produces: `class FakeIppPrinter(formats, states, extra, jobs, ops, reject, sent)` with `address`, `asked`, `job`, `body`, `seen: MutableList<IppPacket>` (every request, in order), `close()`. Later tasks add behaviour by passing parameters, never by editing the class again.

- [ ] **Step 1: Record the baseline**

Run: `./kotlin test -m shared -p jvm 2>&1 | tail -5`
Expected: all pass. Write down the test count; every later task says "N + k".

- [ ] **Step 2: Move the class**

Cut `encode(...)` and the whole `private class FakeIppPrinter` out of `IppTest.kt` into `shared/test@jvm/FakeIppPrinter.kt` (same `package com.fankrits.mateprint`, same imports, `internal` instead of `private`). Then change its constructor and handler to:

```kotlin
internal class FakeIppPrinter(
    private val formats: List<String> = listOf("image/pwg-raster", "image/jpeg"),
    private val states: List<Pair<JobState, List<String>>> = emptyList(),
    /** More printer attributes to answer Get-Printer-Attributes with (state, supplies, finishings, ...). */
    private val extra: List<Attribute<*>> = emptyList(),
    /** What Get-Jobs answers with: one group per job. */
    private val jobs: List<List<Attribute<*>>> = emptyList(),
    /** The status to answer these operations with instead of success, e.g. forbidden for Pause-Printer. */
    private val reject: Map<Operation, Status> = emptyMap(),
) : AutoCloseable {
    var asked = 0
    var job: IppPacket? = null
    var body = ByteArray(0)
    val seen = mutableListOf<IppPacket>()
```

In the handler, after decoding `req`: `seen += req`, then `reject[req.operation]?.let { s -> /* answer IppPacket(s, req.requestId) */ }` before the `when`. Add `*extra.toTypedArray()` at the end of the `groupOf(Tag.printerAttributes, ...)` list. Add these branches before `else`:

```kotlin
Operation.getJobs -> IppPacket(Status.successfulOk, req.requestId, *jobs.map { groupOf(Tag.jobAttributes, it) }.toTypedArray())
Operation.cancelJob, Operation.holdJob, Operation.releaseJob, Operation.pausePrinter, Operation.resumePrinter,
Operation.purgeJobs, Operation.identifyPrinter, Operation.validateJob -> IppPacket(Status.successfulOk, req.requestId)
```

- [ ] **Step 3: Run the tests**

Run: `./kotlin test -m shared -p jvm 2>&1 | tail -5`
Expected: the same count as Step 1, all pass.

- [ ] **Step 4: Commit**

```bash
git add shared/test@jvm
git commit -m "Tests: the fake IPP printer gets its own file and can be shaped per test"
```

---

### Task 2: Read the printer's identity and capabilities

**Files:**
- Modify: `shared/src/Model.kt` (`IppExtras`)
- Modify: `shared/src@jvmAndAndroid/Ipp.kt` (`readProbe`)
- Modify: `shared/src/Compat.kt` (`featureRows`)
- Modify: `shared/src/Screens.kt` (`InspectorSheet`)
- Test: `shared/test@jvm/IppStatusTest.kt` (create)

**Interfaces:**
- Produces: `IppExtras` fields (all with defaults, so printers saved by older versions still load):

```kotlin
val operations: Set<String> = emptySet(),      // "cancel-job", "validate-job", ... as the printer lists them
val ippVersions: List<String> = emptyList(),
val info: String? = null, val location: String? = null, val geoLocation: String? = null, val moreInfo: String? = null,
val finishings: List<Int> = emptyList(),       // IPP enum codes from finishings-supported, "none" (3) removed
val mediaReady: Set<String> = emptySet(),
val pinSupported: Boolean = false,             // job-password-supported > 0
val identify: Boolean = false,                 // identify-actions-supported lists anything
```

- [ ] **Step 1: Write the failing test**

Create `shared/test@jvm/IppStatusTest.kt`. It reuses the `probe(vararg attrs)` helper style of `ProbeTest` (copy it: it builds an `IppPacket` with one `Tag.printerAttributes` group and calls `readProbe(packet, "x")`):

```kotlin
class IppStatusTest {
    private fun probe(vararg attrs: Attribute<*>) =
        readProbe(IppPacket(Status.successfulOk, 1, groupOf(Tag.printerAttributes, *attrs)), "x")

    @Test
    fun `identity and the listed operations are kept`() {
        val ipp = probe(
            Types.printerInfo.of("Front office"), Types.printerLocation.of("Room 2"),
            Types.printerMoreInfo.of(URI("http://192.168.1.135/")), Types.ippVersionsSupported.of("1.1", "2.0"),
            Types.operationsSupported.of(Operation.printJob, Operation.cancelJob, Operation.validateJob),
            Types.finishingsSupported.of(Finishing.none, Finishing.staple),
            Types.jobPasswordSupported.of(4),
            Types.mediaReady.of(KeywordOrName("iso_a4_210x297mm")),
        ).ipp!!
        assertEquals("Front office", ipp.info)
        assertEquals("Room 2", ipp.location)
        assertEquals("http://192.168.1.135/", ipp.moreInfo)
        assertEquals(listOf("1.1", "2.0"), ipp.ippVersions)
        assertTrue("cancel-job" in ipp.operations && "validate-job" in ipp.operations)
        assertEquals(listOf(Finishing.staple.code), ipp.finishings)
        assertTrue(ipp.pinSupported)
        assertEquals(setOf("iso_a4_210x297mm"), ipp.mediaReady)
    }

    @Test
    fun `a printer that says nothing gets empty defaults`() {
        val ipp = probe().ipp!!
        assertTrue(ipp.operations.isEmpty() && ipp.finishings.isEmpty() && !ipp.pinSupported && ipp.info == null)
    }
}
```

- [ ] **Step 2: Run it to see it fail**

Run: `./kotlin test -m shared -p jvm 2>&1 | grep -E "IppStatusTest|error" | head`
Expected: compile error, `IppExtras` has no `info`.

- [ ] **Step 3: Add the fields and read them**

Add the fields above to `IppExtras`. In `readProbe`, build the extras with them:

```kotlin
val finishings = resp.getValues(g, Types.finishingsSupported).map { it.code }.filter { it != Finishing.none.code }
val extras = IppExtras(
    media, formats, resp.getValue(g, Types.pwgRasterDocumentSheetBack) ?: "normal", colorModes.toSet(),
    operations = resp.getValues(g, Types.operationsSupported).map { it.toString() }.toSet(),
    ippVersions = resp.getValues(g, Types.ippVersionsSupported),
    info = resp.getValue(g, Types.printerInfo)?.takeIf { it.isNotBlank() },
    location = resp.getValue(g, Types.printerLocation)?.takeIf { it.isNotBlank() },
    geoLocation = resp.getValue(g, Types.printerGeoLocation)?.toString(),
    moreInfo = resp.getValue(g, Types.printerMoreInfo)?.toString(),
    finishings = finishings,
    mediaReady = resp.getValues(g, Types.mediaReady).map { it.asString() }.toSet(),
    pinSupported = (resp.getValue(g, Types.jobPasswordSupported) ?: 0) > 0,
    identify = resp.getValues(g, Types.identifyActionsSupported).isNotEmpty(),
)
return Probe(name, caps, extras)
```

(`identifyActionsSupported` and `printerGeoLocation` follow the same `Types.` naming; if one is missing from the jar, read it with `KeywordType.Set("identify-actions-supported")` the way Task 3 does for `marker-*`.)

- [ ] **Step 4: Run it to see it pass**

Run: `./kotlin test -m shared -p jvm 2>&1 | tail -5`
Expected: N + 2 tests, all pass.

- [ ] **Step 5: Show it**

In `featureRows` (Compat.kt) add, after the existing rows (it takes `PrinterCapabilities`; add an `ipp: IppExtras? = null` parameter and pass `p.ipp` from `InspectorSheet`):

```kotlin
if (ipp != null) {
    fun can(op: String) = op in ipp.operations
    add(FeatureRow("Cancel a job", if (can("cancel-job")) Support.Native else Support.Unsupported, if (can("cancel-job")) "From the print queue" else "Cancel it on the printer"))
    add(FeatureRow("Check settings first", if (can("validate-job")) Support.Native else Support.Unsupported, if (can("validate-job")) "The printer vets the job before it is sent" else "Settings are sent with the job"))
    if (ipp.finishings.isNotEmpty()) add(FeatureRow("Finishing", Support.Native, "Staple, punch, fold and more"))
    add(FeatureRow("PIN printing", if (ipp.pinSupported) Support.Native else Support.Unsupported, if (ipp.pinSupported) "Held until the PIN is typed on the printer" else "Prints at once"))
    add(FeatureRow("Page range", Support.AppSide, "Only the pages asked for are sent"))
}
```

In `InspectorSheet`, under "Type", add `p.ipp?.info`, `location`, `moreInfo` as `Detail(...)` rows when non-null (labels "About", "Location", "Web page"), and `Detail("IPP", p.ipp.ippVersions.joinToString(", "))` when not empty. Check it with Hot Reload: open Printers, tap a printer, `take_screenshot`.

- [ ] **Step 6: Commit**

```bash
git add shared docs
git commit -m "Printer details: identity, the operations it lists, finishings, PIN support and loaded paper are read and shown"
```

---

### Task 3: Turn a printer's state and supplies into plain data

**Files:**
- Create: `shared/src/Status.kt`
- Create: `shared/src@jvmAndAndroid/IppStatus.kt`
- Test: `shared/test@jvm/IppStatusTest.kt`

**Interfaces:**
- Produces (common):

```kotlin
enum class PrinterPhase(val label: String) { Idle("Ready"), Busy("Printing"), Stopped("Needs attention"), Unknown("") }
/** One consumable. [percent] is null when the printer only says ok or low. [colorHex] like "#00FFFF", null when unknown. */
data class Supply(val name: String, val kind: String, val colorHex: String?, val percent: Int?, val low: Boolean)
data class PrinterStatus(val phase: PrinterPhase, val accepting: Boolean?, val problems: List<String>, val supplies: List<Supply>, val infoUri: String?)
```

- Produces (jvmAndAndroid, internal): `fun readStatus(resp: IppPacket): PrinterStatus`, `val statusAttributes: List<AttributeType<*>>` (what to ask for).

- [ ] **Step 1: Write the failing tests**

```kotlin
private fun status(vararg attrs: Attribute<*>) =
    readStatus(IppPacket(Status.successfulOk, 1, groupOf(Tag.printerAttributes, *attrs)))

@Test
fun `state and reasons are turned into words`() {
    val s = status(
        Types.printerState.of(PrinterState.stopped),
        Types.printerStateReasons.of("media-empty-error", "toner-low-warning"),
        Types.printerIsAcceptingJobs.of(true),
    )
    assertEquals(PrinterPhase.Stopped, s.phase)
    assertEquals(listOf("it is out of paper", "toner or ink is low"), s.problems)
    assertEquals(true, s.accepting)
}

@Test
fun `idle with only none as the reason has no problems`() {
    val s = status(Types.printerState.of(PrinterState.idle), Types.printerStateReasons.of("none"))
    assertEquals(PrinterPhase.Idle, s.phase)
    assertTrue(s.problems.isEmpty())
}

@Test
fun `marker levels become supplies with colours`() {
    val s = status(
        NameType.Set("marker-names").of("Black Toner", "Cyan Toner", "Drum Unit"),
        NameType.Set("marker-colors").of("#000000", "#00FFFF", "none"),
        KeywordType.Set("marker-types").of("toner", "toner", "opc"),
        IntType.Set("marker-levels").of(62, 4, -3),
        IntType.Set("marker-low-levels").of(10, 10, 5),
    )
    assertEquals(listOf("Black Toner", "Cyan Toner", "Drum Unit"), s.supplies.map { it.name })
    assertEquals(62, s.supplies[0].percent)
    assertEquals("#00FFFF", s.supplies[1].colorHex)
    assertTrue(s.supplies[1].low && !s.supplies[0].low)
    assertEquals(null, s.supplies[2].percent) // -3 means "some remaining"
}

@Test
fun `printer-supply is the fallback for printers without marker levels`() {
    val kv = KeyValues(mapOf("type" to "toner", "level" to "30", "maxcapacity" to "100", "unit" to "percent", "colorantname" to "black"), "")
    val s = status(Types.printerSupply.of(kv), Types.printerSupplyDescription.of("Black Toner Cartridge"))
    assertEquals(30, s.supplies.single().percent)
    assertEquals("Black Toner Cartridge", s.supplies.single().name)
    assertEquals("#000000", s.supplies.single().colorHex)
}
```

(The tests build the `marker-*` attributes with the same `NameType.Set` / `KeywordType.Set` / `IntType.Set` classes the reader declares.)

- [ ] **Step 2: Run to see it fail** — `./kotlin test -m shared -p jvm 2>&1 | grep error | head -3`. Expected: unresolved `readStatus`.

- [ ] **Step 3: Write `Status.kt` and `IppStatus.kt`**

`Status.kt` has the three types above, plus `JobPhase`, `QueueJob` and `Control` (used in Task 5 and 11; define them now so the interface compiles once):

```kotlin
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
```

`IppStatus.kt`:

```kotlin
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
            Supply(name, types.getOrNull(i).orEmpty(), hex(colors.getOrNull(i)), pct, low = pct != null && lows.getOrNull(i)?.let { pct <= it } == true || levels.getOrNull(i) == 0)
        }
    }
    val described = resp.getValues(g, Types.printerSupplyDescription)
    return resp.getValues(g, Types.printerSupply).mapIndexed { i, kv ->
        val level = kv["level"]?.toIntOrNull()
        val max = kv["maxcapacity"]?.toIntOrNull()
        val pct = if (level != null && level >= 0 && max != null && max > 0) (level * 100 / max).coerceIn(0, 100) else null
        val kind = kv["type"].orEmpty()
        Supply(described.getOrNull(i) ?: kv["colorantname"]?.replaceFirstChar { it.uppercase() }?.plus(" $kind") ?: kind, kind, hex(kv["colorantname"]), pct, low = pct != null && pct <= 10)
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
```

Extend `reasonText` in `Ipp.kt` with the keywords a Brother and others use: `"job-password-wait"` → `"it is waiting for the PIN to be typed on the printer"`, `"offline"`, `"paused"` → `"it is paused"`, `"shutdown"`, `"spool-area-full"` → `"its memory is full"`, `"input-tray-missing"` → `"a paper tray is missing"`, `"output-area-full"` → `"the output tray is full"`, `"marker-waste-full"` → `"the waste toner box is full"`, `"toner-low"` already there. Add a test line for each new keyword to the existing reason-text test.


- [ ] **Step 4: Run to see it pass** — `./kotlin test -m shared -p jvm 2>&1 | tail -5`. Expected: N + 6 tests, all pass.

- [ ] **Step 5: Commit**

```bash
git add shared
git commit -m "Printer state and supplies are read from the printer's answer, with the marker attributes jipp lacks"
```

---

### Task 4: Ask the printer, and show Status and supplies

**Files:**
- Modify: `shared/src/Link.kt`, `shared/src@jvmAndAndroid/Ipp.kt` (`IppLink.status`), `shared/src/App.kt`, `shared/src/Screens.kt`
- Modify: `shared/test@jvm/ViewModelTest.kt` (`FakeLink`)
- Test: `shared/test@jvm/IppTest.kt`, `shared/test@jvm/ViewModelTest.kt`

**Interfaces:**
- Consumes: `readStatus`, `statusAttributes` (Task 3).
- Produces:

```kotlin
// PrinterLink, with defaults so a link without IPP (iOS has none) and old fakes still compile:
suspend fun status(printer: Printer): PrinterStatus = throw UnsupportedOperationException()
suspend fun jobs(printer: Printer): List<QueueJob> = throw UnsupportedOperationException()
suspend fun control(printer: Printer, action: Control, jobId: Int? = null): String = throw UnsupportedOperationException()
// PrintViewModel:
suspend fun status(p: Printer): PrinterStatus?     // null: built-in printer, no link, or it didn't answer
```

- [ ] **Step 1: Write the failing tests**

In `IppTest.kt`:

```kotlin
@Test
fun `asks only for the status attributes and reads the answer`() = runBlocking {
    FakeIppPrinter(extra = listOf(Types.printerState.of(PrinterState.idle), Types.printerStateReasons.of("toner-low-warning"))).use { fake ->
        val printer = Printer("p", "Fake", Transport.Wifi, fake.address, Protocol.Ipp, IppLink().probe(fake.address).caps)
        val s = IppLink().status(printer)
        assertEquals(PrinterPhase.Idle, s.phase)
        assertEquals(listOf("toner or ink is low"), s.problems)
        val asked = fake.seen.last().getValues(Tag.operationAttributes, Types.requestedAttributes)
        assertTrue("printer-state" in asked && "marker-levels" in asked && "media-supported" !in asked)
    }
}
```

(Use the `Transport` / `Protocol` constants this project really has; `ViewModelTest` shows how a `Printer` is built.)

- [ ] **Step 2: Run to see it fail** (`status` is not a member).

- [ ] **Step 3: Implement**

`IppLink`:

```kotlin
override suspend fun status(printer: Printer): PrinterStatus = network(printer.address) {
    val uri = ippUri(printer.address)
    val resp = HttpIpp.send(uri, IppPacket.getPrinterAttributes(uri, statusAttributes).build())
    check(resp.code < 0x100) { "${printer.name} refused the request (${resp.status})" }
    readStatus(resp)
}
```

In `HttpIpp.send`, replace the plain `HTTP $code` failure with one that explains the two that matter: `401, 403 -> throw IOException("The printer wants an administrator sign-in for this")`; keep the generic message for the rest. (Test: a localhost server answering 403 gives that sentence; add it to `IppTest`.)

`PrintViewModel`:

```kotlin
suspend fun status(p: Printer): PrinterStatus? = if (p.builtIn || p.protocol == Protocol.System) null else runCatching { link?.status(p) }.getOrNull()
```

`FakeLink` in `ViewModelTest` needs no change (defaults), but add a test: `status` of the built-in PDF printer is null and a link that throws gives null.

UI (`Screens.kt`): `InspectorSheet(p, vm, onRemove, onDismiss)`; add before "Feature support":

```kotlin
var status by remember(p.id) { mutableStateOf<PrinterStatus?>(null) }
var reload by remember { mutableStateOf(0) }
LaunchedEffect(p.id, reload) { status = vm.status(p) }
status?.let { s ->
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Status", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { reload++ }) { Text("Refresh") }
    }
    Detail("Now", buildString { append(s.phase.label); if (s.accepting == false) append(" · not accepting jobs") })
    s.problems.forEach { Detail("Note", it.replaceFirstChar(Char::uppercase)) }
    s.supplies.forEach { SupplyBar(it) }
}
```

```kotlin
@Composable
private fun SupplyBar(s: Supply) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(s.percent?.let { "$it%" } ?: if (s.low) "Low" else "OK", style = MaterialTheme.typography.bodyMedium, color = if (s.low) c.error else c.onSurfaceVariant)
        }
        // A bar only when the printer gave a number; colour from the printer, grey when it didn't say.
        s.percent?.let { LinearProgressIndicator(progress = { it / 100f }, Modifier.fillMaxWidth(), color = s.colorHex?.let(::hexColor) ?: c.primary, trackColor = c.surfaceVariant) }
    }
}
private fun hexColor(h: String) = Color(h.removePrefix("#").toLong(16) or 0xFF000000)
```

Hide the section when `status == null` (printer off, or not IPP). Check with Hot Reload: the Details sheet of a real printer needs the printer, so use `FakeIppPrinter` from a throwaway `main` only if the owner wants a screenshot; otherwise the unit tests stand in and the real check is Task 12.

- [ ] **Step 4: Run** — `./kotlin test -m shared -p jvm 2>&1 | tail -5`, then `scripts/check.sh` (the common code changed). Expected: tests pass, `All platforms OK`.

- [ ] **Step 5: Commit**

```bash
git add shared
git commit -m "Printer details show live state, notes and supply levels, fetched when the sheet opens"
```

---

### Task 5: The print queue, honest job results and Cancel-Job

**Files:**
- Modify: `shared/src@jvmAndAndroid/IppStatus.kt` (`readJobs`), `shared/src@jvmAndAndroid/Ipp.kt` (`IppLink.jobs`, `control` for cancel, `followJob`)
- Modify: `shared/src/App.kt`, `shared/src/Screens.kt`
- Test: `shared/test@jvm/IppStatusTest.kt`, `shared/test@jvm/IppTest.kt`

**Interfaces:**
- Produces: `readJobs(resp: IppPacket): List<QueueJob>`; `IppLink.jobs(printer)` (not-completed jobs, then the last few completed); `IppLink.control(printer, Control.CancelJob, id)`; `PrintViewModel.jobs(p)` and `PrintViewModel.control(p, action, jobId)` returning the sentence to show.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test
fun `jobs are read with their state and page count`() {
    val resp = IppPacket(
        Status.successfulOk, 1,
        groupOf(Tag.jobAttributes, Types.jobId.of(7), Types.jobName.of("Holiday.pdf"), Types.jobState.of(JobState.processing), Types.jobStateReasons.of("none"), Types.jobImpressionsCompleted.of(2)),
        groupOf(Tag.jobAttributes, Types.jobId.of(8), Types.jobName.of("Tickets.pdf"), Types.jobState.of(JobState.pendingHeld), Types.jobStateReasons.of("job-password-wait")),
    )
    val jobs = readJobs(resp)
    assertEquals(listOf(7, 8), jobs.map { it.id })
    assertEquals(JobPhase.Processing, jobs[0].phase)
    assertEquals(2, jobs[0].pages)
    assertEquals(JobPhase.Held, jobs[1].phase)
    assertEquals(listOf("it is waiting for the PIN to be typed on the printer"), jobs[1].problems)
}
```

and in `IppTest.kt`:

```kotlin
@Test
fun `cancelling a job sends Cancel-Job with its id and is refused without the operation`() = runBlocking {
    FakeIppPrinter(extra = listOf(Types.operationsSupported.of(Operation.cancelJob))).use { fake ->
        val link = IppLink()
        val printer = Printer("p", "Fake", Transport.Wifi, fake.address, Protocol.Ipp, link.probe(fake.address).caps, link.probe(fake.address).ipp)
        assertEquals("Canceled job #7", link.control(printer, Control.CancelJob, 7))
        assertEquals(7, fake.seen.last().getValue(Tag.operationAttributes, Types.jobId))
        assertFailsWith<IllegalStateException> { link.control(printer, Control.Pause) }
    }
}
```

- [ ] **Step 2: Run to see it fail.**

- [ ] **Step 3: Implement**

`readJobs`: for each `Tag.jobAttributes` group (`resp.attributeGroups.filter { it.tag == Tag.jobAttributes }`), read `jobId`, `jobName` (blank → "Job #id"), `jobOriginatingUserName`, `jobState` mapped with `JobState.pending → Pending, pendingHeld → Held, processing → Processing, processingStopped → Stopped, canceled → Canceled, aborted → Aborted, completed → Completed` (the seven states 3 to 9 of the guide), `jobStateReasons` through `reasonText`, and `jobImpressionsCompleted` (falling back to `jobMediaSheetsCompleted`) as `pages`.

`IppLink.jobs`: `IppPacket.getJobs(uri, jobId, jobName, jobState, jobStateReasons, jobOriginatingUserName, jobImpressionsCompleted, jobMediaSheetsCompleted)` with `which-jobs=not-completed`: `.putOperationAttributes(Types.whichJobs.of("not-completed"))`. Return `readJobs(resp)`.

`IppLink.control` (cancel only in this task; Task 11 fills the rest of the `when`):

```kotlin
override suspend fun control(printer: Printer, action: Control, jobId: Int?): String = network(printer.address) {
    val ipp = checkNotNull(printer.ipp) { "${printer.name} isn't an IPP printer." }
    check(action.operation in ipp.operations) { "${printer.name} doesn't offer \"${action.label}\"." }
    val uri = ippUri(printer.address)
    val packet = when (action) {
        Control.CancelJob -> IppPacket.cancelJob(uri, checkNotNull(jobId)).build()
        else -> error("${action.label} isn't built yet.") // filled in by Task 11
    }
    val resp = HttpIpp.send(uri, packet)
    check(resp.code < 0x100) { "${printer.name} refused: ${resp.status}" }
    if (action == Control.CancelJob) "Canceled job #$jobId" else action.label
}
```

`followJob` (end of a print): when the job completes, add what the printer counted: after the final state is `Completed`, ask once for `jobImpressionsCompleted`, `jobMediaSheetsCompleted`, `copiesActual` and return `" — printed 3 pages on 2 sheets"` when they are there (omit parts the printer doesn't report). Change the existing "done" test to a printer that reports them and one that does not (the existing expectations stay for the latter).

`PrintViewModel`: `suspend fun jobs(p: Printer) = runCatching { link!!.jobs(p) }`; `suspend fun control(p: Printer, a: Control, id: Int? = null): String = runCatching { link!!.control(p, a, id) }.getOrElse { it.message ?: "${a.label} failed." }` (a sentence either way).

UI: `QueueSheet(p, vm, onDismiss)`, a `ModalBottomSheet` that loads `vm.jobs(p)` in a `LaunchedEffect`, lists each job as `ListItem(headlineContent = name, supportingContent = "${phase.label}" + pages + problems, trailingContent = TextButton("Cancel") shown when phase.active && "cancel-job" in ipp.operations)`, with an empty state "Nothing is waiting." and a Refresh button; Cancel calls `vm.control(...)`, shows the sentence in the snackbar (`say`), and reloads. In `InspectorSheet` add a `TextButton("Print queue")` (only when `"get-jobs" in p.ipp.operations`) that opens it.

- [ ] **Step 4: Run** — tests pass (N + 3 or so); `scripts/check.sh` prints `All platforms OK`.

- [ ] **Step 5: Commit**

```bash
git add shared
git commit -m "Print queue sheet with Cancel; finished jobs say how many pages and sheets the printer counted"
```

---

### Task 6: Create-Job plus Send-Document, and cancel while sending

**Files:**
- Modify: `shared/src@jvmAndAndroid/Ipp.kt` (`print`, a new `jobAttributes`)
- Modify: `shared/src/App.kt` (`print` can be cancelled), `shared/src/App.kt` UI wiring (a Cancel button while busy)
- Test: `shared/test@jvm/IppTest.kt`

**Interfaces:**
- Produces: `private fun jobAttributes(printer: Printer, e: PrintJobConfig, ipp: IppExtras): List<Attribute<*>>` (the list currently built inline in `print`: copies, sides, color mode, scaling, media, quality, collation), used by Print-Job, Create-Job and Validate-Job (Task 7). `IppLink.print` rethrows `CancellationException` after cancelling the job.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test
fun `a printer that lists Create-Job and Send-Document gets the job in two steps`() = runBlocking {
    FakeIppPrinter(extra = listOf(Types.operationsSupported.of(Operation.printJob, Operation.createJob, Operation.sendDocument, Operation.cancelJob))).use { fake ->
        send(fake)
        assertEquals(listOf(Operation.getPrinterAttributes, Operation.createJob, Operation.sendDocument), fake.seen.map { it.operation }.take(3))
        assertTrue(fake.body.isNotEmpty())
    }
}

@Test
fun `cancelling the coroutine while the pages go out cancels the job on the printer`() = runBlocking {
    // The fake holds the Send-Document request open until released; cancel while it waits.
    FakeIppPrinter(extra = ops(Operation.createJob, Operation.sendDocument, Operation.cancelJob), hold = true).use { fake ->
        val running = launch(Dispatchers.Default) { runCatching { send(fake) } }
        fake.waitUntilHolding()
        running.cancelAndJoin()
        assertEquals(Operation.cancelJob, fake.seen.last().operation)
    }
}
```

`FakeIppPrinter` gets a `hold: Boolean = false` parameter (Send-Document blocks on a `CountDownLatch` that `close()` releases) and `fun waitUntilHolding()`; `fun ops(vararg o: Operation) = listOf(Types.operationsSupported.of(*o))` goes in the test file. These two additions are the only edits to the fake in the plan after Task 1.

- [ ] **Step 2: Run to see both fail.**

- [ ] **Step 3: Implement**

Extract `jobAttributes` (move the `listOfNotNull(...)` block unchanged into it). In `print`, after the pages are planned:

```kotlin
val twoStep = "create-job" in ipp.operations && "send-document" in ipp.operations
val format = if (raster) "image/pwg-raster" else "application/pdf"
val request = if (twoStep) IppPacket.createJob(uri).putOperationAttributes(Types.requestingUserName.of("MatePrint"), Types.jobName.of(job.doc.name)).putJobAttributes(jobAttributes(printer, e, ipp)).build()
else IppPacket.printJob(uri).putOperationAttributes(Types.requestingUserName.of("MatePrint"), Types.jobName.of(job.doc.name), Types.documentFormat.of(format)).putJobAttributes(jobAttributes(printer, e, ipp)).build()
```

For the two-step path: send `request`, read `jobId` (fail with "refused the job" if none), then send `IppPacket.sendDocument(uri, id).putOperationAttributes(Types.requestingUserName.of("MatePrint"), Types.documentFormat.of(format), Types.lastDocument.of(true)).build()` with the same body writer as today. A job that was created but whose upload failed is cancelled (`cancelJob(uri, id)`, ignore its failure) so it doesn't sit in the queue.

Cancelling: `HttpURLConnection` blocks and ignores coroutine cancellation, so give `HttpIpp.send` an optional `onConnection: (HttpURLConnection) -> Unit` callback and in `print`:

```kotlin
val conn = AtomicReference<HttpURLConnection?>()
val handle = currentCoroutineContext().job.invokeOnCompletion { if (it is CancellationException) conn.get()?.disconnect() }
try { /* the Send-Document call, with onConnection = conn::set */ }
catch (e: IOException) { if (!currentCoroutineContext().isActive) { cancelQuietly(uri, id); throw CancellationException("Canceled") } else throw e }
finally { handle.dispose() }
```

`print` runs inside `withContext(Dispatchers.IO)` (the `network` helper), so cancellation reaches it. For the one-step Print-Job path there is no job id before the upload ends; disconnecting is all that can be done, and most printers drop the job (the guide says exactly this).

UI: while `vm.busy` on the Preview screen, the print button becomes a `TextButton("Cancel")` that calls `printJob?.cancel()`, where `printJob` is the `Job` returned by `scope.launch { ... }` in `App.kt` (keep it in a `remember { mutableStateOf<Job?>(null) }`). A cancelled print says "Canceled" in the snackbar instead of an error.

- [ ] **Step 4: Run** — tests pass; `scripts/check.sh` OK.

- [ ] **Step 5: Commit**

```bash
git add shared
git commit -m "Printing can be canceled while the pages go out; printers that list Create-Job and Send-Document get the job in two steps"
```

---

### Task 7: Ask the printer to validate the job first

**Files:** `shared/src@jvmAndAndroid/Ipp.kt`, test in `shared/test@jvm/IppTest.kt`.

**Interfaces:** Consumes `jobAttributes` (Task 6). Produces: before the rasterizing starts, a Validate-Job with the same attributes when `"validate-job" in ipp.operations`; a refusal becomes `"<name> won't take these settings: <attribute names it listed as unsupported>"`.

- [ ] **Step 1: Failing test**

```kotlin
@Test
fun `settings the printer refuses are reported before anything is sent`() = runBlocking {
    FakeIppPrinter(extra = ops(Operation.printJob, Operation.validateJob), reject = mapOf(Operation.validateJob to Status.clientErrorAttributesOrValuesNotSupported)).use { fake ->
        val e = assertFailsWith<IllegalStateException> { send(fake) }
        assertTrue("won't take these settings" in e.message!!)
        assertTrue(fake.seen.none { it.operation == Operation.printJob })
    }
}
```

- [ ] **Step 2: Run to see it fail.**

- [ ] **Step 3: Implement.** In `print`, before building `pages`:

```kotlin
if ("validate-job" in ipp.operations) {
    val v = HttpIpp.send(uri, IppPacket.validateJob(uri).putOperationAttributes(Types.requestingUserName.of("MatePrint"), Types.documentFormat.of(format)).putJobAttributes(jobAttributes(printer, e, ipp)).build())
    if (v.code >= 0x100) {
        val bad = v.attributeGroups.filter { it.tag == Tag.unsupportedAttributes }.flatMap { g -> g.map { it.name } }
        error("${printer.name} won't take these settings" + if (bad.isEmpty()) " (${v.status})." else ": ${bad.joinToString()}.")
    }
}
```

(`uri` and `format` move above this point; both are cheap.) The fake's `reject` answers with the status only, so also give it an optional unsupported-attributes group when rejecting `validateJob`: `Types.sides` named in the group. Extend the test to assert `"sides" in message`.

- [ ] **Step 4: Run** — tests pass, `scripts/check.sh` OK.

- [ ] **Step 5: Commit** — `git commit -m "The printer vets the job's settings first, so a refusal arrives before the big upload"`.

---

### Task 8: Finishings and the paper that is loaded

**Files:** `shared/src/Model.kt` (`PrintJobConfig.finishing`), `shared/src@jvmAndAndroid/Ipp.kt` (`jobAttributes`), `shared/src/Settings.kt`, `shared/src/Compat.kt` (`preflightHints`), tests in `shared/test@jvm/IppTest.kt` and `shared/test/PrintLogicTest.kt`.

**Interfaces:**
- `PrintJobConfig.finishing: Int? = null` (an IPP finishings enum code; null means leave it to the printer). A saved profile from an older version loads with null.
- `fun finishingLabel(code: Int): String` in `Status.kt`: `4 → "Staple"`, `5 → "Punch"`, `6 → "Cover"`, `7 → "Bind"`, `8 → "Saddle stitch"`, `9 → "Edge stitch"`, `10 → "Fold"`, `11 → "Trim"`, `12 → "Bale"`, `13 → "Booklet maker"`, `14 → "Jog offset"`, `20..23 → "Staple (top left | bottom left | top right | bottom right)"`, anything else `"Option $code"`. The codes are in `com.hp.jipp.model.Finishing`; the labels are ours.

- [ ] **Step 1: Failing tests**

```kotlin
@Test
fun `the chosen finishing is sent`() = runBlocking {
    FakeIppPrinter(extra = listOf(Types.finishingsSupported.of(Finishing.none, Finishing.staple))).use { fake ->
        send(fake, cfg = PrintJobConfig(finishing = Finishing.staple.code))
        assertEquals(listOf(Finishing.staple), fake.job!!.getValues(Tag.jobAttributes, Types.finishings))
    }
}
@Test
fun `a finishing the printer does not list is not sent`() = runBlocking {
    FakeIppPrinter().use { fake ->
        send(fake, cfg = PrintJobConfig(finishing = Finishing.staple.code))
        assertTrue(fake.job!!.getValues(Tag.jobAttributes, Types.finishings).isEmpty())
    }
}
@Test
fun `paper that is not loaded gets a hint`() {
    val hints = preflightHints(cfg = PrintJobConfig(paper = Papers.A4), caps = caps, doc = doc, loaded = setOf("na_letter_8.5x11in"), names = mapOf(Papers.A4 to "iso_a4_210x297mm"))
    assertTrue(hints.any { "isn't loaded" in it })
}
```

(`send` in `IppTest` gains a `cfg` parameter defaulting to what it uses now.)

- [ ] **Step 2: Run to see them fail.**

- [ ] **Step 3: Implement.**
  - `jobAttributes`: `e.finishing?.takeIf { it in ipp.finishings }?.let { Types.finishings.of(Finishing.Companion.all[it] ?: Finishing(it, "x")) }` (use whichever jipp constructor/lookup `Finishing` offers; `javap` shows `Finishing.Companion`).
  - `effectiveFor` (Compat.kt) has only capabilities, so add `finishings: List<Int>` to `PrinterCapabilities` (default empty), set by `readProbe` from the same list, and clear `finishing` there when it isn't offered; then the preview and the sender agree.
  - Settings: a "Finishing" dropdown/chips row built from `caps.finishings`, shown only when it is not empty, with "None" first. Same `Chips` component the quality row uses.
  - `preflightHints` gets `loaded: Set<String>` and `names: Map<PaperSize, String>` (from `ipp.mediaReady` and `ipp.media`); when `loaded` is not empty and the paper's name isn't in it, add `"${paper.name} isn't loaded: the printer will wait for it, or print on what is in the tray."`. Skip when the printer reports nothing. Call sites in `Settings.kt` pass the selected printer's extras.
  - `media-ready` is read at probe time and so can be stale; Task 10 refreshes it with the live status.

- [ ] **Step 4: Run** — tests pass, `scripts/check.sh` OK. Check the Settings row with Hot Reload (a printer with finishings is needed; use a debug-only fake in the preview, not committed).

- [ ] **Step 5: Commit** — `git commit -m "Finishing choice for printers that list it, and a hint when the paper isn't the one loaded"`.

---

### Task 9: PIN printing

**Files:** `shared/src@jvmAndAndroid/Ipp.kt`, `shared/src/Link.kt`, `shared/src/App.kt`, `shared/src/Settings.kt`, tests in `shared/test@jvm/IppTest.kt`, `shared/test@jvm/ViewModelTest.kt`.

**Interfaces:** `PrinterLink.print(printer, doc, cfg, pin: String? = null)` (default keeps existing callers and fakes compiling); `PrintViewModel.pin: String` (`mutableStateOf("")`, never saved, cleared after a print and when the printer changes).

- [ ] **Step 1: Failing tests**

```kotlin
@Test
fun `a PIN is sent as job-password and nothing else about it is kept`() = runBlocking {
    FakeIppPrinter(extra = listOf(Types.jobPasswordSupported.of(4), Types.jobPasswordEncryptionSupported.of("none"))).use { fake ->
        send(fake, pin = "1234")
        assertEquals("1234", fake.job!!.getValue(Tag.jobAttributes, Types.jobPassword)!!.decodeToString())
        assertEquals("none", fake.job!!.getValue(Tag.jobAttributes, Types.jobPasswordEncryption)!!.asString())
    }
}
@Test
fun `a PIN is not sent to a printer that has no PIN printing`() = runBlocking {
    FakeIppPrinter().use { fake -> send(fake, pin = "1234"); assertNull(fake.job!!.getValue(Tag.jobAttributes, Types.jobPassword)) }
}
@Test
fun `the saved state never holds the PIN`() {
    val vm = viewModel(); vm.pin = "1234"
    assertTrue("1234" !in Json.encodeToString(vm.saved()))
}
```

- [ ] **Step 2: Run to see them fail.**

- [ ] **Step 3: Implement.** In `jobAttributes` take `pin: String?` and add, when `ipp.pinSupported && !pin.isNullOrEmpty()`: `Types.jobPassword.of(pin.encodeToByteArray())` and `Types.jobPasswordEncryption.of(KeywordOrName("none"))` (the encryption the printer lists first if it lists something else; `none` is what the guide's example uses and what home printers expect). A PIN longer than `job-password-supported` is cut before sending: the field's `maxLength` is that number, so it cannot be longer. Settings: an `OutlinedTextField("PIN to release at the printer", digits-only keyboard, visual transformation password, maxLength)` shown only when `ipp.pinSupported`, with the line "The job waits on the printer until you type this PIN there." `reasonText("job-password-wait")` (Task 3) already explains the held state.

- [ ] **Step 4: Run** — tests pass, `scripts/check.sh` OK.

- [ ] **Step 5: Commit** — `git commit -m "PIN printing for printers that offer it; the PIN is never saved"`.

---

### Task 10: Warn before printing

**Files:** `shared/src/App.kt`, `shared/src/Screens.kt` (the Preview screen), test in `shared/test@jvm/ViewModelTest.kt`.

**Interfaces:** `PrintViewModel.warnings: List<String>` (observable), refreshed by `suspend fun checkPrinter()` whenever the selected printer changes and when Preview opens. It uses `status(p)` and `Printer.ipp.mediaReady`, merges the printer's fresh `media-ready` into the hint, and never blocks printing.

- [ ] **Step 1: Failing test** (with a `FakeLink` whose `status` returns `PrinterStatus(Stopped, true, listOf("it is out of paper"), emptyList(), null)`):

```kotlin
@Test
fun `a printer that needs attention is flagged before printing`() = runBlocking {
    val vm = viewModel(link = FakeLink(status = PrinterStatus(PrinterPhase.Stopped, true, listOf("it is out of paper"), emptyList(), null)))
    vm.checkPrinter()
    assertEquals(listOf("The printer says it is out of paper."), vm.warnings)
}
@Test
fun `a ready printer has no warnings and a failed check is silent`() = runBlocking {
    val ok = viewModel(link = FakeLink(status = PrinterStatus(PrinterPhase.Idle, true, emptyList(), emptyList(), null)))
    ok.checkPrinter(); assertTrue(ok.warnings.isEmpty())
    val down = viewModel(link = FakeLink(status = null)); down.checkPrinter(); assertTrue(down.warnings.isEmpty())
}
```

- [ ] **Step 2: Run to see them fail.**

- [ ] **Step 3: Implement.** `checkPrinter` calls `status(p)`; warnings are `problems.map { "The printer says $it." }` plus `"It isn't accepting jobs."` when `accepting == false` plus `"A supply is empty: ${name}."` for supplies at 0 %. Show them on the Preview screen as a small `Card` with `errorContainer` colours above the print button, with the existing hints. Toner "low" only appears in Status (Task 4); it is not a reason to nag every print.

- [ ] **Step 4: Run** — tests pass, `scripts/check.sh` OK. Screenshot the card with Hot Reload using a stubbed status.

- [ ] **Step 5: Commit** — `git commit -m "Preview warns when the selected printer reports a problem"`.

---

### Task 11: Find the printer, pause and resume, clear the queue, hold and release

**Files:** `shared/src@jvmAndAndroid/Ipp.kt` (`control`), `shared/src@jvmAndAndroid/IppStatus.kt`, `shared/src/Screens.kt`, tests in `shared/test@jvm/IppTest.kt`.

**Interfaces:** Fills the `else` branch left in Task 5. Each control exists only when the printer lists its operation (Task 2's `operations`), and `Identify` only when `ipp.identify`.

- [ ] **Step 1: Failing tests**

```kotlin
@Test
fun `each control sends its own operation`() = runBlocking {
    val all = ops(Operation.holdJob, Operation.releaseJob, Operation.pausePrinter, Operation.resumePrinter, Operation.purgeJobs, Operation.identifyPrinter)
    FakeIppPrinter(extra = all).use { fake ->
        val link = IppLink(); val p = printerOf(fake, link)
        link.control(p, Control.HoldJob, 7); link.control(p, Control.ReleaseJob, 7)
        link.control(p, Control.Pause); link.control(p, Control.Resume); link.control(p, Control.PurgeJobs); link.control(p, Control.Identify)
        assertEquals(
            listOf(Operation.holdJob, Operation.releaseJob, Operation.pausePrinter, Operation.resumePrinter, Operation.purgeJobs, Operation.identifyPrinter),
            fake.seen.map { it.operation }.takeLast(6),
        )
    }
}
@Test
fun `a printer that wants an administrator says so`() = runBlocking {
    FakeIppPrinter(extra = ops(Operation.pausePrinter), reject = mapOf(Operation.pausePrinter to Status.clientErrorNotAuthorized)).use { fake ->
        val e = assertFailsWith<IllegalStateException> { IppLink().control(printerOf(fake), Control.Pause) }
        assertEquals("Fake needs an administrator to do that.", e.message)
    }
}
```

- [ ] **Step 2: Run to see them fail.**

- [ ] **Step 3: Implement.** In `control`'s `when`:

```kotlin
fun op(o: Operation, vararg extra: Attribute<*>) = IppPacket.Builder(o)
    .putOperationAttributes(Types.attributesCharset.of("utf-8"), Types.attributesNaturalLanguage.of("en"), Types.printerUri.of(uri), Types.requestingUserName.of("MatePrint"), *extra).build()
Control.HoldJob -> op(Operation.holdJob, Types.jobId.of(checkNotNull(jobId)))
Control.ReleaseJob -> op(Operation.releaseJob, Types.jobId.of(checkNotNull(jobId)))
Control.Pause -> op(Operation.pausePrinter)
Control.Resume -> op(Operation.resumePrinter)
Control.PurgeJobs -> op(Operation.purgeJobs)
Control.Identify -> op(Operation.identifyPrinter, Types.identifyActions.of("sound", "flash"))
```

After sending: `check(resp.code < 0x100) { if (resp.status in listOf(Status.clientErrorNotAuthorized, Status.clientErrorNotAuthenticated, Status.clientErrorForbidden)) "${printer.name} needs an administrator to do that." else "${printer.name} refused: ${resp.status}" }` (this replaces the generic check from Task 5). Keep the HTTP 401/403 sentence from Task 4 consistent with it: both read "needs an administrator".

UI (Details sheet, a "Control" section shown when the printer lists any of these): `OutlinedButton("Find this printer")` (Identify), `OutlinedButton("Pause printer")` and `("Resume printer")`, and `OutlinedButton("Clear the queue")` behind an `AlertDialog` ("This removes every job waiting on the printer, including other people's."); each shows the sentence from `vm.control` in the snackbar. In the Queue sheet add `Hold` (for `Pending`/`Processing`) and `Release` (for `Held`) next to Cancel when the printer lists them.

- [ ] **Step 4: Run** — tests pass, `scripts/check.sh` OK.

- [ ] **Step 5: Commit** — `git commit -m "Find, pause, resume, clear the queue, hold and release, for printers that list them"`.

---

### Task 12: Check against the real printer, then ship

**Files:** `README.md`, `docs/releasing.md` if it mentions the feature list, `docs/release-notes/v0.4.0.md`, `androidApp/module.yaml` (`versionName: 0.4.0`, `versionCode: 6`), the iOS version in the Xcode project.

- [ ] **Step 1: Ask the owner for the yes.** Say exactly what will be sent: one Get-Printer-Attributes to 192.168.1.135 (the same read the app does when a printer is added), asking only for the status attributes, and nothing else; no print job, no control operation, no scan. Do not go on without the answer.

- [ ] **Step 2: Read-only check.** With the yes, run the app (`./kotlin run -m desktopApp`), open the printer's Details and read: state, whether supplies show as percentages, which operations are listed. If the Brother reports toner only through `printer-supply` or only as `low/ok`, fix the matching branch in `readSupplies` with a new test built from the real values. Put the printer's real `operations-supported` list in the release notes so the owner knows which controls their printer will show. Do not press Cancel, Pause or Clear the queue without a separate yes.

- [ ] **Step 3: Docs.** README "What it does" gets a bullet for status, supplies, the queue and cancel; "Not done yet" gets: IPPS and printer sign-in, iOS (AirPrint shows its own status), Restart-Job. Update the "No physical printer has been tried" line to what is then true.

- [ ] **Step 4: Full check.** `scripts/check.sh` prints `All platforms OK`; `./kotlin build -m androidApp -p android` succeeds.

- [ ] **Step 5: Commit.** `git commit -m "Version 0.4.0: printer status, supplies, queue and controls"`. Tag, push and release only when told: GitHub Actions is blocked by billing, so a release is by hand as for 0.3.1 until that is fixed.

---

## Self-Review

**Coverage against the IPP guide:** printer state (Task 3, 4); supplies, `printer-alert`, supply description and info URI (Task 3, 4: alerts are read through `printer-state-reasons` only, `printer-alert` is requested but not shown separately, because the codes duplicate the reasons; revisit only if the real printer shows alerts the reasons don't); identity (Task 2); capabilities including operations, versions, `media-ready`, `finishings-supported/ready` (Task 2, 8; `finishings-ready` is not read, the supported list is enough to offer the choice); job state 3 to 9 and counts (Task 5); Get-Jobs, Get-Job-Attributes, Cancel-Job (Task 5); Create-Job and Send-Document (Task 6); PIN printing (Task 9). Off-page extras: Validate-Job (Task 7), the six control operations (Task 11).

**Placeholder scan:** the only deliberate gap is the jipp constructor for a `Finishing` from a code in Task 8, which says to use `javap` on `Finishing.Companion`; everything else has code.

**Type consistency:** `Control`, `QueueJob`, `JobPhase` are defined in Task 3 and used unchanged in Task 5 and 11. `jobAttributes` gains `pin` in Task 9 and the finishing in Task 8: Task 6 defines it with `(printer, e, ipp)`, so Task 8 changes the body and Task 9 adds the parameter; Task 7's call must be updated in Task 9.

## What needs the owner

1. **iOS.** None of this reaches iPhone, because jipp is JVM-only. Options: leave it (AirPrint shows status in its own dialog; recommended), or write a small IPP client for iOS (Ktor plus hand-encoded packets for these seven operations, about one task per operation family, and it would also give iOS network printing and discovery). Say if you want the second.
2. **The real printer.** Task 12 needs a yes for one read-only request. Cancel, pause, clear and hold are tested on the fake only, unless a separate yes is given.
3. **Admin controls.** Pause, Resume and Clear the queue need an administrator on many printers. The plan shows them only when the printer lists them and says "needs an administrator" when refused. Tell me if you would rather not offer them at all (drop Task 11, keep Identify, Hold and Release).
