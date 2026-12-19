#!/usr/bin/env python3
"""
BiblioBF Firestore -> GitHub Static Catalog Exporter.

Exports `bibliobf_documents` from Firestore into a compact, deterministic
`catalog.json` file at the repository root so students can load the full
document catalog from GitHub / Cloudflare Worker with ZERO Firestore reads.

Safety properties:
- Uses pagination (`pageSize=200`).
- Short-circuits cleanly on HTTP 429 (quota limit exceeded) WITHOUT overwriting
  an existing valid `catalog.json`.
- Strips oversized raw base64 blobs (`data:image/...`, oversized `pdfSamplePagesJson`)
  so `catalog.json` remains small and fast on slow mobile networks.
- Deterministic sorting by document ID so GitHub Actions commits ONLY when
  catalog content actually changes.
"""

from __future__ import annotations

import json
import os
import sys
import time
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import sync_github_thumbnails as thumb_sync  # noqa: E402

try:
    import requests
except ImportError:  # pragma: no cover
    requests = None  # type: ignore[assignment]

DEFAULT_OUTPUT_PATH = REPO_ROOT / "catalog.json"
MAX_EMBEDDED_FIELD_CHARS = 8_000
MAX_SAMPLE_PAGES_CHARS = 12_000
MAX_CORRECTIONS_CHARS = 16_000
MAX_IMAGE_URIS_CHARS = 16_000


class FirestoreQuotaExceededError(RuntimeError):
    """Raised when Firestore returns HTTP 429 / RESOURCE_EXHAUSTED."""


def is_junk_document(doc: Dict[str, Any]) -> bool:
    title = str(doc.get("title") or "").strip()
    desc = str(doc.get("description") or "").strip()
    t_low = title.lower()
    d_low = desc.lower()
    if not title:
        return True
    if "sentinelle" in t_low or "sentinelle" in d_low or "grand inventeur" in t_low:
        return True
    if "test document" in t_low or "bibliobf test" in t_low or t_low in ("test", "untitled"):
        return True
    if (
        t_low.startswith("doc admin")
        or title.startswith("Doc 17")
        or title.startswith("Doc 18")
        or title.startswith("Doc 19")
        or (title.startswith("Doc ") and len(title) > 4 and title[4].isdigit())
    ):
        return True
    return False


def _sanitize_url_or_ref(raw: Any, max_len: int = 2048) -> Optional[str]:
    if raw is None:
        return None
    val = str(raw).strip()
    if not val or val.lower() == "null":
        return None
    # Drop huge raw base64 data URIs from static catalog JSON
    if val.lower().startswith("data:") and len(val) > MAX_EMBEDDED_FIELD_CHARS:
        return None
    if len(val) > max_len and not val.lower().startswith("https://"):
        return None
    return val


def _sanitize_json_string_field(raw: Any, max_len: int) -> str:
    if raw is None:
        return ""
    val = str(raw).strip()
    if not val or val.lower() == "null":
        return ""
    if "data:image/" in val.lower() and len(val) > max_len:
        return ""
    if len(val) > max_len:
        return ""
    return val


def _to_int(raw: Any, default: int = 0) -> int:
    try:
        return int(float(raw))
    except Exception:
        return default


def _to_float(raw: Any, default: float = 0.0) -> float:
    try:
        return round(float(raw), 2)
    except Exception:
        return default


def _to_bool(raw: Any, default: bool = False) -> bool:
    if isinstance(raw, bool):
        return raw
    if isinstance(raw, str):
        low = raw.strip().lower()
        if low in ("true", "1", "yes"):
            return True
        if low in ("false", "0", "no"):
            return False
    return default


