# HomeCar+ 2.0.0-beta.3 — experimental stability candidate

Build 286. Based on Beta 2 (build 285) and the existing projection startup investigation for issue #22. This is a candidate, not a verified public release.

## Changes

- Added bounded, local startup-stage diagnostics, including configuration, WebView creation and secure bridge initialization. In phone settings, select **HomeCar+ copy startup diagnostics** after reproducing the issue while parked. No server URL or token is included. Storage is serialized off the projection main thread; diagnostic errors must not interrupt projection.
- Display a status message when dashboard initialization fails instead of silently leaving the user at a black screen, where the projection host permits it. SDK-level startup failures before the activity is created may still close the app.
- Removed LeakCanary from the distributed debug build using the pinned upstream `noLeakCanary` setting. CI also checks the merged APK manifest.
- Keep the existing HTTPS origin restrictions, Companion app-lock policy and authenticated server/session checks. No weakening of TLS or host validation.

## Installation and issue #23

Use the existing [Android Auto installation guide](../INSTALACION_ANDROID_AUTO.md), including KingInstaller with Shizuku where appropriate and Android Auto developer settings / Unknown sources. This may help with launcher discovery; it is not a confirmed fix and does not guarantee that a particular host will accept the app. There is no manual registration command. Keep RC4 available as a separate fallback. Use only while parked.

Package: `com.renanespinar.homecar.companion.debug`. If the debug signing certificate differs from the existing installation, Android may reject an in-place update; uninstalling deletes local app data and requires onboarding again.

## Validation gate (not yet completed)

- CI must pass pinned source preparation, assembly, auth bootstrap tests, controller unit tests, APK package/version/signature and manifest checks.
- Parked Android Auto DHU and real head-unit tests: cold and warm starts; wired and wireless; Nabu Casa HTTPS and direct HTTPS; repeated disconnect/reconnect; no app lock bypass; default dashboard and custom path; no unintended controller action.
- Issue #22: ask the reporting user to repeat the Beta 2 reproduction and share the startup diagnostics, with wired vs wireless results. Keep open until confirmed.
- Issue #23: confirm installation method, launcher visibility and successful projection on the reported Android 14 de-Googled device. Keep open until confirmed.
- Verify APK signing continuity, upstream notices, inherited projection SDK redistribution terms and safety before publishing a public release.

## Attribution

Independent experimental fork of Fermata (GPL-3.0) and Home Assistant Android (Apache-2.0), pinned at e70fb31369d33a165907bb90a4541f75d0c0318b. Not an official Home Assistant or Google product. No certification or feature-parity claim.
