#!/usr/bin/env python3
"""Unit tests for BiblioBF GitHub automation scripts (stdlib-compatible)."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import health_audit_and_fix as health  # noqa: E402
import sync_github_thumbnails as thumb_sync  # noqa: E402


class AutomationScriptsTest(unittest.TestCase):
    def test_build_thumb_filename_is_deterministic_and_matches_app(self) -> None:
        self.assertEqual("thumb_doc-123.webp", thumb_sync.build_thumb_filename("doc-123"))
        self.assertEqual("thumb_doc-123.webp", thumb_sync.build_thumb_filename("thumb_doc-123.webp"))
        self.assertEqual("thumb_abc_def.webp", thumb_sync.build_thumb_filename("abc/def"))

    def test_is_github_or_relay_url(self) -> None:
        self.assertTrue(
            thumb_sync.is_github_or_relay_url(
                "https://raw.githubusercontent.com/org/repo/main/thumbnails/thumb_1.webp"
            )
        )
        self.assertTrue(
            thumb_sync.is_github_or_relay_url(
                "https://bibliobf-upload.anvilindustie.workers.dev/thumbnails/thumb_1.webp"
            )
        )
        self.assertFalse(thumb_sync.is_github_or_relay_url("https://xyz.supabase.co/storage/v1/a.png"))
        self.assertFalse(thumb_sync.is_github_or_relay_url("firestore://file/documents/a.webp"))

    def test_is_valid_webp_file_checks_header_and_size(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            p_bad = Path(tmp) / "bad.webp"
            p_bad.write_bytes(b"not a webp" * 30)
            self.assertFalse(thumb_sync.is_valid_webp_file(p_bad))

            p_small = Path(tmp) / "small.webp"
            p_small.write_bytes(b"RIFF\x00\x00\x00\x00WEBP")
            self.assertFalse(thumb_sync.is_valid_webp_file(p_small))

            if thumb_sync.Image is None:
                p_hdr = Path(tmp) / "hdr.webp"
                p_hdr.write_bytes(b"RIFF\x00\x01\x00\x00WEBP" + b"\x00" * 200)
                self.assertTrue(thumb_sync.is_valid_webp_file(p_hdr))

    def test_repo_passes_security_rules_and_antiloop_audits(self) -> None:
        sec_errors, _ = health.audit_secrets_and_hygiene(REPO_ROOT)
        self.assertEqual([], sec_errors, f"Unexpected secret errors: {sec_errors}")

        rules_errors = health.audit_firestore_rules(REPO_ROOT)
        self.assertEqual([], rules_errors, f"Unexpected firestore.rules errors: {rules_errors}")

        wf_errors = health.audit_workflows_anti_loop(REPO_ROOT)
        self.assertEqual([], wf_errors, f"Unexpected workflow errors: {wf_errors}")

    def test_secret_scanner_flags_real_leaked_key_in_api_keys_json(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            fake_key = "AIza" + "SySimulatedLeakValue1234567890"
            (root / "api-keys.json").write_text(
                json.dumps({"keys": [fake_key]}),
                encoding="utf-8",
            )
            sec_errors, _ = health.audit_secrets_and_hygiene(root)
            self.assertTrue(
                any("api-keys.json" in err for err in sec_errors),
                f"Expected api-keys.json leak error, got: {sec_errors}",
            )

    def test_workflow_files_have_valid_structure_and_no_tabs(self) -> None:
        wf_dir = REPO_ROOT / ".github" / "workflows"
        ymls = sorted(wf_dir.glob("*.yml"))
        self.assertGreaterEqual(len(ymls), 3)
        for wf in ymls:
            txt = wf.read_text(encoding="utf-8")
            self.assertNotIn("\t", txt, f"Tab character found in {wf.name}")
            self.assertIn("name:", txt, f"Missing name: in {wf.name}")
            self.assertIn("on:", txt, f"Missing on: in {wf.name}")
            self.assertIn("jobs:", txt, f"Missing jobs: in {wf.name}")


if __name__ == "__main__":
    unittest.main()
