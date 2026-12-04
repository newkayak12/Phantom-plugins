#!/usr/bin/env bash
# Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
#
# Releases plugins whose version bump is already merged on main, in the order CLAUDE.md describes:
#   tools/release.sh [--dry-run] <folder>...
# 1. Tags <folder>-<version> (version from <folder>/build.gradle.kts on origin/main) and pushes at most three tags per
#    push, because GitHub starts no workflow runs for a push of more than three tags.
# 2. Waits for each plugin-release.yml run and reruns a failed one up to three times. A pushed tag without a run after
#    three minutes is deleted and pushed once more, because GitHub sometimes drops tag push events.
# 3. Checks that each release holds <tag>.zip.
# 4. Points the .phantom/marketplace.json entries at the new zips on a new branch and opens a pull request.
# 5. Waits for that pull request's checks to appear and finish, reruns failed ones up to three times.
# Needs git, gh and jq; gh reads GH_TOKEN from the environment. --dry-run prints the actions and changes nothing.
set -euo pipefail

REPO=newkayak12/Phantom-plugins
WORKFLOW=plugin-release.yml
MAX_RERUNS=3
DRY_RUN=false
FOLDERS=()
for arg in "$@"; do
  case "$arg" in
    --dry-run) DRY_RUN=true ;;
    -h|--help) sed -n '4,14p' "$0"; exit 0 ;;
    -*) echo "unknown option: $arg" >&2; exit 2 ;;
    *) FOLDERS+=("$arg") ;;
  esac
