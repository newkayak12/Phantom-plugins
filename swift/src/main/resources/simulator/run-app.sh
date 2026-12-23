# shellcheck shell=bash
# Builds an Xcode scheme for a simulator, installs the app there and launches it with its console attached.
# $1 scheme, $2 simulator UDID, $3 -project or -workspace (or empty), $4 its path, $5 "build-only" to stop after the build
# or "debug" to start the app waiting for a debugger and then exec lldb-dap ($6) on stdout, after writing the LLDB command
# that attaches to the app into $7, or "test" to run xcodebuild test with the -only-testing:<test> arguments from $6 on.
# The working directory is the project.
set -e
derived="$PWD/.build/phantom-xcode"
scheme="$1"
udid="$2"
mode="$5"
kind="$3"
container="$4"
if [ "$mode" = test ]; then
  shift 5
  if [ -n "$kind" ]; then set -- "$kind" "$container" -scheme "$scheme" "$@"; else set -- -scheme "$scheme" "$@"; fi
  exec xcodebuild "$@" -destination "platform=iOS Simulator,id=$udid" -derivedDataPath "$derived" test
fi
lldb_dap="$6"
attach_commands="$7"
# In debug mode stdout is lldb-dap's DAP channel: everything before it goes to stderr, which the debug console shows
if [ "$mode" = debug ]; then exec 3>&1 1>&2; fi
if [ -n "$kind" ]; then set -- "$kind" "$container" -scheme "$scheme"; else set -- -scheme "$scheme"; fi
set -- "$@" -destination "platform=iOS Simulator,id=$udid" -derivedDataPath "$derived"
xcodebuild "$@" build
if [ "$mode" = build-only ]; then exit 0; fi
# The scheme's own .app, from its build settings: the derived data directory also keeps the apps of other schemes
app=$(xcodebuild "$@" -showBuildSettings 2>/dev/null | sed -n 's/^ *CODESIGNING_FOLDER_PATH = \(.*\.app\)$/\1/p' | head -n 1)
bundle=$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")
xcrun simctl boot "$udid" 2>/dev/null || true
xcrun simctl install "$udid" "$app"
if [ "$mode" != debug ]; then
  exec xcrun simctl launch --console-pty --terminate-running-process "$udid" "$bundle"
fi
# simctl prints "<bundle id>: <pid>" first, then the app's console. The app waits for the debugger to attach, so the
# console keeps streaming to stderr in the background while lldb-dap runs; fd 3 is closed there so that only lldb-dap
# holds the DAP channel.
rm -f "$attach_commands"
xcrun simctl launch --wait-for-debugger --console-pty --terminate-running-process "$udid" "$bundle" </dev/null 2>&1 3>&- | {
  first=1
  while IFS= read -r line; do
    if [ -n "$first" ]; then
      first=
      echo "process attach --pid ${line##*: }" >"$attach_commands.tmp" && mv "$attach_commands.tmp" "$attach_commands"
    fi
    printf '%s\n' "$line"
  done
} 3>&- &
tries=0
while [ ! -s "$attach_commands" ]; do
  tries=$((tries + 1))
  if [ "$tries" -gt 600 ]; then echo "simctl launch did not report the app's process id" >&2; exit 1; fi
  sleep 0.1
done
exec "$lldb_dap" 1>&3 3>&-
