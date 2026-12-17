#!/usr/bin/env bash
# Builds the Buddy glasses plugin: glasses/out/buddy-glasses/ (the folder MemoMind's Desktop Studio takes) and
# glasses/out/buddy-glasses.mmpkg. Needs bash, curl, Node and sha256sum. The SDK files are MemoMind's, fetched at a
# pinned commit and checked against pinned hashes (cached in glasses/.sdk/, so a second build is offline).
set -euo pipefail
cd "$(dirname "$0")"

SDK_COMMIT=72cf1d8c32f5c15c68f7cb0d3d9e742438833702
RAW=https://raw.githubusercontent.com/memomind-open/plugin-open-platform/$SDK_COMMIT
FILES=(
  "PhoneSDK/tools/build-mmpkg.mjs 6109a9015251ff8d586c21c37d7f0a8d3c9b710a96ee919b17f879b5e994dbe3"
  "PhoneSDK/packages/bridge-contract/src/permission-policy.js c3249b67567c84df1a5771249908333bf8efba0b02b31000dc4ee2b4ca915c15"
  "PhoneSDK/examples/life-desk/vendor/gm-plugin-web-sdk.esm.js b46ff747d8101628d032ffc93882233985845354d0b38fa1d0c2bdf79f753b85"
)

for entry in "${FILES[@]}"; do
  path=${entry% *}; want=${entry#* }; file=.sdk/$path
  if [ ! -f "$file" ] || [ "$(sha256sum "$file" | cut -d' ' -f1)" != "$want" ]; then
    mkdir -p "$(dirname "$file")"
    curl -fsSL "$RAW/$path" -o "$file.part"
    mv "$file.part" "$file"
  fi
  got=$(sha256sum "$file" | cut -d' ' -f1)
  [ "$got" = "$want" ] || { echo "build.sh: $path has hash $got, expected $want" >&2; rm -f "$file"; exit 1; }
done

rm -rf out
mkdir -p out/buddy-glasses/vendor
cp plugin/* out/buddy-glasses/
cp .sdk/PhoneSDK/examples/life-desk/vendor/gm-plugin-web-sdk.esm.js out/buddy-glasses/vendor/
node .sdk/PhoneSDK/tools/build-mmpkg.mjs out/buddy-glasses out/buddy-glasses.mmpkg
ls -l out