done
[ ${#FOLDERS[@]} -gt 0 ] || { echo "usage: tools/release.sh [--dry-run] <folder>..." >&2; exit 2; }

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
for tool in git gh jq; do command -v "$tool" >/dev/null || { echo "$tool is required" >&2; exit 1; }; done

# Pushes over HTTPS with GH_TOKEN when set, so no credential helper is needed; the URL is never printed.
remote() {
  if [ -n "${GH_TOKEN:-}" ]; then echo "https://x-access-token:${GH_TOKEN}@github.com/$REPO.git"; else echo origin; fi
}
run() {
  echo "+ $*"
  if ! $DRY_RUN; then "$@"; fi
}
push() {
  echo "+ git push <remote> $*"
  if ! $DRY_RUN; then git push --quiet "$(remote)" "$@"; fi
}

git fetch --quiet origin main --tags
MAIN=$(git rev-parse origin/main)

TAGS=()
for folder in "${FOLDERS[@]}"; do
  version=$(git show "$MAIN:$folder/build.gradle.kts" 2>/dev/null | sed -nE 's/^version = "([^"]+)".*/\1/p' | head -1 || true)
  [ -n "$version" ] || { echo "$folder: no version in $folder/build.gradle.kts on origin/main" >&2; exit 1; }
  case "$folder" in kotlin|maven) echo "$folder is released by Phantom's phantom-release.sh" >&2; exit 1 ;; esac
  TAGS+=("$folder-$version")
done

# 1. Tags, at most three per push.
NEW_TAGS=()
for tag in "${TAGS[@]}"; do
  if git ls-remote --exit-code --tags origin "refs/tags/$tag" >/dev/null 2>&1; then
    echo "$tag already exists on origin; not tagging it again"
  else
    run git tag "$tag" "$MAIN"
    NEW_TAGS+=("refs/tags/$tag")
  fi
done
for ((i = 0; i < ${#NEW_TAGS[@]}; i += 3)); do
  push "${NEW_TAGS[@]:i:3}"
done

if $DRY_RUN; then
  for tag in "${TAGS[@]}"; do
    echo "would wait for $WORKFLOW on $tag (up to $MAX_RERUNS reruns) and check release asset $tag.zip"
  done
else
  # 2. Waits for each run; GitHub may take a moment to list a run after the tag push.
  find_run() {
    local id=""
    for _ in $(seq 1 18); do
      id=$(gh run list -R "$REPO" -w "$WORKFLOW" -b "$1" -L 1 --json databaseId -q '.[0].databaseId // empty')
      [ -n "$id" ] && break
      sleep 10
    done
    echo "$id"
  }
  for tag in "${TAGS[@]}"; do
    id=$(find_run "$tag")
    # GitHub sometimes drops a tag push event; deleting and pushing the tag again starts the run.
    if [ -z "$id" ] && [[ " ${NEW_TAGS[*]} " == *" refs/tags/$tag "* ]]; then
      echo "$tag: no $WORKFLOW run after 3 minutes; pushing the tag again"
      push --delete "refs/tags/$tag"
      push "refs/tags/$tag"
      id=$(find_run "$tag")
    fi
    [ -n "$id" ] || { echo "$tag: no $WORKFLOW run found" >&2; exit 1; }
    attempt=0
    until gh run watch "$id" -R "$REPO" --exit-status >/dev/null; do
      attempt=$((attempt + 1))
      if [ "$attempt" -gt "$MAX_RERUNS" ]; then
        echo "$tag: run $id still fails after $MAX_RERUNS reruns" >&2; exit 1
      fi
      echo "$tag: run $id failed; rerun $attempt of $MAX_RERUNS"
      gh run rerun "$id" -R "$REPO" --failed
      sleep 10
    done
    echo "$tag: run $id succeeded"
  done

  # 3. Release assets.
  for tag in "${TAGS[@]}"; do
    gh release view "$tag" -R "$REPO" --json assets -q '.assets[].name' | grep -qx "$tag.zip" ||
      { echo "$tag: release has no $tag.zip" >&2; exit 1; }
    echo "$tag: release has $tag.zip"
  done
fi

# 4. Marketplace entries, on a branch from origin/main.
MARKETPLACE=.phantom/marketplace.json
updated=$(git show "$MAIN:$MARKETPLACE")
CHANGED=()
for tag in "${TAGS[@]}"; do
  folder=${tag%-*}
  version=${tag##*-}
  if [ "$(jq --arg f "$folder" '[.plugins[] | select(.source == $f)] | length' <<<"$updated")" = 0 ]; then
    echo "$folder: no marketplace entry; skipped"
    continue
  fi
  updated=$(jq --indent 2 --arg f "$folder" --arg v "$version" \
    '(.plugins[] | select(.source == $f)) |= (.version = $v | .download = "\($f)-\($v)/\($f)-\($v).zip")' <<<"$updated")
  CHANGED+=("$tag")
done
if [ ${#CHANGED[@]} -eq 0 ]; then echo "no marketplace entries to update"; exit 0; fi

branch="marketplace-$(IFS=-; echo "${CHANGED[*]}")"
list=$(IFS=,; echo "${CHANGED[*]}")
list=${list//,/, }
echo "would update $MARKETPLACE for: $list"
if $DRY_RUN; then
  echo "+ git worktree add -b $branch <tmp> origin/main; commit; push; gh pr create"
  echo "would wait for the pull request's checks (up to 10 minutes to appear, $MAX_RERUNS reruns of failures)"
  exit 0
fi
tmp=$(mktemp -d)
trap 'git worktree remove --force "$tmp" >/dev/null 2>&1 || true' EXIT
git worktree add --quiet -b "$branch" "$tmp" "$MAIN"
printf '%s\n' "$updated" >"$tmp/$MARKETPLACE"
git -C "$tmp" commit --quiet -am "Marketplace points to $list" \
  -m "The release workflow published these zips; Phantom reads the marketplace from main."
echo "+ git push <remote> $branch"
git -C "$tmp" push --quiet "$(remote)" "$branch"
gh pr create -R "$REPO" --head "$branch" --base main --title "Marketplace points to $list" \
  --body "Points .phantom/marketplace.json at the released zips of $list. Each release was checked for its <tag>.zip asset by tools/release.sh."

# 5. Pull request checks. "No checks reported" is not a pass: wait up to ten minutes for checks to appear.
# gh pr checks exits non-zero while checks are pending or failing, and fails when none are reported yet.
checks() {
  local out
  out=$(gh pr checks "$branch" -R "$REPO" --json name,bucket,link 2>/dev/null || true)
  echo "${out:-[]}"
}
for _ in $(seq 1 60); do
  [ "$(checks | jq length)" -gt 0 ] && break
  sleep 10
done
[ "$(checks | jq length)" -gt 0 ] || { echo "$branch: no checks appeared within 10 minutes" >&2; exit 1; }
attempt=0
while :; do
  while [ "$(checks | jq '[.[] | select(.bucket == "pending")] | length')" -gt 0 ]; do sleep 15; done
  result=$(checks)
  if [ "$(jq '[.[] | select(.bucket == "fail" or .bucket == "cancel")] | length' <<<"$result")" -eq 0 ]; then
    echo "$branch: all checks passed"
    break
  fi
  failed=$(jq -r '.[] | select(.bucket == "fail" or .bucket == "cancel") | .link' <<<"$result" |
    sed -nE 's#.*/actions/runs/([0-9]+).*#\1#p' | sort -u)
  attempt=$((attempt + 1))
  if [ "$attempt" -gt "$MAX_RERUNS" ] || [ -z "$failed" ]; then
    echo "$branch: checks still fail after $((attempt - 1)) reruns" >&2; exit 1
  fi
  echo "$branch: checks failed; rerun $attempt of $MAX_RERUNS"
  for run_id in $failed; do gh run rerun "$run_id" -R "$REPO" --failed; done
  sleep 30
done
