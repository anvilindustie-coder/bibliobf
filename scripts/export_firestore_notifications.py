#!/usr/bin/env python3
"""
BiblioBF Firestore -> GitHub Static Global Notifications Exporter.

Exports public broadcast notifications (`targetType` in ALL / GRADE) from
`bibliobf_notifications` into a compact, deterministic `notifications.json`
at the repository root so phones check announcements with ZERO Firestore reads.

Privacy & safety properties:
- Strictly EXCLUDES personal `targetType == "USER"` notifications so no
  user-specific IDs or messages are ever published to a static JSON file.
- Short-circuits cleanly on HTTP 429 (quota limit exceeded) WITHOUT overwriting
  an existing valid `notifications.json`.
- Keeps only recent notifications (default: 30 days, max 50 items).
- Deterministic sorting by (createdAt DESC, id ASC) so GitHub Actions commits
  ONLY when notifications actually change.
"""

from __future__ import annotations

import json
import os
import sys
import time
import urllib.parse
from pathlib import Path
from typing import Any, Dict, List, Optional

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import export_firestore_catalog as cat  # noqa: E402
import sync_github_thumbnails as thumb_sync  # noqa: E402

DEFAULT_OUTPUT_PATH = REPO_ROOT / "notifications.json"
DEFAULT_RETENTION_DAYS = 30
MAX_NOTIFICATIONS = 50


def normalize_public_notification(
    doc: Dict[str, Any],
    min_created_at_ms: int = 0,
) -> Optional[Dict[str, Any]]:
    notif_id = str(doc.get("id") or "").strip()
    if not notif_id:
        return None

    target_type = str(doc.get("targetType") or "ALL").strip().upper()
    if target_type not in ("ALL", "GRADE"):
        # Never publish private USER-targeted notifications in static JSON
        return None

    created_at = cat._to_int(doc.get("createdAt"), 0)
    if created_at <= 0 or (min_created_at_ms > 0 and created_at < min_created_at_ms):
        return None

    title = str(doc.get("title") or "").strip()[:200]
    message = str(doc.get("message") or "").strip()[:2000]
    if not title and not message:
        return None

    item: Dict[str, Any] = {
        "id": notif_id,
        "targetType": target_type,
        "title": title or "Nouvelle notification",
        "message": message or title,
        "category": str(doc.get("category") or "SYSTEM").strip()[:80] or "SYSTEM",
        "createdAt": created_at,
    }

    target_grade = str(doc.get("targetGrade") or "").strip()[:80]
    if target_type == "GRADE" and target_grade:
        item["targetGrade"] = target_grade

    target_doc_id = str(doc.get("targetDocId") or "").strip()[:160]
    if target_doc_id:
        item["targetDocId"] = target_doc_id

    return item


def build_notifications_payload(
    raw_docs: List[Dict[str, Any]],
    generated_at_ms: Optional[int] = None,
    retention_days: int = DEFAULT_RETENTION_DAYS,
    now_ms: Optional[int] = None,
) -> Dict[str, Any]:
    ref_now_ms = int(time.time() * 1000) if now_ms is None else now_ms
    cutoff_ms = ref_now_ms - (retention_days * 24 * 3600 * 1000) if retention_days > 0 else 0

    by_id: Dict[str, Dict[str, Any]] = {}
    for raw_doc in raw_docs:
        normalized = normalize_public_notification(raw_doc, min_created_at_ms=cutoff_ms)
        if normalized is not None:
            by_id[normalized["id"]] = normalized

    sorted_items = sorted(
        by_id.values(),
        key=lambda n: (-int(n["createdAt"]), str(n["id"])),
    )[:MAX_NOTIFICATIONS]

    return {
        "schemaVersion": 1,
        "generatedAtMs": ref_now_ms if generated_at_ms is None else generated_at_ms,
        "totalCount": len(sorted_items),
        "notifications": sorted_items,
    }


