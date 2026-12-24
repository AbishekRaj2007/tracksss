#!/bin/sh
set -eu

desktop_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
project_dir=$(dirname "$desktop_dir")
build_dir="$project_dir/build/desktop"
app="$build_dir/Tracksss.app"
products="$build_dir/products"
mkdir -p "$products/modules" "$app/Contents/MacOS" "$app/Contents/Resources"
sdk=${TRACKSSS_SDK:-$(xcrun --sdk macosx --show-sdk-path)}
arch=$(uname -m)
compile() {
    xcrun swiftc -sdk "$sdk" -target "$arch-apple-macosx14.0" -module-cache-path "$products/modules" "$@"
}

compile -O -module-name TracksssLedger -emit-module -emit-module-path "$products/TracksssLedger.swiftmodule" \
    -emit-library -static -o "$products/libTracksssLedger.a" "$desktop_dir"/Sources/TracksssLedger/*.swift
checks="$products/LedgerChecks.app/Contents"
mkdir -p "$checks/MacOS" "$checks/Resources"
cp "$desktop_dir/Info.plist" "$checks/Info.plist"
plutil -replace CFBundleExecutable -string LedgerChecks "$checks/Info.plist"
cp "$desktop_dir/Sources/TracksssLedger/Resources/merchant-rules.json" "$checks/Resources/"
compile -O -parse-as-library -I "$products" -L "$products" -lTracksssLedger \
    -o "$checks/MacOS/LedgerChecks" "$desktop_dir"/Tests/TracksssLedgerTests/*.swift
"$checks/MacOS/LedgerChecks"
compile -O -parse-as-library -I "$products" -L "$products" -lTracksssLedger \
    -o "$app/Contents/MacOS/TracksssDesktop" "$desktop_dir"/Sources/TracksssDesktop/*.swift
cp "$desktop_dir/Info.plist" "$app/Contents/Info.plist"
cp "$desktop_dir/Sources/TracksssLedger/Resources/merchant-rules.json" "$app/Contents/Resources/"
compile -o "$products/draw-icon" "$desktop_dir/DrawIcon.swift"
"$products/draw-icon" "$products/Tracksss.iconset"
iconutil -c icns -o "$app/Contents/Resources/Tracksss.icns" "$products/Tracksss.iconset"
codesign --force --sign - --entitlements "$desktop_dir/Tracksss.entitlements" "$app"
codesign --verify --strict "$app"
echo "$app"
