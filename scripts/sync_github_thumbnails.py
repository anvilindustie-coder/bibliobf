#!/usr/bin/env python3
"""
BiblioBF GitHub Thumbnail Synchronization Engine (Idempotent & Loop-Free).

- Scans Firestore `bibliobf_documents` via pagination (no artificial 100-doc cap).
- Skips documents whose `coverUrl` already points to GitHub / Workers Relay
  (optionally verifying HTTP 200 when VERIFY_REMOTE_COVERS=true).
- If `thumbnails/thumb_<cleanId>.webp` already exists in the repo and is valid,
  re-links its raw GitHub URL in Firestore WITHOUT regenerating the image.
- Otherwise extracts page 1 (from existing cover image, PDF URL, firestore_file
  chunks, or scanned image URI), converts to <= 400px lightweight WebP, saves it
  under `thumbnails/`, and updates `coverUrl` in Firestore.
- Respects MAX_DOCS per run so workflows stay fast and bounded.
"""

from __future__ import annotations

import base64
import hashlib
import io
import json
import os
import re
import sys
import time
import urllib.parse
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

try:
    import pymupdf as fitz  # PyMuPDF >= 1.24
except ImportError:  # pragma: no cover
    try:
        import fitz  # PyMuPDF fallback
    except ImportError:  # pragma: no cover
        fitz = None  # type: ignore[assignment]

try:
    import requests
except ImportError:  # pragma: no cover
    requests = None  # type: ignore[assignment]

try:
    from PIL import Image
except ImportError:  # pragma: no cover
    Image = None  # type: ignore[assignment]

REPO_ROOT = Path(__file__).resolve().parent.parent
THUMB_DIR = REPO_ROOT / "thumbnails"
GOOGLE_SERVICES_PATH = REPO_ROOT / "app" / "google-services.json"
FIREBASE_XML_PATH = REPO_ROOT / "app" / "src" / "main" / "res" / "values" / "firebase_applet_config.xml"

DEFAULT_PROJECT_ID = "biblio-bf-79bf5"
DEFAULT_DB_ID = "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53"
DEFAULT_BRANCH = "main"
MAX_PDF_BYTES = 35 * 1024 * 1024
MAX_IMAGE_BYTES = 8 * 1024 * 1024
THUMB_WIDTH = 400
WEBP_QUALITY = 82
USER_AGENT = "BiblioBF-ThumbnailSync/1.0"


def load_firebase_config() -> Tuple[str, str, str]:
    project_id = os.environ.get("FIREBASE_PROJECT_ID", "").strip()
    api_key = os.environ.get("FIREBASE_WEB_API_KEY", "").strip()
    db_id = os.environ.get("FIREBASE_DB_ID", "").strip()

    if GOOGLE_SERVICES_PATH.exists():
        try:
            gs = json.loads(GOOGLE_SERVICES_PATH.read_text(encoding="utf-8"))
            if not project_id:
                project_id = gs.get("project_info", {}).get("project_id", "").strip()
            if not api_key:
                for client in gs.get("client", []):
                    keys = client.get("api_key", [])
                    if keys and keys[0].get("current_key"):
                        api_key = keys[0]["current_key"].strip()
                        break
        except Exception as exc:
            print(f"[WARN] Could not parse google-services.json: {exc}", file=sys.stderr)

    if not db_id and FIREBASE_XML_PATH.exists():
        try:
            xml_text = FIREBASE_XML_PATH.read_text(encoding="utf-8")
            m = re.search(r'<string name="firestore_database_id"[^>]*>([^<]+)</string>', xml_text)
            if m:
                db_id = m.group(1).strip()
        except Exception:
            pass

    return (
        project_id or DEFAULT_PROJECT_ID,
        db_id or DEFAULT_DB_ID,
        api_key,
    )


