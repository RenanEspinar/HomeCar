# Parked beta test · HomeCar RC3

**Park before connecting or calibrating.** Start with an innocuous dashboard button such as a Home Assistant helper toggle. Use the dedicated beta package alongside your normal HomeCar install. Its settings and login are separate. Open the beta on the phone to configure your server and authorize your client certificate if required.

1. Open HomeCar on Android Auto. On the phone open the gear, then **Physical controller (experimental)**. Start with Automatic and **Activate focused DOM control**.
2. From the phone, choose **Calibrate controller** and confirm that the vehicle is parked. The projected dashboard is hidden behind a local practice page. A phone keyboard is not a substitute for the car controller.
3. Turn one detent clockwise and one counterclockwise when prompted. Nudge left, then right. Press and release Select and Back briefly. Use **Skip this input** if the host changes pane or no event arrives. An ambiguous mapping stays on the same step. Restart to correct a mistaken assignment.
4. In practice, move the outline to **Test B**, then select it. Look for **Selected 1**. The phone enables **Save custom profile** after verification. The native Previous/Next/Select row is available during verification for hosts that expose clickable views. Note which path worked.
5. Save, then repeat on the harmless dashboard control. A practice success validates the exercised input path on the local page. Check the real card's visible state separately.
6. Change confirmation on the phone if needed. Test only one strategy at a time. A card ignoring pointer events may respond to DOM click or an Android Enter key. If tilt traps focus, try BMW and its native row. If the car only scrolls vertically, try Mercedes. A wheel presented as a mouse can be tried with Generic rotary.
7. Cancel, disconnect or let five minutes elapse to discard the draft. Select **Legacy compatibility** to return to the inherited behavior. The server, certificate settings and dashboard session belong to their existing settings screens.

## Sending a reproducible report

Turn **Record controller diagnostics in memory** on immediately before reproducing. Move once, press Select once, hold it once, use Back once, then open **Review diagnostic report** on the phone. Review the text and choose **Share report**, or copy it from your chosen destination into a GitHub issue. Turning recording off clears the ring. No report is sent automatically. The last 256 rows are retained.

The header contains Android API and HomeCar version. Rows use relative milliseconds and numerical key, scan, source, action, repeat, axis, raw scroll delta and whole-step counts, plus focus category, command, strategy, consumed flag and outcome. Zero-valued placeholders in RESULT or native-button rows mean that no raw key data accompanied that observation. Rows marked held can include suppressed long or unmatched releases. A passed row identifies a decision at HomeCar's input layer. Empty traces can also mean the wrong surface had focus or the host supplied no callback. `click_sent`, `key_sent` and `pointer_sent` record dispatch, not a remote device state change.

Include vehicle model/year, exact head unit and firmware if known, phone model, Android Auto/WebView versions, selected profile and strategy, number of attempts and number of actual actions. Distinguish COMAND, MBUX and iDrive generations if known. Record whether the issue occurs on a native button, stock Lovelace button, tile, entities row or a named custom-card release. Report the control type only. Exclude screenshots or logs containing dashboard names, entity IDs, home URLs, credentials or personal data.

## Guía rápida en español

Con el vehículo estacionado, abre la beta en la pantalla del auto. En el teléfono entra a **engranaje → Mando físico (experimental) → Calibrar mando**. Gira en ambos sentidos, empuja a izquierda y derecha, pulsa Seleccionar y Atrás. Omite el paso si el vehículo conserva el evento. En la pantalla de práctica mueve el foco hasta **Test B** y verifica **Selected 1** antes de guardar. Después comprueba una tarjeta inocua del dashboard.

Para reportar el resultado activa el diagnóstico, reproduce la secuencia una vez y abre **Revisar informe de diagnóstico**. Indica qué control recibió foco, cuántas veces se activó y si pudiste volver a otra aplicación. La opción **Compatibilidad heredada** permite volver al comportamiento anterior.
