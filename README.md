# MatePrint

Print photos and PDFs from Android or a desktop, to a network printer or to a PDF file. One Kotlin Multiplatform
codebase, with a Compose Multiplatform UI in plain Material 3, built with the
[Kotlin Toolchain](https://kotlin-toolchain.org/latest/).

## What it does

- **Open** photos (several at once, in the order you pick them) or a PDF with the system file picker.
- **Preview** every sheet as it will print, and change the settings underneath it: paper size, orientation, margins,
  Fit / Fill / 100%, fixed photo and ID sizes, position, copies, duplex, color or black and white (with dithering),
  contrast, brightness, resolution and a page range.
- **Many pages per sheet**: a draggable bar for 1 to 16, or **Custom** for any number up to 99, laid out in
  whichever grid makes them largest, with adjustable **spacing** between them.
- **Add more files** to the open document with the + on the preview: their pages go after the current ones.
- **Print over IPP** (the protocol most network printers speak): add a printer by picking it from the ones found on your
  Wi-Fi (mDNS), or by IP address or host name. Its
  capabilities are read from the printer itself, and the job is sent as PWG-Raster (or as a PDF to a printer that only
  takes PDF). Settings the printer cannot honour are explained before you print. A printer you added can be removed from
  its Details sheet.
- **Save as PDF** is a printer like any other: it is first in the list, you pick it, set up the pages with the same
  settings and live preview (everything except duplex and copies), and the button says **Export** instead of Print. Large
  photo pages are stored as JPEG so the file stays small; text pages stay lossless.
- Added printers, saved profiles and your last settings are remembered on the device.

## Not done yet

- Only IPP over plain http, and only printers that accept PWG-Raster or PDF. A printer that takes only Apple Raster (URF)
  or JPEG is refused with a message saying so. No IPPS (TLS).
- A saved PDF holds each sheet as a picture, so text in it can't be selected or searched, even when the source was a PDF.
  The whole file is built in memory, so one export is capped at 64 MB; export fewer pages or a lower resolution beyond that.
- Discovery finds IPv4 `_ipp._tcp` printers only; others are added by address. No USB or Bluetooth.
- No job status after sending: "Sent" means the printer accepted the job.
- Plain text and the system share sheet as sources. Web pages: save the page as a PDF and open that.
- Automatic orientation picks one orientation for the whole job (whichever suits most of its pages); a document that mixes
  portrait and landscape pages prints some of them smaller. Choose Portrait or Landscape yourself to control that.
- iOS has the UI but no printing, PDF reading or PDF writing yet. It cannot be built on every machine, and this
  repository's iOS code has not been compiled or run.
- The only printers it has been tried against are stand-ins that speak real IPP over real HTTP (the tests and a local
  fake). **No physical printer has been tried.**
- Text is English only.

## Run, build, test

The `kotlin` (macOS/Linux) and `kotlin.bat` (Windows) scripts are self-bootstrapping wrappers: they download the pinned
toolchain on first use.

```
./kotlin run -m desktopApp          # desktop app (add --compose-hot-reload while editing the UI)
./kotlin run -m androidApp          # Android app, on a connected device or emulator
./kotlin test -m shared -p jvm      # the tests
./kotlin build -m androidApp -p android -v release   # release APK (needs a signing key, see below)
```

### Privacy

MatePrint has no accounts, analytics or advertising, and sends nothing anywhere except to a printer you added. Files you
open are read on the device. Printers, profiles and settings are stored on the device only, and Android backup is switched
off for them.

### Android signing

A release APK must be signed, and the key must stay out of the repository (`*.jks`, `*.keystore` and `keystore.properties`
are in `.gitignore`). The toolchain has a `signing` setting under `settings.android` for this; the published APKs were
instead signed after the build with `apksigner`.

### Android targets API 36 on purpose

From API 37, Android blocks access to the local network until the app asks for the `ACCESS_LOCAL_NETWORK` permission at
run time. MatePrint talks to printers on the local network and does not ask yet, so `targetSdk` stays at 36
([`androidApp/module.yaml`](androidApp/module.yaml)). Moving to 37 means adding that permission and a request for it.

## Layout

| Folder | What is in it |
| --- | --- |
| [`shared`](shared) | Everything shared: UI, the layout engine, IPP, PDF reading and writing. `src` is common code; `src@android`, `src@jvm`, `src@ios` and `src@jvmAndAndroid` (Android and desktop together) hold code compiled only for those platforms. |
| [`androidApp`](androidApp) | The Android application. |
| [`desktopApp`](desktopApp) | The desktop (JVM) application. |
| [`iosApp`](iosApp) | The iOS application. |

Where to start reading: [`Layout.kt`](shared/src/Layout.kt) (where each image goes on a sheet; the preview, the printed
page and the PDF all draw from it), [`Doc.kt`](shared/src/Doc.kt) (pages loaded one at a time, so a long PDF never has
to fit in memory), [`Ipp.kt`](shared/src@jvmAndAndroid/Ipp.kt) (the printer connection).