def get_service_account_headers() -> Optional[Dict[str, str]]:
    sa_raw = os.environ.get("FIREBASE_SERVICE_ACCOUNT_JSON", "").strip()
    if not sa_raw:
        return None
    try:
        from google.auth.transport.requests import Request as GoogleAuthRequest
        from google.oauth2 import service_account

        info = json.loads(sa_raw)
        creds = service_account.Credentials.from_service_account_info(
            info,
            scopes=["https://www.googleapis.com/auth/datastore"],
        )
        creds.refresh(GoogleAuthRequest())
        return {"Authorization": f"Bearer {creds.token}"}
    except Exception as exc:
        print(f"[WARN] Service account auth failed, falling back to API key: {exc}", file=sys.stderr)
        return None


def sanitize_path_segment(raw: str) -> str:
    return re.sub(r"[^a-zA-Z0-9._-]", "_", raw.strip())


def build_thumb_filename(doc_id: str) -> str:
    clean_id = sanitize_path_segment(doc_id)
    if clean_id.startswith("thumb_"):
        clean_id = clean_id[len("thumb_"):]
    if clean_id.endswith(".webp"):
        clean_id = clean_id[:-len(".webp")]
    if not clean_id:
        clean_id = hashlib.sha256(doc_id.encode("utf-8")).hexdigest()[:16]
    return f"thumb_{clean_id}.webp"


def is_github_or_relay_url(url: Optional[str]) -> bool:
    if not url:
        return False
    low = url.strip().lower()
    return low.startswith("https://") and ("github" in low or "workers.dev" in low)


def parse_firestore_field(val_obj: Dict[str, Any]) -> Any:
    if not isinstance(val_obj, dict):
        return None
    if "stringValue" in val_obj:
        return val_obj["stringValue"]
    if "integerValue" in val_obj:
        try:
            return int(val_obj["integerValue"])
        except Exception:
            return 0
    if "doubleValue" in val_obj:
        return float(val_obj["doubleValue"])
    if "booleanValue" in val_obj:
        return bool(val_obj["booleanValue"])
    if "nullValue" in val_obj:
        return None
    if "bytesValue" in val_obj:
        return val_obj["bytesValue"]
    if "arrayValue" in val_obj:
        return [parse_firestore_field(v) for v in val_obj["arrayValue"].get("values", [])]
    if "mapValue" in val_obj:
        return {k: parse_firestore_field(v) for k, v in val_obj["mapValue"].get("fields", {}).items()}
    return None


def parse_firestore_doc(raw_doc: Dict[str, Any]) -> Dict[str, Any]:
    fields = raw_doc.get("fields", {})
    parsed = {k: parse_firestore_field(v) for k, v in fields.items()}
    if not parsed.get("id"):
        parsed["id"] = raw_doc.get("name", "").rsplit("/", 1)[-1]
    parsed["_name"] = raw_doc.get("name", "")
    return parsed


class FirestoreAuthError(RuntimeError):
    """Raised when Firestore rejects credentials or lacks permissions."""


def _extract_firestore_error_detail(resp: Any) -> str:
    try:
        payload = resp.json()
        err = payload.get("error", {}) if isinstance(payload, dict) else {}
        status = str(err.get("status", "")).strip()
        msg = str(err.get("message", "")).strip()
        if status or msg:
            return f"{status}: {msg}".strip(": ")
    except Exception:
        pass
    text = getattr(resp, "text", "") or ""
    return text.strip()[:240]


