# shellcheck shell=bash
# Builds an Xcode scheme for a simulator or a connected device, installs the app there and launches it with its console
# attached.
# $1 scheme, $2 simulator UDID or device:<UDID> for a physical device, $3 -project or -workspace (or empty), $4 its path,
# $5 "build-only" to stop after the build or "debug" to start the app waiting for a debugger and then exec lldb-dap ($6)
# on stdout, after writing the LLDB commands that attach to the app into $7, or "test" to run xcodebuild test with the
# -only-testing:<test> arguments from $6 on.
# The working directory is the project. PHANTOM_* environment variables carry the localized messages.
set -e
derived="$PWD/.build/phantom-xcode"
scheme="$1"
udid="$2"
mode="$5"
kind="$3"
container="$4"
device=
destination="platform=iOS Simulator,id=$udid"
case "$udid" in
  device:*)
    device=1
    udid="${udid#device:}"
    destination="id=$udid"
    ;;
esac

# Runs xcodebuild. A device build keeps the project's own signing: -allowProvisioningUpdates only lets automatic
# signing create or refresh profiles, as Xcode does. When it still fails over signing, the user is sent to Xcode.
run_xcodebuild() {
  if [ -z "$device" ]; then
    xcodebuild "$@"
    return
  fi
  log=$(mktemp)
  rm -f "$log.status"
  { xcodebuild "$@" -allowProvisioningUpdates 2>&1 || echo $? >"$log.status"; } | tee "$log"
  if [ -s "$log.status" ]; then
    status=$(cat "$log.status")
    if grep -qE 'Signing for|requires a development team|No profiles for|No Account for Team|[Pp]rovisioning profile' "$log"; then
      echo "$PHANTOM_SIGNING_HELP" >&2
    fi
    rm -f "$log" "$log.status"
    exit "$status"
  fi
  rm -f "$log"
}

if [ "$mode" = test ]; then
  shift 5
  if [ -n "$kind" ]; then set -- "$kind" "$container" -scheme "$scheme" "$@"; else set -- -scheme "$scheme" "$@"; fi
  run_xcodebuild "$@" -destination "$destination" -derivedDataPath "$derived" test
  exit 0
fi
lldb_dap="$6"
attach_commands="$7"
# In debug mode stdout is lldb-dap's DAP channel: everything before it goes to stderr, which the debug console shows
if [ "$mode" = debug ]; then exec 3>&1 1>&2; fi
if [ -n "$kind" ]; then set -- "$kind" "$container" -scheme "$scheme"; else set -- -scheme "$scheme"; fi
set -- "$@" -destination "$destination" -derivedDataPath "$derived"
run_xcodebuild "$@" build
if [ "$mode" = build-only ]; then exit 0; fi
# The scheme's own .app, from its build settings: the derived data directory also keeps the apps of other schemes
settings=$(xcodebuild "$@" -showBuildSettings)
app=$(printf '%s\n' "$settings" | sed -n 's/^ *CODESIGNING_FOLDER_PATH = \(.*\.app\)$/\1/p' | head -n 1)
if [ -z "$app" ]; then
  printf '%s\n' "$PHANTOM_NO_APP" >&2
  exit 1
fi
if ! bundle=$(plutil -extract CFBundleIdentifier raw "$app/Info.plist"); then
  printf '%s\n' "$PHANTOM_APP_METADATA_FAILED" >&2
  exit 1
fi

install_app() {
  "$@" || {
    status=$?
    printf '%s\n' "$PHANTOM_INSTALL_FAILED" >&2
    exit "$status"
  }
}

if [ -n "$device" ]; then
  install_app xcrun devicectl device install app --device "$udid" "$app"
  if [ "$mode" != debug ]; then
    # --console (Xcode 16) keeps the app's stdout and stderr in the run console until it exits; older devicectl only launches
    if xcrun devicectl device process launch --help 2>&1 | grep -q -- --console; then
      exec xcrun devicectl device process launch --device "$udid" --console --terminate-existing "$bundle"
    fi
    echo "$PHANTOM_NO_CONSOLE" >&2
    exec xcrun devicectl device process launch --device "$udid" --terminate-existing "$bundle"
  fi
  # The app starts stopped; Xcode 16's LLDB attaches to a device process through its device commands, with the local
  # .app as target so that breakpoints resolve against its symbols. devicectl reports the process id only in its JSON.
  launched=$(mktemp)
  xcrun devicectl device process launch --device "$udid" --start-stopped --terminate-existing --json-output "$launched" "$bundle"
  pid=$(plutil -extract result.process.processIdentifier raw "$launched")
  rm -f "$launched"
  printf 'target create "%s"\ndevice select %s\ndevice process attach --pid %s\n' "$app" "$udid" "$pid" >"$attach_commands.tmp"
  mv "$attach_commands.tmp" "$attach_commands"
  exec "$lldb_dap" 1>&3 3>&-
fi

xcrun simctl bootstatus "$udid" -b
install_app xcrun simctl install "$udid" "$app"
# Device Hub opens the specific simulator by URL once it has booted. Older Xcode bundles Simulator.app.
if developer=$(xcode-select -p) && [ -d "$developer/../Applications/DeviceHub.app" ]; then
  open -a "$developer/../Applications/DeviceHub.app" "devices://device/open?id=$udid" ||
    printf '%s\n' "$PHANTOM_SIMULATOR_WINDOW_FAILED" >&2
elif [ -n "$developer" ] && [ -d "$developer/Applications/Simulator.app" ]; then
  open -a "$developer/Applications/Simulator.app" --args -CurrentDeviceUDID "$udid" ||
    printf '%s\n' "$PHANTOM_SIMULATOR_WINDOW_FAILED" >&2
else
  printf '%s\n' "$PHANTOM_SIMULATOR_WINDOW_FAILED" >&2
fi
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
