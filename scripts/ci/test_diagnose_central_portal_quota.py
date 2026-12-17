#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Unit tests for scripts/ci/diagnose_central_portal_quota.py."""
from __future__ import annotations

import io
import json
from pathlib import Path
import sys
import unittest
from urllib.error import HTTPError

sys.path.insert(0, str(Path(__file__).resolve().parent))
import diagnose_central_portal_quota as diag  # noqa: E402


class _FakeResponse:
    def __init__(self, status: int, body: object, headers: dict[str, str] | None = None):
        self.status = status
        self._raw = json.dumps(body).encode("utf-8") if not isinstance(body, str) else body.encode("utf-8")
        self.headers = headers or {"Content-Type": "application/json"}

    def read(self) -> bytes:
        return self._raw

    def __enter__(self):
        return self

    def __exit__(self, *_exc):
        return False


class DiagnoseCentralPortalQuotaTest(unittest.TestCase):
    def test_never_deletes_published_and_only_deletes_failed_or_validated(self):
        calls: list[tuple[str, str]] = []

        def fake_opener(request, timeout=30.0):
            calls.append((request.get_method(), request.full_url))
            url = request.full_url
            if "/published?" in url:
                return _FakeResponse(200, {"published": "alpha.1" in url})
            if "/deployments" in url or url.endswith("/status"):
                raise HTTPError(url, 404, "Not Found", {}, io.BytesIO(b'{"error":"not found"}'))
            if "/status?id=dep-pub" in url:
                return _FakeResponse(200, {"deploymentId": "dep-pub", "deploymentState": "PUBLISHED"})
            if "/status?id=dep-fail" in url:
                return _FakeResponse(200, {"deploymentId": "dep-fail", "deploymentState": "FAILED"})
            if "/status?id=dep-val" in url:
                return _FakeResponse(200, {"deploymentId": "dep-val", "deploymentState": "VALIDATED"})
            if request.get_method() == "DELETE" and url.endswith("/deployment/dep-fail"):
                return _FakeResponse(204, "")
            if request.get_method() == "DELETE" and url.endswith("/deployment/dep-val"):
                return _FakeResponse(204, "")
            raise AssertionError(f"Unexpected request: {request.get_method()} {url}")

        report = diag.diagnose(
            namespace="io.github.nativecmpkit",
            artifact="nativecmpkit-core",
            versions=["0.1.0-alpha.1", "0.1.0-alpha.3"],
            deployment_ids=["dep-pub", "dep-fail", "dep-val"],
            username="user-secret",
            password="pass-secret",
            cleanup_stale=True,
            opener=fake_opener,
        )
        serialized = json.dumps(report)
        self.assertNotIn("user-secret", serialized)
        self.assertNotIn("pass-secret", serialized)

        actions = {a["deployment_id"]: a["action"] for a in report["cleanup_actions"]}
        self.assertEqual(
            actions,
            {
                "dep-pub": "skipped_protected",
                "dep-fail": "deleted",
                "dep-val": "deleted",
            },
        )
        delete_urls = [u for m, u in calls if m == "DELETE"]
        self.assertEqual(len(delete_urls), 2)
        self.assertNotIn("dep-pub", " ".join(delete_urls))


if __name__ == "__main__":
    unittest.main()
