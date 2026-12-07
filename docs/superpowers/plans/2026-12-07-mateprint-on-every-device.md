# MatePrint on Every Device Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix the bugs most likely to bite on a real printer, give Android, iOS and desktop the same way to reach any printer and the same file handling, and add one command that proves all three platforms still build and pass.

**Architecture:** `shared` stays the only place with logic. Differences between platforms go through the `expect`/`actual` seams the code already uses. One new seam, `SystemPrint`, hands a finished PDF to the device's own print dialog (Android `PrintManager`, desktop `java.awt.print`, iOS `UIPrintInteractionController`), so any printer the operating system knows works without more protocol code. iOS gets the same actuals as the other platforms (PDF read and write, photo decode, bitmaps) and prints through AirPrint only, because IPP (jipp) is JVM-only. Each task adds its tests first and ends with a commit.

**Tech Stack:** Kotlin 2.5 Multiplatform, Compose Multiplatform 1.13, the Kotlin Toolchain (`./kotlin`, not Gradle), jipp 0.7.18, PDFBox (desktop), Core Graphics / ImageIO / UIKit (iOS), Android `PrintManager`, a SwiftUI shell on iOS.

## Global Constraints

- Never scan the owner's network or send a page to their real printer (a network laser printer that speaks IPP) unless they ask. The first real check is a read-only Get-Printer-Attributes against an address they give (Task 12).
- Reuse libraries and the standard library over custom code. Plain Material 3, no navigation dock, no "Web pages" source.
- "Save as PDF" stays a printer like any other: selectable, with the full settings and preview, and its button says Export.
- Pages per sheet keeps its doubling scale (1, 2, 4, 8, 16) plus Custom (1 to 99).
- `androidApp/module.yaml` keeps `targetSdk: 36` on purpose (Android 17 asks for a local-network permission this app does not request yet). `versionCode` goes up with every Android release.
- The release signing key is never committed (`*.jks`, `*.keystore`, `keystore.properties` stay in `.gitignore`).
- Test names in `shared/test` (common code) contain no commas: the Kotlin/Native compiler rejects them. Apostrophes are fine.
- Everything is built and tested through `./kotlin ...`. On macOS, `sed -i` needs `sed -i ''`; prefer the Edit tool to `sed`. In zsh, quote globs.
- UI changes are checked with the Compose Hot Reload MCP server (see `AGENTS.md`): start `./kotlin run -m desktopApp --compose-hot-reload` in the background, call `status` until `connected: true`, then use `reload`, `take_screenshot`, `list_windows`. Do not poll the log or sleep in a loop.
- Commits: one per task, message in the repo's sentence style, ending with the line `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. The owner's standing preference is to commit only when told to: ask once at the start of execution, then follow the answer. Pushing needs a separate yes.

## Order

Do the tasks in order. Task 1 and Task 2 come first: they give a clean base and the check command. Tasks 3 to 6 are separate bug fixes, but the diffs below were produced in this order (Task 6's change to `Ipp.kt` has Task 4's change as its context), so don't reorder them. Task 7 needs Task 5 (the view model takes the printer link as a parameter), Task 8 needs Task 7, Task 9 needs Task 8, and Task 10 comes after all of them. Tasks 11 and 12 need the owner (Xcode, and a yes for the printer) and come last.

## How this plan was checked

Tasks 1 to 10 were replayed in order, commit by commit, on a clean copy of the working tree (the 7 uncommitted files included). Every diff, command and output below is copied from that replay, not written from memory. The JVM test count goes 71 → 73 → 74 → 75 → 77 across Tasks 1, 4, 5, 6 and 7, and `scripts/check.sh` printed `All platforms OK` at the end of Tasks 7, 8 and 9 and again after the last commit. A diff shows only the lines that change plus three lines of context; line numbers are left out on purpose, because earlier tasks move them. Find the context lines in the file and make the change.

**Not verified, and what would verify it:**

| What | Why it isn't verified | Where it gets verified |
| --- | --- | --- |
| Any iOS code at run time | Xcode is not installed on this Mac (only the Command Line Tools). The Kotlin/Native compiler does compile every iOS source and test, so type errors are caught, but nothing runs. | Task 11 |
| The turn direction of landscape sheets on a real printer | Needs a physical page, and sending one needs the owner's yes. The code matches the paper feed (bitmap upright, content turned a quarter); which way is a guess until a page is held. | Task 12 |
| The desktop window size and the dropped-file path with a person watching | The jar was started for 12 seconds on Java 27 and did not throw, and the icon resource is in the jar, but nobody looked at the window. | Task 3, Step 7 (Hot Reload MCP) |
| `.github/workflows/ci.yml` | A workflow can only be proven by running it, and that needs a push. | Task 2, Step 8 |
| The Android print dialog and the desktop print dialog on screen | They compile and the routing is tested with a fake dialog; nobody opened them. | Task 7, Step 8 |

## What this plan fixes

| # | Problem | How it shows | Task |
| --- | --- | --- | --- |
| 1 | The desktop jar only runs on Java 25 | `MainKt.class` is class version 69; any JRE older than 25 refuses it | 3 |
| 2 | The desktop window opens at Compose's default 800 × 600 dp, below the 840 dp the side-by-side layout needs (`App.kt`), so the wide layout never appears | Looking at the window | 3 |
| 3 | Desktop has no icon, no drag and drop, no "Open with" | `main.kt` only reads command-line arguments | 3 |
| 4 | A landscape job to a raster printer is sent as a landscape-shaped bitmap while the media it asks for is portrait | The raster page is 842 × 595 at 72 dpi next to `media` 210 × 297 mm | 4 (confirmed in 12) |
| 5 | A printer saved by an older version never gets the capabilities added since (trays, copies limit, margins, ...) | Saved JSON fills new fields with defaults | 5 |
| 6 | A printer that takes a job and then drops it (no paper, jam, unreadable data) is reported as "Sent" | The code stops at the Print-Job response | 6 |
| 7 | Printers the OS knows but the app can't speak to (USB, vendor drivers, IPPS-only, URF-only) are unreachable | Only the IPP path exists | 7 on Android and desktop, 9 on iOS |
| 8 | iOS can't open a PDF, can't write one, decodes a photo at full size (a 50-megapixel photo is 200 MB), has no HEIC, draws bitmaps the slow way and can't print | Every iOS `actual` is a stub | 8, 9 |
| 9 | Nothing opens a file sent from another app on iOS | No document types, no `.onOpenURL` | 9 |
| 10 | The shared tests don't compile for iOS (11 test names contain commas), so the iOS tests could never run | `./kotlin test -m shared -p iosSimulatorArm64` prints 11 errors | 2 |
| 11 | No single command, and no CI, proves all platforms build | Only `./kotlin test -p jvm` is documented | 2 |
| 12 | The README says warnings are shown, that "Sent" is all you learn, and that iOS has no printing; all three have changed | README | 10 |
| 13 | Versions disagree: Android 0.3.0 (code 4), iOS 1.0 | `module.yaml`, `project.pbxproj` | 10 |
| 14 | No physical printer has ever been tried | README says so | 12 |
| 15 | iOS has never been run | No Xcode | 11 |

## What works where, before and after

| | Android | iOS | Desktop |
| --- | --- | --- | --- |
| Open photos and PDFs from the picker | works | photos only; a PDF throws "isn't available on iOS yet" → **works (8)** | works |
| Open files sent by other apps | Open with and Share work | nothing → **Open in (9)** | command line only → **drop on the window, Open with on macOS (3)** |
| Photo decoding | works, shrunk while decoding | whole image in memory, no HEIC → **shrunk, HEIC (8)** | works, no HEIC (backlog) |
| Preview bitmaps | works | portable slow path → **Skia raster (8)** | works |
| IPP printing and discovery | works | not possible (jipp is JVM-only) | works |
| System print dialog | none → **works (7)** | none → **AirPrint (9)** | none → **works (7)** |
| Save as PDF | works | returns nothing → **works (8)** | works |
| Landscape job on a raster printer | wrong shape → **fixed (4)** | n/a | wrong shape → **fixed (4)** |
| Saved printer learns new capabilities | stale → **refreshed (5)** | n/a | stale → **refreshed (5)** |
| A dropped job is reported | no → **yes (6)** | n/a | no → **yes (6)** |
| Runs on | Android as before | iOS 18+ as before | Java 25 only → **Java 17 or newer (3)** |

## File Structure

New files, and what each is for:

| File | Responsibility |
| --- | --- |
| `scripts/check.sh` | The one command that proves every platform: iOS compiles (and its tests run where Xcode exists), JVM tests pass, Android builds, the desktop jar packages |
| `.github/workflows/ci.yml` | Runs that command on every push and pull request, on a Mac so the iOS tests really run |
| `desktopApp/resources/icon.png` | Window and Dock icon (a copy of the Android launcher icon) |
| `shared/src/SystemPrint.kt` | The seam to the device's print dialog: `SystemPrint` and `platformSystemPrint()` |
| `shared/src@jvm/SystemPrint.jvm.kt` | Desktop: the operating system's dialog through `java.awt.print.PrinterJob`, pages from PDFBox |
| `shared/src@android/SystemPrint.android.kt` | Android: `PrintManager` with a `PrintDocumentAdapter` that writes the PDF |
| `shared/src@ios/SystemPrint.ios.kt` | iOS: AirPrint through `UIPrintInteractionController` |
| `shared/src@ios/Apple.ios.kt` | `NSData` ↔ `ByteArray`, used by every iOS `actual` |
| `shared/test@jvm/ViewModelTest.kt` | View-model behaviour that needs a fake printer link or a fake dialog |
| `shared/test@ios/IosPdfTest.kt`, `IosDecodeTest.kt` | iOS PDF round trip and photo decoding; they compile now and run once Xcode is there |

Changed in place: `shared/src/SheetRaster.kt` and `Layout.kt` (turned sheets), `shared/src@jvmAndAndroid/Ipp.kt` (turned sheets, job following), `shared/src/App.kt` (refresh, dialog routing), `Model.kt`, `Export.kt`, `Settings.kt`, `Screens.kt`, `Compat.kt` (the dialog printer), `PdfRead.kt` plus its JVM and Android actuals (one shared `clampDpi`), the iOS actuals `Bitmaps`, `Decode`, `PdfRead`, `Pdf`, `desktopApp/src/main.kt`, `androidApp/src/MainActivity.kt`, `iosApp/src/ViewController.kt`, `iosApp.swift`, `Info.plist`, the README and the version fields.

Deleted: `shared/src@jvmAndAndroid/Export.jvmAndAndroid.kt` and `shared/src@ios/Export.ios.kt`. Once iOS can write PDFs, `renderPdf` is one common function instead of an `expect` with two copies.

---

### Task 1: Commit the finished compatibility work

The settings screen only offers what the connected printer can do, and the probe reads far more of what a printer reports (custom media range, copies limit, duplex edge, unprintable margin, paper type, tray, quality, collate). That work is done and tested but sits uncommitted in 7 files. Everything after this builds on it.

**Files:**
- Modify: `shared/src/Compat.kt`, `shared/src/Layout.kt`, `shared/src/Model.kt`, `shared/src/Settings.kt`, `shared/src@jvmAndAndroid/Ipp.kt`
- Test: `shared/test/PrintLogicTest.kt`, `shared/test@jvm/IppTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `PrinterCapabilities(maxCopies, longEdge, shortEdge, minMarginMm, customRange, qualities, mediaTypes, trays, collate)` with `fun offers(p: PaperSize): Boolean`; `PrintJobConfig.hardMarginMm`; `IppExtras(media, formats, sheetBack, colorModes)`; `Quality`; `SizeRange`. Later tasks assume all of these.

- [ ] **Step 1: Work on a branch**

The repo is on `main`; do not commit there.

```bash
git switch -c all-platforms
git status --short
```

Expected: the 7 files above listed as ` M`, and `?? docs/` (this plan). Nothing else.

- [ ] **Step 2: Run the tests on the current tree**

Run: `./kotlin test -p jvm`
Expected (the last lines):

```
[        71 tests successful      ]
[         0 tests failed          ]
```

- [ ] **Step 3: Commit the work, then this plan**

```bash
git add shared/src/Compat.kt shared/src/Layout.kt shared/src/Model.kt shared/src/Settings.kt \
  shared/src@jvmAndAndroid/Ipp.kt shared/test/PrintLogicTest.kt shared/test@jvm/IppTest.kt
git commit -m "Offer only what the printer can do: custom media range, copies limit, duplex edge, margins, trays, paper types, quality, collate

Papers the printer names are offered, copies stop at its limit, duplex can flip on
either edge, the unprintable margin is respected, and paper type, tray, quality and
collate show when the printer lists them. Settings it doesn't list are dropped
instead of warned about.

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
git add docs/superpowers/plans
git commit -m "Add the plan for making MatePrint work on every device

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 2: One command that checks every platform

Today only `./kotlin test -p jvm` is run, so iOS and Android breakage goes unseen. And the iOS check can't even start: 11 test names contain commas, which Kotlin/Native rejects. Fix the names, add `scripts/check.sh`, and add a CI workflow that runs it.

**Files:**
- Create: `.github/workflows/ci.yml`
- Create: `scripts/check.sh`
- Test: `shared/test/LayoutTest.kt`
- Test: `shared/test/PrintLogicTest.kt`

**Interfaces:**
- Consumes: the `./kotlin` wrapper.
- Produces: `scripts/check.sh` (exit code 0 when iOS compiles or passes, the JVM tests pass, Android builds and the desktop jar packages; prints `All platforms OK`). Every later task ends by running it.

- [ ] **Step 1: Run the iOS check and see it fail**

Without Xcode, `./kotlin test -m shared -p iosSimulatorArm64` still compiles every iOS source and test with the Kotlin/Native compiler, then stops because Xcode is missing. That is the cheapest way to type-check iOS here (about 6 seconds).

Run: `./kotlin test -m shared -p iosSimulatorArm64`
Expected: 11 blocks like the one below (one per test name that has a comma), then the last two lines:

```
    ╭─ ERROR: name contains illegal characters: ",".
    │ → shared/test/LayoutTest.kt:38:9 (shared)
...
ERROR: native compilation failed with 11 errors (see above)
ERROR: Xcode environment is not ready, see errors above.
```

- [ ] **Step 2: Rename the 11 tests (remove the commas, keep the meaning)**

**Modify** `shared/test/LayoutTest.kt`