def normalize_catalog_document(doc: Dict[str, Any]) -> Tuple[Optional[Dict[str, Any]], bool, int]:
    """Return (normalized_active_doc_or_none, is_hidden, updated_at_ms)."""
    doc_id = str(doc.get("id") or "").strip()
    if not doc_id:
        return None, False, 0

    updated_at = _to_int(doc.get("updatedAt"), 0)
    is_hidden = _to_bool(doc.get("isHidden"), False)
    if is_hidden:
        return None, True, updated_at

    if is_junk_document(doc):
        return None, False, updated_at

    normalized: Dict[str, Any] = {
        "id": doc_id,
        "title": str(doc.get("title") or "").strip(),
        "description": str(doc.get("description") or "").strip()[:2000],
        "subject": str(doc.get("subject") or "Mathématiques").strip() or "Mathématiques",
        "gradeLevel": str(doc.get("gradeLevel") or "3e").strip() or "3e",
        "docType": str(doc.get("docType") or "Sujet").strip() or "Sujet",
        "category": str(doc.get("category") or "Général").strip() or "Général",
        "year": _to_int(doc.get("year"), 2025),
        "sessionTour": str(doc.get("sessionTour") or "1er Tour").strip() or "1er Tour",
        "authorName": str(doc.get("authorName") or "Éducation Nationale BF").strip() or "Éducation Nationale BF",
        "authorId": str(doc.get("authorId") or "cloud_admin").strip() or "cloud_admin",
        "downloadCount": _to_int(doc.get("downloadCount"), 0),
        "readCount": _to_int(doc.get("readCount"), 0),
        "rating": _to_float(doc.get("rating"), 0.0),
        "pageCount": _to_int(doc.get("pageCount"), 4),
        "durationOrCoeff": str(doc.get("durationOrCoeff") or "Durée: 2h00 • Coeff: 3").strip()
        or "Durée: 2h00 • Coeff: 3",
        "fileSizeFormatted": str(doc.get("fileSizeFormatted") or "1.5 Mo").strip() or "1.5 Mo",
        "isVerifiedByAdmin": _to_bool(doc.get("isVerifiedByAdmin"), True),
        "publicationDateMillis": _to_int(doc.get("publicationDateMillis"), updated_at or 0),
        "updatedAt": updated_at,
        "contentKeywords": str(doc.get("contentKeywords") or "").strip()[:4000],
    }

    pdf_url = _sanitize_url_or_ref(doc.get("pdfUrl"), max_len=2048)
    if pdf_url:
        normalized["pdfUrl"] = pdf_url

    cover_url = _sanitize_url_or_ref(doc.get("coverUrl"), max_len=2048)
    if cover_url:
        normalized["coverUrl"] = cover_url

    sample_json = _sanitize_json_string_field(doc.get("pdfSamplePagesJson"), MAX_SAMPLE_PAGES_CHARS)
    if sample_json:
        normalized["pdfSamplePagesJson"] = sample_json

    image_uris_json = _sanitize_json_string_field(doc.get("imageUrisJson"), MAX_IMAGE_URIS_CHARS)
    if image_uris_json:
        normalized["imageUrisJson"] = image_uris_json

    corrections_json = _sanitize_json_string_field(doc.get("correctionsJson"), MAX_CORRECTIONS_CHARS)
    if corrections_json:
        normalized["correctionsJson"] = corrections_json

    return normalized, False, updated_at


def build_catalog_payload(raw_docs: List[Dict[str, Any]], generated_at_ms: Optional[int] = None) -> Dict[str, Any]:
    active_by_id: Dict[str, Dict[str, Any]] = {}
    hidden_ids: set[str] = set()
    max_updated_at = 0

    for raw_doc in raw_docs:
        normalized, is_hidden, updated_at = normalize_catalog_document(raw_doc)
        if updated_at > max_updated_at:
            max_updated_at = updated_at
        raw_id = str(raw_doc.get("id") or "").strip()
        if is_hidden and raw_id:
            hidden_ids.add(raw_id)
            active_by_id.pop(raw_id, None)
        elif normalized is not None:
            active_by_id[normalized["id"]] = normalized
            hidden_ids.discard(normalized["id"])

    sorted_docs = sorted(active_by_id.values(), key=lambda d: d["id"])
    sorted_hidden = sorted(hidden_ids)

    return {
        "schemaVersion": 1,
        "generatedAtMs": int(time.time() * 1000) if generated_at_ms is None else generated_at_ms,
        "maxUpdatedAt": max_updated_at,
        "totalActive": len(sorted_docs),
        "documents": sorted_docs,
        "hiddenDocIds": sorted_hidden,
    }


