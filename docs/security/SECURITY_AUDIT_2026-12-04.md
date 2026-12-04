# HomeCar / HomeCar+ source security review — 2026-12-04

## Scope
RC4: d43442026521aa24893a04d23a9c26d9bee6dade.
HomeCar+ Beta 2: 288013cee65db06d3f4b74e98dc255f3ccc92337.
Companion upstream: e70fb31369d33a165907bb90a4541f75d0c0318b.
This is a targeted source review, not a penetration test or security certification. No private Home Assistant instance, credentials or production traffic were used. Published APKs and release refs remain unchanged.

## Issue #1 evidence and disposition
| Finding | Evidence in RC4 | HomeCar+ | Remaining validation |
| --- | --- | --- | --- |
| File provider | Auto manifest overrides FermataContentProvider to exported=false; direct file scheme rejected in openFile | Legacy provider not copied by prepare.py | Inspect merged manifests, exercise URI grants and all exported providers with synthetic data |
| IPC | XposedEventDispatcherService checks Message.sendingUid, permits app UID and Android Auto package UID | Legacy dispatcher not copied; new projection service is exported | Validate signer/UID assumptions, registration lifecycle, new service bind and input authorization on device |
| WebView | File/content access disabled; legacy JavascriptInterface and HTTP(S) cross-origin navigation remain | HTTPS same-origin top-level navigation; origin-limited WebMessageListener, main-frame check, document-specific reply | Test redirects, POST navigation, same-origin script trust, iframe and token lifecycle, debug access |
| Geolocation | FermataChromeClient checks configured scheme/host/port before granting | Native phone permission paths differ; projection does not copy legacy ChromeClient | Audit upstream permission dispatch and test untrusted origins |
| Cleartext | Application manifest allows HTTP | Car projection requires HTTPS; upstream network_security_config.xml base-config allows cleartext and system/user CAs | Decide explicit local HTTP support policy; test redirects and network policy per surface |
| TLS trust | SecurityUtils client context uses platform default trust managers; legacy permissive trust manager is absent | Companion TLS path separate; projection uses system WebView | Legacy SSLEngine does not explicitly set endpoint identification; verify compatibility and hostname rejection before release; test mTLS separately |

## Additional scope
- Native upstream external authentication currently returns only access_token and expires_in. Access token has normal Home Assistant account permissions; origin restriction is not a sandbox against malicious code from the trusted server.
- App lock and session are checked at initialization and on token requests; previously issued tokens are not automatically revoked when lock or server selection changes.
- Debug signing and debug WebView inspection remain inappropriate for production. Release key custody, reproducible signing, backup/restore of sensitive data and inherited SDK licensing require review.
- Upstream backup rules include databases and shared preferences except session_0.xml; verify actual storage and restore behavior rather than assuming the exclusion covers every server.
- No full dependency vulnerability report yet. A version catalog alone is not a resolved dependency inventory. Local AAR and native libraries also need provenance and binary analysis.

## Candidate changes in this branch
Explicit SSL error cancellation, disable multiple windows, allowlist the fields in native auth responses, recheck active server/session/app lock after refresh. Extend JS bootstrap tests with revoke refusal, unknown message and subframe fixtures. These changes are not in Beta 2.

## Acceptance gates
- [ ] Build candidate and pass regression tests.
- [ ] Collect CodeQL SARIF and resolve/triage findings; inspect dependency inventory and scan resolved coordinates (OSV), including native/AAR provenance.
- [ ] Inspect actual merged APK manifests with static APK analysis; run device-level positive/negative tests on synthetic Home Assistant instances, invalid TLS certificates and isolated test accounts.
- [ ] Complete RC4 legacy TLS and IPC review, and document HTTP compatibility decisions.
- [ ] Check token lifetime, app lock/server switch, backup, release signing, SDK redistribution.
- [ ] Issue #1 remains open until evidence supports closure or remaining risks are explicitly tracked.

References: https://github.com/RenanEspinar/HomeCar/issues/1 ; https://docs.github.com/en/code-security/how-tos/find-and-fix-code-vulnerabilities/manage-your-configuration/codeql-for-compiled-languages ; https://google.github.io/osv-scanner/supported-languages-and-lockfiles/
