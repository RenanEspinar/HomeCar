# RC3 controller validation

## Parked vehicle acceptance matrix

| Controller or mechanism | Exercise | Evidence required for acceptance | Status |
|---|---|---|---|
| BMW iDrive, rotary-only | Rotate both ways across stock controls. Nudge to media or the sidebar and return. Verify Back at history root. | Model, head unit generation, Android Auto version, observed callback versus host-only handling, one action per press. | Physical test pending, #7 |
| Mercedes-Benz ML W166 / COMAND if confirmed | Start with Automatic, then Mercedes. Compare vertical scroll versus focus, select, repeat, hold and exit. | Identify actual head unit and firmware. Record raw source/key/axis or native focus/click and actual card state. | Physical test pending, #11 |
| Mercedes-Benz MBUX | Exercise touchpad/rotary or other installed input, hybrid touchscreen and focus after touching another card. | Identify generation and installed controls. A W166 result cannot establish MBUX behavior. | Physical test pending |
| Generic rotary encoder | Exercise AXIS_SCROLL, VSCROLL/HSCROLL, fractions, reversal, fast detents and Custom direction. For a mouse-emulated wheel, explicitly select Generic. | Stable increments, correct polarity, and no actions during rotation. | Policy tested, physical source pending |
| Standard D-pad | Navigate a 2×2 grid, confirm with Center/Enter, tap Back, leave at an edge. | Compare target before and after redraw, and verify short vs held behavior. | Policy and DOM tested, projection pending |
| Native focus/click only | Enable the native button row. Navigate to Previous, Next and Select using the host. | Verify that each button is reachable, moves DOM focus, or activates the intended target exactly once. | Host exposure pending |
| Touch / hybrid | Tap, swipe, pinch, enter text, use normal Back/Exit, open/close practice, then return to touch. | No swallowed touches, no invisible overlay, correct card and no stale selection. | Full vehicle/dashboard regression pending |
| Host retains all input | Observe trace during calibration and try the native button row. | Record host pane movement and which native views, if any, can receive a click. | Limited by Android Auto if it exposes neither path |

For each vehicle, try at least 20 deliberate short selections on an innocuous helper and three long holds. Record requested, observed, missed and duplicate actions separately. Require zero unintended activations and successful pane exit. Repeat across stock button, tile, entities row and the specific custom card used by the tester. Check login/session after switching away and back, WebView history, server setting, TLS/client certificate, update check and reconnect. A result for one combination of hardware, Android Auto and card version applies to that combination only.

## Execution record

Tests ran on December 1–2, 2026, against the experimental Auto debug variant. The baseline was `main@176458b`. The APK came from a detached checkout of `12693168e56ac6c6a71876a2f4a2f4f22c9fb58e`. Later changes limited to test setup or documentation do not change the installed controller code.

| Layer | Observed result | What this establishes |
|---|---|---|
| Gradle and packaging | The clean precursor build executed all 135 tasks. The final build completed 135 tasks (12 executed, 123 up-to-date), including the app bundle, controller unit suite and instrumentation APK. Bundletool 1.18.2 validated the AAB and created a universal APK. Android Build Tools 36.0.0 verified its v3 signature, fused JS asset, application ID and version code 272. | Installable experimental artifact. The source tree and local signing credentials determine the output hash. |
| Controller policy on the JVM | 9/9 passed. Covered profile differences, custom mapping, output choice, matched releases, aliases, held/cancelled presses, rate-limited repeats, fractional detents and ambiguous calibration steps. | Interpretation of the tested raw samples. OEM delivery remains unknown. |
| Chromium DOM fixture | 27 assertions passed with Chrome Headless Shell 158.0.8127.91. Included spatial focus, nested shadow roots, single activation, same-position element replacement, modal and disabled/hidden controls, overlay hit testing and edge behavior. | DOM selection and cancellation with a controlled layout. |
| Public Home Assistant demo, simulated controller commands | Reached 102 successive controls across a view with 43 card hosts, including 33 Tiles. Traversal reached 11 open shadow levels. In a separate run, a single selection on a Tile produced exactly one click, one Lovelace action and one more-info event. | Real frontend components executed inside a local-origin Chromium fixture. The test did not command a private server, service or actuator. The demo can change. |
| Source-level regression checks | 10 comparisons against main passed. Checked manifests, WebView, JavaScript interface, update checker, chrome client, TLS/client certificates, server settings/storage and the retained-WebView restoration block. | These specific code paths retain baseline behavior at source level. Real login, certificate negotiation, touch gestures, session persistence and reconnect still require end-to-end checks. |
| Desktop Head Unit | Started the official Linux DHU 2.0 with a software display and the rotary configuration. It reported “Failed to start Google Automotive Link” when connecting to the head unit server. | No paired Android Auto projection server was available. Neither DHU rotary nor hybrid input was validated. |
| Physical head units | Zero BMW or Mercedes vehicle sessions. No OEM scan code, axis polarity or delivery assumption was accepted as a measurement. | Use the matrix above to collect parked beta results for each hardware and software combination. |

