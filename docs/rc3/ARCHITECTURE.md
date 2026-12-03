# RC3 · Projected controller input

HomeCar runs the Lovelace frontend in a WebView on the phone. The legacy projection service in the Auto flavor returns a `MainCarActivity` to the projection SDK. `CarService` has no callback that supplies a stream of vehicle scan codes. A raw event, native focus change, semantic click or Back callback are different observations. An absent callback cannot tell us what the OEM sent to the host.

## Audit of the published sources

Audited `main@176458b`, the RC2 tag and merged PR #16 (`7e89582`), and the three commits of open PR #8 (`fb5c944`, `6b88798`, `48b79bb`; merge base `320b193`). The official repository advertised main as its only branch at audit time. RC2 and the earlier beta tags, both pull refs, the issue list and Git history were inspected. Post-RC2 changes on main primarily affect distribution and documentation.

| Evidence | Consequence |
|---|---|
| In RC2, `MainCarActivity.getCurrentFocus()` returns null regardless of the focused view. Its key-up delegate supplies `super::onKeyDown` as fallback. | Application-side focus queries fail. An unhandled release may call the down handler. Both defects can be established from source. |
| The inherited optional D-pad cursor schedules movement, performs coordinate touches and consumes certain directional events. `MainActivityDelegate` also calls Fermata's key-action handler. | Running these alongside a control-level confirmation path would give two owners to one gesture. The dashboard must claim the whole gesture or yield. |
| RC2's WebView adds a focus stylesheet in the outer document. It provides neither an ordered dashboard-control model nor a mapping for delivered rotary scroll. | Ordinary WebView scrolling and browser focus can occur without selecting a Lovelace control. CSS in the outer document does not style arbitrary shadow descendants. |
| PR #8 introduced native per-control focus views, open-shadow discovery and pane handoff. Its `clickIndex` republishes on a disconnected element and retries the same ordinal. Its focus traversal wraps, and its different interception sites have no shared press ownership. | Reordering can associate an old native index with another live control. RC3 retains identity and aborts when the original element is gone. A small native button row also avoids exporting dashboard bounds through a new JavaScript interface. |
| #7 describes a BMW on which tilting scrolls or traps focus. #11 describes a Mercedes on which scrolling works but activation does not. The Mercedes tester identified an ML W166 in #7. | These are observations on the earlier app. Neither report supplies an input trace. The original key code, OEM mapping and the exact event delivery on COMAND or MBUX remain unknown. |

The touch-only back button in RC2 addressed #15. The retained dashboard root and reload policy were introduced for #6. Client certificate selection in #12, launcher visibility in #9/#10 and coexistence in #14 have separate failure modes. RC3 changes the controller path, adds phone settings and notifies it of document navigation. It leaves the existing WebView settings, session storage, certificate selection, update checker and server writes on their existing paths.

## Event ownership

| Incoming observation | Owner and result |
|---|---|
| Key delivered to the projected root or to a CarActivity key callback | `ControllerSurface` normalizes it through `InputPolicy`. `PressTracker` owns down/repeat/up by device, key and down time. Native Back/Exit and the optional buttons keep their own target. Menus, text editing, fullscreen, the phone and mirror mode retain their existing handlers. |
| Matching release | One confirmation for a matched, short press. Repeated, cancelled, orphan or long releases do not confirm. Repeated directions are limited to one step per 100 ms. Two genuinely separate fast presses remain separate. Aliases with the same device and down time are suppressed. Distinct-looking events from a host cannot always be correlated. |
| Rotary scroll | Only ACTION_SCROLL and an allowed source are intercepted. AXIS_SCROLL, VSCROLL and HSCROLL are checked in that order. Fractional steps accumulate within one device/source/axis stream for 350 ms. Work is capped at eight detents per sample. Positive vertical defaults to Previous, positive horizontal to Next. Calibration can learn reversed polarities. |
| Host moves focus among native views and delivers a click | The optional native row provides Previous, Next and Select. Each button has a single action and Android exposes its normal button semantics. No transparent target covers the touchscreen. Actual host navigation to these buttons requires vehicle testing. |
| Back | Delivered Back uses RC2's history/exit action. A semantic host Back can also be observed. A raw/semantic pair within 120 ms is coalesced, independently of ordinary successive raw presses. |
| Host handles the gesture itself | There is nothing to normalize. BMW pane nudges and navigate-in/out yield. At a DOM edge, the existing native Back/Exit becomes a focus destination. Native buttons are an option when the host exposes view focus/click instead of raw events. |

