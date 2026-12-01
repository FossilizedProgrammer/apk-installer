# APK Installer

A small, dependency-free Android app that installs any APK and produces a detailed error log when installation fails.

**Languages:** [English](README.md) · [فارسی](README.fa.md) · [Русский](README.ru.md) · [中文](README.zh.md) · [Español](README.es.md)

## Features

- Pick any `.apk` file with the system file picker, or open/share an APK with this app.
- Installs through Android's official `PackageInstaller` API.
- Shows the final `PackageInstaller` status code and system message.
- Records APK details: package name, version, min/target SDK, size, ABI, and SHA-256 signing certificate.
- Compares the selected APK with the installed package to catch signature changes, downgrades, and missing packages early.
- Logs device information and the unknown-sources permission state.
- Lets you copy, share, or clear the install log.
- Built-in language selector: English, Persian, Russian, Simplified Chinese, and Spanish.
- English is the default language. The selected language is saved and restored on the next launch.
- Supports Android 8.0 (API 26) and newer.

## Requirements

- Android 8.0 (API 26) or newer.
- Permission to install unknown apps for this installer.
- Java 17+ and Android SDK 35 to build from source.

## Build

```bash
cd /home/me/Music/2

JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 \
  ./gradlew :app:assembleRelease
```

The universal release APK is written to:

```text
app/build/outputs/apk/release/app-release.apk
```

A convenience copy is kept at:

```text
dist/ApkInstaller-1.0-universal.apk
```

The release build is signed with the local debug key so it can be installed directly. Replace the signing configuration before publishing it.

## Install

Using adb:

```bash
adb install -r dist/ApkInstaller-1.0-universal.apk
```

Or copy the APK to the phone and open it with a file manager. Android will ask you to allow installs from this source the first time.

## Usage

1. Open **APK Installer**.
2. Tap **Choose APK file** and select the APK you want to install.
3. If the app shows **Allow installs from unknown sources**, tap it and enable the permission.
4. Tap **Install** and confirm the system installation dialog.
5. Check the install log at the bottom of the screen:
   - On success, the log shows the final status and the installed package.
   - On failure, the log shows the status code, system message, APK signature, package version, device details, and a hint for getting the full system log.

### Changing the language

Tap the language button at the top right of the screen and choose English, فارسی, Русский, 中文, or Español. The change is applied immediately and saved for future launches. English is used when no language has been selected yet.

## Reading the log

The log is kept in the app cache and is also shown in the app. Use **Copy log** or **Share log** to save or send it.

For a complete system-level log, connect the phone with adb and run:

```bash
adb logcat -d -s PackageManager PackageInstaller installd > install-log.txt
```

Common status codes:

| Code | Meaning |
| --- | --- |
| `STATUS_SUCCESS (0)` | Installation succeeded. |
| `STATUS_FAILURE_BLOCKED (2)` | Blocked by the system, device policy, or the user. |
| `STATUS_FAILURE_ABORTED (3)` | Cancelled or ended abnormally. |
| `STATUS_FAILURE_INVALID (4)` | APK is invalid or incompatible. |
| `STATUS_FAILURE_CONFLICT (5)` | Conflict with the installed package (usually a different signature or a downgrade). |
| `STATUS_FAILURE_STORAGE (6)` | Not enough storage or a storage problem. |
| `STATUS_FAILURE_INCOMPATIBLE (7)` | Incompatible with this device or Android version. |

## Limitations

- Installs a single APK. Split APKs, `.apks`, and `.xapk` bundles are not supported.
- Cannot bypass Android signing checks. Updating an app with a different signing key requires uninstalling the old app first.
- Cannot bypass a higher installed version code; Android normally rejects downgrades.
- Some manufacturer ROMs add extra confirmation steps or restrict background installs.
- The log covers the installer and `PackageInstaller` result. Full system-level details still require adb/logcat.

## Project layout

```text
app/src/main/java/com/niloofar/apkinstaller/
  MainActivity.java          UI, APK picker, install flow, language selector
  LocaleHelper.java          Saved app language and locale configuration
  InstallLog.java            In-memory/file log and sharing
  ApkInspector.java          APK metadata and installed-package comparison
  InstallResultReceiver.java Receives PackageInstaller results
app/src/main/res/
  values/strings.xml         English (default)
  values-fa/strings.xml      Persian
  values-ru/strings.xml      Russian
  values-zh/strings.xml      Simplified Chinese
  values-es/strings.xml      Spanish
  layout/activity_main.xml   Main screen
```
