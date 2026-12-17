#!/bin/sh
# Fetch the prebuilt Dual Souls runtime used as the Hollow Knight game backend.
# The source project itself does not redistribute Team Cherry's compiled game
# code; the APK is fetched from its upstream release instead.
set -eu
VERSION=1.0.3
URL="https://github.com/igawa6/dualsouls/releases/download/$VERSION/dualsouls-v$VERSION-thor-arm64.apk"
SHA256=dfa57c1087f81bb2f8672be84e63bd517be7d2d72eef56982c9d05c859d8536c
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
OUT=${1:-"$ROOT/build/dualsouls-v$VERSION-thor-arm64.apk"}
mkdir -p "$(dirname -- "$OUT")"
if [ -f "$OUT" ] && [ "$(sha256sum "$OUT" | cut -d' ' -f1)" = "$SHA256" ]; then
  echo "already have $OUT"
  exit 0
fi
echo "fetching Dual Souls $VERSION runtime ..."
curl -L --fail --retry 5 --retry-delay 2 -o "$OUT.part" "$URL"
got=$(sha256sum "$OUT.part" | cut -d' ' -f1)
if [ "$got" != "$SHA256" ]; then
  echo "sha256 mismatch: got $got" >&2
  exit 1
fi
mv "$OUT.part" "$OUT"
echo "saved $OUT"
