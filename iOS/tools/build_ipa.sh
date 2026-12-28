#!/bin/bash
# Builds the iOS app for a real iPhone or iPad and packs it as an unsigned .ipa, on any Mac with Xcode.
#
#   iOS/tools/build_ipa.sh            Release build, writes iOS/build/Y1Advanced.ipa
#   iOS/tools/build_ipa.sh Debug      Debug build (adds the debug-only screens and switches)
#
# The .ipa is unsigned. A sideloading tool signs it with an Apple ID while installing it, for example
# `xtool install iOS/build/Y1Advanced.ipa` on Linux (see iOS/README.md). On a Mac with the phone plugged in, Xcode's
# Run button does the same in one step.
#
# Needs only Xcode. XcodeGen is fetched into iOS/.tools/ at the version pinned below if it is not installed already.
set -euo pipefail

CONFIGURATION="${1:-Release}"
XCODEGEN_VERSION="2.49.1"
XCODEGEN_SHA256="85a9fc411a8d0c1679093b9cd56f6cc4d6b360758eb8a0819cc730e10730f63b"

IOS_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BUILD_DIR="$IOS_DIR/build"
DERIVED="$BUILD_DIR/DerivedData"
cd "$IOS_DIR"

xcodebuild -version | sed -n 1p

# XcodeGen: the installed one if it is the pinned version, otherwise a checked download into iOS/.tools/.
XCODEGEN="$(command -v xcodegen || true)"
if [ -z "$XCODEGEN" ] || [ "$("$XCODEGEN" --version | awk '{print $2}')" != "$XCODEGEN_VERSION" ]; then
    XCODEGEN="$IOS_DIR/.tools/xcodegen-$XCODEGEN_VERSION/xcodegen/bin/xcodegen"
    if [ ! -x "$XCODEGEN" ]; then
        echo "Fetching XcodeGen $XCODEGEN_VERSION"
        mkdir -p "$IOS_DIR/.tools"
        zip="$IOS_DIR/.tools/xcodegen-$XCODEGEN_VERSION.zip"
        curl -fsSL -o "$zip" "https://github.com/yonaskolb/XcodeGen/releases/download/$XCODEGEN_VERSION/xcodegen.zip"
        echo "$XCODEGEN_SHA256  $zip" | shasum -a 256 -c -
        unzip -qo "$zip" -d "$IOS_DIR/.tools/xcodegen-$XCODEGEN_VERSION"
        rm "$zip"
    fi
fi
"$XCODEGEN" generate --quiet

rm -rf "$BUILD_DIR/Payload" "$BUILD_DIR/Y1Advanced.ipa"
mkdir -p "$BUILD_DIR"
set -o pipefail
xcodebuild build \
    -project Y1Advanced.xcodeproj \
    -scheme Y1Advanced \
    -configuration "$CONFIGURATION" \
    -destination "generic/platform=iOS" \
    -derivedDataPath "$DERIVED" \
    CODE_SIGNING_ALLOWED=NO \
    > "$BUILD_DIR/xcodebuild.log" 2>&1 || {
        grep -E ': error:|^error:' "$BUILD_DIR/xcodebuild.log" | sort -u || true
        echo "The build failed; the full log is $BUILD_DIR/xcodebuild.log" >&2
        exit 1
    }

APP="$DERIVED/Build/Products/$CONFIGURATION-iphoneos/Y1 Advanced.app"
mkdir -p "$BUILD_DIR/Payload"
cp -R "$APP" "$BUILD_DIR/Payload/"
(cd "$BUILD_DIR" && zip -qry Y1Advanced.ipa Payload && rm -rf Payload)

version=$(/usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' "$APP/Info.plist")
build=$(/usr/libexec/PlistBuddy -c 'Print CFBundleVersion' "$APP/Info.plist")
echo "Built $BUILD_DIR/Y1Advanced.ipa ($CONFIGURATION, version $version ($build))"

"$IOS_DIR/tools/ui_checks.sh" || true