class FirestoreClient:
    def __init__(self, project_id: str, db_id: str, api_key: str, sa_headers: Optional[Dict[str, str]]):
        self.project_id = project_id
        self.db_id = db_id
        self.api_key = api_key
        self.sa_headers = sa_headers
        self.base_url = f"https://firestore.googleapis.com/v1/projects/{project_id}/databases/{db_id}/documents"
        self.session = requests.Session()
        self.session.headers.update({"User-Agent": USER_AGENT})

    @property
    def auth_mode(self) -> str:
        if self.sa_headers:
            return "service-account-oauth"
        if self.api_key:
            return "web-api-key"
        return "none"

    def _auth_params_headers(self) -> Tuple[Dict[str, str], Dict[str, str]]:
        if self.sa_headers:
            return {}, dict(self.sa_headers)
        if self.api_key:
            return {"key": self.api_key}, {}
        return {}, {}

    def list_documents(self, collection: str) -> List[Dict[str, Any]]:
        docs: List[Dict[str, Any]] = []
        page_token: Optional[str] = None
        params_base, headers = self._auth_params_headers()
        while True:
            params = dict(params_base)
            params["pageSize"] = "200"
            if page_token:
                params["pageToken"] = page_token
            resp = self.session.get(f"{self.base_url}/{collection}", params=params, headers=headers, timeout=25)
            if resp.status_code in (401, 403):
                detail = _extract_firestore_error_detail(resp)
                hint = (
                    "Ajoutez le secret GitHub `FIREBASE_SERVICE_ACCOUNT_JSON` (clé privée du compte de service Firebase) "
                    "car l'API REST Firestore refuse les appels sans jeton OAuth administrateur."
                    if self.auth_mode != "service-account-oauth"
                    else "Vérifiez que le compte de service de `FIREBASE_SERVICE_ACCOUNT_JSON` possède le rôle "
                         "`Cloud Datastore User` / `Firebase Admin` sur le projet."
                )
                raise FirestoreAuthError(
                    f"HTTP {resp.status_code} lors de la lecture de `{collection}` "
                    f"(auth={self.auth_mode}, détail={detail or 'Forbidden'}). {hint}"
                )
            resp.raise_for_status()
            payload = resp.json()
            for item in payload.get("documents", []):
                docs.append(parse_firestore_doc(item))
            page_token = payload.get("nextPageToken")
            if not page_token:
                break
        return docs

    def patch_document_cover(self, doc_id: str, cover_url: str) -> Tuple[bool, str]:
        params, headers = self._auth_params_headers()
        encoded_id = urllib.parse.quote(doc_id, safe="")
        query_parts = [f"{k}={urllib.parse.quote(v, safe='')}" for k, v in params.items()]
        query_parts.append("updateMask.fieldPaths=coverUrl")
        query_parts.append("updateMask.fieldPaths=updatedAt")
        url = f"{self.base_url}/bibliobf_documents/{encoded_id}?{'&'.join(query_parts)}"
        now_ms = str(int(time.time() * 1000))
        body = {
            "fields": {
                "coverUrl": {"stringValue": cover_url[:120000]},
                "updatedAt": {"integerValue": now_ms},
            }
        }
        try:
            resp = self.session.patch(url, json=body, headers=headers, timeout=20)
            if 200 <= resp.status_code < 300:
                return True, ""
            return False, f"HTTP {resp.status_code}: {resp.text[:220]}"
        except Exception as exc:
            return False, str(exc)

    def download_firestore_chunks(self, storage_path: str, max_bytes: int) -> Optional[bytes]:
        raw = storage_path.strip()
        if raw.startswith("data:") and "base64," in raw:
            try:
                return base64.b64decode(raw.split("base64,", 1)[1])
            except Exception:
                return None

        normalized = raw.removeprefix("firestore://file/").lstrip("/")
        for prefix in ("documents/", "corrections/"):
            if normalized.startswith(prefix):
                normalized = normalized[len(prefix):]

        clean_no_pdf = sanitize_path_segment(normalized.removesuffix(".pdf"))
        clean_exact = sanitize_path_segment(normalized)
        candidates = []
        for k in (clean_exact, clean_no_pdf, f"pdf_{clean_no_pdf}", f"img_{clean_no_pdf}", f"thumb_{clean_no_pdf}"):
            if k and k not in candidates:
                candidates.append(k)

        params, headers = self._auth_params_headers()
        run_query_url = f"{self.base_url}:runQuery"

        for file_key in candidates:
            try:
                query = {
                    "structuredQuery": {
                        "from": [{"collectionId": "bibliobf_file_chunks"}],
                        "where": {
                            "fieldFilter": {
                                "field": {"fieldPath": "fileKey"},
                                "op": "EQUAL",
                                "value": {"stringValue": file_key},
                            }
                        },
                        "limit": 80,
                    }
                }
                resp = self.session.post(run_query_url, params=params, headers=headers, json=query, timeout=30)
                if not (200 <= resp.status_code < 300):
                    continue
                rows = resp.json()
                if not isinstance(rows, list):
                    continue
                chunks: List[Tuple[int, int, bytes]] = []
                for row in rows:
                    doc_obj = row.get("document")
                    if not doc_obj:
                        continue
                    fields = doc_obj.get("fields", {})
                    idx = int(fields.get("chunkIndex", {}).get("integerValue", len(chunks)))
                    total = int(fields.get("totalChunks", {}).get("integerValue", 1))
                    b64 = fields.get("data", {}).get("bytesValue", "")
                    if not b64:
                        continue
                    raw_bytes = base64.b64decode(b64)
                    if raw_bytes:
                        chunks.append((idx, total, raw_bytes))
                if not chunks:
                    continue
                chunks.sort(key=lambda c: c[0])
                expected_total = max(1, chunks[0][1])
                if len(chunks) < expected_total:
                    continue
                buf = io.BytesIO()
                total_size = 0
                valid = True
                for expected_idx, (idx, _, data) in enumerate(chunks):
                    if idx != expected_idx:
                        valid = False
                        break
                    total_size += len(data)
                    if total_size > max_bytes:
                        valid = False
                        break
                    buf.write(data)
                if valid and total_size > 0:
                    return buf.getvalue()
            except Exception:
                continue
        return None


