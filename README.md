# VALE Android

VALE 1.3 (version code 4) is a standalone reconstruction of the published Vela
v1.2 Android browser because the GitHub repository contains no application
source. The original APK was a Kotlin AndroidX app using Android WebView and
the WireGuard tunnel library. This reconstruction uses Java with the same
WebView engine and package ID (`com.example.vela`); it is not source-compatible.

## Build

Install Android SDK Platform 36 and Build Tools 36.0.0, then run:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The standalone APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
It uses a new debug signing key and **cannot update an installed v1.x APK**.
Uninstall the existing app before installing this reconstruction. No prior app
data or source signing key is available to migrate. The project keeps the
original minimum Android version (API 24) and targets API 36.

## Privacy and features

- WebView navigation is HTTPS-first; certificate errors are not bypassed.
- Browsing state is kept in memory. No history, recently visited sites, or
  session restoration is written. Cookies default off; the optional session
  cookie switch is cleared on exit and third-party cookies remain blocked.
- A small built-in host list blocks common tracker requests. This is not a
  comprehensive tracker list.
- A custom dark VALE homepage shows the date, time, and saved bookmarks. A short
  startup fade respects Android's animator-duration setting.
- Up to 12 tabs can be created, switched, duplicated, and closed; tabs and their
  back stacks exist only in memory and are discarded when VALE exits.
- Bookmarks can be added, edited, searched, opened, and removed. They are stored
  separately from browsing state.
- Downloads use Android DownloadManager. Unsupported and non-HTTPS downloads
  are rejected. Download notifications use Android's notification permission.
- Website pop-ups and geolocation/media permissions are denied by default.
- Shared links use the Android share sheet. Android predictive back is handled.
- The VPN button uses the official WireGuard tunnel library and requires the
  user to import a WireGuard configuration and approve Android's VPN prompt.
  Configuration data is encrypted with an Android Keystore AES-GCM key.
  The connected label is shown only after the backend reports an UP tunnel.

## Known limitations

This is a standalone reconstruction, not a source-compatible update. There is
no VPN provider account, server directory, country metadata, or region-block
detection, so VALE does not automatically switch VPN locations. WireGuard
connectivity requires a valid configuration supplied by the user and has not
been verified against a live VPN endpoint in this build environment.

Android WebView does not provide Chrome extensions or browser-native network
inspection. VALE does not advertise extension support. Developer debugging is
opt-in and uses WebView's Android debugging interface. Tab groups, swipe
switching, pinning, mute controls, bookmark folders/import/export, biometric
lock, and cross-device sync are not implemented. The cookie control is
session-wide; there are no per-site permission controls. Bookmarks are local
and are not browsing history.

There is no VPN provider account or country directory, no reliable generic
region-lock detector, no automatic reconnect, and no VPN duration display.
Country switching requires user-provided provider configuration and is not
implemented. VPN connection behavior was not tested against a live endpoint.

Validation on this machine: 3 focused JVM tests pass, Android lint passes with
two advisories (API 37 is available, while this build targets API 36), and the
debug APK builds for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`. Its size
is 16,593,261 bytes versus 14,510,030 bytes for the v1.2 APK (+14.4%); runtime
RAM, CPU, battery, UI/device-size behavior, and installation were not measured
because no Android device or emulator is available.

The APK is debug-signed and intended for sideloaded evaluation, not Play Store
distribution. Its signing identity differs from the existing releases.
