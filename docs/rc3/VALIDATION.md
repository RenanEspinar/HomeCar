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

