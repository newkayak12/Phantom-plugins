# Builds an Xcode scheme for a simulator, installs the app there and launches it with its console attached.
# $1 scheme, $2 simulator UDID, $3 -project or -workspace (or empty), $4 its path. The working directory is the project.
set -e
derived="$PWD/.build/phantom-xcode"
if [ -n "$3" ]; then
  xcodebuild "$3" "$4" -scheme "$1" -destination "platform=iOS Simulator,id=$2" -derivedDataPath "$derived" build
else
  xcodebuild -scheme "$1" -destination "platform=iOS Simulator,id=$2" -derivedDataPath "$derived" build
fi
app=$(ls -d "$derived"/Build/Products/*-iphonesimulator/*.app | head -n 1)
bundle=$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")
xcrun simctl boot "$2" 2>/dev/null || true
xcrun simctl install "$2" "$app"
exec xcrun simctl launch --console-pty --terminate-running-process "$2" "$bundle"
