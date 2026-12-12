# CI and releases

## What runs when

| Workflow | Runs on | Does |
| --- | --- | --- |
| [`ci.yml`](../.github/workflows/ci.yml) | every pull request, every push to `main`, by hand | `scripts/check.sh` on a Mac (iOS compiles and its tests run, JVM tests, Android build, desktop jar), the JVM tests on Linux and Windows, and a lint of the workflow files |
| [`release.yml`](../.github/workflows/release.yml) | a pushed tag `v*`, or by hand as a **dry run** | CI again as a gate, then the Android APK, a dmg, an exe and a deb, then (tags only) a GitHub release with all of them and `SHA256SUMS.txt` |

[`dependabot.yml`](../.github/dependabot.yml) keeps the actions up to date weekly. Library versions live in `module.yaml`
and `libs.versions.toml`, which Dependabot does not read.

## One-time setup: the signing secrets

The workflow signs the APK with the release key, so the key goes into the repository's secrets (Settings, Secrets and
variables, Actions). The key stays out of git; a GitHub secret can be used by workflows but not read back.

```
base64 -i path/to/release.jks | gh secret set ANDROID_KEYSTORE_BASE64
gh secret set ANDROID_KEYSTORE_PASSWORD        # asks for the password
```

The key's alias must be `mateprint` and its password the same as the store's. Without the secrets a tag build fails on
purpose. A dry run never uses them: it signs with a throwaway key (its APK must not be installed over a real release),
because the artifacts of a dry run can be downloaded by anyone who can see the repository.

## Making a release

1. In [`androidApp/module.yaml`](../androidApp/module.yaml) raise `versionName` and, always, `versionCode` (Android only
   updates an app when it goes up). Update the iOS version in the Xcode project to match.
2. Optional: write the notes in `docs/release-notes/v<version>.md`. Without that file GitHub generates them from the pull
   requests and commits since the last release (grouped by [`.github/release.yml`](../.github/release.yml)).
3. Merge to `main`, then do a **dry run**: Actions, Release, Run workflow. It builds every download and publishes
   nothing; the files are kept for 14 days under the run's Artifacts.
4. Tag and push:
   ```
   git tag v0.5.0 && git push origin v0.5.0
   ```
   The workflow stops early if the tag is not `v` plus `versionName`, or if `versionCode` is not higher than the previous
   release's. Versions that start with `0.` are published as pre-releases.

## What the downloads are

`scripts/package-desktop.sh <version> <dir>` builds the installer for the OS it runs on with `jpackage` (it bundles its own
Java runtime, so users need no Java). `scripts/sign-apk.sh` aligns and signs the APK. Both can be run locally.

## Not done

- **Code signing of the macOS and Windows installers.** They install, but each OS warns about an unknown publisher.
  Fixing that means an Apple Developer ID (and notarization) and a Windows code-signing certificate, both paid.
- **iOS.** No IPA is built: that needs an Apple developer account and signing. `scripts/check.sh` on the Mac runner does
  compile the iOS code and run its tests.
- **Intel Macs, Windows on Arm, Linux on Arm.** One installer per OS, for the runner's CPU (Apple silicon, x64, x64). Add
  a matrix entry per CPU when someone needs it.
- **Auto-update** and **dependency caching** (the toolchain's cache is over 4 GB, so restoring it is no faster than
  downloading).

## Not yet run on GitHub

Written and checked here (the workflow files pass `actionlint`, the dmg was built and its app started, the APK was signed
and verified, the version checks were run against the real tags), but the Windows and Linux installers, the Android build
on a Linux runner and the publish step have never run: do a dry run before the first tag and expect to adjust.
