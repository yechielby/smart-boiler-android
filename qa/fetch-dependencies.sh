#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p aar
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
base=https://dl.google.com/dl/android/maven2/androidx/test
fetch() {
    local name=$1 source=$2 hash=$3
    curl --fail --silent --show-error --location --max-time 120 "$base/$source/$name.aar" --output "$stage/$name.aar"
    (cd "$stage"; printf '%s  %s\n' "$hash" "$name.aar" | sha256sum --check --status)
    unzip -p "$stage/$name.aar" classes.jar > "$stage/$name.jar"
    test -s "$stage/$name.jar"
    install -m 644 "$stage/$name.jar" "aar/$name.jar"
}
fetch monitor-1.7.2 monitor/1.7.2 868cc120d10d024b886fa157e1e1eaee0e6a8e5d55e7f765ef41d8fc0fea775b
fetch espresso-idling-resource-3.6.1 espresso/espresso-idling-resource/3.6.1 bc63a8780f1c707724e389f530cb2e1a6847da97f6a8114604c002aba2fd86ca
