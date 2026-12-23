# shellcheck shell=bash
# Builds an Xcode scheme for a simulator, installs the app there and launches it with its console attached.
# $1 scheme, $2 simulator UDID, $3 -project or -workspace (or empty), $4 its path, $5 "build-only" to stop after the build. The working directory is the project.
set -e
derived="$PWD/.build/phantom-xcode"
scheme="$1"
udid="$2"
build_only="$5"
if [ -n "$3" ]; then set -- "$3" "$4" -scheme "$scheme"; else set -- -scheme "$scheme"; fi
set -- "$@" -destination "platform=iOS Simulator,id=$udid" -derivedDataPath "$derived"
xcodebuild "$@" build
if [ "$build_only" = build-only ]; then exit 0; fi
# The scheme's own .app, from its build settings: the derived data directory also keeps the apps of other schemes
app=$(xcodebuild "$@" -showBuildSettings 2>/dev/null | sed -n 's/^ *CODESIGNING_FOLDER_PATH = \(.*\.app\)$/\1/p' | head -n 1)
bundle=$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")
xcrun simctl boot "$udid" 2>/dev/null || true
xcrun simctl install "$udid" "$app"
exec xcrun simctl launch --console-pty --terminate-running-process "$udid" "$bundle"
