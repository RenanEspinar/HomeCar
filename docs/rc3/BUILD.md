# Build and exercise the RC3 beta

Use Linux or a compatible Bash environment, JDK 17, Android SDK Platform 36, Build Tools 36.0.0, Platform Tools, unzip, Chromium and Bundletool 1.18.2. The repository wrapper selects Gradle 9.5.1. The first build needs Google's and Maven Central's dependency repositories.

From the feature branch, with the JDK and SDK paths set for your machine:

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"
curl -fL --retry 3 https://github.com/google/bundletool/releases/download/1.18.2/bundletool-all-1.18.2.jar -o /tmp/homecar-bundletool-1.18.2.jar
export BUNDLETOOL_JAR=/tmp/homecar-bundletool-1.18.2.jar
bash tools/build-controller-beta.sh
```

The script builds the RC3 AAB, validates it, fuses the web feature, verifies the universal APK signature, package, version and JS resource, and prints SHA-256. Output is `dist/HomeCar-RC3-experimental.apk`. The package ID is `com.renanespinar.homecar.auto.controllerbeta.debug`, version code 272. Android keeps data separate by package. The beta uses its own debug signer. Keep the local test keystore if you want to update a beta you built yourself. Production keys are unnecessary. Builds made with a different signer cannot update the same beta package in place.

## Local checks

```bash
bash gradlew -PAPP_ID_SFX=.controllerbeta :web:testAutoDebugUnitTest
bash tests/controller/test-dom.sh
bash gradlew -PAPP_ID_SFX=.controllerbeta :fermata:lintAutoDebug
bash gradlew -PAPP_ID_SFX=.controllerbeta :fermata:testAutoDebugUnitTest :utils:testDebugUnitTest
```

`CHROMIUM` overrides the Chromium executable. In an isolated CI container that cannot create Chromium's sandbox, set `CHROMIUM_NO_SANDBOX=1` only for the local fixture. The test uses no remote page. Lint for the app includes the dynamic feature. For feature-only analysis use `:web:lintAnalyzeAutoDebug`.

To exercise an actual Lovelace Tile, install Node, curl and Playwright Core and run:

```bash
npm install --prefix /tmp/homecar-demo-test playwright-core@1.62.1
NODE_PATH=/tmp/homecar-demo-test/node_modules CHROMIUM=/path/to/chromium node tests/controller/lovelace-demo.cjs
```

The test loads anonymous public demo assets into an isolated origin, blocks network writes and sockets, then expects exactly one click, one Lovelace action and one more-info event. The public demo can change independently of HomeCar.

## Instrumented WebView and diagnostics

Use a disposable device or emulator. The tests launch the beta activity, mount a temporary WebView with an isolated shadow button and check Android Enter dispatch. They also check preference persistence, opt-in, ring capacity and exclusion of arbitrary renderer text. For a manually fused universal APK the instrumentation APK must be signed with its beta debug key.

```bash
adb devices -l
adb install -r dist/HomeCar-RC3-experimental.apk
bash gradlew -PAPP_ID_SFX=.controllerbeta :web:assembleAutoDebugAndroidTest
TEST_APK=modules/web/build/outputs/apk/androidTest/auto/debug/web-auto-debug-androidTest.apk
BETA_KEY="${HOMECAR_BETA_DEBUG_KEY:-$HOME/.android/homecar-controller-debug.jks}"
"$ANDROID_HOME/build-tools/36.0.0/apksigner" sign --ks "$BETA_KEY" --ks-key-alias androiddebugkey \
  --ks-pass pass:android --key-pass pass:android --out /tmp/homecar-instrumentation.apk "$TEST_APK"
adb install -r /tmp/homecar-instrumentation.apk
adb shell am instrument -w -e class me.aap.fermata.addon.web.input.WebViewInputTest \
  me.aap.fermata.addon.web.auto.controllerbeta.test/androidx.test.runner.AndroidJUnitRunner
```

ADB key injection on an ordinary phone targets the phone's active window. It does not establish which events an OEM console delivers to a projection session.

## Desktop Head Unit

With a supported Android Auto phone connected and its official head unit server running, install the SDK extra `extras;google;auto`. Verify the phone connection and run the SDK's sample rotary configuration. Repeat with `config/hybrid.ini` for touch regression.

```bash
adb forward tcp:5277 tcp:5277
cd "$ANDROID_HOME/extras/google/auto"
./desktop-head-unit -c config/rotary.ini
```

In the DHU console use `dpad rotate right`, `dpad rotate left`, `dpad left`, `dpad right`, `dpad up`, `dpad down`, `dpad click` and `dpad back`. Compare what the host does to the beta's exported events. The commands belong to the DHU console. AAOS's `cmd car_service inject-rotary` is for an installed Automotive OS system and exercises a different input architecture. See the [official DHU instructions](https://developer.android.com/training/cars/testing/dhu).

To reproduce the two supplementary Lint comparisons in the test report, run each command separately from the repository root. Gradle replaces its previous report. Copy `fermata/build/reports/lint-results-autoDebug.xml` before starting the next run if you want to compare files.

```bash
bash gradlew -I tests/controller/lint-focused.init.gradle -PAPP_ID_SFX=.controllerbeta :fermata:lintAutoDebug
bash gradlew -I tests/controller/lint-extended.init.gradle -PAPP_ID_SFX=.controllerbeta :fermata:lintAutoDebug
```

The focused check requests 15 rule IDs. The extended run omits the two costly effect-analysis rules only for that invocation. Running without an init script uses the repository's full Lint configuration.
