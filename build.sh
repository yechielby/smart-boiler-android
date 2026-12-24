#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${SDK:?Set ANDROID_SDK_ROOT or ANDROID_HOME to the installed SDK}"
BT=${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}
JAR=$SDK/platforms/android-35/android.jar
OUT=${OUT_DIR:-build}
mkdir -p "$OUT"
OUT=$(cd "$OUT" && pwd)
rm -rf "$OUT/classes" "$OUT/dex"
mkdir -p "$OUT/classes" "$OUT/dex"
rm -f "$OUT"/{resources.zip,base.apk,unsigned.apk,aligned.apk,boiler-he.apk,boiler-he.apk.idsig}
"$BT/aapt2" compile --dir res -o "$OUT/resources.zip"
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o "$OUT/base.apk" "$OUT/resources.zip"
mapfile -t SRC < <(find src -name '*.java' -type f | sort)
if [[ -n ${BOILER_CONTROL_DEVICE_FILE:-} ]]; then
    IFS= read -r control_id < "$BOILER_CONTROL_DEVICE_FILE" || [[ -n ${control_id:-} ]]
    [[ $control_id =~ ^[A-Za-z0-9]{6,128}$ ]] || { printf 'Invalid device binding format.\n' >&2; exit 1; }
    umask 077
    private_build=$(mktemp -d)
    trap 'rm -rf -- "$private_build"' EXIT
    printf 'package il.boiler.demo; final class BuildDevice { static final boolean BOUND=true; static final String ID="%s"; private BuildDevice(){} }\n' "$control_id" > "$private_build/BuildDevice.java"
    unset control_id
    for i in "${!SRC[@]}"; do
        if [[ ${SRC[i]} == src/il/boiler/demo/BuildDevice.java ]]; then SRC[i]="$private_build/BuildDevice.java"; fi
    done
fi
javac -encoding UTF-8 --release 8 -classpath "$JAR" -d "$OUT/classes" "${SRC[@]}"
mapfile -t CLS < <(find "$OUT/classes" -name '*.class' -type f | sort)
"$BT/d8" --min-api 26 --lib "$JAR" --output "$OUT/dex" "${CLS[@]}"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex"; zip -q -0 "$OUT/unsigned.apk" classes.dex)
"$BT/zipalign" -fp 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [[ ${BOILER_UNSIGNED:-0} == 1 ]]; then printf 'Unsigned APK: %s\n' "$OUT/aligned.apk"; exit; fi
: "${BOILER_SIGNING_KEY:?Provide the existing PKCS#12 signing key path}"
: "${BOILER_SIGNING_PASSFILE:?Provide the signing password file path}"
test -r "$BOILER_SIGNING_KEY" && test -r "$BOILER_SIGNING_PASSFILE"
"$BT/apksigner" sign --ks "$BOILER_SIGNING_KEY" --ks-key-alias boiler --ks-pass "file:$BOILER_SIGNING_PASSFILE" --v4-signing-enabled false --out "$OUT/boiler-he.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$OUT/boiler-he.apk"
"$BT/aapt" dump badging "$OUT/boiler-he.apk" | grep -E 'package:|sdkVersion|targetSdkVersion|application-label|uses-permission'
