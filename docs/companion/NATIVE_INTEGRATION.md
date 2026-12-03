# Native Companion integration — alpha 2 (source implementation)

The earlier battery bridge remains a separate feasibility experiment. The new architecture uses the entire pinned Home Assistant Companion full flavor as the application, not a battery bridge or minimal variant. The full flavor contains the upstream GPS implementation, sensors, zone/geofencing support, native authentication, widgets, Assist, notifications, database, WorkManager, multi-server settings and Android Auto IoT templates. These features are included through upstream source, not individually reimplemented.

## Architecture
- Upstream source: vendor/home-assistant-android at e70fb31369d33a165907bb90a4541f75d0c0318b. Preserve its Application/Hilt graph and existing permissions/consent flows.
- Reproducible preparation: integrations/companion-native/prepare.py clones the pinned source into a new local build directory and applies strict, fail-fast patches. It never alters the submodule or the RC4 branch. app:assembleFullDebug compiles the combined app.
- Independent application ID com.renanespinar.homecar.companion.debug; version code 275. The upstream Kotlin namespace stays unchanged to avoid breaking generated code.
- Native Android Auto IoT service remains active. An additional disabled-by-default experimental projection adapter uses HomeCar RC4's DOM controller script and PressTracker, with BMW/Mercedes mapping and native wheel scrolling. It is a port of the engine, not the exact Fermata activity. No physical-vehicle support or host driving-state enforcement has been established.
- Phone settings configure the dashboard URL, touch/BMW/Mercedes, opt-in experimental service, and diagnostics. The configured HTTPS origin must belong to the active registered server. No native auth tokens are injected into the experimental WebView; it may require separate web login. TLS validation remains enabled, file/content access is disabled, and top-level external navigation is blocked. Native Companion authentication and official IoT mode use the same upstream database.
- New OAuth client ID and same-origin HTTPS callback under the HomeCar GitHub Pages origin. Callback is intercepted in the onboarding WebView; no auth code should be transmitted to a public site. Validate callback handling before any release.
- Default notifications: upstream WebSocket delivery (persistent connection) with Firebase token generation and messaging service disabled. Do not route messages or tokens through the official project push endpoint. A real owner-controlled Firebase configuration and compatible relay URLs are accepted together by the build script, but the relay itself is not yet deployed. Firebase delivery and rate limiting need end-to-end validation.
- Device location and sensors remain governed by the original permission/consent flows. No silent location collection is added.
- GPL-3.0 and Apache-2.0 notices are bundled; retain upstream notices, attribution and license review. The inherited projection AAR needs distribution/license review. No official endorsement is implied.

## Build requirements and status
Upstream currently pins Gradle 9.9.3 and Android compile SDK 37.2, different from RC4's SDK 36. Check upstream build-logic toolchain requirements. Python 3 and Git are needed for the preparation step.

The source changes have been committed. No Gradle build, instrumentation, native server registration, GPS, push, or OEM test has run for alpha 2. Do not publish or use in a moving vehicle. The old alpha 1 packaging script still builds its isolated battery pilot; the new build entry point is tools/build-native-companion.ps1.

## Release gates (all pending)
1. Full debug build and APK signing/package checks; dependency compatibility and license audit.
2. New OAuth client, onboarding redirect (no external code leakage), registration/revocation, secure storage and account removal.
3. GPS permission, background updates, zones, geofencing, battery and other sensors with explicit consent.
4. WebSocket and independent FCM notifications, actions, delivery in Doze and offline recovery, no official relay requests.
5. Widgets, Assist, multi-server, local and remote connectivity, mTLS and accessibility regressions.
6. Native IoT car app and parked experimental dashboard; touch, BMW, Mercedes, Back, scroll, event diagnostics and reconnect. Check host driving-state safety and compatibility.
7. Production signing, migration, branding/trademark cleanup and publication only after validation.

This is a source integration candidate, not a validated replacement for the official Companion APK or RC4.