def download_url_bounded(session: requests.Session, url: str, max_bytes: int, timeout: int = 25) -> Optional[bytes]:
    try:
        with session.get(url, stream=True, timeout=timeout, allow_redirects=True) as resp:
            if not (200 <= resp.status_code < 300):
                return None
            out = io.BytesIO()
            total = 0
            for chunk in resp.iter_content(chunk_size=65536):
                if not chunk:
                    continue
                total += len(chunk)
                if total > max_bytes:
                    return None
                out.write(chunk)
            data = out.getvalue()
            return data if len(data) > 50 else None
    except Exception:
        return None


def is_valid_webp_file(path: Path) -> bool:
    if not path.exists() or not path.is_file() or path.stat().st_size < 150:
        return False
    try:
        header = path.read_bytes()[:16]
        if len(header) < 12 or header[:4] != b"RIFF" or header[8:12] != b"WEBP":
            return False
        if Image is not None:
            with Image.open(path) as img:
                img.verify()
        return True
    except Exception:
        return False


def image_bytes_to_webp(raw_bytes: bytes) -> Optional[bytes]:
    try:
        with Image.open(io.BytesIO(raw_bytes)) as img:
            if img.mode not in ("RGB", "RGBA"):
                img = img.convert("RGBA" if "A" in img.getbands() else "RGB")
            if img.mode == "RGBA":
                bg = Image.new("RGB", img.size, (255, 255, 255))
                bg.paste(img, mask=img.split()[3])
                img = bg
            w, h = img.size
            if w <= 0 or h <= 0:
                return None
            if w > THUMB_WIDTH:
                target_h = max(160, min(700, int((THUMB_WIDTH / float(w)) * h)))
                img = img.resize((THUMB_WIDTH, target_h), Image.Resampling.LANCZOS)
            out = io.BytesIO()
            img.save(out, format="WEBP", quality=WEBP_QUALITY, method=6)
            webp_bytes = out.getvalue()
            return webp_bytes if len(webp_bytes) > 150 else None
    except Exception:
        return None


def pdf_bytes_to_webp(pdf_bytes: bytes) -> Optional[bytes]:
    if not pdf_bytes or not pdf_bytes.lstrip()[:8].startswith(b"%PDF"):
        return None
    doc = None
    try:
        doc = fitz.open(stream=pdf_bytes, filetype="pdf")
        if doc.page_count <= 0:
            return None
        page = doc.load_page(0)
        rect = page.rect
        pw = max(1.0, rect.width)
        scale = THUMB_WIDTH / pw
        # Keep zoom within sane bounds
        scale = max(0.3, min(3.5, scale))
        pix = page.get_pixmap(matrix=fitz.Matrix(scale, scale), alpha=False)
        img = Image.frombytes("RGB", [pix.width, pix.height], pix.samples)
        w, h = img.size
        if w > THUMB_WIDTH:
            target_h = max(200, min(700, int((THUMB_WIDTH / float(w)) * h)))
            img = img.resize((THUMB_WIDTH, target_h), Image.Resampling.LANCZOS)
        out = io.BytesIO()
        img.save(out, format="WEBP", quality=WEBP_QUALITY, method=6)
        webp_bytes = out.getvalue()
        return webp_bytes if len(webp_bytes) > 150 else None
    except Exception:
        return None
    finally:
        if doc is not None:
            try:
                doc.close()
            except Exception:
                pass