def catalog_content_signature(payload: Dict[str, Any]) -> str:
    """Compare catalog contents ignoring generatedAtMs so unchanged exports produce no Git diff."""
    comparable = {
        "schemaVersion": payload.get("schemaVersion", 1),
        "maxUpdatedAt": payload.get("maxUpdatedAt", 0),
        "totalActive": payload.get("totalActive", 0),
        "documents": payload.get("documents", []),
        "hiddenDocIds": payload.get("hiddenDocIds", []),
    }
    return json.dumps(comparable, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def fetch_all_documents_with_quota_guard(client: thumb_sync.FirestoreClient) -> List[Dict[str, Any]]:
    docs: List[Dict[str, Any]] = []
    page_token: Optional[str] = None
    params_base, headers = client._auth_params_headers()
    while True:
        params = dict(params_base)
        params["pageSize"] = "200"
        if page_token:
            params["pageToken"] = page_token
        resp = client.session.get(
            f"{client.base_url}/bibliobf_documents",
            params=params,
            headers=headers,
            timeout=25,
        )
        if resp.status_code == 429 or "RESOURCE_EXHAUSTED" in (resp.text or ""):
            detail = thumb_sync._extract_firestore_error_detail(resp)
            raise FirestoreQuotaExceededError(
                f"HTTP 429 lors de la lecture de bibliobf_documents ({detail or 'Quota limit exceeded'})."
            )
        if resp.status_code in (401, 403):
            detail = thumb_sync._extract_firestore_error_detail(resp)
            raise thumb_sync.FirestoreAuthError(
                f"HTTP {resp.status_code} lors de la lecture de bibliobf_documents "
                f"(auth={client.auth_mode}, détail={detail or 'Forbidden'})."
            )
        resp.raise_for_status()
        payload = resp.json()
        for item in payload.get("documents", []):
            docs.append(thumb_sync.parse_firestore_doc(item))
        page_token = payload.get("nextPageToken")
        if not page_token:
            break
    return docs


def write_catalog_if_changed(output_path: Path, new_payload: Dict[str, Any], dry_run: bool = False) -> bool:
    if output_path.exists():
        try:
            existing = json.loads(output_path.read_text(encoding="utf-8"))
            if isinstance(existing, dict) and catalog_content_signature(existing) == catalog_content_signature(new_payload):
                print(f"[OK] {output_path.name} deja a jour ({new_payload['totalActive']} documents actifs).")
                return False
        except Exception as exc:
            print(f"[WARN] Impossible de lire l'ancien {output_path.name}: {exc}", file=sys.stderr)

    serialized = json.dumps(new_payload, ensure_ascii=False, separators=(",", ":"))
    size_kb = len(serialized.encode("utf-8")) / 1024.0
    if dry_run:
        print(
            f"[DRY-RUN] {output_path.name} contiendrait {new_payload['totalActive']} documents actifs "
            f"et {len(new_payload['hiddenDocIds'])} masques ({size_kb:.1f} Ko)."
        )
        return True

    output_path.write_text(serialized + "\n", encoding="utf-8")
    print(
        f"[OK] {output_path.name} ecrit : {new_payload['totalActive']} documents actifs, "
        f"{len(new_payload['hiddenDocIds'])} masques ({size_kb:.1f} Ko)."
    )
    return True


def main() -> int:
    if requests is None:
        print("[ERROR] Module 'requests' requis.", file=sys.stderr)
        return 1

    dry_run = os.environ.get("DRY_RUN", "false").strip().lower() == "true"
    output_path = Path(os.environ.get("CATALOG_OUTPUT_PATH", str(DEFAULT_OUTPUT_PATH)))

    project_id, db_id, api_key = thumb_sync.load_firebase_config()
    sa_headers = thumb_sync.get_service_account_headers()
    if not sa_headers and not api_key:
        print("[ERROR] Aucun identifiant Firebase disponible (FIREBASE_SERVICE_ACCOUNT_JSON ou FIREBASE_WEB_API_KEY).", file=sys.stderr)
        return 1

    client = thumb_sync.FirestoreClient(project_id, db_id, api_key, sa_headers)
    print(f"[INFO] Export catalogue depuis {project_id}/{db_id} (auth={client.auth_mode}, dry_run={dry_run})...")

    try:
        raw_docs = fetch_all_documents_with_quota_guard(client)
    except FirestoreQuotaExceededError as exc:
        print(f"[WARN] Quota Firestore atteint, fichier existant conserve tel quel : {exc}")
        return 0
    except thumb_sync.FirestoreAuthError as exc:
        print(f"[ERROR] {exc}", file=sys.stderr)
        return 1
    except Exception as exc:
        print(f"[ERROR] Echec export catalogue Firestore : {exc}", file=sys.stderr)
        return 1

    payload = build_catalog_payload(raw_docs)
    if payload["totalActive"] == 0 and output_path.exists():
        print("[WARN] Firestore a retourne 0 document actif ; conservation de l'ancien catalog.json par securite.")
        return 0

    write_catalog_if_changed(output_path, payload, dry_run=dry_run)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
