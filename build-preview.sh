#!/bin/bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
private_stage=$(mktemp -d)
trap 'rm -rf "$private_stage"' EXIT
cp "$here/build.sh" "$private_stage/"
cp -a "$here/src" "$here/res" "$private_stage/"
sed -e 's/package="il.boiler.demo"/package="il.boiler.preview"/' \
    -e 's/"\.MainActivity"/"il.boiler.demo.MainActivity"/' \
    "$here/AndroidManifest.xml" > "$private_stage/AndroidManifest.xml"
unset BOILER_CONTROL_DEVICE_FILE
OUT_DIR="$private_stage/build" bash "$private_stage/build.sh"
file=boiler-he.apk
if [[ ${BOILER_UNSIGNED:-0} == 1 ]]; then file=aligned.apk; fi
cp "$private_stage/build/$file" "${1:-./boiler-he-preview.apk}"
