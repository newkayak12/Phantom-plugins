# Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
"""Fails when a marketplace entry points at a release zip that does not exist yet.

Phantom installs plugins from the "download" path of .phantom/marketplace.json on main. A download that changed
before its release tag was pushed makes installs fail with HTTP 404, so every changed download must already resolve.

Usage: python3 -I tools/check-marketplace-downloads.py <base-ref> [marketplace path]
"""
import json
import subprocess
import sys
import urllib.error
import urllib.request

RELEASES = "https://github.com/newkayak12/Phantom-plugins/releases/download/"
MARKETPLACE = ".phantom/marketplace.json"


def downloads(text):
    return {p["id"]: p["download"] for p in json.loads(text).get("plugins", []) if p.get("download")}


def changed_downloads(base_text, head_text):
    base = downloads(base_text) if base_text else {}
    return sorted(d for pid, d in downloads(head_text).items() if base.get(pid) != d)


def exists(url):
    # HEAD is answered by github.com with a redirect to the asset host; urlopen follows it.
    request = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "phantom-plugins-ci"})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status == 200
    except urllib.error.HTTPError:
        return False


def main(argv):
    base_ref = argv[1]
    path = argv[2] if len(argv) > 2 else MARKETPLACE
    with open(path, encoding="utf-8") as f:
        head_text = f.read()
    shown = subprocess.run(["git", "show", f"{base_ref}:{path}"], capture_output=True, text=True)
    base_text = shown.stdout if shown.returncode == 0 else None
    changed = changed_downloads(base_text, head_text)
    missing = [d for d in changed if not exists(RELEASES + d)]
    for d in changed:
        print(("MISSING " if d in missing else "ok      ") + RELEASES + d)
    if missing:
        print(f"{len(missing)} release zip(s) missing: push the release tag and wait for it before merging.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
