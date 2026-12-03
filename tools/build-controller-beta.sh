#!/usr/bin/env bash
# Local beta APK with a separate package ID. Requires JDK 17, Android SDK 36 and Bundletool 1.18.2.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Point ANDROID_HOME at the Android SDK}"
: "${BUNDLETOOL_JAR:?Set BUNDLETOOL_JAR to bundletool-all-1.18.2.jar}"
output="${1:-$PWD/dist/HomeCar-RC3-experimental.apk}"
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
bash gradlew -PAPP_ID_SFX=.controllerbeta :fermata:bundleAutoDebug
bundle=fermata/build/outputs/bundle/autoDebug/homecar-1.0.0-rc.3-auto-debug.aab
[[ -s "$bundle" ]]
java -jar "$BUNDLETOOL_JAR" validate --bundle="$bundle"
# Keep a local debug signer so successive beta installs can update in place.
beta_key="${HOMECAR_BETA_DEBUG_KEY:-$HOME/.android/homecar-controller-debug.jks}"
if [[ ! -f "$beta_key" ]]; then
    mkdir -p "$(dirname "$beta_key")"
    (umask 077; keytool -genkeypair -keystore "$beta_key" -alias androiddebugkey -keyalg RSA \
        -keysize 2048 -validity 3650 -dname 'CN=HomeCar Controller Beta' \
        -storepass android -keypass android -noprompt)
fi
java -jar "$BUNDLETOOL_JAR" build-apks --ks="$beta_key" --ks-key-alias=androiddebugkey \
    --ks-pass=pass:android --key-pass=pass:android \
    --bundle="$bundle" --mode=universal --output="$stage/beta.apks"
unzip -p "$stage/beta.apks" universal.apk > "$stage/beta.apk"
build_tools="$ANDROID_HOME/build-tools/36.0.0"
"$build_tools/apksigner" verify --verbose "$stage/beta.apk"
"$build_tools/aapt2" dump badging "$stage/beta.apk" > "$stage/badging"
grep -F "package: name='com.renanespinar.homecar.auto.controllerbeta.debug' versionCode='272' versionName='1.0.0-rc.3'" "$stage/badging" >/dev/null
unzip -Z1 "$stage/beta.apk" > "$stage/entries"
grep -F 'homecar_controller.js' "$stage/entries" >/dev/null
mkdir -p "$(dirname "$output")"
install -m 0644 "$stage/beta.apk" "$output"
sha256sum "$output"