`DashboardInput` in the base module keeps Fermata independent of the dynamic web module. `ControllerSurface` binds only on a projected, non-mirrored HomeCar dashboard. The server's configured HTTP(S) origin is checked inside each renderer invocation. The practice page has a separate WebView with blocked network access. The former dashboard stays on its existing WebView during the exercise. No capture service, privileged input injection, vehicle bus access or new Android permission is required.

## Dashboard focus and confirmation

The script walks the composed tree, follows open shadow roots and flattened slots, and enumerates actionable elements for each move. It supports native controls, common ARIA roles, focusable hosts and elements with the Home Assistant action directive. Nested wrappers yield to actionable descendants. A modal limits the candidate set. Disabled, invisible and inert subtrees are skipped. Sequential movement follows composed DOM order. Spatial movement requires a candidate in the requested half-plane and penalizes lateral distance. At selection, the control receives DOM focus and scrolls into view. The outline is pointer-transparent. Mutation and size observers follow the selected control.

Confirmation requires the still-connected selected node, matching deep focus, membership in the current candidate set, and a visible hit on that control. Raw confirmation also checks the selection armed on key-down. A detached target is never replaced by an ordinal or coordinate guess. Open-shadow custom cards should expose a button, role, tabindex or action binding. Closed shadow internals, cross-origin frame contents, canvas-only targets, and controls requiring a trusted browser gesture may be unreachable. A card author can expose an accessible host-level action. A dispatched event does not prove that a Home Assistant service executed.

| Strategy | Delivered operation |
|---|---|
| DOM | One `HTMLElement.click()` on the validated target. Default. |
| Native received key | After validating a short press, forward copies of its matched original down/up events directly to the WebView, preserving key code, source, device, scan code, flags and timing. A native Select button with no raw events uses one DPAD_CENTER pair. |
| DPAD_CENTER / ENTER / SPACE | One Android WebView key pair with the specified key code. Chromium and the card determine default behavior. |
| Pointer | One untrusted DOM pointerdown/pointerup sequence on the checked control. No compatibility mouse click is appended. Intended for components listening to pointer events. |
| Custom output | One selected Android confirmation or gamepad key. Custom input bindings are independent. No sequences or arbitrary text. |

Profiles change routing. Automatic uses sequential Tab/Navigate and spatial D-pad. BMW yields D-pad nudges and exposes the native row. Mercedes treats up/down as previous/next and left/right as spatial. Generic also accepts mouse-wheel sources. Standard D-Pad leaves rotary motion to the platform. Custom applies learned bindings before defaults and accepts wheel input. Legacy restores the pre-engine route. OEM profile names identify test configurations, not detected protocols.

Controller settings have their own preference file. The draft calibration and diagnostic ring expire with the process. Only a successfully tested, explicitly saved mapping is persisted. The diagnostic exporter accepts fixed outcomes and numerical input metadata. The renderer has no new JavaScript-to-Java interface.

## Source material

- [Issue #7](https://github.com/RenanEspinar/HomeCar/issues/7), [PR #8 and its three commits](https://github.com/RenanEspinar/HomeCar/pull/8), [Mercedes report #11](https://github.com/RenanEspinar/HomeCar/issues/11), [RC2 #16](https://github.com/RenanEspinar/HomeCar/pull/16), [upstream Fermata](https://github.com/AndreyPavlenko/Fermata).
- [Android KeyEvent](https://developer.android.com/reference/android/view/KeyEvent), [MotionEvent](https://developer.android.com/reference/android/view/MotionEvent), [WebView](https://developer.android.com/reference/android/webkit/WebView).
- [AOSP RotaryService](https://android.googlesource.com/platform/packages/apps/Car/RotaryController/+/refs/heads/android12-s5-release/src/com/android/car/rotary/RotaryService.java) demonstrates a native AAOS service choosing Center, Enter, Space or accessibility click. This implementation is not a contract for projected Android Auto. [AAOS app guidance](https://source.android.com/docs/automotive/hmi/rotary_controller/app_developers).
- [Android for Cars App Library](https://developer.android.com/training/cars/apps/library), [SurfaceCallback](https://developer.android.com/reference/androidx/car/app/SurfaceCallback), [DHU input modes](https://developer.android.com/training/cars/testing/dhu). An IoT template frontend would require an alternative UI. It cannot host arbitrary Lovelace markup.
- [Home Assistant action handler at the inspected revision](https://github.com/home-assistant/frontend/blob/ae75b0fbb39836a413323cff0dcb85865ff13922/src/panels/lovelace/common/directives/action-handler-directive.ts). It supports several gesture paths, including keydown and click. A component may require extra gesture state. RC3 never tries multiple confirmation strategies automatically.
