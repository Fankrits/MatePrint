# Third-party notices

MatePrint is built on the open-source components below. The licenses come from each library's published POM for the exact version that ships; the full texts are in each project's repository (linked) and, for the Apache libraries, inside their jars. Nothing here is modified. "Desktop" means the `.dmg`, `.exe` and `.deb` installers; the Android and iOS apps use the matching subset.

## Apache License 2.0

<https://www.apache.org/licenses/LICENSE-2.0>

| Component | Version | Project |
| --- | --- | --- |
| Kotlin standard library | 2.5.0 | <https://kotlinlang.org> |
| kotlinx.coroutines, serialization, datetime, io, atomicfu | 1.11.0, 1.13.0, 0.7.1, 0.9.3, 0.28.0 | <https://github.com/Kotlin> |
| Compose Multiplatform (runtime, foundation, material3, ui, animation, components-resources) | 1.13.0 | <https://github.com/JetBrains/compose-multiplatform> |
| AndroidX / JetBrains AndroidX forks (lifecycle, savedstate, navigationevent, collection, annotation, graphics-shapes, activity) | see `libs.versions.toml` | <https://developer.android.com/jetpack> |
| Skiko (desktop renderer) | 0.156.1 | <https://github.com/JetBrains/skiko> |
| JetBrains annotations, JBR API, Compose Hot Reload annotations | 23.0.0, 1.9.0, 1.2.0 | <https://github.com/JetBrains> |
| JSpecify, Poko annotations | 1.0.0, 0.23.2 | <https://github.com/jspecify/jspecify>, <https://github.com/drewhamilton/Poko> |
| Multiplatform Settings | 1.3.0 | <https://github.com/russhwolf/multiplatform-settings> |
| JmDNS (printer discovery) | 3.6.5 | <https://github.com/jmdns/jmdns> |
| Apache PDFBox, FontBox, PDFBox-IO (desktop) | 3.0.8 | <https://pdfbox.apache.org> |
| Apache Commons Logging (desktop) | 1.4.0 | <https://commons.apache.org/proper/commons-logging> |
| Java Native Access, JNA Platform (desktop). Dual-licensed `Apache-2.0 OR LGPL-2.1-or-later`; used under Apache-2.0 | 5.19.1 | <https://github.com/java-native-access/jna> |
| Material Color Utilities (inside MaterialKolor) | 6.1.0 | <https://github.com/material-foundation/material-color-utilities> |

Copyright lines, as written in the shipped jars: Commons Logging "Copyright 2001-2026 The Apache Software Foundation"; PDFBox-IO "Copyright 2002-2026 The Apache Software Foundation"; FontBox "Copyright 2008-2026 The Apache Software Foundation" and "Copyright (c) 2006-2007, www.fontbox.org"; PDFBox "Copyright (c) 2002-2007, www.pdfbox.org" and, for its bundled Unicode data, "Copyright 1991-2015 Unicode, Inc.". Their full LICENSE and NOTICE files are inside the jars.

## MIT License

| Component | Version | Project |
| --- | --- | --- |
| HP jipp (IPP client) | 0.7.18 | <https://github.com/HPInc/jipp> |
| FileKit (file and folder pickers) | 0.17.1 | <https://github.com/vinceglb/FileKit> |
| MaterialKolor (theme colors; also bundles Apache-2.0 Material Color Utilities) | 6.1.0 | <https://github.com/jordond/materialkolor> |
| colormath (used by MaterialKolor) | 3.7.1 | <https://github.com/ajalt/colormath> |
| SLF4J API | 2.0.19 | <https://www.slf4j.org> ("Copyright (c) 2004-2023 QOS.ch") |
| dbus-java (Linux file dialog) | 5.2.2 | <https://github.com/hypfvieh/dbus-java> |

Each project's own `LICENSE` file, linked above, holds its copyright line and the MIT permission notice: "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software ... The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND."

## Eclipse Public License 2.0

Logback Classic and Core 1.6.8 (desktop only), dual-licensed `EPL-2.0 OR LGPL-2.1-only`; used under EPL-2.0 (<https://www.eclipse.org/legal/epl-v20.html>). Unmodified; source: <https://github.com/qos-ch/logback>. Copyright (C) 1999-2024, QOS.ch.

## Bundled native code and runtime

- **Skia, HarfBuzz and friends** are compiled into Skiko's native library on desktop (Skia is BSD-3-Clause); see <https://github.com/JetBrains/skiko>.
- **OpenJDK runtime** in the desktop installers (`jpackage`) is GPL-2.0 with the Classpath Exception, unmodified; its notices are in the `legal/` folder inside the installed app. Source: <https://openjdk.org>.