def notifications_content_signature(payload: Dict[str, Any]) -> str:
    comparable = {
        "schemaVersion": payload.get("schemaVersion", 1),
        "totalCount": payload.get("totalCount", 0),
        "notifications": payload.get("notifications", []),
    }
    return json.dumps(comparable, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def fetch_global_notifications_with_quota_guard(
    project_id: str,
    db_id: str,
    api_key: str,
    sa_headers: Optional[Dict[str, str]],
    retention_days: int = DEFAULT_RETENTION_DAYS,
) -> List[Dict[str, Any]]:
    base = f"https://firestore.googleapis.com/v1/projects/{project_id}/databases/{db_id}/documents"
    if sa_headers:
        endpoint = f"{base}:runQuery"
        headers = dict(sa_headers)
    else:
        endpoint = f"{base}:runQuery?key={urllib.parse.quote(api_key, safe='')}"
        headers = {}

    cutoff_ms = int(time.time() * 1000) - (retention_days * 24 * 3600 * 1000)
    structured_query: Dict[str, Any] = {
        "from": [{"collectionId": "bibliobf_notifications"}],
        "where": {
            "fieldFilter": {
                "field": {"fieldPath": "createdAt"},
                "op": "GREATER_THAN_OR_EQUAL",
                "value": {"integerValue": str(cutoff_ms)},
            }
        },
        "orderBy": [
            {"field": {"fieldPath": "createdAt"}, "direction": "DESCENDING"}
        ],
        "limit": 100,
    }

    status_code, body = cat._http_json_request(
        "POST",
        endpoint,
        headers=headers,
        body_obj={"structuredQuery": structured_query},
        timeout=30,
    )
    if status_code == 429 or "RESOURCE_EXHAUSTED" in body:
        detail = cat._extract_error_from_body(body)
        raise cat.FirestoreQuotaExceededError(
            f"HTTP 429 lors du runQuery bibliobf_notifications ({detail or 'Quota limit exceeded'})."
        )
    if status_code in (401, 403):
        detail = cat._extract_error_from_body(body)
        raise thumb_sync.FirestoreAuthError(
            f"HTTP {status_code} lors du runQuery bibliobf_notifications (detail={detail or 'Forbidden'})."
        )
    if status_code not in range(200, 300):
        raise RuntimeError(
            f"HTTP {status_code} lors du runQuery bibliobf_notifications: {cat._extract_error_from_body(body)}"
        )

    raw = body.strip()
    if not raw or not raw.startswith("["):
        return []
    items = json.loads(raw)
    docs: List[Dict[str, Any]] = []
    for item in items:
        if not isinstance(item, dict):
            continue
        raw_doc = item.get("document")
        if isinstance(raw_doc, dict):
            docs.append(thumb_sync.parse_firestore_doc(raw_doc))
    return docs


def write_notifications_if_changed(
    output_path: Path,
    new_payload: Dict[str, Any],
    dry_run: bool = False,
) -> bool:
    if output_path.exists():
        try:
            existing = json.loads(output_path.read_text(encoding="utf-8"))
            if (
                isinstance(existing, dict)
                and notifications_content_signature(existing) == notifications_content_signature(new_payload)
            ):
                print(f"[OK] {output_path.name} deja a jour ({new_payload['totalCount']} notifications publiques).")
                return False
        except Exception as exc:
            print(f"[WARN] Impossible de lire l'ancien {output_path.name}: {exc}", file=sys.stderr)

    serialized = json.dumps(new_payload, ensure_ascii=False, separators=(",", ":"))
    size_kb = len(serialized.encode("utf-8")) / 1024.0
    if dry_run:
        print(
            f"[DRY-RUN] {output_path.name} contiendrait {new_payload['totalCount']} notifications publiques ({size_kb:.1f} Ko)."
        )
        return True

    output_path.write_text(serialized + "\n", encoding="utf-8")
    print(
        f"[OK] {output_path.name} ecrit : {new_payload['totalCount']} notifications publiques ({size_kb:.1f} Ko)."
    )
    return True


def main() -> int:
    dry_run = os.environ.get("DRY_RUN", "false").strip().lower() == "true"
    output_path = Path(os.environ.get("NOTIFICATIONS_OUTPUT_PATH", str(DEFAULT_OUTPUT_PATH)))

    project_id, db_id, api_key = thumb_sync.load_firebase_config()
    sa_headers = thumb_sync.get_service_account_headers()
    if not sa_headers and not api_key:
        print(
            "[ERROR] Aucun identifiant Firebase disponible (FIREBASE_SERVICE_ACCOUNT_JSON ou FIREBASE_WEB_API_KEY).",
            file=sys.stderr,
        )
        return 1

    auth_mode = "service-account-oauth" if sa_headers else "web-api-key"
    print(f"[INFO] Export notifications publiques depuis {project_id}/{db_id} (auth={auth_mode}, dry_run={dry_run})...")

    try:
        raw_docs = fetch_global_notifications_with_quota_guard(project_id, db_id, api_key, sa_headers)
    except cat.FirestoreQuotaExceededError as exc:
        print(f"[WARN] Quota Firestore atteint, fichier existant conserve tel quel : {exc}")
        return 0
    except thumb_sync.FirestoreAuthError as exc:
        print(f"[ERROR] {exc}", file=sys.stderr)
        return 1
    except Exception as exc:
        print(f"[ERROR] Echec export notifications Firestore : {exc}", file=sys.stderr)
        return 1

    payload = build_notifications_payload(raw_docs)
    write_notifications_if_changed(output_path, payload, dry_run=dry_run)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
