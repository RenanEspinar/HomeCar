# Alpha 1 pilot (historical)

**The current native architecture is documented in [NATIVE_INTEGRATION.md](NATIVE_INTEGRATION.md).** The new full Companion build is independent of this battery pilot.

# HomeCar Companion integration — experimental alpha 1

HomeCar is GPL-3.0. Upstream Home Assistant Android is Apache-2.0 and is referenced as a git submodule at e70fb31369d33a165907bb90a4541f75d0c0318b. Its LICENSE.md, contributor notices and third-party licenses remain with the upstream source. Do not redistribute upstream marks or use the official push service without independent review/configuration.

## What is actually integrated

- HomeCar RC4 projection and OEM input engine remain unchanged.
- An isolated Android Auto debug package, com.renanespinar.homecar.auto.companion.debug, version 2.0.0-alpha.1 (274).
- Phone settings expose Companion experimental. It registers this installation via Home Assistant's mobile_app API and sends the battery level and charging state on explicit request.
- Requires the user's saved HTTPS origin. No HTTP, redirects, custom trust manager, automatic GPS or background activity. The registration access token is not persisted. The webhook credential is encrypted with Android Keystore AES-GCM, bound to the origin. No credentials or response bodies are included in error messages. The token should be revoked after registration.
- This is an independent bridge implementation based on the documented API; the official Companion code is pinned as source but is **not yet compiled into HomeCar**.

## Build/test

Use a clean working directory or separate git worktree so the RC4 checkout is preserved.

    git fetch origin
    git worktree add ../HomeCar-Companion -b companion-local origin/feature/companion-integration
    cd ../HomeCar-Companion
    git submodule update --init vendor/home-assistant-android
    powershell -ExecutionPolicy Bypass -File .\tools\build-companion.ps1

No release APK should be published from this branch yet. Build and test on an isolated Home Assistant instance/test user. Confirm the server is HTTPS, register, verify the new Mobile App device and battery sensor, then revoke the temporary token; manual battery sync should still work. Verify forgetting local data stops further sync, invalid server URLs are refused, and Android Auto works as before. Remove the test integration server-side when finished. Registration itself creates a device tracker entity but does not report GPS.

## Remaining integration

Home Assistant Android uses its own application class, dependency injection, Kotlin/Compose, Room, WorkManager, flavor-specific components and authentication. HomeCar uses Fermata's Application and dynamic Web feature. Two application classes cannot coexist in one Android process; simply adding upstream Gradle app as a dependency does not work. Port service modules incrementally or move the projection layer onto the official app architecture. Before enabling any real location tracking, add explicit user permission/consent, foreground/background lifecycle, battery and privacy controls. Native OAuth with own client ID, refresh tokens, notification WebSocket channel, widgets, background location, sensor scheduling, app branding and security review remain unimplemented. The upstream project is not modified and does not endorse this fork.

API docs: https://contributors.home-assistant.io/companion/mobile-app-api/setup/ and https://contributors.home-assistant.io/companion/mobile-app-api/sensors/.
