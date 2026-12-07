#!/usr/bin/env bash
# Builds the desktop installer for the OS this runs on: .dmg (macOS), .exe (Windows) or .deb (Linux).
# Usage: scripts/package-desktop.sh <version> <output dir>
# Needs a JDK on PATH (for jpackage): 27 for macOS (older ones refuse a 0.x version there), 21 or newer elsewhere.
# On Windows it also needs the WiX Toolset 3.
# The installers are not code-signed: macOS and Windows warn about an unknown publisher on first open.
set -euo pipefail
cd "$(dirname "$0")/.."

version=${1:?usage: scripts/package-desktop.sh <version> <output dir>}
out=${2:?usage: scripts/package-desktop.sh <version> <output dir>}
mkdir -p "$out"
out=$(cd "$out" && pwd)

case "$(uname -s)" in
  Darwin) os=macos type=dmg ;;
  Linux) os=linux type=deb ;;
  MINGW* | MSYS* | CYGWIN*) os=windows type=exe ;;
  *) echo "Unsupported OS: $(uname -s)" >&2; exit 1 ;;
esac
case "$(uname -m)" in
  arm64 | aarch64) arch=arm64 ;;
  *) arch=x64 ;;
esac
kotlin=./kotlin
if [ "$os" = windows ]; then
  kotlin=./kotlin.bat
  # Git Bash's GNU tar cannot unpack the toolchain (it reads C: as a remote host); Windows' own tar can.
  PATH="/c/Windows/System32:$PATH"
fi

"$kotlin" package -m desktopApp -f executable-jar
jar=build/tasks/_desktopApp_executableJarJvm/desktopApp-jvm-executable.jar

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/in" "$work/out"
cp "$jar" "$work/in/"

# Each OS wants its own icon format; the source is the Android launcher icon (desktopApp/resources/icon.png).
png=desktopApp/resources/icon.png
case "$os" in
  macos)
    # icns wants an iconset of exact sizes (name:pixels); the 192 px source is scaled to each.
    mkdir "$work/icon.iconset"
    for entry in icon_16x16:16 icon_16x16@2x:32 icon_32x32:32 icon_32x32@2x:64 icon_128x128:128 icon_128x128@2x:256 icon_256x256:256; do
      sips -z "${entry#*:}" "${entry#*:}" "$png" --out "$work/icon.iconset/${entry%:*}.png" > /dev/null
    done
    iconutil -c icns "$work/icon.iconset" -o "$work/icon.icns"
    icon="$work/icon.icns" ;;
  windows)
    # An .ico can hold a PNG as is: 6 bytes header + 16 bytes entry + the PNG.
    py=$(command -v python3 || command -v python)
    "$py" - "$png" "$work/icon.ico" <<'PY'
import struct, sys
png = open(sys.argv[1], 'rb').read()
w, h = struct.unpack('>II', png[16:24])
entry = struct.pack('<BBBBHHII', w % 256, h % 256, 0, 0, 1, 32, len(png), 22)
open(sys.argv[2], 'wb').write(struct.pack('<HHH', 0, 1, 1) + entry + png)
PY
    icon="$work/icon.ico" ;;
  linux) icon="$png" ;;
esac

args=(
  --type "$type" --name MatePrint --app-version "$version" --vendor Fankrits
  --description "Print photos and PDFs, several pages to a sheet"
  --input "$work/in" --main-jar desktopApp-jvm-executable.jar --dest "$work/out" --icon "$icon"
  # The jar is a Spring-style fat jar, so jpackage cannot see which JDK modules the libraries inside need.
  --add-modules "java.desktop,java.logging,java.management,java.naming,java.net.http,java.sql,java.xml,jdk.unsupported,jdk.crypto.ec"
  --java-options --enable-native-access=ALL-UNNAMED
)
case "$os" in
  macos) args+=(--mac-package-identifier com.fankrits.mateprint --mac-package-name MatePrint) ;;
  windows) args+=(--win-menu --win-shortcut --win-dir-chooser --win-per-user-install
    --win-upgrade-uuid 6f2d0c1e-5b8a-4e0c-9a1d-3c7b2f4e8a90) ;;
  linux) args+=(--linux-shortcut --linux-menu-group Graphics --linux-app-category graphics
    --linux-deb-maintainer "Fankrits <fankrits@users.noreply.github.com>") ;;
esac

jpackage "${args[@]}"

built=$(ls "$work/out"/*."$type" 2> /dev/null || true)
if [ -z "$built" ]; then
  echo "jpackage made no .$type (see its message above). On macOS an older JDK refuses a version that starts with 0, so use JDK 27." >&2
  exit 1
fi
dest="$out/MatePrint-$version-$os-$arch.$type"
mv "$built" "$dest"
echo "Built $dest ($(du -h "$dest" | cut -f1))"
