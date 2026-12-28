#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ADB="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
GRADLE_BIN="${GRADLE_BIN:-$HOME/.gradle/wrapper/dists/gradle-9.0.0-bin/d6wjpkvcgsg3oed0qlfss3wgl/gradle-9.0.0/bin/gradle}"
APK="$ROOT_DIR/Android/app/build/outputs/apk/debug/app-debug.apk"

if [[ "${SKIP_BUILD:-0}" != "1" ]]; then
  JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}" "$GRADLE_BIN" -p "$ROOT_DIR/Android" assembleDebug --no-daemon
fi

DEVICES=$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1}')
if [[ -z "$DEVICES" ]]; then
  echo "No ADB devices connected. Enable Wireless Debugging and connect with: adb connect <ip>:<port>" >&2
  exit 1
fi

for serial in $DEVICES; do
  echo "Installing $APK to $serial..."
  "$ADB" -s "$serial" install -r "$APK"
  "$ADB" -s "$serial" shell am start -n com.dawoodjee.fi/com.fi.app.MainActivity >/dev/null
done
echo "Done."
