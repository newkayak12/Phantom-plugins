#!/bin/sh
# Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
# Builds with cargo, writes the LLDB commands that launch what was built, and becomes lldb-dap. Run by CargoDapDescriptor:
#   cargo-debug.sh <commands file> <run|test> <test filter> <--exact or empty> <LLDB command setting the arguments>
#     <message: no lldb-dap> <message: nothing to debug> <message: several binaries> <cargo> <cargo argument>...
commands=$1 mode=$2 filter=$3 exact=$4 arguments=$5 no_lldb=$6 nothing=$7 several=$8
shift 8

# stdin and stdout are the debug adapter's channel: nothing before it may read or write them
exec 3<&0 4>&1 </dev/null >&2

# Before the build, so that a missing lldb-dap is said at once. On macOS it comes with Xcode or its Command Line Tools
lldb_dap=$(xcrun --find lldb-dap 2>/dev/null || command -v lldb-dap) || { echo "$no_lldb"; exit 1; }

messages=$("$@" --message-format=json-render-diagnostics) || exit $?

# cargo test also builds the package's plain binaries: only the test profile's executables have tests
if [ "$mode" = test ]; then profile=true; else profile=false; fi
artifacts=$(printf '%s\n' "$messages" | grep '"reason":"compiler-artifact"' | grep "\"profile\":{[^}]*\"test\":$profile}" | grep '"executable":"')
executable_of() { printf '%s\n' "$1" | sed 's/.*"executable":"\([^"]*\)".*/\1/'; }

artifact=
if [ "$mode" = test ]; then
  while IFS= read -r candidate; do
    [ -n "$candidate" ] || continue
    if "$(executable_of "$candidate")" --list $exact ${filter:+"$filter"} </dev/null 2>/dev/null | grep -q ': test$'; then
      artifact=$candidate
      break
    fi
  done <<EOF
$artifacts
EOF
elif [ "$(printf '%s\n' "$artifacts" | grep -c .)" -gt 1 ]; then
  echo "$several"
  exit 1
else
  artifact=$artifacts
fi
[ -n "$artifact" ] || { echo "$nothing"; exit 1; }

# cargo sets CARGO_MANIFEST_DIR for what it runs, and runs tests in their package's directory
package=$(printf '%s\n' "$artifact" | sed 's/.*"manifest_path":"\([^"]*\)\/Cargo.toml".*/\1/')
if [ "$mode" = test ]; then directory=$package; else directory=$PWD; fi
formatters=$(rustc --print sysroot)/lib/rustlib/etc
{
  # The toolchain's formatters for String, Vec and other std types, loaded as rust-lldb does
  if [ -f "$formatters/lldb_commands" ]; then
    echo "command script import \"$formatters/lldb_lookup.py\""
    echo "command source -s 1 \"$formatters/lldb_commands\""
  fi
  echo "target create \"$(executable_of "$artifact")\""
  echo "settings set target.env-vars \"CARGO_MANIFEST_DIR=$package\""
  [ -z "$arguments" ] || printf '%s\n' "$arguments"
  echo "process launch --stop-at-entry --working-dir \"$directory\""
} > "$commands"

exec "$lldb_dap" <&3 >&4 3<&- 4>&-
