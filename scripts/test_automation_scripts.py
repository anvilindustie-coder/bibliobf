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

    def test_catalog_exporter_filters_junk_strips_huge_base64_and_detects_noop(self) -> None:
        import export_firestore_catalog as cat

        huge_data_uri = "data:image/png;base64," + ("A" * 10000)
        raw_docs = [
            {
                "id": "doc_b",
                "title": "Cours de Physique 3e",
                "subject": "PC",
                "gradeLevel": "3e",
                "pdfUrl": "https://raw.githubusercontent.com/org/repo/main/pdfs/pc.pdf",
                "coverUrl": huge_data_uri,
                "updatedAt": 1000,
            },
            {
                "id": "doc_a",
                "title": "Sujet BEPC Maths",
                "subject": "Mathématiques",
                "gradeLevel": "3e",
                "pdfUrl": "https://raw.githubusercontent.com/org/repo/main/pdfs/math.pdf",
                "coverUrl": "https://raw.githubusercontent.com/org/repo/main/thumbnails/thumb_doc_a.webp",
                "updatedAt": 2000,
            },
            {"id": "doc_hidden", "title": "Masque", "isHidden": True, "updatedAt": 2500},
            {"id": "doc_junk", "title": "Test Document", "updatedAt": 3000},
            {
                "id": "doc_dead_local",
                "title": "Scan casse",
                "coverUrl": "/data/user/0/com.mhdsissaogo.bibliobf.com/files/a.jpg",
                "updatedAt": 3100,
            },
            {
                "id": "doc_dead_sb",
                "title": "Supabase mort",
                "pdfUrl": "https://eeurpptvecyyjbtodrwl.supabase.co/storage/v1/object/public/documents/old.pdf",
                "coverUrl": "https://raw.githubusercontent.com/org/repo/main/thumbnails/thumb_sb.webp",
                "updatedAt": 3200,
            },
            {
                "id": "doc_sb_with_gh_imgs",
                "title": "Electrotech BEP 1",
                "pdfUrl": "https://eeurpptvecyyjbtodrwl.supabase.co/storage/v1/object/public/documents/scan.pdf",
                "imageUrisJson": '["https://github.com/org/repo/releases/download/tag/page1.jpg"]',
                "coverUrl": "https://raw.githubusercontent.com/org/repo/main/thumbnails/thumb_el.webp",
                "updatedAt": 3300,
            },
        ]
        p1 = cat.build_catalog_payload(raw_docs, generated_at_ms=100)
        p2 = cat.build_catalog_payload(raw_docs, generated_at_ms=999)

        self.assertEqual(3, p1["totalActive"])
        self.assertEqual(["doc_a", "doc_b", "doc_sb_with_gh_imgs"], [d["id"] for d in p1["documents"]])
        self.assertNotIn("coverUrl", p1["documents"][1])  # huge base64 stripped
        self.assertNotIn("pdfUrl", p1["documents"][2])    # dead Supabase URL cleared
        self.assertEqual(["doc_dead_local", "doc_dead_sb", "doc_hidden", "doc_junk"], p1["hiddenDocIds"])
        self.assertEqual(cat.catalog_content_signature(p1), cat.catalog_content_signature(p2))

    def test_notifications_exporter_excludes_private_and_is_deterministic(self) -> None:
        import export_firestore_notifications as nexp

        now_ms = 1_800_000_000_000
        old_ms = now_ms - (45 * 24 * 3600 * 1000)
        raw = [
            {
                "id": "n_all",
                "targetType": "ALL",
                "title": "Maintenance",
                "message": "Catalogue mis a jour",
                "category": "SYSTEM",
                "createdAt": now_ms - 1000,
            },
            {
                "id": "n_grade",
                "targetType": "GRADE",
                "targetGrade": "3e",
                "title": "BEPC",
                "message": "Nouveaux sujets 3e",
                "category": "RECOMMENDATION",
                "targetDocId": "doc_123",
                "createdAt": now_ms - 500,
            },
            {
                "id": "n_private_user",
                "targetType": "USER",
                "targetUserId": "user_secret_1",
                "title": "Message prive",
                "message": "Ne doit pas etre publie",
                "createdAt": now_ms - 100,
            },
            {
                "id": "n_expired",
                "targetType": "ALL",
                "title": "Trop vieille",
                "message": "Expiree",
                "createdAt": old_ms,
            },
        ]
        p1 = nexp.build_notifications_payload(raw, generated_at_ms=100, now_ms=now_ms)
        p2 = nexp.build_notifications_payload(raw, generated_at_ms=999, now_ms=now_ms)

        self.assertEqual(2, p1["totalCount"])
        self.assertEqual(["n_grade", "n_all"], [n["id"] for n in p1["notifications"]])
        self.assertEqual("3e", p1["notifications"][0]["targetGrade"])
        self.assertEqual("doc_123", p1["notifications"][0]["targetDocId"])
        self.assertEqual(
            nexp.notifications_content_signature(p1),
            nexp.notifications_content_signature(p2),
        )


if __name__ == "__main__":
    unittest.main()

