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

./scripts/i18n.py
./kotlin test -p jvm
./kotlin build -p android
./kotlin package -m desktopApp -f executable-jar
echo "All platforms OK"
