#!/bin/bash
# Runs UIChecks on a large and a small iPhone. Results, screenshots and videos go to iOS/screens.
set -uo pipefail
cd "$(dirname "$0")/.."
XCODEGEN="$(command -v xcodegen || echo .tools/xcodegen-2.49.1/xcodegen/bin/xcodegen)"
OUT="$PWD/screens"; mkdir -p "$OUT"
"$XCODEGEN" generate --quiet --spec checks.yml 2>&1 | tail -5
PROJECT=Y1Advanced.xcodeproj
RUNTIME=$(xcrun simctl list runtimes -j | jq -r '[.runtimes[] | select(.platform=="iOS" and .isAvailable)] | sort_by(.version | split(".") | map(tonumber)) | last | .identifier')
echo "project $PROJECT runtime $RUNTIME" | tee "$OUT/ui-checks.log"
TYPES=$(xcrun simctl list devicetypes -j | jq -r '.devicetypes[].name')
pick() { for name in "$@"; do echo "$TYPES" | grep -qx "$name" && { echo "$name"; return; }; done; }
BIG=$(pick "iPhone 17" "iPhone 16"); SMALL=$(pick "iPhone SE (3rd generation)" "iPhone 13 mini")
xcodebuild build-for-testing -project "$PROJECT" -scheme UIChecks -destination "generic/platform=iOS Simulator" \
  -derivedDataPath build/CheckData CODE_SIGNING_ALLOWED=NO ARCHS=arm64 > build/xcodebuild-checks.log 2>&1
grep -E 'error:' build/xcodebuild-checks.log | sort -u | head -40 >> "$OUT/ui-checks.log"
RUN=$(ls build/CheckData/Build/Products/*.xctestrun | head -1)
for size in big small; do
  NAME=$BIG; [ $size = small ] && NAME=$SMALL
  UDID=$(xcrun simctl create "Check $size" "$NAME" "$RUNTIME") || { echo "no $NAME" >> "$OUT/ui-checks.log"; continue; }
  xcrun simctl boot "$UDID"; xcrun simctl bootstatus "$UDID" -b > /dev/null
  mkdir -p "$OUT/$size"
  xcrun simctl io "$UDID" recordVideo --codec h264 --force "$OUT/$size/video.mp4" > /dev/null 2>&1 & VIDEO=$!
  echo "== $size: $NAME" >> "$OUT/ui-checks.log"
  TEST_RUNNER_SHOTS="$OUT/$size" xcodebuild test-without-building -xctestrun "$RUN" -destination "platform=iOS Simulator,id=$UDID" 2>&1 \
    | grep -E "CHECK|error:|Test Case|Executed|Failing|crash" >> "$OUT/ui-checks.log"
  kill -INT $VIDEO; wait $VIDEO
  xcrun simctl shutdown "$UDID"
done
cp ~/Library/Logs/DiagnosticReports/*Y1* "$OUT" 2>/dev/null
cat "$OUT/ui-checks.log"
exit 0
