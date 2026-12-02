# Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
import importlib.util
from pathlib import Path
import json
import unittest


spec = importlib.util.spec_from_file_location("check", Path(__file__).with_name("check-marketplace-downloads.py"))
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


def marketplace(*entries):
    return json.dumps({"plugins": [{"id": i, "download": d} for i, d in entries]})


class ChangedDownloadsTest(unittest.TestCase):
    def test_only_changed_and_new_entries(self):
        base = marketplace(("a", "a-1/a-1.zip"), ("b", "b-1/b-1.zip"))
        head = marketplace(("a", "a-1/a-1.zip"), ("b", "b-2/b-2.zip"), ("c", "c-1/c-1.zip"))
        self.assertEqual(check.changed_downloads(base, head), ["b-2/b-2.zip", "c-1/c-1.zip"])

    def test_missing_base_checks_everything(self):
        self.assertEqual(check.changed_downloads(None, marketplace(("a", "a-1/a-1.zip"))), ["a-1/a-1.zip"])


if __name__ == "__main__":
    unittest.main()