def fetch_media_bytes(fs: FirestoreClient, session: requests.Session, ref: str, max_bytes: int) -> Optional[bytes]:
    clean = (ref or "").strip()
    if not clean:
        return None
    if clean.startswith("data:") and "base64," in clean:
        try:
            return base64.b64decode(clean.split("base64,", 1)[1])
        except Exception:
            return None
    if clean.startswith("firestore://"):
        return fs.download_firestore_chunks(clean, max_bytes)
    if clean.startswith("http://") or clean.startswith("https://"):
        return download_url_bounded(session, clean, max_bytes)
    return None


def is_remote_cover_alive(session: requests.Session, url: str) -> bool:
    try:
        resp = session.head(url, timeout=8, allow_redirects=True)
        if 200 <= resp.status_code < 300:
            ctype = resp.headers.get("Content-Type", "").lower()
            return (not ctype) or ("image" in ctype) or ("octet-stream" in ctype)
        if resp.status_code in (403, 405):
            # Some CDNs block HEAD; inspect tiny range
            r2 = session.get(url, headers={"Range": "bytes=0-64"}, timeout=8, stream=True)
            ok = 200 <= r2.status_code < 300
            r2.close()
            return ok
        return False
    except Exception:
        return False


def extract_first_scanned_uri(image_uris_json: Any) -> Optional[str]:
    if not image_uris_json:
        return None
    if isinstance(image_uris_json, list):
        for item in image_uris_json:
            if isinstance(item, str) and item.strip():
                return item.strip()
        return None
    if isinstance(image_uris_json, str):
        try:
            arr = json.loads(image_uris_json)
            if isinstance(arr, list):
                for item in arr:
                    if isinstance(item, str) and item.strip():
                        return item.strip()
        except Exception:
            pass
    return None


