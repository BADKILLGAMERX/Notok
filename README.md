# VALE — Android Privacy Browser

VALE is an Android privacy browser built on Android WebView. It keeps browsing
state in memory and does not save browsing history or recently visited sites.
The latest stable release is VALE 1.4. The `main` branch contains a VALE 1.5
development build with bookmarks, downloads, an expanded opt-in page inspector,
temporary console/request capture, and encrypted user-imported WireGuard VPN
profiles. VALE does not operate VPN servers or support Chrome extensions.

[Download VALE 1.4 for Android](https://github.com/BADKILLGAMERX/Notok/releases/download/v1.4/app-debug.apk)
· [Release notes](https://github.com/BADKILLGAMERX/Notok/releases/tag/v1.4)

## VALE Android browser FAQ

**Does VALE save browsing history?** No. VALE does not persist browsing
history, recently visited sites, or session data.

**Which browser engine does VALE use?** VALE uses Android WebView.

**Does VALE include a free VPN service?** No. VALE can connect using a
user-imported WireGuard profile from a VPN provider; free plans and server
availability are controlled by that provider.

**Does VALE support Chrome extensions?** No. Android WebView does not provide
the WebExtensions APIs required for browser extensions.

**Does VALE have developer tools?** The VALE 1.5 development build includes an
opt-in in-app page inspector for element attributes, computed styles, box
metrics, temporary CSS edits, JavaScript expressions, console messages, and
limited request observations. Remote debugging can connect an authorized
Android device to desktop Chrome DevTools over USB.

VALE 1.5 (version code 6) updates the standalone Android reconstruction of the
published Vela v1.2 browser. The GitHub repository did not contain the original
application source. APK inspection identified the original WebView engine and
package ID (`com.example.vela`); this project retains both and uses Java with
AndroidX. It is not a rebuild of the browser engine.

## Build

Install Android SDK Platform 36 and Build Tools 36.0.0, then run:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
The application ID and minimum Android version (API 24) are preserved. This
standalone reconstruction uses a debug signing identity. Its signing
certificate matches the published v1.4 stable release and v1.3 preview, so the
v1.5 development build is eligible to update those builds in place. The
original v1.0-v1.2 releases use a different signing identity and cannot be
updated by this build. **v1.5 is a fresh install for
v1.0-v1.2 users:** Android requires uninstalling the old app first, which
erases its local bookmarks and other app data. VALE has no bookmark export
feature, so preserve any needed links before uninstalling. This APK remains
debug-signed; no production signing key or original source was available.

## Privacy and features

- WebView navigation upgrades HTTP input to HTTPS; certificate errors are not
  bypassed. A small built-in host list blocks common tracker requests, not a
  comprehensive tracker list.
- Browsing state is memory-only. VALE does not save history, recently visited
  sites, or sessions. Cookies default off; optional first-party cookies are
  cleared when VALE exits, and third-party cookies stay blocked.
- The custom VALE homepage displays the date, time, and saved bookmarks, never
  recently/frequently visited sites. Startup uses a brief logo animation and
  respects Android's animator-duration setting.
- Up to 12 in-memory tabs can be switched, duplicated, and closed. There is no
  session restoration or history database.
- Bookmarks remain separate from browsing activity. Downloads use Android
  DownloadManager; non-HTTPS and unsupported downloads are rejected.
- Website pop-ups and geolocation/media permissions are denied by default.
  Shared links use Android's share sheet.
- The redesigned settings sheet groups privacy, browsing, VPN, and developer
  controls. The in-app page inspector can pick a main-frame element, display
  filtered DOM attributes and computed styles/box metrics, apply or reset
  temporary CSS, show console messages and limited request observations, and
  run an explicitly entered JavaScript expression after a first-use warning.
  Captured console and request entries are bounded in-memory data, only
  collected while the inspector is open, and cleared when it closes. Request
  URLs omit credentials, query strings, and fragments; console text may still
  contain page-provided data. It adds no JavaScript bridge and does not save
  inspected content. Run expressions only on pages you trust.
- Remote WebView debugging remains a separate, opt-in Android debugging
  feature. Settings explain how to connect desktop Chrome DevTools through an
  authorized USB debugging session. The in-app request view is not a full
  network monitor: WebView does not expose response status, headers, bodies, or
  reliable request timing through this implementation. The in-app inspector
  also has no storage inspector, responsive viewport controls, or cross-origin
  iframe inspection.
- VPN uses the official WireGuard tunnel backend and Android's VPN consent.
  Multiple user-imported profiles are stored with AES-GCM using the existing
  Android Keystore key. The v1.3 encrypted single-profile file is migrated to
  the profile manager on first access and removed only after successful
  migration.
- VALE does not operate a VPN service or provide free servers. Users can import
  standard WireGuard `.conf` profiles from a provider that offers them. Free
  plans may require an account and restrict locations or usage; provider terms
  apply. The profile manager links to an example provider setup guide but does
  not integrate with that provider or guarantee free availability.

## Known limitations

VPN profiles must be supplied by the user. There is no provider directory,
automatic reconnect, connection-duration display, smart region detection, or
automatic country switching. VALE never changes a location without user
action, and profile changes require disconnecting first. VPN connections were
not tested against a live endpoint in this environment.

Android WebView does not provide Chrome extension APIs; VALE does not advertise
extension support. Tab groups, swipe tab switching, pinning/muting, bookmark
folders/import/export, biometric lock, per-site permissions, and cross-device
sync are not implemented. There is no device or emulator available here, so
runtime UI, upgrade installation, memory/CPU/battery use, and performance
comparisons have not been measured.

## Validation

`testDebugUnitTest`, `lintDebug`, and `assembleDebug` all pass. Seven JVM tests
pass, including CSS-value safety and DevTools URL-redaction checks. Lint
reports zero errors and two existing SDK advisories: target SDK 36 while API
37 is available, and compile SDK 36 while API 37 is available.

The version 1.5 development APK is 16,718,829 bytes, about 0.3% smaller than
the v1.4 stable APK (16,764,775 bytes). No Android device or emulator is
attached, so installation/upgrade, runtime memory/CPU/battery, animation
behavior, and live VPN connections were not tested or measured. The APK is
debug-signed and intended for sideloaded evaluation, not Play Store
distribution.
