#!/bin/bash
# Builds the iOS app on a Mac over SSH and copies the .ipa back, for working from a Linux PC.
#
#   iOS/tools/remote_build.sh <ssh-host> [Release|Debug] [--install]
#
# Copies iOS/ (without build output) to ~/y1-advanced/iOS on the Mac, runs tools/build_ipa.sh there and copies
# the result to iOS/build/Y1Advanced.ipa here. With --install it then signs and installs it on the connected
# iPhone or iPad with xtool (`xtool auth login` once first). The Mac needs Xcode and nothing else.
set -euo pipefail

HOST="${1:?usage: remote_build.sh <ssh-host> [Release|Debug] [--install]}"
CONFIGURATION="Release"
INSTALL=0
for arg in "${@:2}"; do
    case "$arg" in
        --install) INSTALL=1 ;;
        Release|Debug) CONFIGURATION="$arg" ;;
        *) echo "unknown argument: $arg" >&2; exit 2 ;;
    esac
done

IOS_DIR="$(cd "$(dirname "$0")/.." && pwd)"
REMOTE_DIR="y1-advanced/iOS"

ssh "$HOST" "mkdir -p $REMOTE_DIR"
rsync -a --delete \
    --exclude /build/ --exclude /.tools/ --exclude /Y1Advanced.xcodeproj/ \
    --exclude .build/ --exclude __pycache__/ --exclude .DS_Store \
    "$IOS_DIR/" "$HOST:$REMOTE_DIR/"
ssh "$HOST" "$REMOTE_DIR/tools/build_ipa.sh $CONFIGURATION"
mkdir -p "$IOS_DIR/build"
scp -q "$HOST:$REMOTE_DIR/build/Y1Advanced.ipa" "$IOS_DIR/build/Y1Advanced.ipa"
echo "Copied to $IOS_DIR/build/Y1Advanced.ipa"

if [ "$INSTALL" = 1 ]; then
    xtool install --usb "$IOS_DIR/build/Y1Advanced.ipa"
fi