def main() -> int:
    repo_slug = os.environ.get("GITHUB_REPOSITORY", "").strip()
    branch = os.environ.get("GITHUB_BRANCH", DEFAULT_BRANCH).strip() or DEFAULT_BRANCH
    max_docs = max(1, int(os.environ.get("MAX_DOCS", "60")))
    verify_remote = os.environ.get("VERIFY_REMOTE_COVERS", "false").strip().lower() == "true"
    dry_run = os.environ.get("DRY_RUN", "false").strip().lower() == "true"

    if fitz is None or requests is None or Image is None:
        print(
            "[ERROR] Missing required packages (pymupdf, pillow, requests). "
            "Install with: pip install pymupdf pillow requests google-auth",
            file=sys.stderr,
        )
        return 1

    if not repo_slug or "/" not in repo_slug:
        print("[ERROR] GITHUB_REPOSITORY (owner/repo) is required.", file=sys.stderr)
        return 1

    THUMB_DIR.mkdir(parents=True, exist_ok=True)
    project_id, db_id, api_key = load_firebase_config()
    sa_headers = get_service_account_headers()
    fs = FirestoreClient(project_id, db_id, api_key, sa_headers)

    if fs.auth_mode == "none":
        print(
            "[ERROR] Aucun identifiant Firebase trouvé : définissez le secret GitHub "
            "`FIREBASE_SERVICE_ACCOUNT_JSON` (recommandé pour lecture/écriture Firestore), "
            "ou à défaut `GOOGLE_SERVICES_JSON` / `FIREBASE_WEB_API_KEY`.",
            file=sys.stderr,
        )
        return 1

    if fs.auth_mode == "web-api-key":
        print(
            "[WARN] Authentification par clé API Web uniquement (`FIREBASE_SERVICE_ACCOUNT_JSON` absent) : "
            "les écritures Firestore (`coverUrl`) et les lectures si les règles exigent une auth risquent "
            "de renvoyer HTTP 403 PERMISSION_DENIED.",
            file=sys.stderr,
        )

    media_session = requests.Session()
    media_session.headers.update({"User-Agent": USER_AGENT})

    print(
        f"[INFO] Scanning Firestore '{project_id}' / '{db_id}' "
        f"(auth={fs.auth_mode}, max_docs={max_docs}, verify_remote={verify_remote}, dry_run={dry_run})"
    )
    try:
        all_docs = fs.list_documents("bibliobf_documents")
    except FirestoreAuthError as exc:
        print(f"[ERROR] {exc}", file=sys.stderr)
        return 1
    print(f"[INFO] Loaded {len(all_docs)} document(s) from Firestore.")

    # Duplicate catalog check (diagnostic only; never destructive)
    seen_signatures: Dict[str, List[str]] = {}
    for d in all_docs:
        if d.get("isHidden"):
            continue
        sig = "|".join([
            re.sub(r"\s+", " ", str(d.get("title", "")).strip().lower()),
            str(d.get("subject", "")).strip().lower(),
            str(d.get("gradeLevel", "")).strip().lower(),
        ])
        if sig.strip("|"):
            seen_signatures.setdefault(sig, []).append(str(d.get("id", "")))
    duplicate_groups = {k: v for k, v in seen_signatures.items() if len(v) > 1}

    stats = {
        "total": len(all_docs),
        "hidden_skipped": 0,
        "already_github_skipped": 0,
        "relinked_existing_file": 0,
        "extracted_and_uploaded": 0,
        "extraction_failed": 0,
        "firestore_patch_failed": 0,
        "deferred_by_batch_cap": 0,
    }
    failures: List[str] = []
    processed_changes = 0

    for doc in all_docs:
        doc_id = str(doc.get("id", "")).strip()
        if not doc_id:
            continue
        if doc.get("isHidden") is True:
            stats["hidden_skipped"] += 1
            continue

        title = str(doc.get("title", doc_id)).strip()
        current_cover = str(doc.get("coverUrl") or "").strip()
        thumb_filename = build_thumb_filename(doc_id)
        thumb_path = THUMB_DIR / thumb_filename
        expected_raw_url = f"https://raw.githubusercontent.com/{repo_slug}/{branch}/thumbnails/{urllib.parse.quote(thumb_filename)}"

        # 1. Already hosted on GitHub / Workers Relay
        if is_github_or_relay_url(current_cover):
            if not verify_remote:
                stats["already_github_skipped"] += 1
                continue
            if is_remote_cover_alive(media_session, current_cover):
                stats["already_github_skipped"] += 1
                continue
            print(f"[WARN] Broken remote GitHub cover detected for {doc_id} ({title}): {current_cover}")

        # 2. Local repo file already exists & is valid WebP -> relink only (no duplicate extraction!)
        if is_valid_webp_file(thumb_path):
            if current_cover == expected_raw_url:
                stats["already_github_skipped"] += 1
                continue
            if dry_run:
                print(f"[DRY-RUN] Would relink {doc_id} -> {expected_raw_url}")
                stats["relinked_existing_file"] += 1
                continue
            ok, err = fs.patch_document_cover(doc_id, expected_raw_url)
            if ok:
                stats["relinked_existing_file"] += 1
                print(f"[RELINK] {doc_id} ({title}) -> existing {thumb_filename}")
            else:
                stats["firestore_patch_failed"] += 1
                failures.append(f"{doc_id} ({title}): relink Firestore failed ({err})")
            continue

        # 3. Respect batch cap for new extractions
        if processed_changes >= max_docs:
            stats["deferred_by_batch_cap"] += 1
            continue

        processed_changes += 1
        webp_bytes: Optional[bytes] = None
        source_used = ""

        # (a) Existing non-GitHub cover image (e.g., Supabase, data URI, firestore://)
        if current_cover and not is_github_or_relay_url(current_cover):
            raw_cover = fetch_media_bytes(fs, media_session, current_cover, MAX_IMAGE_BYTES)
            if raw_cover:
                webp_bytes = image_bytes_to_webp(raw_cover)
                if webp_bytes:
                    source_used = "legacy-cover"

        # (b) PDF page 1
        pdf_url = str(doc.get("pdfUrl") or "").strip()
        if webp_bytes is None and pdf_url:
            raw_pdf = fetch_media_bytes(fs, media_session, pdf_url, MAX_PDF_BYTES)
            if raw_pdf:
                webp_bytes = pdf_bytes_to_webp(raw_pdf)
                if webp_bytes:
                    source_used = "pdf-page-1"

        # (c) Scanned image page 1
        if webp_bytes is None:
            first_scan = extract_first_scanned_uri(doc.get("imageUrisJson"))
            if first_scan:
                raw_scan = fetch_media_bytes(fs, media_session, first_scan, MAX_IMAGE_BYTES)
                if raw_scan:
                    webp_bytes = image_bytes_to_webp(raw_scan)
                    if webp_bytes:
                        source_used = "scan-page-1"

        if not webp_bytes:
            stats["extraction_failed"] += 1
            failures.append(f"{doc_id} ({title}): aucune source valide (cover/PDF/scan inaccessible ou corrompu)")
            continue

        if dry_run:
            stats["extracted_and_uploaded"] += 1
            print(f"[DRY-RUN] Would save {thumb_filename} ({len(webp_bytes)} B via {source_used}) & update {doc_id}")
            continue

        thumb_path.write_bytes(webp_bytes)
        if not is_valid_webp_file(thumb_path):
            thumb_path.unlink(missing_ok=True)
            stats["extraction_failed"] += 1
            failures.append(f"{doc_id} ({title}): fichier WebP généré invalide")
            continue

        ok, err = fs.patch_document_cover(doc_id, expected_raw_url)
        if ok:
            stats["extracted_and_uploaded"] += 1
            print(f"[OK] {doc_id} ({title}) -> {thumb_filename} ({len(webp_bytes)} B, {source_used})")
        else:
            # Roll back orphan file if Firestore didn't accept the update
            thumb_path.unlink(missing_ok=True)
            stats["firestore_patch_failed"] += 1
            failures.append(f"{doc_id} ({title}): échec PATCH Firestore ({err})")

    # GitHub Actions summary
    summary_lines = [
        "## BiblioBF — Synchronisation des Miniatures GitHub",
        "",
        f"- **Documents analysés** : {stats['total']}",
        f"- **Déjà sur GitHub (ignorés)** : {stats['already_github_skipped']}",
        f"- **Miniatures existantes re-liées** : {stats['relinked_existing_file']}",
        f"- **Nouvelles miniatures extraites** : {stats['extracted_and_uploaded']}",
        f"- **Documents masqués ignorés** : {stats['hidden_skipped']}",
        f"- **Reportés au prochain lot (`MAX_DOCS={max_docs}`)** : {stats['deferred_by_batch_cap']}",
        f"- **Échecs d'extraction** : {stats['extraction_failed']}",
        f"- **Échecs mise à jour Firestore** : {stats['firestore_patch_failed']}",
        f"- **Groupes de doublons potentiels détectés** : {len(duplicate_groups)}",
    ]

    if failures:
        summary_lines.extend(["", "### Détails des échecs (à vérifier)"])
        for line in failures[:30]:
            summary_lines.append(f"- {line}")

    if duplicate_groups:
        summary_lines.extend(["", "### Doublons détectés dans le catalogue (diagnostic)"])
        for sig, ids in list(duplicate_groups.items())[:15]:
            summary_lines.append(f"- `{sig}` -> {', '.join(ids)}")

    summary_text = "\n".join(summary_lines)
    print("\n" + summary_text)

    summary_file = os.environ.get("GITHUB_STEP_SUMMARY", "").strip()
    if summary_file:
        with open(summary_file, "a", encoding="utf-8") as fh:
            fh.write(summary_text + "\n")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