```diff
--- a/shared/test/LayoutTest.kt
+++ b/shared/test/LayoutTest.kt
@@ class LayoutTest {
     }
 
     @Test
-    fun `any number from 1 up fits on a sheet, inside the margins, with the spacing asked for`() {
+    fun `any number from 1 up fits on a sheet inside the margins with the spacing asked for`() {
         for (n in listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 16, 20, 25)) for (gap in listOf(0f, 4f, 12f)) {
             val placed = sheetLayout(cfg(n, gap), 0, List(n) { square })
             assertEquals(n, placed.size, "n=$n")
@@ class LayoutTest {
     }
 
     @Test
-    fun `more spacing makes each picture smaller, and it can't swallow them`() {
+    fun `more spacing makes each picture smaller and it can't swallow them`() {
         val tight = sheetLayout(cfg(4, 0f), 0, List(4) { square }).first().areaW
         val loose = sheetLayout(cfg(4, 20f), 0, List(4) { square }).first().areaW
         assertTrue(loose < tight, "$loose should be smaller than $tight")
@@ class LayoutTest {
     }
 
     @Test
-    fun `sheets after the first take the next pages, and the last may be part full`() {
+    fun `sheets after the first take the next pages and the last may be part full`() {
         val job = Job(cfg(4), Doc("d", List(10) { square }, { _, _ -> error("not needed") }), (0 until 10).toList())
         assertEquals(3, job.sheets)
         assertEquals(0..3, job.pagesOn(0))
@@ class LayoutTest {
     }
 
     @Test
-    fun `shrinking a page keeps its printed size, averages pixels and never enlarges`() {
+    fun `shrinking a page keeps its printed size and averages pixels and never enlarges`() {
         val row = intArrayOf(0x000000, 0xFFFFFF, 0x000000, 0xFFFFFF)
         val page = PageImage(4, 2, row + row, 40f, 20f)
         val small = page.fitInside(2)
@@ class LayoutTest {
     }
 
     @Test
-    fun `automatic orientation goes with most of the document, not just its first page`() {
+    fun `automatic orientation goes with most of the document and not just its first page`() {
         val portrait = PageInfo(210f, 297f)
         val landscape = PageInfo(297f, 210f)
         val auto = PrintJobConfig()
```

**Modify** `shared/test/PrintLogicTest.kt`

```diff
--- a/shared/test/PrintLogicTest.kt
+++ b/shared/test/PrintLogicTest.kt
@@ class PrintLogicTest {
     }
 
     @Test
-    fun `settings the printer doesn't list are dropped, and its own limits are applied`() {
+    fun `settings the printer doesn't list are dropped and its own limits are applied`() {
         val caps = office.copy(
             maxCopies = 5, shortEdge = true, longEdge = false, qualities = listOf(Quality.Normal), mediaTypes = listOf("stationery"),
             trays = listOf("tray-1"), minMarginMm = 8f, customMedia = true, customRange = SizeRange(76f, 127f, 216f, 356f),
@@ class PrintLogicTest {
     }
 
     @Test
-    fun `back returns to the screen you came from, home clears the stack`() {
+    fun `back returns to the screen you came from and home clears the stack`() {
         val vm = PrintViewModel(saved = null)
         assertEquals(Dest.Home, vm.dest)
         vm.go(Dest.Preview)
@@ class PrintLogicTest {
     }
 
     @Test
-    fun `fixed image size gets its own area, shrinks when too big, and says so`() {
+    fun `fixed image size gets its own area and shrinks when too big and says so`() {
         val size = { n: String -> ImageSizes.all.first { it.name == n } }
         val square = SampleDoc.sizes.first()
         val a4 = PrintJobConfig(imageSize = size("10×15 cm"), scaling = Scaling.Fill)
@@ class PrintLogicTest {
     }
 
     @Test
-    fun `full page needs borderless, otherwise margins come back`() {
+    fun `full page needs borderless or margins come back`() {
         val cfg = PrintJobConfig(imageSize = ImageSizes.FullPage)
         val photo = DemoPrinters.first { it.id == "photo" }.caps
         assertEquals(ImageSizes.Auto, cfg.effectiveFor(office).imageSize)
@@ class PrintLogicTest {
     }
 
     @Test
-    fun `saved printers, profiles and settings come back, but the page range doesn't`() {
+    fun `saved printers and profiles and settings come back but the page range doesn't`() {
         val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
         val mine = Profile("Mine", PrintJobConfig(color = false))
         val vm = PrintViewModel(Saved(listOf(added), listOf(mine), PrintJobConfig(printerId = "10.0.0.5", pagesPerSheet = 9, pageRange = "2-3")))
@@ class PrintLogicTest {
     }
 
     @Test
-    fun `a printer you added can be removed, the built-in ones can't`() {
+    fun `a printer you added can be removed but the built-in ones can't`() {
         val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
         val vm = PrintViewModel(Saved(listOf(added), config = PrintJobConfig(printerId = "10.0.0.5")))
         vm.removePrinter(PdfPrinter)
```

- [ ] **Step 3: Run the iOS check again and see it pass**

Run: `./kotlin test -m shared -p iosSimulatorArm64`
Expected: no `╭─ ERROR` blocks. These three lines are the whole story (the two `ERROR` lines are about Xcode, not the code):

```
✓ Compilation successful for 'shared' [iosSimulatorArm64 tests]
ERROR: Xcode installation is not detected. Xcode is required to build iOS apps.
ERROR: Xcode environment is not ready, see errors above.
```

Stage the two renamed files, so Step 5 can undo its experiment with `git checkout --` without losing them:

```bash
git add shared/test/LayoutTest.kt shared/test/PrintLogicTest.kt
```

- [ ] **Step 4: Add the check script and the CI workflow**

**Create** `.github/workflows/ci.yml`

```yaml
name: CI

on:
  push:
    branches: [main]
  pull_request:

jobs:
  check:
    # A Mac, because only a Mac has Xcode: there the iOS tests really run, and the same job builds Android and desktop.
    runs-on: macos-latest
    steps:
      - uses: actions/checkout@v4
      - run: scripts/check.sh
```

**Create** `scripts/check.sh`

```bash
#!/usr/bin/env bash
# Proves every platform still builds: iOS, Android and desktop compile and the shared tests pass. Run it from anywhere.
set -euo pipefail
cd "$(dirname "$0")/.."

# iOS first: it is the quickest to break and the quickest to check. With Xcode installed this runs the shared tests on the
# simulator. Without Xcode the Kotlin/Native compiler still compiles every iOS source and test, then stops with "Xcode
# installation is not detected". That one stop is expected here; any other failure is not.
if ios=$(./kotlin test -m shared -p iosSimulatorArm64 2>&1); then
  echo "iOS: tests passed"
elif grep -q "Xcode installation is not detected" <<<"$ios" && ! grep -q "compilation failed" <<<"$ios"; then
  echo "iOS: compiles (Xcode is not installed, so the iOS tests were not run)"
else
  echo "$ios"
  echo "iOS: FAILED" >&2
  exit 1
fi

./kotlin test -p jvm
./kotlin build -p android
./kotlin package -m desktopApp -f executable-jar
echo "All platforms OK"
```

Then make the script executable:

```bash
chmod +x scripts/check.sh
```

- [ ] **Step 5: Prove the script refuses broken iOS code**

Put a comma back in one test name, run the script, then undo.

```bash
# in shared/test/LayoutTest.kt change "smaller and it can't" to "smaller, and it can't"
scripts/check.sh; echo "exit=$?"
git checkout -- shared/test/LayoutTest.kt   # back to the staged, comma-free version
```

Expected: the iOS errors are printed, then `iOS: FAILED` and `exit=1`. Nothing after the iOS step ran.

- [ ] **Step 6: Run the whole script**

Run: `scripts/check.sh`
Expected (it took 24 seconds with warm caches; the first run downloads more):

```
iOS: compiles (Xcode is not installed, so the iOS tests were not run)
...
[        71 tests successful      ]
[         0 tests failed          ]
...
All platforms OK
```

- [ ] **Step 7: Commit**

```bash
git add -A -- \
  .github/workflows/ci.yml \
  scripts/check.sh \
  shared/test/LayoutTest.kt \
  shared/test/PrintLogicTest.kt
git commit -m "One command that checks every platform; test names the iOS compiler accepts

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 8: Prove the workflow (needs the owner's yes to push)**

Nothing has run `.github/workflows/ci.yml`; the Android and Kotlin-toolchain downloads on a GitHub runner are the likely trouble. Ask the owner whether to push the branch. If yes: `git push -u origin all-platforms`, open the run in the Actions tab, and fix the workflow until `scripts/check.sh` is green there. On a Mac runner Xcode exists, so the first line becomes `iOS: tests passed` and the iOS tests really run. If the owner says no, leave this step open and say so in the final report.

---

### Task 3: The desktop app runs on Java 17, opens wide enough, takes dropped files

The desktop jar is compiled for Java 25 (class version 69), so it won't start on the Java 17 or 21 most people have. The window opens at Compose's default 800 × 600 dp but the settings panel only sits beside the preview from 840 dp (`maxWidth >= 840.dp` in `App.kt`). There is no icon, and the only way to open a file is the command line.

**Files:**
- Create: `desktopApp/resources/icon.png`
- Modify: `desktopApp/module.yaml`
- Modify: `desktopApp/src/main.kt`
- Modify: `shared/module.yaml`

**Interfaces:**
- Consumes: `incoming: List<Picked>` (a Compose state in `shared/src/Files.kt`; the app opens whatever lands there) and `class Picked(val name: String, val bytes: ByteArray)`.
- Produces: nothing other tasks use.

- [ ] **Step 1: Measure the jar's class version (the "test")**

A class file starts with `cafe babe`, a minor version, then the major version: `0045` is Java 25, `003d` is Java 17. Both the app's own classes and the `shared` library inside the jar must be Java 17.

```bash
./kotlin package -m desktopApp -f executable-jar
J=build/tasks/_desktopApp_executableJarJvm/desktopApp-jvm-executable.jar; T=$(mktemp -d)
unzip -q "$J" 'BOOT-INF/lib/shared-jvm.jar' -d "$T"
unzip -p "$J" BOOT-INF/classes/com/fankrits/mateprint/MainKt.class | xxd -l 8
unzip -p "$T/BOOT-INF/lib/shared-jvm.jar" com/fankrits/mateprint/PrintViewModel.class | xxd -l 8
rm -rf "$T"
```

Expected now (this is the failure):

```
00000000: cafe babe 0000 0045                      .......E
00000000: cafe babe 0000 0045                      .......E
```

- [ ] **Step 2: Compile both modules for Java 17**

**Modify** `desktopApp/module.yaml`

```diff
--- a/desktopApp/module.yaml
+++ b/desktopApp/module.yaml
@@ settings:
     enabled: true
     version: 1.13.0
   jvm:
+    release: 17
     mainClass: com.fankrits.mateprint.MainKt
```

**Modify** `shared/module.yaml`

```diff
--- a/shared/module.yaml
+++ b/shared/module.yaml
@@ settings:
       apiLevel: 37
       minorApiLevel: 1
   jvm:
+    release: 17
     test:
       freeJvmArgs: [--enable-native-access=ALL-UNNAMED] # Skiko loads its native library when tests decode images
   kotlin:
```

- [ ] **Step 3: Measure again**

Run the same commands as Step 1.
Expected:

```
00000000: cafe babe 0000 003d                      .......=
00000000: cafe babe 0000 003d                      .......=
```

- [ ] **Step 4: Window size, icon, drag and drop, Open with**

The icon is the Android launcher icon, copied:

```bash
cp androidApp/res/mipmap-xxxhdpi/ic_launcher.png desktopApp/resources/icon.png
```

**Create** `desktopApp/resources/icon.png` (binary: copy it with the command above)

**Modify** `desktopApp/src/main.kt`

```diff
--- a/desktopApp/src/main.kt
+++ b/desktopApp/src/main.kt
@@
 package com.fankrits.mateprint
 
+import androidx.compose.foundation.ExperimentalFoundationApi
+import androidx.compose.foundation.draganddrop.dragAndDropTarget
+import androidx.compose.foundation.layout.Box
+import androidx.compose.foundation.layout.fillMaxSize
 import androidx.compose.runtime.LaunchedEffect
+import androidx.compose.runtime.remember
+import androidx.compose.ui.ExperimentalComposeUiApi
+import androidx.compose.ui.Modifier
+import androidx.compose.ui.draganddrop.DragAndDropEvent
+import androidx.compose.ui.draganddrop.DragAndDropTarget
+import androidx.compose.ui.draganddrop.awtTransferable
+import androidx.compose.ui.graphics.painter.BitmapPainter
+import androidx.compose.ui.graphics.toComposeImageBitmap
+import androidx.compose.ui.unit.DpSize
+import androidx.compose.ui.unit.dp
 import androidx.compose.ui.window.Window
 import androidx.compose.ui.window.application
+import androidx.compose.ui.window.rememberWindowState
+import kotlinx.coroutines.CoroutineScope
+import kotlinx.coroutines.Dispatchers
+import kotlinx.coroutines.launch
+import java.awt.Desktop
+import java.awt.Taskbar
+import java.awt.datatransfer.DataFlavor
 import java.io.File
+import javax.imageio.ImageIO
 
-/** Files named on the command line are opened on start. */
+/** Reads [files] off the UI thread and hands them to the app: photos become pages, a PDF opens as the document. */
+private fun open(files: List<File>) {
+    CoroutineScope(Dispatchers.IO).launch { incoming = files.filter { it.isFile }.map { Picked(it.name, it.readBytes()) } }
+}
+
+/** Files dragged onto the window. */
+@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
+private val drop = object : DragAndDropTarget {
+    override fun onDrop(event: DragAndDropEvent): Boolean {
+        val t = event.awtTransferable
+        if (!t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false
+        @Suppress("UNCHECKED_CAST")
+        open(t.getTransferData(DataFlavor.javaFileListFlavor) as List<File>)
+        return true
+    }
+}
+
+/** Files named on the command line, dropped on the window, or sent by "Open with" are opened. */
+@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
 fun main(args: Array<String>) = application {
+    val icon = remember { ImageIO.read(Thread.currentThread().contextClassLoader.getResource("icon.png")) } // desktopApp/resources/icon.png
+    val painter = remember { BitmapPainter(icon.toComposeImageBitmap()) }
     LaunchedEffect(Unit) {
-        incoming = args.map(::File).filter { it.isFile }.map { Picked(it.name, it.readBytes()) }
+        open(args.map(::File))
+        // macOS hands "Open with" and files dropped on the Dock icon over like this; elsewhere there is no such hook.
+        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_FILE)) {
+            Desktop.getDesktop().setOpenFileHandler { open(it.files) }
+        }
+        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
+            Taskbar.getTaskbar().iconImage = icon // the Dock / taskbar icon
+        }
     }
-    Window(onCloseRequest = ::exitApplication, title = "MatePrint") {
-        App()
+    // Wide enough for the settings to sit beside the preview (that layout starts at 840 dp).
+    Window(onCloseRequest = ::exitApplication, title = "MatePrint", icon = painter, state = rememberWindowState(size = DpSize(1120.dp, 760.dp))) {
+        window.minimumSize = java.awt.Dimension(480, 640)
+        Box(Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { true }, target = drop)) { App() }
     }
 }
```

`ImageIO` loads the icon on purpose: Compose's `useResource` and `loadImageBitmap` are deprecated in 1.13 and print compiler warnings.

- [ ] **Step 5: Build without warnings**

Run: `./kotlin build -p jvm`
Expected: `Build successful` and no `WARNING` block.

- [ ] **Step 6: Check the packaged jar**

```bash
./kotlin package -m desktopApp -f executable-jar
unzip -l build/tasks/_desktopApp_executableJarJvm/desktopApp-jvm-executable.jar | grep -E "classes/icon.png$"
```

Expected: one line ending `BOOT-INF/classes/icon.png`. Run the Step 3 commands once more: still `003d` twice. Starting the jar (`java -jar build/tasks/_desktopApp_executableJarJvm/desktopApp-jvm-executable.jar`) for 12 seconds on Java 27 printed only Skiko's native-access warnings and no exception.

- [ ] **Step 7: Look at it (Hot Reload MCP)**

Start `./kotlin run -m desktopApp --compose-hot-reload` in the background and call the MCP `status` tool until `connected: true`. Then:
- `list_windows`: the window is about 1120 × 760.
- `take_screenshot`: the settings panel sits beside the preview (not underneath it), and the Dock or taskbar shows the MatePrint icon.
- Drag a PNG from Finder onto the window: it opens as a document. Drag a PDF: it opens as the document.
- `resize_window` to 480 × 640: the window cannot go smaller than that.

- [ ] **Step 8: Commit**

```bash
git add -A -- \
  desktopApp/module.yaml \
  desktopApp/resources/icon.png \
  desktopApp/src/main.kt \
  shared/module.yaml
git commit -m "Desktop: runs on Java 17, opens wide enough for the settings panel, takes dropped files

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Landscape sheets are sent the way the paper is fed

A printer's paper path feeds a page one way (short edge first for A4). `media` in the job says 210 × 297 mm, but for a landscape job the PWG-Raster bitmap was 842 × 595 pixels at 72 dpi: a page shape that doesn't match the media. Printers react differently (clip, scale, rotate, refuse). The fix sends a portrait-shaped bitmap with the content turned a quarter counter-clockwise, chosen to match IPP `landscape` (`orientation-requested` 4); Task 12 confirms the direction on paper. PDF output is untouched: a PDF carries its own page size.

**Files:**
- Modify: `shared/src/Layout.kt`
- Modify: `shared/src/SheetRaster.kt`
- Modify: `shared/src@jvmAndAndroid/Ipp.kt`
- Test: `shared/test@jvm/IppTest.kt`
- Test: `shared/test@jvm/RasterTest.kt`

**Interfaces:**
- Consumes: `PrintJobConfig.orientation: Orientation` (`Portrait`, `Landscape`, `Auto`), `Job.cfg` (already resolved by `planJob`, so `Landscape` means landscape).
- Produces: `suspend fun Job.sheetRaster(sheet: Int, dpi: Int, turned: Boolean = false): SheetRaster`; `SheetRaster(cfg, sheet, sizes, images, dpi, turned: Boolean = false)` whose `width`/`height` are swapped when `turned`.

- [ ] **Step 1: Write the failing tests**

One test checks the pixels (the turned sheet is the plain one rotated, also when read in slices as the printer's writer asks). One checks what a printer receives for a landscape job.

**Modify** `shared/test@jvm/IppTest.kt`

```diff
--- a/shared/test@jvm/IppTest.kt
+++ b/shared/test@jvm/IppTest.kt
@@ class IppTest {
         }
     }
 
+    @Test
+    fun `a landscape job is sent upright, because the paper is fed upright`() = runBlocking {
+        FakeIppPrinter().use { fake ->
+            val link = IppLink()
+            val probe = link.probe(fake.address)
+            val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
+            link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", orientation = Orientation.Landscape, color = false, dpi = 72))
+            val pages = PwgReader(ByteArrayInputStream(fake.body)).readDocument().toList()
+            assertEquals(595 to 842, pages[0].widthPixels to pages[0].heightPixels)
+        }
+    }
+
     @Test
     fun `pages per sheet and the page range decide how many sheets are sent`() = runBlocking {
         FakeIppPrinter().use { fake ->
```

**Modify** `shared/test@jvm/RasterTest.kt`

```diff
--- a/shared/test@jvm/RasterTest.kt
+++ b/shared/test@jvm/RasterTest.kt
@@ class RasterTest {
         assertContentEquals(whole, sliced)
     }
 
+    @Test
+    fun `a turned sheet is the laid-out one rotated a quarter counter-clockwise`() = runBlocking {
+        val job = planJob(PrintJobConfig(orientation = Orientation.Landscape), null, SampleDoc)
+        val plain = job.sheetRaster(0, 30)
+        val turned = job.sheetRaster(0, 30, turned = true)
+        assertEquals(plain.width to plain.height, turned.height to turned.width) // 297 x 210 mm becomes 210 x 297
+        fun all(r: SheetRaster) = ByteArray(r.width * r.height * 3).also { r.fill(0, r.height, false, it) }
+        val a = all(plain)
+        val b = all(turned)
+        var inked = 0
+        for (y in 0 until plain.height) for (x in 0 until plain.width) {
+            val from = (y * plain.width + x) * 3
+            val to = ((plain.width - 1 - x) * turned.width + y) * 3 // laid-out (x, y) lands at output (y, W-1-x)
+            for (c in 0 until 3) assertEquals(a[from + c], b[to + c], "pixel $x,$y channel $c")
+            if (a[from] != 0xFF.toByte()) inked++
+        }
+        assertTrue(inked > 100, "the picture is on the sheet, so this compares something")
+        // And in slices, as the printer's writer asks for it.
+        val slice = ByteArray(10 * turned.width * 3)
+        turned.fill(5, 10, false, slice)
+        assertContentEquals(b.copyOfRange(5 * turned.width * 3, 15 * turned.width * 3), slice)
+    }
+
     @Test
     fun `the spacing between pictures is really left blank on paper`() = runBlocking {
         suspend fun blankBetween(gapMm: Float): Int {
```

- [ ] **Step 2: Run them and see them fail**

Run: `./kotlin test -p jvm`
Expected: the tests don't compile yet:

```
    ╭─ ERROR: No parameter with name 'turned' found.
    │ → shared/test@jvm/RasterTest.kt:36:45 (shared)
...
ERROR: Kotlin compilation failed with 1 errors (see above)
```

- [ ] **Step 3: Implement**

`fill` keeps its plain path. The turned path walks output rows and maps each to a column of the laid-out sheet, so it never builds the whole turned page.

**Modify** `shared/src/Layout.kt`

```diff
--- a/shared/src/Layout.kt
+++ b/shared/src/Layout.kt
@@ const val SOURCE_DPI = 300
  * (many to a sheet) is loaded at a matching lower resolution, so nine pages cost about what one does.
  * Slow for a PDF: call it off the main thread.
  */
-suspend fun Job.sheetRaster(sheet: Int, dpi: Int): SheetRaster {
+suspend fun Job.sheetRaster(sheet: Int, dpi: Int, turned: Boolean = false): SheetRaster {
     val placed = sheetLayout(cfg, sheet, sizes).associateBy { it.page }
     val images = pagesOn(sheet).associateWith { i ->
         val shown = placed.getValue(i).imgW / max(sizes[i].widthMm, 1f) // how much of its natural size the page gets on this sheet
         renderPage(cfg, doc.page(pageNumbers[i], ceil(dpi * shown).toInt().coerceIn(72, SOURCE_DPI)))
     }
-    return SheetRaster(cfg, sheet, sizes, images, dpi)
+    return SheetRaster(cfg, sheet, sizes, images, dpi, turned)
 }
```

**Modify** `shared/src/SheetRaster.kt`

```diff
--- a/shared/src/SheetRaster.kt
+++ b/shared/src/SheetRaster.kt
@@ import kotlin.math.roundToInt
  * Placement comes from [sheetLayout], the same function the on-screen preview draws from. [images] are the already
  * filtered pages on this sheet, keyed by their position in the job (what [Placed.page] says).
  */
-class SheetRaster(cfg: PrintJobConfig, sheet: Int, sizes: List<PageInfo>, images: Map<Int, PageImage>, override val dpi: Int) : RowSource {
+class SheetRaster(cfg: PrintJobConfig, sheet: Int, sizes: List<PageInfo>, images: Map<Int, PageImage>, override val dpi: Int, private val turned: Boolean = false) : RowSource {
     private class Cell(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val ix: Float, val iy: Float, val iw: Float, val ih: Float, val img: PageImage)
 
     private val pxPerMm = dpi / 25.4f
-    override val width: Int
-    override val height: Int
+
+    /** The sheet as laid out; [width] and [height] are these swapped when [turned]. */
+    private val sheetW: Int
+    private val sheetH: Int
+    override val width get() = if (turned) sheetH else sheetW
+    override val height get() = if (turned) sheetW else sheetH
     private val cells: List<Cell>
 
     /** 1-bit output (a dithered or thresholded page) must stay 1-bit, so it is sampled as is; everything else is smoothed. */
@@ class SheetRaster(cfg: PrintJobConfig, sheet: Int, sizes: List<PageInfo>, images
 
     init {
         val (pw, ph) = pageSizeMm(cfg)
-        width = (pw * pxPerMm).roundToInt()
-        height = (ph * pxPerMm).roundToInt()
+        sheetW = (pw * pxPerMm).roundToInt()
+        sheetH = (ph * pxPerMm).roundToInt()
         cells = sheetLayout(cfg, sheet, sizes).mapNotNull { p ->
             val img = images[p.page] ?: return@mapNotNull null
             Cell(
-                (p.areaX * pxPerMm).roundToInt().coerceIn(0, width), (p.areaY * pxPerMm).roundToInt().coerceIn(0, height),
-                ((p.areaX + p.areaW) * pxPerMm).roundToInt().coerceIn(0, width), ((p.areaY + p.areaH) * pxPerMm).roundToInt().coerceIn(0, height),
+                (p.areaX * pxPerMm).roundToInt().coerceIn(0, sheetW), (p.areaY * pxPerMm).roundToInt().coerceIn(0, sheetH),
+                ((p.areaX + p.areaW) * pxPerMm).roundToInt().coerceIn(0, sheetW), ((p.areaY + p.areaH) * pxPerMm).roundToInt().coerceIn(0, sheetH),
                 p.imgX * pxPerMm, p.imgY * pxPerMm, p.imgW * pxPerMm, p.imgH * pxPerMm, img,
             )
         }
@@ class SheetRaster(cfg: PrintJobConfig, sheet: Int, sizes: List<PageInfo>, images
         val bpp = if (gray) 1 else 3
         out.fill(0xFF.toByte(), 0, rows * width * bpp) // paper white
         for (cell in cells) {
-            val img = cell.img
-            for (y in max(y0, cell.y0) until min(y0 + rows, cell.y1)) {
-                val sy = (y + 0.5f - cell.iy) / cell.ih * img.height // where this row falls in the source, in source rows
-                if (sy < 0f || sy >= img.height) continue
-                for (x in cell.x0 until cell.x1) {
-                    val sx = (x + 0.5f - cell.ix) / cell.iw * img.width
-                    if (sx < 0f || sx >= img.width) continue
-                    val rgb = if (smooth) bilinear(img, sx, sy) else img.pixels[floor(sy).toInt() * img.width + floor(sx).toInt()]
-                    val o = ((y - y0) * width + x) * bpp
-                    if (gray) out[o] = luma(rgb).toByte()
-                    else {
-                        out[o] = (rgb shr 16).toByte()
-                        out[o + 1] = (rgb shr 8).toByte()
-                        out[o + 2] = rgb.toByte()
-                    }
+            if (!turned) {
+                for (y in max(y0, cell.y0) until min(y0 + rows, cell.y1)) {
+                    for (x in cell.x0 until cell.x1) put(cell, x, y, out, ((y - y0) * width + x) * bpp, gray)
+                }
+            } else {
+                // A quarter turn counter-clockwise: output row Y is laid-out column sheetW-1-Y, output column X is laid-out row X.
+                for (row in y0 until y0 + rows) {
+                    val x = sheetW - 1 - row
+                    if (x < cell.x0 || x >= cell.x1) continue
+                    for (y in cell.y0 until cell.y1) put(cell, x, y, out, ((row - y0) * width + y) * bpp, gray)
                 }
             }
         }
     }
 
+    /** Samples the picture in [cell] for laid-out pixel ([x], [y]) into [out] at [o], leaving it alone where the picture doesn't reach. */
+    private fun put(cell: Cell, x: Int, y: Int, out: ByteArray, o: Int, gray: Boolean) {
+        val img = cell.img
+        val sy = (y + 0.5f - cell.iy) / cell.ih * img.height // where this pixel falls in the source, in source rows
+        val sx = (x + 0.5f - cell.ix) / cell.iw * img.width
+        if (sy < 0f || sy >= img.height || sx < 0f || sx >= img.width) return
+        val rgb = if (smooth) bilinear(img, sx, sy) else img.pixels[floor(sy).toInt() * img.width + floor(sx).toInt()]
+        if (gray) out[o] = luma(rgb).toByte()
+        else {
+            out[o] = (rgb shr 16).toByte()
+            out[o + 1] = (rgb shr 8).toByte()
+            out[o + 2] = rgb.toByte()
+        }
+    }
+
     /** Blends the four source pixels around ([sx], [sy]); at the edges the nearest pixel is repeated. */
     private fun bilinear(img: PageImage, sx: Float, sy: Float): Int {
         val u = sx - 0.5f
```

**Modify** `shared/src@jvmAndAndroid/Ipp.kt`

```diff
--- a/shared/src@jvmAndAndroid/Ipp.kt
+++ b/shared/src@jvmAndAndroid/Ipp.kt
@@ class IppLink : PrinterLink {
         val job = planJob(cfg, printer.caps, doc)
         val e = job.cfg
         val space = if (e.color) ColorSpace.Rgb else ColorSpace.Grayscale
+        // Paper is fed upright, so a landscape sheet goes out turned a quarter: the raster must match the media, not the reading direction.
+        val turned = e.orientation == Orientation.Landscape
         val pages = object : RenderableDocument() {
             override val dpi = e.dpi
 
             // Each sheet is built only when jipp reaches it, so memory holds one sheet's pages rather than the whole document.
             override fun iterator() = (0 until job.sheets).asSequence().map { s ->
-                val sheet = runBlocking { job.sheetRaster(s, e.dpi) }
+                val sheet = runBlocking { job.sheetRaster(s, e.dpi, turned) }
                 object : RenderablePage(sheet.width, sheet.height) {
                     override fun render(yOffset: Int, swathHeight: Int, colorSpace: ColorSpace, byteArray: ByteArray) =
                         sheet.fill(yOffset, swathHeight, colorSpace == ColorSpace.Grayscale, byteArray)
```

- [ ] **Step 4: Run the tests and see them pass**

Run: `./kotlin test -p jvm`
Expected:

```
[        73 tests successful      ]
[         0 tests failed          ]
```

- [ ] **Step 5: Commit**

```bash
git add -A -- \
  shared/src/Layout.kt \
  shared/src/SheetRaster.kt \
  shared/src@jvmAndAndroid/Ipp.kt \
  shared/test@jvm/IppTest.kt \
  shared/test@jvm/RasterTest.kt
git commit -m "Send landscape sheets the way paper is fed

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

The direction of the turn is confirmed on paper in Task 12.

---

### Task 5: A saved printer is asked again what it can do

A printer added by an older version was stored with defaults for every capability added since (trays, copies limit, margins, ...), so it never offers them. Asking the printer again whenever it is chosen fixes that, and keeps what the app had if the printer is off.

**Files:**
- Modify: `shared/src/App.kt`
- Test: `shared/test@jvm/ViewModelTest.kt` (new)

**Interfaces:**
- Consumes: `interface PrinterLink { suspend fun probe(address: String): Probe; ... }`, `class Probe(val name: String, val caps: PrinterCapabilities, val ipp: IppExtras?)`.
- Produces: `PrintViewModel(saved: Saved? = Store.load(), link: PrinterLink? = platformPrinterLink())`; `suspend fun PrintViewModel.refresh(p: Printer)`.

- [ ] **Step 1: Write the failing test**

A fake link answers the probe; the second half switches it off and checks that nothing is lost.

**Create** `shared/test@jvm/ViewModelTest.kt`

```kotlin
package com.fankrits.mateprint

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeLink(var answer: Probe? = null) : PrinterLink {
    override suspend fun probe(address: String) = answer ?: error("Couldn't reach $address")
    override suspend fun discover() = emptyList<Found>()
    override suspend fun print(printer: Printer, doc: Doc, cfg: PrintJobConfig) = "sent"
}

class ViewModelTest {
    private val office = DemoPrinters.first { it.id == "office" }.caps

    @Test
    fun `asking a printer again updates what it can do, and an unreachable one keeps what it had`() = runBlocking {
        val old = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
        val newer = office.copy(maxCopies = 7, trays = listOf("tray-1"))
        val link = FakeLink(Probe("Brother DCP", newer, null))
        val vm = PrintViewModel(Saved(listOf(old)), link)
        vm.refresh(old)
        assertEquals(7, vm.printers.first { it.id == "10.0.0.5" }.caps.maxCopies)
        assertEquals("Brother DCP", vm.printers.first { it.id == "10.0.0.5" }.name)

        link.answer = null // switched off
        vm.refresh(vm.printers.first { it.id == "10.0.0.5" })
        assertEquals(7, vm.printers.first { it.id == "10.0.0.5" }.caps.maxCopies)
        vm.refresh(PdfPrinter) // built in: nothing to ask
        assertTrue(vm.printers.any { it.id == "pdf" })
    }
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./kotlin test -p jvm`
Expected: compile errors, among them:

```
    ╭─ ERROR: Too many arguments for 'constructor(saved: Saved? = ...): PrintViewModel'.
    │ → shared/test@jvm/ViewModelTest.kt:22:53 (shared)
    ╭─ ERROR: Unresolved reference 'refresh' on receiver of type 'PrintViewModel'.
    │ → shared/test@jvm/ViewModelTest.kt:23:12 (shared)
```

- [ ] **Step 3: Implement**

The link becomes a constructor parameter (so a test can pass a fake), `refresh` replaces the printer in the list, and the app asks again whenever the selected printer changes.

**Modify** `shared/src/App.kt`

```diff
--- a/shared/src/App.kt
+++ b/shared/src/App.kt
@@ fun MIcon(res: DrawableResource, description: String? = null, modifier: Modifier
     Icon(painterResource(res), description, modifier)
 
 /** Survives Android configuration changes. Holds the one PrintJobConfig everything else reads. */
-class PrintViewModel(saved: Saved? = Store.load()) : ViewModel() {
+class PrintViewModel(
+    saved: Saved? = Store.load(),
+    private val link: PrinterLink? = platformPrinterLink(),
+) : ViewModel() {
     var config by mutableStateOf(PrintJobConfig(printerId = PdfPrinter.id)) // the one destination that works with nothing set up
 
     val profiles = mutableStateListOf<Profile>()
@@ class PrintViewModel(saved: Saved? = Store.load()) : ViewModel() {
         }
     }
 
-    private val link = platformPrinterLink()
+    /** Asks the printer again what it can do, so one added by an older version gets the newer settings. Keeps what it had, quietly, if it can't be reached. */
+    suspend fun refresh(p: Printer) {
+        val l = link ?: return
+        if (p.isPdf) return
+        val probe = runCatching { l.probe(p.address) }.getOrNull() ?: return
+        val i = printers.indexOfFirst { it.id == p.id }
+        if (i >= 0) printers[i] = printers[i].copy(name = probe.name, caps = probe.caps, ipp = probe.ipp)
+    }
 
     /** True while talking to a printer, so a second tap can't send the job twice. */
     var busy by mutableStateOf(false)
@@ fun App() {
             }
         }
 
+        // A printer saved by an older version is asked again what it can do, once per choice, so it offers what the printer does today.
+        LaunchedEffect(vm.printer?.id) { vm.printer?.let { vm.refresh(it) } }
+
         // What was added or chosen survives closing the app.
         LaunchedEffect(vm) {
             snapshotFlow { vm.saved() }
```

- [ ] **Step 4: Run the tests and see them pass**

Run: `./kotlin test -p jvm`
Expected:

```
[        74 tests successful      ]
[         0 tests failed          ]
```

- [ ] **Step 5: Commit**

```bash
git add -A -- \
  shared/src/App.kt \
  shared/test@jvm/ViewModelTest.kt
git commit -m "Ask a saved printer again what it can do

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 6: A job the printer drops is reported

After Print-Job succeeds the app said "Sent". A printer that then aborts the job (out of paper, jam, a document it can't read) looked fine. Now the app asks Get-Job-Attributes about once a second for up to 20 seconds and says what happened. A printer that reports no job state is believed.

**Files:**
- Modify: `shared/src@jvmAndAndroid/Ipp.kt`
- Test: `shared/test@jvm/IppTest.kt`

**Interfaces:**
- Consumes: jipp `JobState` (`pending`, `processing`, `processingStopped`, `pendingHeld`, `canceled`, `aborted`, `completed`), `Types.jobState`, `Types.jobStateReasons`, `HttpIpp.send`.
- Produces: `class IppLink(pollMs: Long = 1_000, waitMs: Long = 20_000)`; `internal fun reasonText(keyword: String): String` (a job-state-reasons keyword in words; `media-empty-error` → `it is out of paper`).

- [ ] **Step 1: Write the failing test**

The fake printer now takes a list of job states and plays them back one per question. One test covers: finished, dropped (aborted with `media-empty-error`), stuck (stopped with `media-jam-warning`) and still printing after the wait.

**Modify** `shared/test@jvm/IppTest.kt`

```diff
--- a/shared/test@jvm/IppTest.kt
+++ b/shared/test@jvm/IppTest.kt
@@ import com.hp.jipp.encoding.KeywordOrName
 import com.hp.jipp.encoding.Resolution
 import com.hp.jipp.encoding.ResolutionUnit
 import com.hp.jipp.encoding.Tag
+import com.hp.jipp.model.JobState
 import com.hp.jipp.model.Operation
 import com.hp.jipp.model.PrintQuality
 import com.hp.jipp.model.Status
@@ import kotlin.test.assertTrue
 private fun encode(p: IppPacket) = ByteArrayOutputStream().also { IppOutputStream(it).apply { write(p); flush() } }.toByteArray()
 
 /** An IPP printer on localhost, speaking real HTTP, that keeps whatever job it is sent. */
-private class FakeIppPrinter(private val formats: List<String> = listOf("image/pwg-raster", "image/jpeg")) : AutoCloseable {
+private class FakeIppPrinter(
+    private val formats: List<String> = listOf("image/pwg-raster", "image/jpeg"),
+    /** What the printer says about the job it just took, then each time it is asked: the last one repeats. */
+    private val states: List<Pair<JobState, List<String>>> = emptyList(),
+) : AutoCloseable {
+    var asked = 0
     var job: IppPacket? = null
     var body = ByteArray(0)
 
@@ private class FakeIppPrinter(private val formats: List<String> = listOf("image/p
                 Operation.printJob -> {
                     job = req
                     body = all.copyOfRange(packetLength, all.size)
-                    IppPacket(Status.successfulOk, req.requestId, groupOf(Tag.jobAttributes, Types.jobId.of(7)))
+                    val first = states.firstOrNull()
+                    IppPacket(
+                        Status.successfulOk, req.requestId,
+                        groupOf(Tag.jobAttributes, listOfNotNull(Types.jobId.of(7), first?.let { Types.jobState.of(it.first) }, first?.let { Types.jobStateReasons.of(it.second.ifEmpty { listOf("none") }) })),
+                    )
+                }
+                Operation.getJobAttributes -> {
+                    val (state, why) = states[minOf(++asked, states.lastIndex)]
+                    IppPacket(Status.successfulOk, req.requestId, groupOf(Tag.jobAttributes, Types.jobState.of(state), Types.jobStateReasons.of(why.ifEmpty { listOf("none") })))
                 }
                 else -> IppPacket(Status.serverErrorOperationNotSupported, req.requestId)
             }
@@ class IppTest {
         }
     }
 
+    private suspend fun send(fake: FakeIppPrinter, link: IppLink = IppLink(pollMs = 5, waitMs = 100)): String {
+        val probe = link.probe(fake.address)
+        val printer = Printer("t", probe.name, Transport.Wifi, fake.address, Protocol.Ipp, probe.caps, probe.ipp)
+        return link.print(printer, SampleDoc, PrintJobConfig(printerId = "t", color = false, dpi = 72))
+    }
+
+    @Test
+    fun `says so when the printer finishes the job, drops it, or is stuck on it`() = runBlocking {
+        val done = listOf(JobState.pending to emptyList<String>(), JobState.processing to emptyList(), JobState.completed to listOf("job-completed-successfully"))
+        FakeIppPrinter(states = done).use { assertEquals("Sent to Fake LaserJet as job #7", send(it)) }
+
+        val dropped = listOf(JobState.processing to emptyList<String>(), JobState.aborted to listOf("media-empty-error", "none"))
+        FakeIppPrinter(states = dropped).use { fake ->
+            val e = assertFailsWith<IllegalStateException> { send(fake) }
+            assertEquals("Fake LaserJet stopped the job: it is out of paper.", e.message)
+        }
+
+        val stuck = listOf(JobState.pending to emptyList<String>(), JobState.processingStopped to listOf("media-jam-warning"))
+        FakeIppPrinter(states = stuck).use { assertEquals("Sent to Fake LaserJet as job #7 — but it is waiting: paper is jammed.", send(it)) }
+
+        val slow = listOf(JobState.processing to emptyList<String>())
+        FakeIppPrinter(states = slow).use { assertEquals("Sent to Fake LaserJet as job #7 (still printing)", send(it)) }
+    }
+
     @Test
     fun `a landscape job is sent upright, because the paper is fed upright`() = runBlocking {
         FakeIppPrinter().use { fake ->
```

- [ ] **Step 2: Run it and see it fail**

Run: `./kotlin test -p jvm`
Expected:

```
    ╭─ ERROR: No parameter with name 'pollMs' found.
    │ → shared/test@jvm/IppTest.kt:195:76 (shared)
    ╭─ ERROR: No parameter with name 'waitMs' found.
    │ → shared/test@jvm/IppTest.kt:195:88 (shared)
```

- [ ] **Step 3: Implement**

**Modify** `shared/src@jvmAndAndroid/Ipp.kt`

```diff
--- a/shared/src@jvmAndAndroid/Ipp.kt
+++ b/shared/src@jvmAndAndroid/Ipp.kt
@@ import com.hp.jipp.encoding.IppOutputStream
 import com.hp.jipp.encoding.IppPacket
 import com.hp.jipp.encoding.KeywordOrName
 import com.hp.jipp.encoding.Tag
+import com.hp.jipp.model.JobState
 import com.hp.jipp.model.MediaCol
 import com.hp.jipp.model.MediaSizeSupported
 import com.hp.jipp.model.PrintQuality
@@ private fun mediaOf(printer: Printer, e: PrintJobConfig): Attribute<*>? {
     )
 }
 
-class IppLink : PrinterLink {
+/** What a job-state-reasons keyword means to a person: "media-empty-error" -> "it is out of paper". Unknown ones are shown as they are. */
+internal fun reasonText(keyword: String): String = when (keyword.removeSuffix("-error").removeSuffix("-warning").removeSuffix("-report")) {
+    "media-empty", "media-needed" -> "it is out of paper"
+    "media-jam" -> "paper is jammed"
+    "toner-empty", "marker-supply-empty" -> "it is out of toner or ink"
+    "toner-low", "marker-supply-low" -> "toner or ink is low"
+    "cover-open", "door-open", "interlock-open" -> "a cover is open"
+    "document-format-error", "document-unprintable", "document-format-not-supported" -> "it couldn't read what was sent"
+    "none" -> ""
+    else -> keyword
+}
+
+/** Reasons worth telling someone, in words, without the "none" every idle printer reports. */
+private fun reasons(keywords: List<String>) = keywords.map(::reasonText).filter { it.isNotEmpty() }.distinct().joinToString(", ")
+
+class IppLink(
+    /** How often to ask the printer about the job, and for how long, after sending it. */
+    private val pollMs: Long = 1_000,
+    private val waitMs: Long = 20_000,
+) : PrinterLink {
 
     /** Runs [block] off the main thread and turns network failures into something a person can act on. */
     private suspend fun <T> network(address: String, block: () -> T): T = withContext(Dispatchers.IO) {
@@ class IppLink : PrinterLink {
 
     override suspend fun discover(): List<Found> = discoverIpp()
 
+    /**
+     * Watches the job for a few seconds so a printer that takes the job and then drops it (wrong paper, a jam, data it can't read)
+     * is reported instead of "Sent". Returns text to add to the "Sent to" message; throws if the printer gave the job up.
+     * A printer that doesn't report a job state is believed.
+     */
+    private fun followJob(uri: URI, name: String, id: Int?, first: JobState?, firstReasons: List<String>): String {
+        var state = first ?: return ""
+        var why = firstReasons
+        val deadline = System.currentTimeMillis() + waitMs
+        while (state == JobState.pending || state == JobState.processing) {
+            if (id == null || System.currentTimeMillis() >= deadline) return " (still printing)"
+            Thread.sleep(pollMs)
+            val r = HttpIpp.send(uri, IppPacket.getJobAttributes(uri, id, Types.jobState, Types.jobStateReasons).build())
+            state = r.getValue(Tag.jobAttributes, Types.jobState) ?: return ""
+            why = r.getValues(Tag.jobAttributes, Types.jobStateReasons)
+        }
+        val detail = reasons(why)
+        return when (state) {
+            JobState.aborted, JobState.canceled -> throw IllegalStateException("$name stopped the job" + if (detail.isEmpty()) "." else ": $detail.")
+            JobState.processingStopped, JobState.pendingHeld -> " — but it is waiting" + if (detail.isEmpty()) "." else ": $detail."
+            else -> ""
+        }
+    }
+
     override suspend fun probe(address: String): Probe = network(address) {
         val uri = ippUri(address)
         val resp = HttpIpp.send(uri, IppPacket.getPrinterAttributes(uri).build())
@@ class IppLink : PrinterLink {
             )
         }
         check(resp.code < 0x100) { "${printer.name} refused the job (${resp.status})" }
-        "Sent to ${printer.name}" + (resp.getValue(Tag.jobAttributes, Types.jobId)?.let { " as job #$it" } ?: "")
+        val id = resp.getValue(Tag.jobAttributes, Types.jobId)
+        val sent = "Sent to ${printer.name}" + (id?.let { " as job #$it" } ?: "")
+        sent + followJob(uri, printer.name, id, resp.getValue(Tag.jobAttributes, Types.jobState), resp.getValues(Tag.jobAttributes, Types.jobStateReasons))
     }
 }
```

- [ ] **Step 4: Run the tests and see them pass**

Run: `./kotlin test -p jvm`
Expected:

```
[        75 tests successful      ]
[         0 tests failed          ]
```

- [ ] **Step 5: Commit**

```bash
git add -A -- \
  shared/src@jvmAndAndroid/Ipp.kt \
  shared/test@jvm/IppTest.kt
git commit -m "Report a job the printer drops

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 7: The system print dialog, on Android and desktop

Some printers can't be reached by the app's own IPP client: USB printers, vendor drivers, printers that only speak IPPS or Apple Raster. The operating system already knows every one of them. A new printer entry, "System print dialog", renders the job to a PDF with the app's layout and hands it to the OS dialog. It sits before "Save as PDF", is never stored, can't be removed, and (like Save as PDF) takes every layout setting but not copies or sides, which the dialog asks for. iOS gets a stub that reports no dialog (Task 9 fills it). On a platform without a way to reach printers by address (iOS) the "+" on the Printers screen is hidden.

**Files:**
- Create: `shared/src/SystemPrint.kt`
- Create: `shared/src@android/SystemPrint.android.kt`
- Create: `shared/src@ios/SystemPrint.ios.kt`
- Create: `shared/src@jvm/SystemPrint.jvm.kt`
- Modify: `androidApp/src/MainActivity.kt`
- Modify: `shared/src/App.kt`
- Modify: `shared/src/Compat.kt`
- Modify: `shared/src/Export.kt`
- Modify: `shared/src/Model.kt`
- Modify: `shared/src/Screens.kt`
- Modify: `shared/src/Settings.kt`
- Test: `shared/test/Fixtures.kt`
- Test: `shared/test/PrintLogicTest.kt`
- Test: `shared/test@jvm/ExportTest.kt`
- Test: `shared/test@jvm/OpenTest.kt`
- Test: `shared/test@jvm/ViewModelTest.kt`

**Interfaces:**
- Consumes: Task 5's `PrintViewModel(saved, link)`; `Job` (`job.cfg`, `job.doc.name`, `pageSizeMm(job.cfg)`); `renderPdf(job, dpi): ByteArray?`.
- Produces:
  - `fun interface SystemPrint { suspend fun print(job: Job, pdf: ByteArray): String }` and `expect fun platformSystemPrint(): SystemPrint?`.
  - `Protocol.System`, `PrinterCapabilities.dialog: Boolean`, `val PrinterCapabilities.local` (file or dialog), `val Printer.builtIn` (Save as PDF or the dialog), `val SystemCaps`, `val SystemPrinter`.
  - `PrintViewModel(saved, link, system: SystemPrint? = platformSystemPrint())`, `val PrintViewModel.canAddPrinters: Boolean`.
  - Android: `var printManager: PrintManager?`, set by `MainActivity` while it is alive.
  - Tests: `fun testViewModel(saved: Saved? = null): PrintViewModel` (no printer link, no dialog) in `shared/test/Fixtures.kt`.

- [ ] **Step 1: Write the failing tests**

Two new tests: the dialog is listed first, before Save as PDF, and is never stored; printing to it hands over this document as a PDF and doesn't use the copies setting. Existing tests move to `testViewModel()`, because on the desktop a plain `PrintViewModel(...)` would now list the dialog and use the real IPP link.

**Modify** `shared/test/Fixtures.kt`

```diff
--- a/shared/test/Fixtures.kt
+++ b/shared/test/Fixtures.kt
@@ val DemoPrinters = listOf(
         ),
     ),
 )
+
+/** A view model that knows no way to reach a printer or open a print dialog, so a test sees only the built-in Save as PDF and what it adds itself. */
+fun testViewModel(saved: Saved? = null) = PrintViewModel(saved, link = null, system = null)
```

**Modify** `shared/test/PrintLogicTest.kt`

```diff
--- a/shared/test/PrintLogicTest.kt
+++ b/shared/test/PrintLogicTest.kt
@@ class PrintLogicTest {
 
     @Test
     fun `back returns to the screen you came from and home clears the stack`() {
-        val vm = PrintViewModel(saved = null)
+        val vm = testViewModel()
         assertEquals(Dest.Home, vm.dest)
         vm.go(Dest.Preview)
         vm.go(Dest.Preview) // same screen again must not stack up
@@ class PrintLogicTest {
     fun `saved printers and profiles and settings come back but the page range doesn't`() {
         val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
         val mine = Profile("Mine", PrintJobConfig(color = false))
-        val vm = PrintViewModel(Saved(listOf(added), listOf(mine), PrintJobConfig(printerId = "10.0.0.5", pagesPerSheet = 9, pageRange = "2-3")))
+        val vm = testViewModel(Saved(listOf(added), listOf(mine), PrintJobConfig(printerId = "10.0.0.5", pagesPerSheet = 9, pageRange = "2-3")))
         assertEquals(listOf("10.0.0.5", "pdf"), vm.printers.take(2).map { it.id }) // yours first, then Save as PDF
         assertEquals(2, vm.printers.size)
         assertEquals(listOf(added), vm.saved().printers) // the built-in destinations are never stored
@@ class PrintLogicTest {
 
     @Test
     fun `a saved choice of a printer that no longer exists falls back to one that does`() {
-        val vm = PrintViewModel(Saved(config = PrintJobConfig(printerId = "gone")))
+        val vm = testViewModel(Saved(config = PrintJobConfig(printerId = "gone")))
         assertEquals(PdfPrinter.id, vm.config.printerId)
     }
 
     @Test
     fun `Save as PDF is selected at first and takes every setting except duplex and copies`() {
-        val vm = PrintViewModel(saved = null)
+        val vm = testViewModel()
         assertEquals(PdfPrinter, vm.printer)
 
         val cfg = PrintJobConfig(duplex = true, copies = 3, pagesPerSheet = 6, gapMm = 8f, marginMode = MarginMode.None, paper = Papers.Roll58, dpi = 600)
@@ class PrintLogicTest {
     fun `a profile moves you to its printer only while that printer exists`() {
         val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
         val draft = Profile("Draft", PrintJobConfig(printerId = "10.0.0.5", color = false))
-        val vm = PrintViewModel(Saved(listOf(added), listOf(draft)))
+        val vm = testViewModel(Saved(listOf(added), listOf(draft)))
         vm.config = vm.config.copy(printerId = PdfPrinter.id, pageRange = "2")
         val applied = vm.settingsOf(draft)
         assertEquals("10.0.0.5", applied.printerId) // its printer is there, so it switches
@@ class PrintLogicTest {
     @Test
     fun `a printer you added can be removed but the built-in ones can't`() {
         val added = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
-        val vm = PrintViewModel(Saved(listOf(added), config = PrintJobConfig(printerId = "10.0.0.5")))
+        val vm = testViewModel(Saved(listOf(added), config = PrintJobConfig(printerId = "10.0.0.5")))
         vm.removePrinter(PdfPrinter)
         assertEquals(2, vm.printers.size) // Save as PDF stays
 
```

**Modify** `shared/test@jvm/ExportTest.kt`

```diff
--- a/shared/test@jvm/ExportTest.kt
+++ b/shared/test@jvm/ExportTest.kt
@@ import kotlin.test.assertTrue
 class ExportTest {
     @Test
     fun `the PDF follows the settings chosen while Save as PDF is selected`() = runBlocking {
-        val vm = PrintViewModel(saved = null)
+        val vm = testViewModel()
         assertEquals(PdfPrinter, vm.printer)
         assertFailsWith<IllegalStateException> { vm.exportPdf() } // nothing open yet
         vm.open(List(4) { Picked("p$it.png", png(40, 40)) })
@@ class ExportTest {
 
     @Test
     fun `the page range limits the PDF, and a PDF is exported rather than printed`() = runBlocking {
-        val vm = PrintViewModel(saved = null)
+        val vm = PrintViewModel(saved = null, system = null) // with the real IPP link, which says what it can't do
         vm.open(List(4) { Picked("p$it.png", png(40, 40)) })
         vm.config = vm.config.copy(pageRange = "2-3", dpi = 150)
         val pdf = openPdf(vm.exportPdf())
```

**Modify** `shared/test@jvm/OpenTest.kt`

```diff
--- a/shared/test@jvm/OpenTest.kt
+++ b/shared/test@jvm/OpenTest.kt
@@ class OpenTest {
 
     @Test
     fun `adding files puts their pages after the current ones, but a first add just opens them`() = runBlocking {
-        val vm = PrintViewModel(null)
+        val vm = testViewModel()
         vm.open(listOf(Picked("a.png", png(10, 10))), append = true)
         assertEquals("a", vm.doc!!.name) // nothing was open, so it simply opens
         assertEquals(1, vm.doc!!.count)
```

**Modify** `shared/test@jvm/ViewModelTest.kt`

```diff
--- a/shared/test@jvm/ViewModelTest.kt
+++ b/shared/test@jvm/ViewModelTest.kt
@@ package com.fankrits.mateprint
 import kotlinx.coroutines.runBlocking
 import kotlin.test.Test
 import kotlin.test.assertEquals
+import kotlin.test.assertFalse
 import kotlin.test.assertTrue
 
 private class FakeLink(var answer: Probe? = null) : PrinterLink {
@@ private class FakeLink(var answer: Probe? = null) : PrinterLink {
 class ViewModelTest {
     private val office = DemoPrinters.first { it.id == "office" }.caps
 
+    @Test
+    fun `the print dialog is listed before Save as PDF where the device has one, and never stored`() {
+        val withDialog = PrintViewModel(saved = null, link = null, system = SystemPrint { _, _ -> "ok" })
+        assertEquals(listOf("system", "pdf"), withDialog.printers.map { it.id })
+        assertEquals(emptyList(), withDialog.saved().printers)
+        assertFalse(withDialog.canAddPrinters) // no way to reach a printer by address here
+        assertEquals(listOf("pdf"), PrintViewModel(saved = null, link = null, system = null).printers.map { it.id })
+    }
+
+    @Test
+    fun `printing to the print dialog hands it this document as a PDF`() = runBlocking {
+        var name = ""
+        var pdf = ByteArray(0)
+        val vm = PrintViewModel(saved = null, link = null, system = SystemPrint { job, b -> name = job.doc.name; pdf = b; "Cancelled" })
+        vm.open(listOf(Picked("holiday.png", png(8, 8))))
+        vm.config = vm.config.copy(printerId = "system", copies = 3)
+        assertEquals("Cancelled", vm.print())
+        assertEquals("holiday", name)
+        assertEquals("%PDF-", pdf.decodeToString(0, 5))
+        assertFalse(vm.busy)
+        assertEquals(1, vm.job!!.cfg.copies) // copies are the dialog's to ask
+    }
+
     @Test
     fun `asking a printer again updates what it can do, and an unreachable one keeps what it had`() = runBlocking {
         val old = Printer("10.0.0.5", "Brother", Transport.Wifi, "10.0.0.5", Protocol.Ipp, office)
         val newer = office.copy(maxCopies = 7, trays = listOf("tray-1"))
         val link = FakeLink(Probe("Brother DCP", newer, null))
-        val vm = PrintViewModel(Saved(listOf(old)), link)
+        val vm = PrintViewModel(Saved(listOf(old)), link, null)
         vm.refresh(old)
         assertEquals(7, vm.printers.first { it.id == "10.0.0.5" }.caps.maxCopies)
         assertEquals("Brother DCP", vm.printers.first { it.id == "10.0.0.5" }.name)
```

- [ ] **Step 2: Run them and see them fail**

Run: `./kotlin test -p jvm`
Expected: 14 compile errors (`ERROR: Kotlin compilation failed with 14 errors (see above)`), the first of them:

```
    ╭─ ERROR: No parameter with name 'system' found.
    │ → shared/test/Fixtures.kt:60:78 (shared)
...
    ╭─ ERROR: Unresolved reference 'SystemPrint'.
    │ → shared/test@jvm/ViewModelTest.kt:20:77 (shared)
```

- [ ] **Step 3: Implement**

The dialog printer, the seam, the three platform `actual`s (iOS a stub for now), routing in `PrintViewModel.print()`, the UI changes, and `MainActivity` handing its `PrintManager` over.

**Modify** `androidApp/src/MainActivity.kt`

```diff
--- a/androidApp/src/MainActivity.kt
+++ b/androidApp/src/MainActivity.kt
@@ import android.net.Uri
 import android.net.wifi.WifiManager
 import android.os.Build
 import android.os.Bundle
+import android.print.PrintManager
 import android.provider.OpenableColumns
 import androidx.activity.ComponentActivity
 import androidx.activity.compose.setContent
@@ class MainActivity : ComponentActivity() {
             val lock = wifi.createMulticastLock("mateprint-discovery").apply { acquire() }
             AutoCloseable { lock.release() }
         }
+        printManager = getSystemService(PRINT_SERVICE) as PrintManager
         if (savedInstanceState == null) open(intent) // a recreated activity must not reopen what was already handed over
         setContent {
             App()
         }
     }
 
+    override fun onDestroy() {
+        printManager = null // it belongs to this activity
+        super.onDestroy()
+    }
+
     override fun onNewIntent(intent: Intent) {
         super.onNewIntent(intent)
         open(intent)
```

**Modify** `shared/src/App.kt`

```diff
--- a/shared/src/App.kt
+++ b/shared/src/App.kt
@@ fun MIcon(res: DrawableResource, description: String? = null, modifier: Modifier
 class PrintViewModel(
     saved: Saved? = Store.load(),
     private val link: PrinterLink? = platformPrinterLink(),
+    private val system: SystemPrint? = platformSystemPrint(),
 ) : ViewModel() {
     var config by mutableStateOf(PrintJobConfig(printerId = PdfPrinter.id)) // the one destination that works with nothing set up
 
     val profiles = mutableStateListOf<Profile>()
 
-    /** Printers you added come first, then Save as PDF. */
-    val printers = mutableStateListOf(PdfPrinter)
+    /** Printers you added come first, then the system print dialog (where there is one), then Save as PDF. */
+    val printers = mutableStateListOf(*listOfNotNull(SystemPrinter.takeIf { system != null }, PdfPrinter).toTypedArray())
     val printer: Printer? get() = printers.find { it.id == config.printerId }
 
     /** What gets printed; null until a file is opened. */
@@ class PrintViewModel(
             it.config?.let { c -> config = c.copy(pageRange = "") } // no document is open yet; a range typed last time was for another one
         }
         // A printer that was removed (or a settings file from another version) must not leave nothing selected.
-        if (printers.none { it.id == config.printerId }) config = config.copy(printerId = printers.first().id)
+        if (printers.none { it.id == config.printerId }) config = config.copy(printerId = PdfPrinter.id)
     }
 
     private fun show(next: Doc) {
@@ class PrintViewModel(
     fun deselectProfile() { config = PrintJobConfig(printerId = config.printerId, pageRange = config.pageRange) }
 
     /** What should survive closing the app: the printers you added (not the built-in ones), your profiles and the current settings. */
-    fun saved() = Saved(printers.filter { !it.isPdf }, profiles.toList(), config)
+    fun saved() = Saved(printers.filter { !it.builtIn }, profiles.toList(), config)
 
     /** Forgets a printer you added. Save as PDF stays; if it was selected, Save as PDF takes over. */
     fun removePrinter(p: Printer) {
-        if (p.isPdf) return
+        if (p.builtIn) return
         printers.remove(p)
         if (config.printerId == p.id) config = config.copy(printerId = PdfPrinter.id)
     }
@@ class PrintViewModel(
         val job = planJob(config, PdfCaps, checkNotNull(doc) { "Open a file first." }) // the same plan the preview shows while Save as PDF is selected
         busy = true
         try {
-            return withContext(Dispatchers.Default) { renderPdf(job, job.cfg.dpi) } ?: error("Saving PDFs isn't available on this platform yet.")
+            return pdf(job)
         } finally {
             busy = false
         }
     }
 
+    private suspend fun pdf(job: Job): ByteArray =
+        withContext(Dispatchers.Default) { renderPdf(job, job.cfg.dpi) } ?: error("Saving PDFs isn't available on this platform yet.")
+
     /** Asks the printer again what it can do, so one added by an older version gets the newer settings. Keeps what it had, quietly, if it can't be reached. */
     suspend fun refresh(p: Printer) {
         val l = link ?: return
-        if (p.isPdf) return
+        if (p.builtIn) return
         val probe = runCatching { l.probe(p.address) }.getOrNull() ?: return
         val i = printers.indexOfFirst { it.id == p.id }
         if (i >= 0) printers[i] = printers[i].copy(name = probe.name, caps = probe.caps, ipp = probe.ipp)
     }
 
+    /** Whether this platform can talk to printers by address: where it can't, the + on the Printers screen has nothing to offer. */
+    val canAddPrinters get() = link != null
+
     /** True while talking to a printer, so a second tap can't send the job twice. */
     var busy by mutableStateOf(false)
         private set
@@ class PrintViewModel(
     /** Sends the current job to the selected printer. Returns what to tell the user; throws a readable error. */
     suspend fun print(): String {
         val p = checkNotNull(printer) { "Pick a printer first." }
-        val l = checkNotNull(link) { "Printing isn't available on this platform yet." }
         val d = checkNotNull(doc) { "Open a file first." }
         check(!busy) { "Wait for the current job to finish." }
         busy = true
         try {
-            return l.print(p, d, config)
+            if (p.protocol == Protocol.System) {
+                val job = planJob(config, p.caps, d)
+                return checkNotNull(system) { "This device has no print dialog to open." }.print(job, pdf(job))
+            }
+            return checkNotNull(link) { "Printing isn't available on this platform yet." }.print(p, d, config)
         } finally {
             busy = false
         }
@@ fun App() {
                         },
                         actions = {
                             when {
-                                dest == Dest.Printers -> IconButton({ adding = true }) { MIcon(Res.drawable.ic_add, "Add printer") }
+                                dest == Dest.Printers && vm.canAddPrinters -> IconButton({ adding = true }) { MIcon(Res.drawable.ic_add, "Add printer") }
                                 dest == Dest.Preview -> Box {
                                     var menu by remember { mutableStateOf(false) }
                                     IconButton({ menu = true }) { MIcon(Res.drawable.ic_add, "Add more files") }
```

**Modify** `shared/src/Compat.kt`

```diff
--- a/shared/src/Compat.kt
+++ b/shared/src/Compat.kt
@@ fun featureRows(c: PrinterCapabilities): List<FeatureRow> = buildList {
     fun hw(name: String, on: Boolean, yes: String, no: String) =
         add(FeatureRow(name, if (on) Support.Native else Support.Unsupported, if (on) yes else no))
     hw("Color", c.color, "Full-color output", "Converted to black & white")
-    if (!c.file) hw("Duplex", c.duplex, "Two-sided printing", "Prints single-sided")
+    if (!c.local) hw("Duplex", c.duplex, "Two-sided printing", "Prints single-sided")
     hw("Borderless", c.borderless, "Edge-to-edge output", "Default margins apply")
     hw("Custom media size", c.customMedia, "Any size within printer limits", "Listed sizes only")
     add(FeatureRow("Resolution", Support.Native, c.dpi.joinToString(" / ") + " dpi"))
```

**Modify** `shared/src/Export.kt`

```diff
--- a/shared/src/Export.kt
+++ b/shared/src/Export.kt
@@ package com.fankrits.mateprint
 /** What the built-in "Save as PDF" destination can do: everything the app can lay out, so no setting is held back. */
 val PdfCaps = PrinterCapabilities(
     thermal = false, color = true, duplex = false, borderless = true, customMedia = true,
-    paper = Papers.all, dpi = listOf(150, 300), file = true,
+    paper = Papers.all, dpi = listOf(150, 300), file = true, maxCopies = 1,
 )
 
+/** The device's print dialog gets a finished PDF, so like a file it takes every layout setting; copies and sides are the dialog's. */
+val SystemCaps = PdfCaps.copy(file = false, dialog = true)
+
+/** Listed wherever the platform has a dialog (see [platformSystemPrint]): the way to any printer the device itself knows. */
+val SystemPrinter = Printer("system", "System print dialog", Transport.File, "Choose the printer in your device's print dialog", Protocol.System, SystemCaps)
+
 /** "Save as PDF" is a printer like any other (pick it, set it up, watch the preview) whose button says Export. Always listed, never stored. */
 val PdfPrinter = Printer("pdf", "Save as PDF", Transport.File, "Saves a PDF file", Protocol.Pdf, PdfCaps)
 
```

**Modify** `shared/src/Model.kt`

```diff
--- a/shared/src/Model.kt
+++ b/shared/src/Model.kt
@@ enum class Transport(val label: String) { Wifi("Wi-Fi / LAN"), Usb("USB OTG"), B
 
 @Serializable
 enum class Protocol(val label: String) {
-    Ipp("IPP / PWG-Raster"), JetDirect("JetDirect raw"), EscPos("ESC/POS"), Tspl("TSPL"), Pdf("PDF file")
+    Ipp("IPP / PWG-Raster"), JetDirect("JetDirect raw"), EscPos("ESC/POS"), Tspl("TSPL"), Pdf("PDF file"), System("System print dialog")
 }
 
 @Serializable
@@ data class PrinterCapabilities(
     val dpi: List<Int>,
     /** Writes a file instead of printing on paper, so duplex and copies mean nothing. */
     val file: Boolean = false,
+    /** The device's own print dialog takes it from here, and asks for copies and sides itself. */
+    val dialog: Boolean = false,
     // Everything below is what only a real printer reports; the defaults are what older saved printers get.
     /** [duplex] means either edge; these say which. */
     val longEdge: Boolean = true,
@@ data class PrinterCapabilities(
     /** Can sort several copies of a multi-page job (1 2 3, 1 2 3) rather than stack them (1 1, 2 2, 3 3). */
     val collate: Boolean = false,
 ) {
+    /** Copies and sides are not the app's to set: a file has neither, and the print dialog asks. */
+    val local get() = file || dialog
+
     /** A size the printer can print on: one it lists, or one inside its custom range. */
     fun offers(p: PaperSize) = p in paper || (customMedia && (customRange?.contains(p) ?: true))
 }
@@ data class Printer(
     val ipp: IppExtras? = null,
 ) {
     val isPdf get() = protocol == Protocol.Pdf
+
+    /** Save as PDF and the system print dialog are always listed, never stored, never removed. */
+    val builtIn get() = protocol == Protocol.Pdf || protocol == Protocol.System
 }
 
 @Serializable
```

**Modify** `shared/src/Screens.kt`

```diff
--- a/shared/src/Screens.kt
+++ b/shared/src/Screens.kt
@@ private fun PrinterCard(p: Printer, selected: Boolean, onSelect: () -> Unit, onI
                     Text(p.name, style = MaterialTheme.typography.titleMedium)
                     if (selected) MIcon(Res.drawable.ic_check_circle, "Selected", Modifier.size(18.dp))
                 }
-                Text(if (p.isPdf) p.address else "${p.transport.label} · ${p.address}", style = MaterialTheme.typography.bodyMedium)
-                if (!p.isPdf) Text("${p.protocol.label} · ${if (p.caps.thermal) "Thermal" else "Page printer"}", style = MaterialTheme.typography.bodySmall)
+                Text(if (p.builtIn) p.address else "${p.transport.label} · ${p.address}", style = MaterialTheme.typography.bodyMedium)
+                if (!p.builtIn) Text("${p.protocol.label} · ${if (p.caps.thermal) "Thermal" else "Page printer"}", style = MaterialTheme.typography.bodySmall)
             }
             TextButton(onClick = onInspect) { Text("Details") }
         }
@@ fun InspectorSheet(p: Printer, onRemove: () -> Unit, onDismiss: () -> Unit) {
                 Detail("Output", "One PDF page per sheet, saved where you choose")
                 // The honest limit of laying pages out ourselves: everything is drawn as a picture.
                 Detail("Text", "Pages are saved as pictures, so text in the PDF can't be selected or searched")
+            } else if (p.protocol == Protocol.System) {
+                Detail("Output", "The finished pages go to your device's own print dialog, which lists every printer it knows")
+                Detail("Set there", "Printer, copies, sides, and the paper in the tray")
             } else {
                 Detail("Connection", p.transport.label)
                 Detail("Address", p.address)
                 Detail("Language", p.protocol.label)
                 Detail("Type", if (p.caps.thermal) "Thermal (1-bit head)" else "Page printer")
             }
-            // Save as PDF is built in; only a printer you added can go.
-            if (!p.isPdf) {
+            // Save as PDF and the print dialog are built in; only a printer you added can go.
+            if (!p.builtIn) {
                 TextButton(onClick = onRemove, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove this printer") }
             }
             HorizontalDivider(Modifier.padding(vertical = 8.dp))
```

**Modify** `shared/src/Settings.kt`

```diff
--- a/shared/src/Settings.kt
+++ b/shared/src/Settings.kt
@@ fun SettingsPanel(vm: PrintViewModel, modifier: Modifier = Modifier) {
     val printer = vm.printer
     val caps = printer?.caps
     val eff = cfg.effectiveFor(caps)
-    val file = caps?.file == true // Save as PDF: no duplex unit, no copies
+    val local = caps?.local == true // Save as PDF and the print dialog: copies and sides are not ours to set
     fun edit(f: PrintJobConfig.() -> PrintJobConfig) { vm.config = vm.config.f() }
     // Options this printer can't do are not offered at all, so there is nothing to warn about.
-    val canDuplex = !file && caps?.duplex != false
+    val canDuplex = !local && caps?.duplex != false
     val canBorderless = caps?.borderless != false
     val canColor = caps?.color != false
     // A saved profile or an earlier printer may have left an unsupported value in; snap it to what this printer does.
@@ fun SettingsPanel(vm: PrintViewModel, modifier: Modifier = Modifier) {
         HorizontalDivider()
 
         Heading("Layout")
-        if (!file) Row(verticalAlignment = Alignment.CenterVertically) {
+        if (!local) Row(verticalAlignment = Alignment.CenterVertically) {
             Text("Copies", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
             FilledTonalIconButton(onClick = { edit { copy(copies = copies - 1) } }, enabled = cfg.copies > 1) { MIcon(Res.drawable.ic_remove, "Fewer copies") }
             Text("${cfg.copies}", Modifier.widthIn(min = 44.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
             FilledTonalIconButton(onClick = { edit { copy(copies = copies + 1) } }, enabled = cfg.copies < (caps?.maxCopies ?: 99)) { MIcon(Res.drawable.ic_add, "More copies") }
         }
-        if (!file && caps?.collate == true && cfg.copies > 1) SwitchRow("Collate copies", cfg.collate) { edit { copy(collate = it) } }
+        if (!local && caps?.collate == true && cfg.copies > 1) SwitchRow("Collate copies", cfg.collate) { edit { copy(collate = it) } }
         PagesPerSheet(cfg.pagesPerSheet) { edit { copy(pagesPerSheet = it) } }
         if (cfg.pagesPerSheet > 1) {
             LabeledSlider("Spacing", cfg.gapMm, 0f..20f, "${cfg.gapMm.roundToInt()} mm") { edit { copy(gapMm = it.roundToInt().toFloat()) } }
```

**Create** `shared/src/SystemPrint.kt`

```kotlin
package com.fankrits.mateprint

/** The device's own print dialog, handed a finished PDF. It finds printers the app can't (USB, vendor drivers, AirPrint). */
fun interface SystemPrint {
    /** Shows the dialog for [job], whose sheets are [pdf], and waits. Returns what to tell the person ("Cancelled" included); throws a readable error if it couldn't be shown. */
    suspend fun print(job: Job, pdf: ByteArray): String
}

/** Null where this platform has no dialog to drive. */
expect fun platformSystemPrint(): SystemPrint?
```

**Create** `shared/src@android/SystemPrint.android.kt`

```kotlin
package com.fankrits.mateprint

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/** MainActivity sets this while it is on screen: the system print dialog needs an activity to appear over. */
var printManager: PrintManager? = null

actual fun platformSystemPrint(): SystemPrint? = SystemPrint { job, pdf ->
    withContext(Dispatchers.Main) {
        val manager = checkNotNull(printManager) { "The print service isn't ready. Bring MatePrint to the front and try again." }
        // Ask for the paper the pages are laid out on; the person can still change it in the dialog.
        val (w, h) = pageSizeMm(job.cfg)
        fun mils(mm: Float) = (mm / 25.4f * 1000).roundToInt()
        val upright = PrintAttributes.MediaSize("mateprint", "MatePrint", mils(minOf(w, h)), mils(maxOf(w, h)))
        val attributes = PrintAttributes.Builder().setMediaSize(if (w > h) upright.asLandscape() else upright).build()
        manager.print(job.doc.name, PdfAdapter(job.doc.name, pdf), attributes)
    }
    "Choose a printer in the print dialog" // the person finishes in Android's own screen, so there is nothing more to wait for here
}

private class PdfAdapter(private val name: String, private val pdf: ByteArray) : PrintDocumentAdapter() {
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, signal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
        if (signal?.isCanceled == true) return callback.onLayoutCancelled()
        callback.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
    }

    override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, signal: CancellationSignal?, callback: WriteResultCallback) {
        try {
            FileOutputStream(destination.fileDescriptor).use { it.write(pdf) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message)
        }
    }
}
```

**Create** `shared/src@ios/SystemPrint.ios.kt`

```kotlin
package com.fankrits.mateprint

// iOS gets its print dialog (AirPrint) in the iOS task; until then it has none, and the printer list shows only Save as PDF.
actual fun platformSystemPrint(): SystemPrint? = null
```

**Create** `shared/src@jvm/SystemPrint.jvm.kt`

```kotlin
package com.fankrits.mateprint

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.pdfbox.Loader
import org.apache.pdfbox.printing.PDFPageable
import java.awt.print.PrinterJob

actual fun platformSystemPrint(): SystemPrint? = SystemPrint { job, pdf -> withContext(Dispatchers.IO) { printWithDialog(job.doc.name, pdf) } }

/** The operating system's own dialog (it lists every printer installed on this computer), then the PDF's pages as they are. */
internal fun printWithDialog(name: String, pdf: ByteArray, job: PrinterJob = PrinterJob.getPrinterJob()): String =
    Loader.loadPDF(pdf).use { doc ->
        job.jobName = name
        job.setPageable(PDFPageable(doc))
        if (!job.printDialog()) "Cancelled" else { job.print(); "Sent to ${job.printService?.name ?: "the printer"}" }
    }
```

- [ ] **Step 4: Run the tests and see them pass**

Run: `./kotlin test -p jvm`
Expected:

```
[        77 tests successful      ]
[         0 tests failed          ]
```

- [ ] **Step 5: Check every platform**

Run: `scripts/check.sh`
Expected (last line): `All platforms OK`. The Android build and the iOS compile are the new coverage: the Android actual and the iOS stub both have to compile.

- [ ] **Step 6: Commit**

```bash
git add -A -- \
  androidApp/src/MainActivity.kt \
  shared/src/App.kt \
  shared/src/Compat.kt \
  shared/src/Export.kt \
  shared/src/Model.kt \
  shared/src/Screens.kt \
  shared/src/Settings.kt \
  shared/src/SystemPrint.kt \
  shared/src@android/SystemPrint.android.kt \
  shared/src@ios/SystemPrint.ios.kt \
  shared/src@jvm/SystemPrint.jvm.kt \
  shared/test/Fixtures.kt \
  shared/test/PrintLogicTest.kt \
  shared/test@jvm/ExportTest.kt \
  shared/test@jvm/OpenTest.kt \
  shared/test@jvm/ViewModelTest.kt
git commit -m "Add the system print dialog as a printer on Android and desktop

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 7: Look at it on the desktop (Hot Reload MCP)**

With the app running in hot-reload mode: open Printers; "System print dialog" is listed above "Save as PDF" and the "+" is still there. Open a photo, choose the dialog printer: Copies and the duplex switch are gone from Settings and the button says Print. Press Print: the operating system's print dialog opens. Press Cancel: the app says `Cancelled` and nothing is printed.

- [ ] **Step 8: Look at it on Android**

`./kotlin run -m androidApp` on an emulator. Choose the dialog printer and press Print: Android's print screen opens, with the paper size already set to the job's. Pick "Save as PDF" inside Android's screen: no paper is used. Rotate the phone with the dialog open: the app doesn't restart (the manifest already handles configuration changes).

---

### Task 8: iOS opens PDFs, decodes photos, writes PDFs

Every iOS `actual` is a stub today: opening a PDF throws "isn't available on iOS yet", Save as PDF returns nothing, a photo is decoded at full size, and bitmaps go through the slow portable path. Replace them with the platform's own libraries: Core Graphics reads PDFs, ImageIO decodes photos (HEIC included, shrunk while decoding, turned upright by its tag), UIKit writes PDFs, Skia draws bitmaps the way desktop does. `clampDpi` and `PT_TO_MM`, which JVM and Android each carried a copy of, move to common code, and `renderPdf` becomes one common function.

**Files:**
- Create: `shared/src@ios/Apple.ios.kt`
- Modify: `shared/src/Export.kt`
- Modify: `shared/src/Pdf.kt`
- Modify: `shared/src/PdfRead.kt`
- Modify: `shared/src@android/PdfRead.android.kt`
- Modify: `shared/src@ios/Bitmaps.ios.kt`
- Modify: `shared/src@ios/Decode.ios.kt`
- Modify: `shared/src@ios/Pdf.ios.kt`
- Modify: `shared/src@ios/PdfRead.ios.kt`
- Modify: `shared/src@jvm/PdfRead.jvm.kt`
- Delete: `shared/src@ios/Export.ios.kt`
- Delete: `shared/src@jvmAndAndroid/Export.jvmAndAndroid.kt`
- Test: `shared/test@ios/IosDecodeTest.kt` (new)
- Test: `shared/test@ios/IosPdfTest.kt` (new)

**Interfaces:**
- Consumes: `RowSource` (`width`, `height`, `dpi`, `fill(y0, rows, gray, out)`), `PdfFile` (`sizes`, `render(index, dpi)`, `close()`), `Decoded(width, height, argb, originalWidth, originalHeight)`, `PageInfo`, `PageImage`.
- Produces: `fun ByteArray.toNSData(): NSData`, `fun NSData.toByteArray(): ByteArray` (iOS); iOS `actual`s for `openPdf`, `decodeShrunk`, `exifOrientation`, `writePdf`, `jpegOf`, `IntArray.toImageBitmap`; common `internal fun clampDpi(widthMm: Float, heightMm: Float, dpi: Int): Float`, `internal const val PT_TO_MM`, and `fun renderPdf(job: Job, dpi: Int): ByteArray?` (no longer `expect`).

- [ ] **Step 1: Write the iOS tests**

A PDF written by `writePdf` reads back with the same page count and size; a non-PDF is refused with a message; a PNG decodes shrunk to the size asked and remembers its real size; non-image bytes give `null`. These can't be seen failing here, because the stubs they run against compile fine and there is no simulator to run them (Task 11 runs them).

**Create** `shared/test@ios/IosDecodeTest.kt`

```kotlin
package com.fankrits.mateprint

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class IosDecodeTest {
    // A 64 x 32 PNG, flat red.
    private val png = Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAEAAAAAgCAIAAAAt/+nTAAAAN0lEQVR42u3PQQkAAAgEsEty/aMYyww+hcEKLNO+FgEBAQEBAQEBAQEBAQEBAQEBAQEBAQGBqwUm4yB5hDddlQAAAABJRU5ErkJggg==")

    @Test
    fun `a photo is decoded no bigger than asked and remembers its real size`() {
        val d = assertNotNull(decodeShrunk(png, 16))
        assertEquals(16 to 8, d.width to d.height)
        assertEquals(64 to 32, d.originalWidth to d.originalHeight)
        assertEquals(0xFF, d.argb[0] ushr 24) // opaque
        assertEquals(true, (d.argb[0] shr 16 and 0xFF) > 150) // and red
    }

    @Test
    fun `bytes that are not an image give nothing instead of crashing`() {
        assertNull(decodeShrunk("nope".encodeToByteArray(), 16))
    }
}
```

**Create** `shared/test@ios/IosPdfTest.kt`

```kotlin
package com.fankrits.mateprint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class IosPdfTest {
    /** A flat grey sheet: what is checked is the file, not the picture. */
    private class Grey(override val width: Int, override val height: Int, override val dpi: Int) : RowSource {
        override fun fill(y0: Int, rows: Int, gray: Boolean, out: ByteArray) = out.fill(0x80.toByte(), 0, rows * width * if (gray) 1 else 3)
    }

    @Test
    fun `a PDF written here reads back with the same pages and sizes`() {
        val bytes = assertNotNull(writePdf(2, "Test", true) { Grey(595, 842, 72) }) // A4 at 72 dpi
        assertEquals("%PDF-", bytes.decodeToString(0, 5))
        val pdf = openPdf(bytes)
        try {
            assertEquals(2, pdf.sizes.size)
            assertEquals(210f, pdf.sizes[0].widthMm, 1f)
            assertEquals(297f, pdf.sizes[0].heightMm, 1f)
        } finally {
            pdf.close()
        }
    }

    @Test
    fun `something that is not a PDF is refused with a message`() {
        assertFailsWith<IllegalArgumentException> { openPdf("not a pdf".encodeToByteArray()) }
    }
}
```

- [ ] **Step 2: Prove the iOS test folder is really compiled**

Append `val broken: Int = "not an int"` to the end of `shared/test@ios/IosPdfTest.kt` and run the iOS check.

Run: `./kotlin test -m shared -p iosSimulatorArm64`
Expected (the line number depends on where the line went):

```
    ╭─ ERROR: initializer type mismatch: expected 'Int', actual 'String'.
    │ → shared/test@ios/IosPdfTest.kt:34:17 (shared)
```

Remove the line again. Without Xcode, this compile is the only thing that checks the new iOS tests.

- [ ] **Step 3: Implement**

Create the new iOS files in full; the other changes are diffs. The three `ponytail` comments in these files name real ceilings (every PDF page is a JPEG at quality 90; `sheetImage` holds a sheet as one `IntArray`; `exifOrientation` is 1 because ImageIO already turned the photo).

**Modify** `shared/src/Export.kt`

```diff
--- a/shared/src/Export.kt
+++ b/shared/src/Export.kt
@@
 package com.fankrits.mateprint
 
+import kotlinx.coroutines.runBlocking
+
 /** What the built-in "Save as PDF" destination can do: everything the app can lay out, so no setting is held back. */
 val PdfCaps = PrinterCapabilities(
     thermal = false, color = true, duplex = false, borderless = true, customMedia = true,
@@ val SystemPrinter = Printer("system", "System print dialog", Transport.File, "Ch
 /** "Save as PDF" is a printer like any other (pick it, set it up, watch the preview) whose button says Export. Always listed, never stored. */
 val PdfPrinter = Printer("pdf", "Save as PDF", Transport.File, "Saves a PDF file", Protocol.Pdf, PdfCaps)
 
-/** [job] as a PDF, one page per sheet, or null where PDFs can't be written (iOS). Blocks while the pages render: call it off the main thread. */
-expect fun renderPdf(job: Job, dpi: Int): ByteArray?
+/** [job] as a PDF, one page per sheet, or null where PDFs can't be written. Blocks while the pages render: call it off the main thread. */
+fun renderPdf(job: Job, dpi: Int): ByteArray? =
+    writePdf(job.sheets, job.doc.name, job.cfg.color) { sheet -> runBlocking { job.sheetRaster(sheet, dpi) } }
```

**Modify** `shared/src/Pdf.kt`

```diff
--- a/shared/src/Pdf.kt
+++ b/shared/src/Pdf.kt
@@ interface RowSource {
 
 /**
  * A PDF with one page per sheet ([count] sheets, numbered from 0), each embedded as one image and sized
- * `pixels * 72 / dpi` points. [title] goes in the document info. Returns null where PDFs can't be written (iOS).
+ * `pixels * 72 / dpi` points. [title] goes in the document info. Returns null where PDFs can't be written.
  */
 expect fun writePdf(count: Int, title: String, color: Boolean, sheet: (Int) -> RowSource): ByteArray?
 
```

**Modify** `shared/src/PdfRead.kt`

```diff
--- a/shared/src/PdfRead.kt
+++ b/shared/src/PdfRead.kt
@@
 package com.fankrits.mateprint
 
+import kotlin.math.sqrt
+
+/** A PDF's own unit is the point, 1/72 inch. */
+internal const val PT_TO_MM = 25.4f / 72f
+
+/** A page is never rendered bigger than this many pixels (a bitmap that size is 64 MB). */
+private const val MAX_PIXELS = 15_990_000.0
+
+/** [dpi], lowered if a page of [widthMm] x [heightMm] at that resolution would be more than [MAX_PIXELS] pixels. */
+internal fun clampDpi(widthMm: Float, heightMm: Float, dpi: Int): Float {
+    val safeDpi = dpi.coerceAtLeast(1).toDouble()
+    val pixels = widthMm / 25.4 * safeDpi * (heightMm / 25.4 * safeDpi)
+    if (pixels <= MAX_PIXELS) return safeDpi.toFloat()
+    return (safeDpi * sqrt(MAX_PIXELS / pixels)).toFloat()
+}
+
 /** An open PDF. Rendering blocks; [Doc] serializes the calls, but implementations should still guard their own state. */
 interface PdfFile {
     /** Every page's size on paper (in mm, with the page's rotation applied), known without rendering anything. */
```

**Modify** `shared/src@android/PdfRead.android.kt`

```diff
--- a/shared/src@android/PdfRead.android.kt
+++ b/shared/src@android/PdfRead.android.kt
@@ import java.io.File
 import java.io.IOException
 import kotlin.math.max
 import kotlin.math.roundToInt
-import kotlin.math.sqrt
-
-private const val PT_TO_MM = 25.4f / 72f
-private const val MAX_PIXELS = 15_990_000.0
-
-private fun clampDpi(widthMm: Float, heightMm: Float, dpi: Int): Float {
-    val safeDpi = dpi.coerceAtLeast(1).toDouble()
-    val w = widthMm / 25.4 * safeDpi
-    val h = heightMm / 25.4 * safeDpi
-    val pixels = w * h
-    if (pixels <= MAX_PIXELS) return safeDpi.toFloat()
-    return (safeDpi * sqrt(MAX_PIXELS / pixels)).toFloat()
-}
 
 private class AndroidPdfFile(
     private val tempFile: File,
```

**Create** `shared/src@ios/Apple.ios.kt`

```kotlin
@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.fankrits.mateprint

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy
import kotlinx.cinterop.refTo

/** The bytes as an NSData (copied), for the Apple APIs that take one. */
fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

/** An NSData's bytes (copied). */
fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { out ->
    if (out.isNotEmpty()) memcpy(out.refTo(0), bytes, length)
}
```

**Modify** `shared/src@ios/Bitmaps.ios.kt`

```diff
--- a/shared/src@ios/Bitmaps.ios.kt
+++ b/shared/src@ios/Bitmaps.ios.kt
@@
 package com.fankrits.mateprint
 
 import androidx.compose.ui.graphics.ImageBitmap
+import androidx.compose.ui.graphics.toComposeImageBitmap
+import org.jetbrains.skia.ColorAlphaType
+import org.jetbrains.skia.ColorType
+import org.jetbrains.skia.Image
+import org.jetbrains.skia.ImageInfo
 
-// ponytail: the portable (slow) path. Skia's raster API would be faster, but it can't be compiled or tried here.
-actual fun IntArray.toImageBitmap(width: Int, height: Int): ImageBitmap = toImageBitmapSlowly(width, height)
+// Same Skia call as on desktop (the iOS port of Compose draws with Skia too), with the pixel order spelled out so it can't depend on the device.
+actual fun IntArray.toImageBitmap(width: Int, height: Int): ImageBitmap {
+    val bytes = ByteArray(size * 4) // BGRA
+    for (i in indices) {
+        val p = this[i]
+        bytes[i * 4] = p.toByte()
+        bytes[i * 4 + 1] = (p shr 8).toByte()
+        bytes[i * 4 + 2] = (p shr 16).toByte()
+        bytes[i * 4 + 3] = 0xFF.toByte()
+    }
+    return Image.makeRaster(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, width * 4).toComposeImageBitmap()
+}
```

**Modify** `shared/src@ios/Decode.ios.kt`

```diff
--- a/shared/src@ios/Decode.ios.kt
+++ b/shared/src@ios/Decode.ios.kt
@@
+@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
+
 package com.fankrits.mateprint
 
-// Skia decodes here too, and turns photos upright by their EXIF tag as it does (same as on desktop), so nothing is left to apply. Untried: iOS can't be built here.
+import kotlinx.cinterop.BetaInteropApi
+import kotlinx.cinterop.ExperimentalForeignApi
+import kotlinx.cinterop.addressOf
+import kotlinx.cinterop.convert
+import kotlinx.cinterop.reinterpret
+import kotlinx.cinterop.usePinned
+import platform.CoreFoundation.CFRetain
+import platform.CoreFoundation.CFStringRef
+import platform.CoreGraphics.CGBitmapContextCreate
+import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
+import platform.CoreGraphics.CGColorSpaceRelease
+import platform.CoreGraphics.CGContextDrawImage
+import platform.CoreGraphics.CGContextFillRect
+import platform.CoreGraphics.CGContextRelease
+import platform.CoreGraphics.CGContextSetRGBFillColor
+import platform.CoreGraphics.CGImageAlphaInfo
+import platform.CoreGraphics.CGImageGetHeight
+import platform.CoreGraphics.CGImageGetWidth
+import platform.CoreGraphics.CGImageRelease
+import platform.CoreGraphics.CGRectMake
+import platform.CoreGraphics.kCGBitmapByteOrder32Little
+import platform.Foundation.CFBridgingRelease
+import platform.Foundation.CFBridgingRetain
+import platform.Foundation.NSNumber
+import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
+import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
+import platform.ImageIO.CGImageSourceCreateWithData
+import platform.ImageIO.kCGImagePropertyOrientation
+import platform.ImageIO.kCGImagePropertyPixelHeight
+import platform.ImageIO.kCGImagePropertyPixelWidth
+import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
+import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
+import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
+import kotlin.math.max
+import kotlin.math.min
+
+// ImageIO reads whatever the phone's own photos are (HEIC included), shrinks while it decodes, and turns the photo upright by its tag, so nothing is left to apply.
 actual fun exifOrientation(bytes: ByteArray): Int = 1
 
-// ponytail: decodes at full size. A 50-megapixel photo is 200 MB here; downsample through ImageIO (CGImageSourceCreateThumbnailAtIndex) when iOS can be built and tried.
-actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? = decodeWhole(bytes)
+/** A Core Foundation string constant as a Kotlin string, which is what an NSDictionary key from it equals. */
+private fun CFStringRef?.text(): String = CFBridgingRelease(CFRetain(this)) as String
+
+actual fun decodeShrunk(bytes: ByteArray, maxSide: Int): Decoded? {
+    val data = CFBridgingRetain(bytes.toNSData())
+    val source = CGImageSourceCreateWithData(data?.reinterpret(), null)
+    CFBridgingRelease(data) // the source keeps its own hold on the bytes
+    if (source == null) return null
+    try {
+        val props = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0u, null)) as? Map<*, *>
+        fun number(key: CFStringRef?) = (props?.get(key.text()) as? NSNumber)?.intValue
+        val w = number(kCGImagePropertyPixelWidth) ?: return null
+        val h = number(kCGImagePropertyPixelHeight) ?: return null
+        if (w <= 0 || h <= 0) return null
+        val turned = (number(kCGImagePropertyOrientation) ?: 1) in 5..8 // a sideways photo's upright width is its stored height
+
+        val options = mapOf<Any?, Any?>(
+            kCGImageSourceCreateThumbnailFromImageAlways.text() to true,
+            kCGImageSourceCreateThumbnailWithTransform.text() to true, // turns it upright
+            kCGImageSourceThumbnailMaxPixelSize.text() to NSNumber(int = min(maxSide, max(w, h))),
+        )
+        val opts = CFBridgingRetain(options)
+        val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, opts?.reinterpret())
+        CFBridgingRelease(opts)
+        if (image == null) return null
+        try {
+            val dw = CGImageGetWidth(image).toInt()
+            val dh = CGImageGetHeight(image).toInt()
+            val pixels = IntArray(dw * dh)
+            val space = CGColorSpaceCreateDeviceRGB()
+            pixels.usePinned { pin ->
+                // B, G, R and a byte to skip per pixel: one Int of 0xXXRRGGBB. White first, so transparency is already flattened.
+                val ctx = CGBitmapContextCreate(
+                    pin.addressOf(0), dw.convert(), dh.convert(), 8u, (dw * 4).convert(), space,
+                    CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little,
+                )
+                CGContextSetRGBFillColor(ctx, 1.0, 1.0, 1.0, 1.0)
+                CGContextFillRect(ctx, CGRectMake(0.0, 0.0, dw.toDouble(), dh.toDouble()))
+                CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, dw.toDouble(), dh.toDouble()), image)
+                CGContextRelease(ctx)
+            }
+            CGColorSpaceRelease(space)
+            for (i in pixels.indices) pixels[i] = pixels[i] or (0xFF shl 24)
+            return if (turned) Decoded(dw, dh, pixels, h, w) else Decoded(dw, dh, pixels, w, h)
+        } finally {
+            CGImageRelease(image)
+        }
+    } finally {
+        platform.CoreFoundation.CFRelease(source)
+    }
+}
```

**Delete** `shared/src@ios/Export.ios.kt`

**Modify** `shared/src@ios/Pdf.ios.kt`

```diff
--- a/shared/src@ios/Pdf.ios.kt
+++ b/shared/src@ios/Pdf.ios.kt
@@
+@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
+
 package com.fankrits.mateprint
 
-// ponytail: no PDF writer on iOS yet (PDFKit / UIGraphicsPDFRenderer would do it). The Export action reports it.
-actual fun writePdf(count: Int, title: String, color: Boolean, sheet: (Int) -> RowSource): ByteArray? = null
+import kotlinx.cinterop.BetaInteropApi
+import kotlinx.cinterop.ExperimentalForeignApi
+import kotlinx.cinterop.addressOf
+import kotlinx.cinterop.convert
+import kotlinx.cinterop.readValue
+import kotlinx.cinterop.usePinned
+import platform.CoreFoundation.CFRetain
+import platform.CoreGraphics.CGBitmapContextCreate
+import platform.CoreGraphics.CGBitmapContextCreateImage
+import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
+import platform.CoreGraphics.CGColorSpaceRelease
+import platform.CoreGraphics.CGContextRelease
+import platform.CoreGraphics.CGImageAlphaInfo
+import platform.CoreGraphics.CGImageRelease
+import platform.CoreGraphics.CGRectMake
+import platform.CoreGraphics.CGRectZero
+import platform.CoreGraphics.kCGBitmapByteOrder32Little
+import platform.CoreGraphics.kCGPDFContextTitle
+import platform.Foundation.CFBridgingRelease
+import platform.Foundation.NSMutableData
+import platform.UIKit.UIGraphicsBeginPDFContextToData
+import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
+import platform.UIKit.UIGraphicsEndPDFContext
+import platform.UIKit.UIImage
+import platform.UIKit.UIImageJPEGRepresentation
+import kotlin.math.min
+
+/** One sheet as an image, read a band at a time. */
+private fun sheetImage(src: RowSource): UIImage {
+    val w = src.width
+    val h = src.height
+    val pixels = IntArray(w * h)
+    val rows = min(64, h)
+    val band = ByteArray(rows * w * 3)
+    var y = 0
+    while (y < h) {
+        val n = min(rows, h - y)
+        src.fill(y, n, false, band)
+        for (i in 0 until n * w) {
+            pixels[y * w + i] = (0xFF shl 24) or ((band[i * 3].toInt() and 255) shl 16) or ((band[i * 3 + 1].toInt() and 255) shl 8) or (band[i * 3 + 2].toInt() and 255)
+        }
+        y += n
+    }
+    val space = CGColorSpaceCreateDeviceRGB()
+    val cg = pixels.usePinned { pin ->
+        val ctx = CGBitmapContextCreate(
+            pin.addressOf(0), w.convert(), h.convert(), 8u, (w * 4).convert(), space,
+            CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little,
+        )
+        CGBitmapContextCreateImage(ctx).also { CGContextRelease(ctx) }
+    }
+    CGColorSpaceRelease(space)
+    return UIImage.imageWithCGImage(cg).also { CGImageRelease(cg) }
+}
+
+// ponytail: every sheet goes in as a JPEG (quality 90), so a page of text or a dithered black-and-white page is a little soft
+// and 1-bit output is not exact. The Android and desktop writer keeps those lossless; port its Flate path if that matters.
+actual fun jpegOf(src: RowSource, quality: Int): ByteArray =
+    checkNotNull(UIImageJPEGRepresentation(sheetImage(src), quality / 100.0)) { "Couldn't encode the page." }.toByteArray()
 
-actual fun jpegOf(src: RowSource, quality: Int): ByteArray = error("No PDF writer on iOS yet.")
+actual fun writePdf(count: Int, title: String, color: Boolean, sheet: (Int) -> RowSource): ByteArray? {
+    require(count > 0) { "PDF must have at least one page" }
+    val out = NSMutableData()
+    UIGraphicsBeginPDFContextToData(out, CGRectZero.readValue(), mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCGPDFContextTitle)) as String to title))
+    try {
+        for (i in 0 until count) {
+            val src = sheet(i)
+            require(src.width > 0 && src.height > 0 && src.dpi > 0) { "Sheet $i has invalid dimensions or dpi" }
+            val page = CGRectMake(0.0, 0.0, src.width * 72.0 / src.dpi, src.height * 72.0 / src.dpi) // points
+            UIGraphicsBeginPDFPageWithInfo(page, null)
+            UIImage(data = jpegOf(src, 90).toNSData()).drawInRect(page)
+        }
+    } finally {
+        UIGraphicsEndPDFContext()
+    }
+    return out.toByteArray()
+}
```

**Modify** `shared/src@ios/PdfRead.ios.kt`

```diff
--- a/shared/src@ios/PdfRead.ios.kt
+++ b/shared/src@ios/PdfRead.ios.kt
@@
+@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
+
 package com.fankrits.mateprint
 
-// ponytail: PDFKit would render these; until then iOS can print images but not open PDFs.
-actual fun openPdf(bytes: ByteArray): PdfFile = throw IllegalArgumentException("Opening PDFs isn't available on iOS yet.")
+import kotlinx.cinterop.BetaInteropApi
+import kotlinx.cinterop.ExperimentalForeignApi
+import kotlinx.cinterop.addressOf
+import kotlinx.cinterop.convert
+import kotlinx.cinterop.reinterpret
+import kotlinx.cinterop.useContents
+import kotlinx.cinterop.usePinned
+import platform.CoreFoundation.CFRelease
+import platform.CoreGraphics.CGBitmapContextCreate
+import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
+import platform.CoreGraphics.CGColorSpaceRelease
+import platform.CoreGraphics.CGContextConcatCTM
+import platform.CoreGraphics.CGContextDrawPDFPage
+import platform.CoreGraphics.CGContextFillRect
+import platform.CoreGraphics.CGContextRelease
+import platform.CoreGraphics.CGContextSetRGBFillColor
+import platform.CoreGraphics.CGDataProviderCreateWithCFData
+import platform.CoreGraphics.CGDataProviderRelease
+import platform.CoreGraphics.CGImageAlphaInfo
+import platform.CoreGraphics.CGPDFDocumentCreateWithProvider
+import platform.CoreGraphics.CGPDFDocumentGetNumberOfPages
+import platform.CoreGraphics.CGPDFDocumentGetPage
+import platform.CoreGraphics.CGPDFDocumentIsEncrypted
+import platform.CoreGraphics.CGPDFDocumentIsUnlocked
+import platform.CoreGraphics.CGPDFDocumentRef
+import platform.CoreGraphics.CGPDFDocumentRelease
+import platform.CoreGraphics.CGPDFDocumentUnlockWithPassword
+import platform.CoreGraphics.CGPDFPageGetBoxRect
+import platform.CoreGraphics.CGPDFPageGetDrawingTransform
+import platform.CoreGraphics.CGPDFPageGetRotationAngle
+import platform.CoreGraphics.CGRectMake
+import platform.CoreGraphics.kCGBitmapByteOrder32Little
+import platform.CoreGraphics.kCGPDFCropBox
+import platform.Foundation.CFBridgingRelease
+import platform.Foundation.CFBridgingRetain
+import kotlin.math.max
+import kotlin.math.roundToInt
+
+private class IosPdfFile(private val doc: CGPDFDocumentRef) : PdfFile {
+    private var closed = false
+
+    // Page numbers in Core Graphics start at 1.
+    private fun page(index: Int) = checkNotNull(CGPDFDocumentGetPage(doc, (index + 1).convert()))
+
+    override val sizes: List<PageInfo> = List(CGPDFDocumentGetNumberOfPages(doc).toInt()) { i ->
+        val p = page(i)
+        val (w, h) = CGPDFPageGetBoxRect(p, kCGPDFCropBox).useContents { size.width.toFloat() to size.height.toFloat() }
+        val sideways = CGPDFPageGetRotationAngle(p) % 180 != 0
+        if (sideways) PageInfo(h * PT_TO_MM, w * PT_TO_MM) else PageInfo(w * PT_TO_MM, h * PT_TO_MM)
+    }
+
+    override fun render(index: Int, dpi: Int): PageImage {
+        check(!closed) { "PDF is closed" }
+        val info = sizes[index]
+        val k = clampDpi(info.widthMm, info.heightMm, dpi) / 25.4f
+        val w = max(1, (info.widthMm * k).roundToInt())
+        val h = max(1, (info.heightMm * k).roundToInt())
+        val pixels = IntArray(w * h)
+        val space = CGColorSpaceCreateDeviceRGB()
+        pixels.usePinned { pin ->
+            val ctx = CGBitmapContextCreate(
+                pin.addressOf(0), w.convert(), h.convert(), 8u, (w * 4).convert(), space,
+                CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little,
+            )
+            CGContextSetRGBFillColor(ctx, 1.0, 1.0, 1.0, 1.0)
+            val whole = CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble())
+            CGContextFillRect(ctx, whole)
+            val p = page(index)
+            CGContextConcatCTM(ctx, CGPDFPageGetDrawingTransform(p, kCGPDFCropBox, whole, 0, true)) // fits the crop box to the bitmap, rotation included
+            CGContextDrawPDFPage(ctx, p)
+            CGContextRelease(ctx)
+        }
+        CGColorSpaceRelease(space)
+        for (i in pixels.indices) pixels[i] = pixels[i] and 0xFFFFFF
+        return PageImage(w, h, pixels, info.widthMm, info.heightMm)
+    }
+
+    override fun close() {
+        if (closed) return
+        closed = true
+        CGPDFDocumentRelease(doc)
+    }
+}
+
+actual fun openPdf(bytes: ByteArray): PdfFile {
+    val data = CFBridgingRetain(bytes.toNSData())
+    val provider = CGDataProviderCreateWithCFData(data?.reinterpret())
+    CFBridgingRelease(data) // the provider keeps its own hold on the bytes
+    val doc = CGPDFDocumentCreateWithProvider(provider)
+    CGDataProviderRelease(provider)
+    if (doc == null) throw IllegalArgumentException("That file isn't a readable PDF.")
+    if (CGPDFDocumentIsEncrypted(doc) && !CGPDFDocumentIsUnlocked(doc) && !CGPDFDocumentUnlockWithPassword(doc, "")) {
+        CGPDFDocumentRelease(doc)
+        throw IllegalArgumentException("This PDF is password protected.")
+    }
+    if (CGPDFDocumentGetNumberOfPages(doc) == 0uL) {
+        CGPDFDocumentRelease(doc)
+        throw IllegalArgumentException("This PDF has no pages.")
+    }
+    return IosPdfFile(doc)
+}
```

**Modify** `shared/src@jvm/PdfRead.jvm.kt`

```diff
--- a/shared/src@jvm/PdfRead.jvm.kt
+++ b/shared/src@jvm/PdfRead.jvm.kt
@@ import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
 import org.apache.pdfbox.rendering.ImageType
 import org.apache.pdfbox.rendering.PDFRenderer
 import java.io.IOException
-import kotlin.math.sqrt
-
-private const val PT_TO_MM = 25.4f / 72f
-private const val MAX_PIXELS = 15_990_000.0
-
-private fun clampDpi(widthMm: Float, heightMm: Float, dpi: Int): Float {
-    val safeDpi = dpi.coerceAtLeast(1).toDouble()
-    val w = widthMm / 25.4 * safeDpi
-    val h = heightMm / 25.4 * safeDpi
-    val pixels = w * h
-    if (pixels <= MAX_PIXELS) return safeDpi.toFloat()
-    return (safeDpi * sqrt(MAX_PIXELS / pixels)).toFloat()
-}
 
 private class JvmPdfFile(private val doc: PDDocument) : PdfFile {
     private val renderer = PDFRenderer(doc)
```

**Delete** `shared/src@jvmAndAndroid/Export.jvmAndAndroid.kt`

- [ ] **Step 4: Check every platform**

Run: `scripts/check.sh`
Expected (last lines): the iOS compile passes with the new tests, `[        77 tests successful      ]`, `Build successful` for Android, `Package created at: ...desktopApp-jvm-executable.jar` and `All platforms OK`. The JVM count stays 77 because the refactor moved code without changing behaviour; `ExportTest` and `PdfWriteTest` cover `renderPdf`.

- [ ] **Step 5: Commit**

```bash
git add -A -- \
  shared/src/Export.kt \
  shared/src/Pdf.kt \
  shared/src/PdfRead.kt \
  shared/src@android/PdfRead.android.kt \
  shared/src@ios/Apple.ios.kt \
  shared/src@ios/Bitmaps.ios.kt \
  shared/src@ios/Decode.ios.kt \
  shared/src@ios/Export.ios.kt \
  shared/src@ios/Pdf.ios.kt \
  shared/src@ios/PdfRead.ios.kt \
  shared/src@jvm/PdfRead.jvm.kt \
  shared/src@jvmAndAndroid/Export.jvmAndAndroid.kt \
  shared/test@ios/IosDecodeTest.kt \
  shared/test@ios/IosPdfTest.kt
git commit -m "iOS: open PDFs, decode photos shrunk, write PDFs

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 9: iOS prints through AirPrint and takes files from other apps

iOS has no IPP client (jipp is JVM-only), but AirPrint gives it every printer the phone knows, so the dialog printer is the iOS way to print. And a file sent from Files, Mail or another app's share sheet (the "Copy to MatePrint" action) needs a declared document type plus a URL hook in the SwiftUI shell.

**Files:**
- Modify: `iosApp/src/Info.plist`
- Modify: `iosApp/src/ViewController.kt`
- Modify: `iosApp/src/iosApp.swift`
- Modify: `shared/src@ios/SystemPrint.ios.kt`

**Interfaces:**
- Consumes: Task 8's `ByteArray.toNSData()` and `NSData.toByteArray()`, Task 7's `SystemPrint`, `incoming`, `Picked`.
- Produces: the iOS `actual fun platformSystemPrint(): SystemPrint?` (shows `UIPrintInteractionController`; returns `Sent to the printer` or `Cancelled`, throws the OS error text); `fun openIncoming(url: NSURL)` in `iosApp/src/ViewController.kt`, called from Swift as `ViewControllerKt.openIncoming(url:)` (the same facade the shell already calls for `ViewController()`).

- [ ] **Step 1: Implement**

There is nothing to see fail without a simulator; the checks below catch what can be caught.

**Modify** `iosApp/src/Info.plist`

```diff
--- a/iosApp/src/Info.plist
+++ b/iosApp/src/Info.plist
@@
         </array>
         <key>CADisableMinimumFrameDurationOnPhone</key>
         <true/>
+        <key>CFBundleDocumentTypes</key>
+        <array>
+            <dict>
+                <key>CFBundleTypeName</key>
+                <string>Photos and PDFs</string>
+                <key>CFBundleTypeRole</key>
+                <string>Viewer</string>
+                <key>LSHandlerRank</key>
+                <string>Alternate</string>
+                <key>LSItemContentTypes</key>
+                <array>
+                    <string>com.adobe.pdf</string>
+                    <string>public.image</string>
+                </array>
+            </dict>
+        </array>
     </dict>
 </plist>
```

**Modify** `iosApp/src/ViewController.kt`

```diff
--- a/iosApp/src/ViewController.kt
+++ b/iosApp/src/ViewController.kt
@@
 package com.fankrits.mateprint
 
 import androidx.compose.ui.window.ComposeUIViewController
+import platform.Foundation.NSData
+import platform.Foundation.NSURL
+import platform.Foundation.dataWithContentsOfURL
 
 fun ViewController() = ComposeUIViewController { App() }
+
+/** "Open in MatePrint": the SwiftUI app hands over the file's URL (see iosApp.swift). App opens it as soon as it sees it. */
+fun openIncoming(url: NSURL) {
+    val scoped = url.startAccessingSecurityScopedResource() // false for a file already inside the app's own folder, which is fine
+    try {
+        val data = NSData.dataWithContentsOfURL(url) ?: return
+        incoming = listOf(Picked(url.lastPathComponent ?: "file", data.toByteArray()))
+    } finally {
+        if (scoped) url.stopAccessingSecurityScopedResource()
+    }
+}
```

**Modify** `iosApp/src/iosApp.swift`

```diff
--- a/iosApp/src/iosApp.swift
+++ b/iosApp/src/iosApp.swift
@@ struct ComposeView: UIViewControllerRepresentable {
 
 struct ContentView: View {
     var body: some View {
-        ComposeView().ignoresSafeArea()
+        ComposeView()
+            .ignoresSafeArea()
+            .onOpenURL { url in ViewControllerKt.openIncoming(url: url) }
     }
 }
 
```

**Modify** `shared/src@ios/SystemPrint.ios.kt`

```diff
--- a/shared/src@ios/SystemPrint.ios.kt
+++ b/shared/src@ios/SystemPrint.ios.kt
@@
+@file:OptIn(ExperimentalForeignApi::class)
+
 package com.fankrits.mateprint
 
-// iOS gets its print dialog (AirPrint) in the iOS task; until then it has none, and the printer list shows only Save as PDF.
-actual fun platformSystemPrint(): SystemPrint? = null
+import kotlinx.cinterop.ExperimentalForeignApi
+import kotlinx.cinterop.useContents
+import kotlinx.coroutines.Dispatchers
+import kotlinx.coroutines.suspendCancellableCoroutine
+import kotlinx.coroutines.withContext
+import platform.CoreGraphics.CGRectMake
+import platform.UIKit.UIApplication
+import platform.UIKit.UIPrintInfo
+import platform.UIKit.UIPrintInfoOutputType
+import platform.UIKit.UIPrintInteractionController
+import kotlin.coroutines.resume
+import kotlin.coroutines.resumeWithException
+
+// AirPrint: iOS finds the printers, asks for copies, sides and paper, and talks to the printer in whatever language it speaks.
+actual fun platformSystemPrint(): SystemPrint? = SystemPrint { job, pdf ->
+    withContext(Dispatchers.Main) {
+        suspendCancellableCoroutine { cont ->
+            val controller = UIPrintInteractionController.sharedPrintController
+            controller.printInfo = UIPrintInfo.printInfo().apply {
+                jobName = job.doc.name
+                outputType = UIPrintInfoOutputType.UIPrintInfoOutputGeneral
+            }
+            controller.printingItem = pdf.toNSData()
+            val done = { _: UIPrintInteractionController?, completed: Boolean, error: platform.Foundation.NSError? ->
+                when {
+                    error != null -> cont.resumeWithException(IllegalStateException(error.localizedDescription))
+                    completed -> cont.resume("Sent to the printer")
+                    else -> cont.resume("Cancelled")
+                }
+            }
+            // iPad needs something to anchor to; iPhone ignores it.
+            @Suppress("DEPRECATION")
+            val view = UIApplication.sharedApplication.keyWindow?.rootViewController?.view
+            if (view == null) controller.presentAnimated(true, done)
+            else {
+                val (w, h) = view.bounds.useContents { size.width to size.height }
+                controller.presentFromRect(CGRectMake(w / 2, h / 2, 1.0, 1.0), inView = view, animated = true, completionHandler = done)
+            }
+        }
+    }
+}
```

- [ ] **Step 2: Check what can be checked here**

```bash
plutil -lint iosApp/src/Info.plist
xcrun swiftc -parse iosApp/src/iosApp.swift
./kotlin test -m shared -p iosSimulatorArm64
```

Expected:

```
iosApp/src/Info.plist: OK
```

then nothing from `swiftc -parse` (exit code 0), then:

```
✓ Compilation successful for 'shared' [iosSimulatorArm64]
✓ Compilation successful for 'shared' [iosSimulatorArm64 tests]
ERROR: Xcode installation is not detected. Xcode is required to build iOS apps.
ERROR: Xcode environment is not ready, see errors above.
```

Not checkable without Xcode: that Swift sees `ViewControllerKt.openIncoming(url:)` (it is placed in the same Kotlin file as the `ViewController()` the shell already calls, so the facade name is the known-good one), and that `iosApp` itself compiles (the toolchain stops at the Xcode check before compiling that module). Task 11 builds the app.

- [ ] **Step 3: Check every platform**

Run: `scripts/check.sh`
Expected (last line): `All platforms OK`.

- [ ] **Step 4: Commit**

```bash
git add -A -- \
  iosApp/src/Info.plist \
  iosApp/src/ViewController.kt \
  iosApp/src/iosApp.swift \
  shared/src@ios/SystemPrint.ios.kt
git commit -m "iOS: print with AirPrint and open files from other apps

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 10: README and versions say what is true

Three README claims are now wrong (settings warnings, "Sent" being all you learn, iOS having no printing) and the platform story changed. The Android and iOS version numbers disagree.

**Files:**
- Modify: `README.md`
- Modify: `androidApp/module.yaml`
- Modify: `iosApp/module.xcodeproj/project.pbxproj`

**Interfaces:**
- Consumes: the finished behaviour of Tasks 2 to 9.
- Produces: nothing code depends on.

- [ ] **Step 1: Update the README**

**Modify** `README.md`

```diff
--- a/README.md
+++ b/README.md
@@
 # MatePrint
 
-Print photos and PDFs from Android or a desktop, to a network printer or to a PDF file. One Kotlin Multiplatform
-codebase, with a Compose Multiplatform UI in plain Material 3, built with the
-[Kotlin Toolchain](https://kotlin-toolchain.org/latest/).
+Print photos and PDFs from Android, an iPhone or iPad, or a desktop computer: to a network printer, to any printer the
+device already knows, or to a PDF file. One Kotlin Multiplatform codebase, with a Compose Multiplatform UI in plain
+Material 3, built with the [Kotlin Toolchain](https://kotlin-toolchain.org/latest/).
 
 ## What it does
 
-- **Open** photos (several at once, in the order you pick them) or a PDF with the system file picker.
+- **Open** photos (several at once, in the order you pick them) or a PDF with the system file picker. Files can also be
+  sent to the app: Open with and Share on Android, Open in on iOS, and on the desktop a drop onto the window, a file
+  named on the command line, or Open with on macOS.
 - **Preview** every sheet as it will print, and change the settings underneath it: paper size, orientation, margins,
   Fit / Fill / 100%, fixed photo and ID sizes, position, copies, duplex, color or black and white (with dithering),
   contrast, brightness, resolution and a page range.
 - **Many pages per sheet**: a draggable bar for 1 to 16, or **Custom** for any number up to 99, laid out in
   whichever grid makes them largest, with adjustable **spacing** between them.
 - **Add more files** to the open document with the + on the preview: their pages go after the current ones.
-- **Print over IPP** (the protocol most network printers speak): add a printer by picking it from the ones found on your
-  Wi-Fi (mDNS), or by IP address or host name. Its
-  capabilities are read from the printer itself, and the job is sent as PWG-Raster (or as a PDF to a printer that only
-  takes PDF). Settings the printer cannot honour are explained before you print. A printer you added can be removed from
-  its Details sheet.
+- **Print over IPP** (the protocol most network printers speak; Android and desktop): add a printer by picking it from
+  the ones found on your Wi-Fi (mDNS), or by IP address or host name. Its capabilities are read from the printer itself
+  (paper sizes and trays, duplex edge, copies, quality, margins, colour) and the settings offer only what that printer can
+  do. The job is sent as PWG-Raster (or as a PDF to a printer that only takes PDF), and the app then watches it for about
+  20 seconds and says so if the printer drops it (out of paper, a jam, data it couldn't read). A printer you added can be
+  removed from its Details sheet.
+- **System print dialog** is listed as a printer wherever the device has one: the operating system's own dialog on
+  Android and the desktop, AirPrint on iOS. It reaches every printer the device itself knows (USB, vendor drivers,
+  AirPrint) and asks for copies and sides itself.
 - **Save as PDF** is a printer like any other: it is first in the list, you pick it, set up the pages with the same
   settings and live preview (everything except duplex and copies), and the button says **Export** instead of Print. Large
   photo pages are stored as JPEG so the file stays small; text pages stay lossless.
@@ codebase, with a Compose Multiplatform UI in plain Material 3, built with the
 - A saved PDF holds each sheet as a picture, so text in it can't be selected or searched, even when the source was a PDF.
   The whole file is built in memory, so one export is capped at 64 MB; export fewer pages or a lower resolution beyond that.
 - Discovery finds IPv4 `_ipp._tcp` printers only; others are added by address. No USB or Bluetooth.
-- No job status after sending: "Sent" means the printer accepted the job.
+- A job is watched for about 20 seconds after sending, and not after that: a job that fails later shows only on the
+  printer.
 - Plain text and the system share sheet as sources. Web pages: save the page as a PDF and open that.
 - Automatic orientation picks one orientation for the whole job (whichever suits most of its pages); a document that mixes
   portrait and landscape pages prints some of them smaller. Choose Portrait or Landscape yourself to control that.
-- iOS has the UI but no printing, PDF reading or PDF writing yet. It cannot be built on every machine, and this
-  repository's iOS code has not been compiled or run.
+- iOS opens photos and PDFs, writes PDFs and prints through the system print dialog (AirPrint). It has no IPP client of
+  its own, and every sheet in a PDF it writes is a JPEG. The Kotlin/Native compiler compiles that code, but it has never
+  been run: that needs Xcode, which wasn't installed where it was written. `scripts/check.sh` says which checks ran.
 - The only printers it has been tried against are stand-ins that speak real IPP over real HTTP (the tests and a local
   fake). **No physical printer has been tried.**
 - Text is English only.
@@ toolchain on first use.
 ./kotlin run -m desktopApp          # desktop app (add --compose-hot-reload while editing the UI)
 ./kotlin run -m androidApp          # Android app, on a connected device or emulator
 ./kotlin test -m shared -p jvm      # the tests
+scripts/check.sh                    # every platform: iOS compiles, the tests pass, Android builds, the desktop jar packages
 ./kotlin build -m androidApp -p android -v release   # release APK (needs a signing key, see below)
 ```
 
+The desktop jar (`./kotlin package -m desktopApp -f executable-jar`) runs on Java 17 or newer.
+
 ### Privacy
 
 MatePrint has no accounts, analytics or advertising, and sends nothing anywhere except to a printer you added. Files you
```

- [ ] **Step 2: Align the versions (release step: do it when you cut a release, not before)**

Android moves 0.3.0 → 0.4.0 and `versionCode` 4 → 5 (it must go up with every Android release). iOS's marketing version was 1.0, which never matched; it becomes 0.4.0. The iOS build number (`CURRENT_PROJECT_VERSION`) stays 1 until the first upload to App Store Connect.

**Modify** `androidApp/module.yaml`

```diff
--- a/androidApp/module.yaml
+++ b/androidApp/module.yaml
@@ settings:
     # Local-network access is implicit up to API 36. Targeting 37 makes it a runtime permission (ACCESS_LOCAL_NETWORK),
     # which this app would have to request before reaching any printer: https://developer.android.com/privacy-and-security/local-network-permission
     targetSdk: 36
-    versionName: 0.3.0
-    versionCode: 4
+    versionName: 0.4.0
+    versionCode: 5
```

**Modify** `iosApp/module.xcodeproj/project.pbxproj`

```diff
--- a/iosApp/module.xcodeproj/project.pbxproj
+++ b/iosApp/module.xcodeproj/project.pbxproj
@@
 				INFOPLIST_FILE = src/Info.plist;
 				KOTLIN_CLI_WRAPPER_PATH = "$(SRCROOT)/../kotlin";
 				LD_RUNPATH_SEARCH_PATHS = "$(inherited) @executable_path/Frameworks @loader_path/Frameworks";
-				MARKETING_VERSION = 1.0;
+				MARKETING_VERSION = 0.4.0;
 				PRODUCT_BUNDLE_IDENTIFIER = "com.fankrits.mateprint";
 				PRODUCT_MODULE_NAME = app;
 				PRODUCT_NAME = "MatePrint";
@@
 				INFOPLIST_FILE = src/Info.plist;
 				KOTLIN_CLI_WRAPPER_PATH = "$(SRCROOT)/../kotlin";
 				LD_RUNPATH_SEARCH_PATHS = "$(inherited) @executable_path/Frameworks @loader_path/Frameworks";
-				MARKETING_VERSION = 1.0;
+				MARKETING_VERSION = 0.4.0;
 				PRODUCT_BUNDLE_IDENTIFIER = "com.fankrits.mateprint";
 				PRODUCT_MODULE_NAME = app;
 				PRODUCT_NAME = "MatePrint";
```

- [ ] **Step 3: Verify**

Run: `./kotlin build -p android` — expected: `Build successful`.
Run: `scripts/check.sh` — expected last line: `All platforms OK`.

- [ ] **Step 4: Commit**

```bash
git add -A -- \
  README.md
git commit -m "Update the README for what works where

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
git add -A -- \
  androidApp/module.yaml \
  iosApp/module.xcodeproj/project.pbxproj
git commit -m "Version 0.4.0

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 11: Run iOS for the first time (needs the owner and Xcode)

Everything iOS in Tasks 8 and 9 compiles but has never run. Until it has, treat it as unproven.

**Files:**
- Modify: `README.md` (the iOS bullet), and whichever iOS file a failure points at.

**Interfaces:**
- Consumes: Tasks 8 and 9.
- Produces: an iOS port that has been run once, and a README that says exactly what was tried.

- [ ] **Step 1: Ask the owner to install Xcode**

It needs their Apple ID and an administrator password, so it is theirs to do: install Xcode from the App Store (or download it from developer.apple.com), then run `sudo xcode-select --switch /Applications/Xcode.app/Contents/Developer` and `sudo xcodebuild -runFirstLaunch`. Do not ask for the password in chat.

- [ ] **Step 2: Confirm the toolchain sees it**

Run: `xcode-select -p`
Expected: a path ending in `/Contents/Developer`.

- [ ] **Step 3: Run the iOS tests**

Run: `./kotlin test -m shared -p iosSimulatorArm64`
Expected: the shared tests and the four in `shared/test@ios` run on the simulator; every one passes. A failure is a real finding in the iOS code (or in the test's assumption): fix it with the systematic-debugging skill, run the check again, and commit the fix on its own.

- [ ] **Step 4: Run the app and walk through it**

Run: `./kotlin run -m iosApp -p iosSimulatorArm64` (add `-d <simulator id>` from `xcrun simctl list devices` to pick one).

- [ ] Open a PDF and a photo from the picker; both preview.
- [ ] Choose Save as PDF, press Export, save to Files; open the saved file in Files and check page count and size.
- [ ] Choose System print dialog and press Print: the AirPrint sheet opens. (The simulator has no printers; the sheet opening is the check.) Cancel: the app says `Cancelled`.
- [ ] In Files, share a PDF with "Copy to MatePrint": the app opens and shows it. This is the first time `ViewControllerKt.openIncoming(url:)` is exercised; if the build can't find the name, look at the generated Swift header for the real facade name.
- [ ] The Printers screen has no "+" (there is no IPP on iOS) and lists the dialog printer and Save as PDF.

- [ ] **Step 5: Say what was run, in the README**

Replace the README sentence that says the iOS code "has never been run" with what was done (simulator, iOS version, date, what was checked), and say that a real iPhone and a real AirPrint printer are still untried if they are. Commit:

```bash
git add README.md
git commit -m "README: what has been run on iOS

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 12: Check on the real printer (needs the owner's yes)

Nothing here has touched a physical printer; every printer so far is a fake that speaks real IPP over real HTTP. The owner has a real network printer. **Do not scan the network, and do not print anything, without the owner saying so.** This task has two gates: one for reading, one for printing.

**Files:**
- Modify only if a check fails: `shared/src/SheetRaster.kt` and `shared/test@jvm/RasterTest.kt` (turn direction), or the file a finding points at.

**Interfaces:**
- Consumes: Tasks 3 to 7 on the desktop.
- Produces: README text that says what was tried on which printer.

- [ ] **Step 1: Ask for the first gate**

Ask the owner for permission to add their printer by address, and for the address. Do not discover it by scanning the network. Adding a printer sends one read-only Get-Printer-Attributes request and prints nothing.

- [ ] **Step 2: Read what the printer reports**

Run `./kotlin run -m desktopApp`, open Printers, press "+", enter the address, add it, and open Details.
Check that the capability list matches the printer's own web page or panel: paper sizes, duplex, colour, resolutions. Choose the printer and open Settings: trays, paper types and quality appear only if the printer lists them, copies stop at its limit, and nothing is offered that it can't do. Note anything wrong as a finding.

- [ ] **Step 3: Ask for the second gate**

Ask the owner for permission to print two one-page test jobs on their printer. Without a yes, stop here and say that Tasks 4 and 6 are still unproven on real hardware.

- [ ] **Step 4: Print a portrait page and a landscape page**

Use a document with an obvious mark at the top edge (a photo with a coloured band, or text starting "TOP"). Print it once in portrait and once with Orientation set to Landscape.
Expected: the portrait page is upright. The landscape page is complete (nothing clipped or shrunk into a corner), and its top edge is at the sheet's left edge when the sheet is held in portrait. After the print the app says `Sent to ... as job #N` with nothing appended once the printer finishes within 20 seconds.

- [ ] **Step 5: If the landscape page came out the wrong way round**

The turn direction in Task 4 is the part this step settles. If the content is upside down relative to what you expect, turn the other way. In `SheetRaster.fill`'s turned branch change the mapping so a laid-out pixel (x, y) lands at output column `sheetH - 1 - y` and row `x`:

```kotlin
for (row in y0 until y0 + rows) {
    val x = row
    if (x < cell.x0 || x >= cell.x1) continue
    for (y in cell.y0 until cell.y1) put(cell, x, y, out, ((row - y0) * width + (sheetH - 1 - y)) * bpp, gray)
}
```

and in `RasterTest`'s turned test change the expected index to `((x * turned.width) + (plain.height - 1 - y)) * 3`. This alternative has not been run; the test decides whether it is right. Run `./kotlin test -p jvm`, print the landscape page again (with the owner's yes), commit the change.

- [ ] **Step 6: Record it**

Replace the README sentence "No physical printer has been tried" with exactly what was tried (printer model, what was read, what was printed), and commit:

```bash
git add README.md shared
git commit -m "README: what has been tried on a real printer

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

## Backlog, with a trigger for each

Not in this plan because nothing here needs them yet. Each has the event that should bring it back.

| Item | Bring it back when |
| --- | --- |
| IPPS (TLS), Apple Raster (URF), PCLm and JPEG as other ways to send a job | A printer is refused with "accepts neither PWG-Raster nor PDF". The system print dialog (Task 7, 9) is the answer until then |
| IPv6 and `_ipps._tcp` discovery | A printer that is on the network isn't found in the list |
| Output bin, stapling and punching, secure-print password, toner and paper levels | The owner asks; the probe already reads attributes, so each is a chip like the tray |
| Booklet and poster layouts | Asked for |
| Sending a PDF's text as text instead of as a picture to PDF-capable printers (and exporting PDFs with selectable text) | Printing is slow or text looks soft at 300 dpi, or exported file size or selectability matters |
| `targetSdk` 37 | Play requires it. First add an `ACCESS_LOCAL_NETWORK` request flow, or every printer becomes unreachable |
| Android: a file shared into the app that can't be read is skipped without a message | Someone reports "I shared a file and nothing happened". Surface it through the same `onError` the picker uses |
| iOS Share Extension (MatePrint in the Share sheet itself rather than "Copy to MatePrint") | Asked for; it is a second Xcode target |
| iOS PDF pages that stay lossless (a Flate port of the JVM writer) | Black-and-white pages look soft in iOS exports |
| Desktop HEIC decoding; installers (`.dmg`, `.msi`, `.deb`) from `./kotlin package` | The app is handed to people who don't have Java or don't use HEIC-free photos |
| `ITSAppUsesNonExemptEncryption` in `Info.plist` | The first TestFlight or App Store upload |
| Translations | A user who doesn't read English |

---

## Self-review

**Spec coverage.** The request was: fix all likely issues, improve the app, and make sure everything is wired for Android, iOS and desktop. The coverage table maps all 15 problems found to a task: 1 to 3 → Task 3; 4 → Task 4 (confirmed in 12); 5 → Task 5; 6 → Task 6; 7 → Tasks 7 and 9; 8 and 9 → Tasks 8 and 9; 10 and 11 → Task 2; 12 and 13 → Task 10; 14 → Task 12; 15 → Task 11. The "what works where" table covers each capability on each of the three platforms, and the Backlog lists what was left out and what would bring it back.

**Placeholders.** Every step that changes code shows the code (full files for new files, diffs for changed ones) and no step defers a decision. Every command whose output can be checked on this machine has its output copied from the replay; the manual checks (Hot Reload MCP, the Android emulator, the iOS simulator, the printer) say what to look for instead. The steps that cannot be done here (Task 2 Step 8, Tasks 11 and 12) say so and name who unlocks them.

**Type consistency.** Names are the ones in the replayed code: `SystemPrint.print(job, pdf)` is called with a `Job` in `PrintViewModel.print()`, in the three `actual`s and in `ViewModelTest`; `PrintViewModel(saved, link, system)` is built with named arguments in `testViewModel`; `Job.sheetRaster(sheet, dpi, turned)` is called with the same three parameters in `Ipp.kt` and `RasterTest`; `builtIn` replaces `isPdf` in `saved()`, `removePrinter` and `refresh` in Task 7 (Task 5's `refresh` uses `isPdf` until then); `IppLink(pollMs, waitMs)` is built with those names in the test.
