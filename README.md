<div align="center">

<img src="desktopApp/resources/icon.png" alt="MatePrint" width="112">

# MatePrint

**Print photos, PDFs and documents from your phone, tablet or computer. Several pages to a sheet, a live preview, any printer.**

![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![iOS](https://img.shields.io/badge/iOS-iPhone%20%26%20iPad-000000?logo=apple&logoColor=white)
![macOS](https://img.shields.io/badge/macOS-Apple%20silicon-000000?logo=apple&logoColor=white)
![Windows](https://img.shields.io/badge/Windows-10%2B-0078D4)
![Linux](https://img.shields.io/badge/Linux-.deb-FCC624?logo=linux&logoColor=black)
![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/UI-Material%203-6750A4)

[Download](#download) · [Features](#features) · [Limits](#known-limits) · [Build](#run-build-test)

<br>

<img src="docs/images/home.png" alt="Home" width="23%">
<img src="docs/images/preview.png" alt="Print preview" width="23%">
<img src="docs/images/preview-dark.png" alt="Print preview in dark mode" width="23%">
<img src="docs/images/settings.png" alt="Settings: themes and 16 languages" width="23%">

</div>

One Kotlin Multiplatform codebase with a Compose Multiplatform UI in plain Material 3, built with the
[Kotlin Toolchain](https://kotlin-toolchain.org/latest/). It prints to a network printer over IPP, to any printer the
device already knows, or to a PDF file.

## Features

### Open
- **Photos** (several at once, in the order you pick them: JPEG, PNG, WebP, HEIC and the rest the device reads) or one
  **document**, with the system file picker: a PDF, a Word file (.docx), plain text (.txt), Markdown (.md) or CSV.
- **Locked PDFs** ask for their password.
- **Send files to the app:** Open with and Share on Android (photos, PDFs, text and Word files), Open in on iOS, and on the desktop a drop
  onto the window, a file named on the command line, or Open with on macOS.
- **Add more files** to the open document with the + on the preview: their pages go after the current ones.

### Preview and layout
- **See every sheet as it will print**, and change the settings underneath: paper size, orientation, margins,
  Fit / Fill / 100%, fixed photo and ID sizes, position, copies, duplex, color or black and white, contrast, brightness,
  resolution and a page range.
- **Many pages per sheet:** a draggable bar for 1 to 16, or **Custom** for any number up to 99, laid out in whichever
  grid makes them largest, with adjustable **spacing**.
- **Profiles:** save the current settings under a name and apply them again later.

### Print
- **Network printers over IPP** (Android and desktop). Add a printer by picking it from the ones found on your Wi-Fi
  (mDNS), or by IP address or host name. Its capabilities are read from the printer itself (paper sizes and trays, duplex
  edge, copies, quality, margins, color), so the settings offer only what that printer can do. The job goes out as
  PWG-Raster, or as a PDF to a printer that only takes PDF, and the app watches it for about 20 seconds and says so if
  the printer drops it (out of paper, a jam, data it couldn't read).
- **Printer status and control** (IPP): the printer's Details sheet shows its live state, its notes and its ink or toner
  levels as rings, and the preview warns before you print to a printer that reports a problem. Where the printer lists
  them it also offers the print queue (see and cancel jobs), find / pause / resume, clear queue, hold and release a job,
  PIN printing (the PIN is never saved) and finishing such as staple, punch and fold.
- **The system print dialog** is listed as a printer wherever the device has one: the operating system's own dialog on
  Android and the desktop, AirPrint on iOS. It reaches every printer the device itself knows (USB, vendor drivers,
  AirPrint) and asks for copies and sides itself.
- **Save as PDF** is a printer like any other. Pick it, set up the pages with the same settings and live preview
  (everything except duplex and copies), and the button says **Export**. Large photo pages are stored as JPEG so the file
  stays small; text pages stay lossless.

### Make it yours
- **Light, dark or system mode** and seven color themes.
- **16 languages**, English included. The app follows the device language, and you can change it in Settings.
  Right-to-left languages mirror the layout.
- Added printers, saved profiles and your last settings are remembered on the device.

### What works where

| | Android | iOS | Desktop |
| --- | :---: | :---: | :---: |
| Print to a network printer over IPP | ✅ | – | ✅ |
| Printer status, queue and controls | ✅ | – | ✅ |
| System print dialog / AirPrint | ✅ | ✅ | ✅ |
| Save as PDF | ✅ | ✅ | ✅ |

## Download

Downloads are on the [Releases page](https://github.com/Fankrits/mateprint/releases). Every release has the APK and the
macOS dmg; the Windows exe and Linux deb come only from the [release workflow](docs/releasing.md), which is blocked at the
moment by the GitHub account's spending limit, so recent releases don't have them.

| File | For |
| --- | --- |
| `MatePrint-<version>.apk` | Android 7.0 or newer, signed with the release key. |
| `MatePrint-<version>-macos-arm64.dmg` | Macs with Apple silicon. |
| `MatePrint-<version>-windows-x64.exe` | Windows 10 or newer; installs for the current user, no administrator needed. |
| `MatePrint-<version>-linux-x64.deb` | Debian, Ubuntu and relatives (`sudo apt install ./MatePrint-*.deb`). |
| `SHA256SUMS.txt` | Checksums of all of the above. |

The macOS and Windows installers are **not code-signed**. macOS says the developer can't be verified: right-click the app
and choose Open (or System Settings, Privacy & Security, Open Anyway). Windows SmartScreen says the publisher is unknown:
More info, Run anyway. There is no iOS download: an iPhone app has to be signed by its developer, so build it yourself
with Xcode.

## Known limits

**Printing**
- Only IPP over plain http, and only printers that accept PWG-Raster or PDF. A printer that takes only Apple Raster (URF)
  or JPEG is refused with a message saying so. No IPPS (TLS).
- Discovery finds IPv4 `_ipp._tcp` printers only; others are added by address. No USB or Bluetooth.
- A job is watched for about 20 seconds after sending, and not after that: a job that fails later shows only on the
  printer.
- Automatic orientation picks one orientation for the whole job (whichever suits most of its pages); a document that mixes
  portrait and landscape pages prints some of them smaller. Choose Portrait or Landscape yourself to control that.

**Files**
- A file over 100 MB is refused, as is a photo over 64 megapixels on the desktop; a PDF's pages are rendered at no more
  than about 16 megapixels each.
- A saved PDF holds each sheet as a picture, so text in it can't be selected or searched, even when the source was a PDF.
  The whole file is built in memory, so one export is capped at 64 MB; export fewer pages or a lower resolution beyond that.
- Text, Markdown, CSV and Word files are laid out on A4 pages by the app itself. A Word file keeps only its words,
  headings, bold, italics, lists and tables (cells side by side); pictures, columns, headers and footers are left out, so
  for a faithful print save it as a PDF first. Old .doc files are not read, and a text file is capped at 2 million characters.
- HEIC photos open on Android 9 or newer, iOS and macOS; on Windows and Linux they have to be saved as JPEG first.
- Password-protected PDFs open on the desktop, iOS and Android 15 (Android 11 to 14 once a system update adds it).
- Web pages: save the page as a PDF and open that.

**Platforms**
- iOS opens photos, PDFs and documents, writes PDFs and prints through the system print dialog (AirPrint). It has no IPP client of
  its own, and every sheet in a PDF it writes is a JPEG. Its shared tests pass on the iOS simulator, and the app builds,
  launches and shows its home screen there, but its screens have not been tapped through and it has never run on a
  device.

**Testing**
- The only printers it has been tried against are stand-ins that speak real IPP over real HTTP (the tests and a local
  fake). **No physical printer has been tried.**
- The 15 translations besides English were machine-written and **have not been reviewed by native speakers**. The
  Android launcher name and the iOS document-type label are not translated.

## Run, build, test

The `kotlin` (macOS/Linux) and `kotlin.bat` (Windows) scripts are self-bootstrapping wrappers: they download the pinned
toolchain on first use.

```sh
./kotlin run -m desktopApp          # desktop app (add --compose-hot-reload while editing the UI)
./kotlin run -m androidApp          # Android app, on a connected device or emulator
./kotlin test -m shared -p jvm      # the tests
scripts/check.sh                    # every platform: the iOS tests (needs Xcode), the JVM tests, the Android build, the desktop jar
./kotlin build -m androidApp -p android -v release   # release APK (needs a signing key, see below)
```

`scripts/check.sh` runs the iOS tests only when Xcode is the active developer directory (`xcode-select -p`); otherwise it
says that iOS was only compiled. To use Xcode for one run without switching:
`DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer scripts/check.sh`.

The desktop jar (`./kotlin package -m desktopApp -f executable-jar`) runs on Java 17 or newer.
`scripts/package-desktop.sh <version> <dir>` wraps it into the installer for the OS it runs on (dmg, exe or deb); CI and
releases are described in [docs/releasing.md](docs/releasing.md).

### Android signing

A release APK must be signed, and the key must stay out of the repository (`*.jks`, `*.keystore` and `keystore.properties`
are in `.gitignore`). The toolchain has a `signing` setting under `settings.android` for this; the published APKs are
instead signed after the build by `scripts/sign-apk.sh` (zipalign and `apksigner`), with the key held in GitHub secrets
when the release workflow runs.

### Android targets API 36 on purpose

From API 37, Android blocks access to the local network until the app asks for the `ACCESS_LOCAL_NETWORK` permission at
run time. MatePrint talks to printers on the local network and does not ask yet, so `targetSdk` stays at 36
([`androidApp/module.yaml`](androidApp/module.yaml)). Moving to 37 means adding that permission and a request for it.

## Privacy

MatePrint has no accounts, analytics or advertising, and sends nothing anywhere except to a printer you add. Searching for
printers sends a multicast DNS query on your local network. Files you open are read on the device. Printers, profiles and
settings are stored on the device only, and Android backup is switched off for them.

## Project layout

| Folder | What is in it |
| --- | --- |
| [`shared`](shared) | Everything shared: UI, the layout engine, IPP, PDF reading and writing. `src` is common code; `src@android`, `src@jvm`, `src@ios` and `src@jvmAndAndroid` (Android and desktop together) hold code compiled only for those platforms. |
| [`androidApp`](androidApp) | The Android application. |
| [`desktopApp`](desktopApp) | The desktop (JVM) application. |
| [`iosApp`](iosApp) | The iOS application. |
| [`docs`](docs) | [Releasing](docs/releasing.md), the [release notes](docs/release-notes) and the screenshots above. |

Where to start reading: [`Layout.kt`](shared/src/Layout.kt) (where each image goes on a sheet; the preview, the printed
page and the PDF all draw from it), [`Doc.kt`](shared/src/Doc.kt) (pages loaded one at a time, so a long PDF never has
to fit in memory), [`Ipp.kt`](shared/src@jvmAndAndroid/Ipp.kt) (the printer connection).

## Third-party licenses

The libraries MatePrint ships with, their licenses and where to find the full texts are in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