The delivered universal APK has SHA-256 `9c6dcb0bbbcc87bede8d7070c89af95bdcf560856d4f82d7550b2a6bc6f1846e`. Its debug signer certificate has SHA-256 `647d1b7605dcc670c8ae2d99ae0340471e8bfbc3d349a289c0963d267d6cc4e9`.

## Other Gradle suites

The inherited utilities suite initially failed to start because its runtime classpath omitted the JUnit Platform launcher. RC3 adds this dependency only to the test runtime. With the launcher installed, 153 utilities tests were discovered. 150 passed, two were skipped and `NetHandlerTest.testTimeout` failed. An isolated repeat also failed. The first assertion at line 110 expected a connection to an address hard-coded by the upstream test to produce a `TimeoutException`. The actual exception did not satisfy that assertion. The network implementation and that test are unchanged from the baseline.

The inherited subtitle parser tests `testGetNext` and `testSrtSubtitles` both passed. The full app test task did not finish within the final 100-second run; its last task was `:fermata:testAutoDebugUnitTest`. The remaining test, `testScheduler`, uses real-time playback and unbounded semaphore waits. Its result is unverified.

## ADB and Android System WebView

The signed universal APK and the separately signed test APK installed successfully on a software-emulated AOSP Android 11 (API 30) device. Android System WebView was 83.0.4103.120. Two instrumented tests ran. One passed: saving/reloading custom mappings, opt-in recording, 256-row retention and exclusion of an arbitrary canary string from the export. The native Enter test failed its foreground precondition. An initial run reported `inactive`; the final run with a visible dialog reported `Fixture window still covered by another window`. The AVD window trace identified a System UI ANR holding focus. After dismissing that system dialog on the disposable emulator, a further instrumentation attempt terminated with an input-dispatch timeout. Android reported that the beta MainActivity took more than 5 seconds to acknowledge a focus event. This run could not separate emulator slowdown from an application-side stall. Native ENTER delivery and its activation count remain unverified on Android. The foreground guard in production was retained. The SHA-256 of the installed base APK matched the distributed APK byte for byte.

## Lint

Unrestricted Android Lint did not finish in repeated executions on RC3 or the baseline. A timed RC3 run stopped after 240 seconds and the baseline after 260 seconds. A JVM stack sample during a longer run showed Lint computing nested union/type hashes in its effect-analysis engine. There is no complete unrestricted Lint report.

A separate run requested 15 API-compatibility, input, accessibility, WebView, resource and permission checks on both versions. Baseline produced one error and two warnings. Early RC3 produced the same error and two further warnings on the practice WebView's touch listener. The delivered build moves touch interception into the practice container and replaces an API 34-only formatting call on the inherited WebView previous/next path with the API 28-compatible equivalent. The final targeted run succeeded with zero errors and two existing accessibility warnings, in SplitLayout and SplitterView. No repository lint rule or baseline suppression was changed.

The extended run enabled the default rules except `ThreadConstraint` and `BlockingMethod` for that invocation. The baseline reported 83 errors and 177 warnings. The final branch reported 82 errors and 177 warnings. Matching findings by severity, rule, file and message (normalizing dependency-cache locations) yielded zero added findings and one removed API compatibility error. The 82 reported errors remain open, so the extended Lint task exits unsuccessfully. See the two scripts in `tests/controller/` and the [build instructions](BUILD.md).
