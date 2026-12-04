# HomeCar+ 2.0.0-beta.2 — public beta candidate

HomeCar+ brings Home Assistant Companion for Android and HomeCar's Android Auto dashboard together in a single, independent open-source app.

## What's new

- Corrected HomeCar+ artwork: blue house, three white connected nodes and front-facing car. The same vector geometry is used in the phone and car launcher and native splash. Beta 1's alternative icon is superseded.
- Native Companion full-flavor Android foundation: device registration, sensors, location/zone tracking, widgets, Assist and mobile app services. These upstream capabilities are included, but not all have been validated in this fork.
- One login on the phone; Android Auto reuses the registered server's authenticated session.
- Default Home Assistant dashboard opens automatically; optional custom dashboard path.
- Light/dark theme preference from Companion or Android.
- Touchscreen and experimental BMW iDrive / Mercedes-Benz COMAND controller profiles.
- Persistent WebSocket notification delivery; independent Firebase push infrastructure is not configured in this build.

## Validation and installation

Alpha 10 was reported working by the maintainer in Android Auto Desktop Head Unit, including shared login, dark theme and default dashboard routing. Beta branding and the new binary require a smoke test. Controller behavior, background sensors, notification delivery, performance and real head-unit compatibility need further testing.

This is a debug-signed experimental beta, not a replacement for stable HomeCar 1.0 RC4. The package is com.renanespinar.homecar.companion.debug (build 285). Different CI signing certificates may require uninstalling a previous experimental installation, which erases its local data. RC4 and the official Companion app use different package identities. Configure your registered HTTPS Home Assistant server on the phone. App lock prevents projection in this build.

For parked use and testing only. No guarantee of Android Auto availability, certification, or compatibility. Do not use distracting controls while driving.

## Attribution and distribution

Independent fork, not an official Home Assistant or Google product. Home Assistant and associated marks belong to their respective owners. Based on Fermata (GPL-3.0) and Home Assistant Android (Apache-2.0), pinned at e70fb31369d33a165907bb90a4541f75d0c0318b. Source and build instructions are in this repository's feature/companion-integration branch. Review the inherited projection SDK redistribution terms, retained notices, branding and signing before publishing the APK. Do not claim feature parity or certification.
