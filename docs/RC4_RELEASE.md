# HomeCar 1.0.0 RC4 — release candidate

Version code: 273. Source branch: feature/universal-controller-engine.

## Changes

- Updated HomeCar vector launcher and projection icon.
- First-run and reset open a bundled offline welcome page. A public GitHub Pages copy is in docs/index.html; enable Pages separately.
- The phone settings expose touchscreen, BMW iDrive and Mercedes-Benz COMAND. OEM confirmation uses the focused DOM element; calibration, pointer and virtual button settings are no longer public.
- Advanced diagnostic export remains opt-in.
- A main-frame network error can open a local retry page; TLS checks are not bypassed.
- Existing configured server and BMW/Mercedes preferences are retained.

## Validation

The maintainer reported successful rotation/scroll, four directional movements, activation and back in both OEM profiles on DHU, on the preceding RC3 engine (f2a5032). RC4 UI and onboarding have not yet been built or tested. Verify touch, clean install, upgrade, server reset, offline first launch, network failure/retry and both rotary profiles before publishing. Actual parked vehicle testing is still required.

## Packaging and publication

Use an AAB with the fused web module, not a base APK. For local regression, use the existing local test key and auto.debug package. For distribution, use a securely retained release keystore with consistent package identity. Never commit the private signing key or its passwords. The local test signer is not a production signer.

Publish a universal APK only after build, signature and package verification, and regression tests. Mark v1.0.0-rc.4 as a pre-release until physical vehicle testing is complete. Existing test packages and production packages may coexist or require migration, depending on application ID and signer.

GitHub Pages: select the intended branch and /docs in repository Settings → Pages. The APK itself does not depend on Pages being enabled.
