#!/usr/bin/env bash
# Build the idle probe and run it against the virtual Y1 on an Android emulator.
set -euo pipefail
fixture=${1:-01}
serial=${2:-emulator-5554}
[[ "$fixture" == 01 || "$fixture" == 02 ]] || { echo "Choose fixture 01 or 02" >&2; exit 2; }
[[ "$serial" =~ ^emulator-[0-9]+$ ]] || { echo "Select an Android emulator" >&2; exit 2; }
sdk=${ANDROID_HOME:-"$HOME/Android/Sdk"}
build_tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
adb=("$sdk/platform-tools/adb" -s "$serial")
[[ "$("${adb[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || exit 2
src=$(cd "$(dirname "$0")" && pwd)
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
key_dir="${XDG_CACHE_HOME:-$HOME/.cache}/y1-advanced-probe"
mkdir -p "$out/classes" "$key_dir"
if [[ ! -f "$key_dir/probe.jks" ]]; then
    keytool -genkeypair -keystore "$key_dir/probe.jks" -storepass android -keypass android \
        -alias probe -keyalg RSA -validity 3650 -dname 'CN=Local Y1 Simulator Test'
fi
javac --release 11 -cp "$platform" -d "$out/classes" "$src/IdleProbe.java"
jar cf "$out/probe.jar" -C "$out/classes" .
"$build_tools/d8" --min-api 33 --lib "$platform" --output "$out" "$out/probe.jar"
"$build_tools/aapt2" link -I "$platform" --manifest "$src/AndroidManifest.xml" -o "$out/probe.apk"
(cd "$out" && zip -q probe.apk classes.dex)
"$build_tools/apksigner" sign --ks "$key_dir/probe.jks" --ks-pass pass:android "$out/probe.apk"
"${adb[@]}" install -r -g "$out/probe.apk"
"${adb[@]}" shell am instrument -w -e fixture "$fixture" advanced.y1.idleprobe/.IdleProbe | tee "$out/result"
grep -q 'INSTRUMENTATION_CODE: -1' "$out/result"
