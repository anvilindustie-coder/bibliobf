#!/usr/bin/env python3
"""
BiblioBF Security, Error Telemetry & Auto-Correction Guard.

1. Offline / Repo Checks (always executed, blocks CI on failure):
   - Secret leak scanner (AIza..., AQ...., PATs, private keys, tracked .env)
   - api-keys.json safety verification (placeholders only in public repo)
   - firestore.rules integrity & required collections check
   - GitHub Actions anti-loop guard verification

2. Cloud Audit & Safe Auto-Fix (`--cloud`):
   - Audits `bibliobf_app_errors` (CRASH, AI, DOCUMENT, THUMBNAIL, NETWORK)
   - Audits `bibliobf_meta/ai_stats` telemetry
   - Detects duplicate catalog documents (prepares safe web-ingestion dedup)
   - Auto-fixes/resolves `THUMBNAIL` errors when GitHub cover is present & valid
   - Probes `DOCUMENT` error links & optionally hides confirmed 404/410 dead docs
   - Writes an actionable French report to $GITHUB_STEP_SUMMARY
"""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import time
import urllib.parse
from pathlib import Path
from typing import Any, Dict, List, Optional, Set, Tuple

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parent
TEXT_EXTENSIONS = {
    ".kt", ".kts", ".java", ".xml", ".json", ".yml", ".yaml", ".py",
    ".sh", ".md", ".txt", ".properties", ".rules", ".toml", ".gradle",
}
SKIP_DIRS = {
    ".git", ".gradle", "build", ".build-outputs", "thumbnails", ".idea", "__pycache__",
}
TEST_KEY_MARKERS = (
    "Dummy", "Example", "Test", "Valid", "FirestoreLive",
    "KeyOne", "KeyTwo", "SecretToken", "SecretVertex", "EncodedKey",
    "Telemetry", "000000",
)


def list_scannable_files(root: Path) -> List[Path]:
    try:
        proc = subprocess.run(
            ["git", "ls-files"],
            cwd=str(root),
            capture_output=True,
            text=True,
            timeout=10,
            check=False,
        )
        if proc.returncode == 0 and proc.stdout.strip():
            files: List[Path] = []
            for rel in proc.stdout.splitlines():
                p = root / rel.strip()
                if not p.is_file():
                    continue
                if any(part in SKIP_DIRS for part in p.relative_to(root).parts):
                    continue
                if p.suffix.lower() in TEXT_EXTENSIONS or p.name in {".gitignore", ".env", ".env.example"}:
                    files.append(p)
            return files
    except Exception:
        pass

    gitignore_path = root / ".gitignore"
    ignores_dot_env = False
    if gitignore_path.exists():
        gi_lines = {ln.strip() for ln in gitignore_path.read_text(encoding="utf-8", errors="ignore").splitlines()}
        ignores_dot_env = ".env" in gi_lines or "/.env" in gi_lines

    files = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
        for fname in filenames:
            if fname == ".env" and ignores_dot_env:
                continue
            p = Path(dirpath) / fname
            if p.suffix.lower() in TEXT_EXTENSIONS or fname in {".gitignore", ".env", ".env.example"}:
                files.append(p)
    return files


def load_allowed_firebase_client_keys(root: Path) -> Set[str]:
    allowed: Set[str] = set()
    gs_path = root / "app" / "google-services.json"
    if gs_path.exists():
        try:
            gs = json.loads(gs_path.read_text(encoding="utf-8"))
            for client in gs.get("client", []):
                for entry in client.get("api_key", []):
                    key = str(entry.get("current_key", "")).strip()
                    if key:
                        allowed.add(key)
        except Exception:
            pass
    return allowed


def is_synthetic_test_token(token: str, path: Path, root: Path) -> bool:
    rel = path.relative_to(root).as_posix()
    if not (rel.startswith("app/src/test/") or rel.startswith("scripts/test_")):
        return False
    return any(marker in token for marker in TEST_KEY_MARKERS)


def audit_secrets_and_hygiene(root: Path) -> Tuple[List[str], List[str]]:
    errors: List[str] = []
    warnings: List[str] = []

    allowed_client_keys = load_allowed_firebase_client_keys(root)
    files = list_scannable_files(root)

    # 1. Check tracked .env or keystore secrets
    for p in files:
        rel = p.relative_to(root).as_posix()
        if rel == ".env" or rel.endswith("/.env"):
            errors.append(f"Fichier secret suivi dans Git : `{rel}` (doit rester ignoré).")
        if rel.endswith(".jks") or rel.endswith(".p12") or rel.endswith(".pem"):
            errors.append(f"Fichier de clé sensible suivi dans Git : `{rel}`.")

    # 2. Check api-keys.json placeholders
    api_keys_path = root / "api-keys.json"
    if api_keys_path.exists():
        try:
            data = json.loads(api_keys_path.read_text(encoding="utf-8"))
            keys = data.get("keys", [])
            if not isinstance(keys, list):
                errors.append("`api-keys.json` : le champ `keys` doit être une liste JSON.")
            else:
                for k in keys:
                    ks = str(k).strip()
                    if re.match(r"^(AIza[0-9A-Za-z_-]{16,}|AQ\.[0-9A-Za-z_.-]{12,})$", ks):
                        errors.append(
                            "`api-keys.json` contient une véritable clé API (AIza.../AQ....) dans un dépôt public — "
                            "utilisez un Gist secret, Cloudflare Worker ou Admin Firestore."
                        )
        except Exception as exc:
            errors.append(f"`api-keys.json` invalide (JSON corrompu) : {exc}")

    # 3. Scan tracked source/config files for secret leaks
    re_aiza = re.compile(r"AIza[0-9A-Za-z_-]{20,}")
    re_aq = re.compile(r"AQ\.[0-9A-Za-z_.-]{12,}")
    re_gh = re.compile(r"\b(?:ghp_[0-9A-Za-z]{20,}|github_pat_[0-9A-Za-z_]{20,})\b")
    re_priv = re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----")

    for p in files:
        try:
            if p.stat().st_size > 1_000_000:
                continue
            text = p.read_text(encoding="utf-8", errors="ignore")
        except Exception:
            continue
        rel = p.relative_to(root).as_posix()

        for m in re_aiza.finditer(text):
            tok = m.group(0)
            if tok in allowed_client_keys and rel in {
                "app/google-services.json",
                "app/src/main/java/com/example/util/AppCheckHelper.kt",
            }:
                continue
            if is_synthetic_test_token(tok, p, root):
                continue
            errors.append(f"Clé Google/Gemini détectée dans `{rel}` ({tok[:10]}...).")

        for m in re_aq.finditer(text):
            tok = m.group(0)
            if is_synthetic_test_token(tok, p, root):
                continue
            errors.append(f"Clé Vertex Express (`AQ....`) détectée dans `{rel}` ({tok[:8]}...).")

        if re_gh.search(text):
            errors.append(f"Token GitHub PAT détecté dans `{rel}`.")

        if re_priv.search(text):
            errors.append(f"Clé privée PEM détectée dans `{rel}`.")

    if not files:
        warnings.append("Aucun fichier scanné dans le dépôt.")

    return errors, warnings


def audit_firestore_rules(root: Path) -> List[str]:
    errors: List[str] = []
    rules_path = root / "firestore.rules"
    if not rules_path.exists():
        return ["`firestore.rules` est introuvable à la racine du dépôt."]

    content = rules_path.read_text(encoding="utf-8")
    required_collections = [
        "bibliobf_documents",
        "bibliobf_users",
        "bibliobf_comments",
        "bibliobf_notifications",
        "bibliobf_reading_sessions",
        "bibliobf_file_chunks",
        "bibliobf_app_errors",
        "bibliobf_meta",
    ]
    for col in required_collections:
        if f"/{col}/" not in content:
            errors.append(f"`firestore.rules` : collection requise `{col}` manquante.")

    for fn in ("isValidAppError", "isValidAiStatsMeta", "isValidAiConfigMeta", "isValidDocument"):
        if f"function {fn}(" not in content:
            errors.append(f"`firestore.rules` : fonction de validation `{fn}` manquante.")

    # Ensure catch-all wildcard does not allow public writes
    wildcard_match = re.search(
        r"match\s+/\{document=\*\*\}\s*\{([^}]*)\}", content, flags=re.DOTALL
    )
    if not wildcard_match:
        errors.append("`firestore.rules` : règle de repli `match /{document=**}` manquante.")
    elif "if true" in wildcard_match.group(1):
        errors.append("`firestore.rules` : danger critique — `match /{document=**}` autorise `if true` !")

    return errors


def audit_workflows_anti_loop(root: Path) -> List[str]:
    errors: List[str] = []
    build_wf = root / ".github" / "workflows" / "build-aab.yml"
    if not build_wf.exists():
        errors.append("`.github/workflows/build-aab.yml` introuvable.")
    else:
        txt = build_wf.read_text(encoding="utf-8")
        if "thumbnails/**" not in txt or "paths-ignore" not in txt:
            errors.append(
                "`.github/workflows/build-aab.yml` doit ignorer `thumbnails/**` via `paths-ignore` "
                "pour éviter les boucles de compilation lors des synchronisations de miniatures."
            )

    sync_wf = root / ".github" / "workflows" / "sync-thumbnails.yml"
    if sync_wf.exists():
        stxt = sync_wf.read_text(encoding="utf-8")
        if "push:" in stxt and "paths-ignore" not in stxt:
            errors.append("`sync-thumbnails.yml` ne doit pas se déclencher en boucle sur ses propres `push`.")
        if "[skip ci]" not in stxt:
            errors.append("`sync-thumbnails.yml` doit inclure `[skip ci]` dans ses messages de commit.")

    return errors


def patch_firestore_fields(
    fs: thumb_sync.FirestoreClient,
    collection: str,
    doc_id: str,
    fields: Dict[str, Any],
) -> Tuple[bool, str]:
    params, headers = fs._auth_params_headers()
    encoded_id = urllib.parse.quote(doc_id, safe="")
    query_parts = [f"{k}={urllib.parse.quote(v, safe='')}" for k, v in params.items()]
    for field_name in fields.keys():
        query_parts.append(f"updateMask.fieldPaths={urllib.parse.quote(field_name, safe='')}")
    url = f"{fs.base_url}/{collection}/{encoded_id}?{'&'.join(query_parts)}"
    try:
        resp = fs.session.patch(url, json={"fields": fields}, headers=headers, timeout=20)
        if 200 <= resp.status_code < 300:
            return True, ""
        return False, f"HTTP {resp.status_code}: {resp.text[:200]}"
    except Exception as exc:
        return False, str(exc)


def fetch_single_doc(
    fs: thumb_sync.FirestoreClient,
    collection: str,
    doc_id: str,
) -> Optional[Dict[str, Any]]:
    params, headers = fs._auth_params_headers()
    encoded_id = urllib.parse.quote(doc_id, safe="")
    try:
        resp = fs.session.get(f"{fs.base_url}/{collection}/{encoded_id}", params=params, headers=headers, timeout=15)
        if resp.status_code == 404:
            return None
        resp.raise_for_status()
        return thumb_sync.parse_firestore_doc(resp.json())
    except Exception:
        return None


def probe_http_status(session: requests.Session, url: str) -> Optional[int]:
    if not url or not (url.startswith("http://") or url.startswith("https://")):
        return None
    try:
        resp = session.head(url, timeout=8, allow_redirects=True)
        if resp.status_code in (403, 405):
            r2 = session.get(url, headers={"Range": "bytes=0-64"}, timeout=8, stream=True)
            code = r2.status_code
            r2.close()
            return code
        return resp.status_code
    except Exception:
        return None


def run_cloud_audit_and_fix(
    repo_slug: str,
    branch: str,
    auto_fix: bool,
    auto_hide_dead_docs: bool,
) -> Tuple[List[str], List[str]]:
    """Returns (summary_lines, warnings)."""
    import requests
    if str(SCRIPT_DIR) not in sys.path:
        sys.path.insert(0, str(SCRIPT_DIR))
    import sync_github_thumbnails as thumb_sync

    warnings: List[str] = []
    project_id, db_id, api_key = thumb_sync.load_firebase_config()
    sa_headers = thumb_sync.get_service_account_headers()
    fs = thumb_sync.FirestoreClient(project_id, db_id, api_key, sa_headers)

    probe_session = requests.Session()
    probe_session.headers.update({"User-Agent": "BiblioBF-HealthGuard/1.0"})

    app_errors = fs.list_documents("bibliobf_app_errors")
    docs = fs.list_documents("bibliobf_documents")
    ai_stats = fetch_single_doc(fs, "bibliobf_meta", "ai_stats")

    docs_by_id = {str(d.get("id", "")).strip(): d for d in docs if d.get("id")}

    open_errors = [e for e in app_errors if str(e.get("status", "OPEN")).upper() != "RESOLVED"]
    resolved_count = len(app_errors) - len(open_errors)
    open_errors.sort(key=lambda e: int(e.get("occurrences") or 1), reverse=True)

    category_counts: Dict[str, int] = {}
    for err in open_errors:
        cat = str(err.get("category", "UNKNOWN")).upper()
        category_counts[cat] = category_counts.get(cat, 0) + int(err.get("occurrences") or 1)

    fixed_thumbnails = 0
    hidden_dead_docs = 0
    dead_doc_alerts: List[str] = []
    fix_failures: List[str] = []

    if auto_fix:
        now_ms = str(int(time.time() * 1000))
        for err in open_errors:
            err_id = str(err.get("id", "")).strip()
            cat = str(err.get("category", "")).upper()
            doc_id = str(err.get("docId") or "").strip()
            if not err_id:
                continue

            if cat == "THUMBNAIL" and doc_id:
                doc = docs_by_id.get(doc_id)
                thumb_name = thumb_sync.build_thumb_filename(doc_id)
                local_thumb = REPO_ROOT / "thumbnails" / thumb_name
                expected_url = (
                    f"https://raw.githubusercontent.com/{repo_slug}/{branch}/thumbnails/"
                    f"{urllib.parse.quote(thumb_name)}"
                )
                is_fixed = False
                if doc is None or doc.get("isHidden") is True:
                    is_fixed = True
                elif thumb_sync.is_valid_webp_file(local_thumb) and repo_slug:
                    current_cover = str(doc.get("coverUrl") or "").strip()
                    if current_cover != expected_url:
                        ok_doc, err_doc = fs.patch_document_cover(doc_id, expected_url)
                        is_fixed = ok_doc
                        if not ok_doc:
                            fix_failures.append(f"Impossible de re-lier miniature {doc_id}: {err_doc}")
                    else:
                        is_fixed = True
                elif thumb_sync.is_github_or_relay_url(doc.get("coverUrl")):
                    if thumb_sync.is_remote_cover_alive(probe_session, str(doc.get("coverUrl"))):
                        is_fixed = True

                if is_fixed:
                    prev_details = str(err.get("details") or "").strip()
                    new_details = (prev_details + "\n[Auto-Fix GitHub] Miniature vérifiée et synchronisée.").strip()[:8000]
                    ok_res, err_res = patch_firestore_fields(
                        fs,
                        "bibliobf_app_errors",
                        err_id,
                        {
                            "status": {"stringValue": "RESOLVED"},
                            "details": {"stringValue": new_details},
                            "updatedAt": {"integerValue": now_ms},
                        },
                    )
                    if ok_res:
                        fixed_thumbnails += 1
                    else:
                        fix_failures.append(f"Impossible de clôturer erreur miniature {err_id}: {err_res}")

            elif cat == "DOCUMENT" and doc_id:
                doc = docs_by_id.get(doc_id)
                if doc is None or doc.get("isHidden") is True:
                    continue
                pdf_url = str(doc.get("pdfUrl") or "").strip()
                if pdf_url.startswith("http"):
                    code = probe_http_status(probe_session, pdf_url)
                    if code in (404, 410):
                        title = str(doc.get("title", doc_id))
                        dead_doc_alerts.append(f"`{doc_id}` ({title}) -> HTTP {code} sur `{pdf_url}`")
                        if auto_hide_dead_docs:
                            ok_hide, err_hide = patch_firestore_fields(
                                fs,
                                "bibliobf_documents",
                                doc_id,
                                {
                                    "isHidden": {"booleanValue": True},
                                    "updatedAt": {"integerValue": now_ms},
                                },
                            )
                            if ok_hide:
                                hidden_dead_docs += 1
                                prev_details = str(err.get("details") or "").strip()
                                new_details = (
                                    prev_details + f"\n[Auto-Fix GitHub] Document masqué automatiquement (HTTP {code})."
                                ).strip()[:8000]
                                patch_firestore_fields(
                                    fs,
                                    "bibliobf_app_errors",
                                    err_id,
                                    {
                                        "status": {"stringValue": "RESOLVED"},
                                        "details": {"stringValue": new_details},
                                        "updatedAt": {"integerValue": now_ms},
                                    },
                                )
                            else:
                                fix_failures.append(f"Échec masquage doc mort {doc_id}: {err_hide}")

    # Duplicate catalog check (diagnostic for future automated web ingestion)
    sig_groups: Dict[str, List[str]] = {}
    url_groups: Dict[str, List[str]] = {}
    for d in docs:
        if d.get("isHidden") is True:
            continue
        did = str(d.get("id", "")).strip()
        sig = "|".join([
            re.sub(r"\s+", " ", str(d.get("title", "")).strip().lower()),
            str(d.get("subject", "")).strip().lower(),
            str(d.get("gradeLevel", "")).strip().lower(),
        ])
        if sig.strip("|"):
            sig_groups.setdefault(sig, []).append(did)
        pdf_url = str(d.get("pdfUrl") or "").strip()
        if pdf_url.startswith("http"):
            url_groups.setdefault(pdf_url, []).append(did)

    dup_sigs = {k: v for k, v in sig_groups.items() if len(v) > 1}
    dup_urls = {k: v for k, v in url_groups.items() if len(v) > 1}

    lines = [
        "### Audit Cloud Firestore & Télémétrie App",
        f"- **Erreurs ouvertes (`OPEN`)** : {len(open_errors)} (résolues : {resolved_count})",
        f"- **Documents actifs analysés** : {sum(1 for d in docs if not d.get('isHidden'))} / {len(docs)}",
        f"- **Erreurs de miniatures auto-corrigées** : {fixed_thumbnails}",
        f"- **Doublons catalogue détectés** : {len(dup_sigs)} par signature titre/matière/classe, {len(dup_urls)} par URL PDF",
    ]
    if auto_hide_dead_docs:
        lines.append(f"- **Documents morts masqués (HTTP 404/410)** : {hidden_dead_docs}")

    if category_counts:
        cat_str = ", ".join(f"`{k}`: {v}" for k, v in sorted(category_counts.items()))
        lines.append(f"- **Occurrences ouvertes par catégorie** : {cat_str}")

    if ai_stats:
        lines.append(
            f"- **Télémétrie IA (`ai_stats`)** : {ai_stats.get('totalRequests', 0)} req | "
            f"{ai_stats.get('totalSuccesses', 0)} succès | "
            f"{ai_stats.get('totalQuota429s', 0)} quota 429 | "
            f"{ai_stats.get('totalErrors', 0)} erreurs"
        )

    if open_errors:
        lines.extend(["", "#### Top erreurs utilisateurs ouvertes"])
        for err in open_errors[:12]:
            occ = err.get("occurrences", 1)
            cat = err.get("category", "?")
            title = err.get("title", "Erreur")
            screen = err.get("screen", "-")
            doc_title = err.get("docTitle") or err.get("docId") or "-"
            lines.append(f"- **[{cat}]** `{title}` (x{occ}) — écran `{screen}` — doc `{doc_title}`")

    if dead_doc_alerts:
        lines.extend(["", "#### Liens de documents cassés (HTTP 404/410)"])
        for item in dead_doc_alerts[:15]:
            lines.append(f"- {item}")

    if fix_failures:
        warnings.extend(fix_failures)

    return lines, warnings


def main() -> int:
    parser = argparse.ArgumentParser(description="BiblioBF Security, Error Telemetry & Auto-Fix Guard")
    parser.add_argument("--cloud", action="store_true", help="Run Firestore error telemetry & auto-fix pass")
    parser.add_argument("--strict-cloud", action="store_true", help="Fail workflow if cloud API is unreachable")
    args = parser.parse_args()

    sec_errors, sec_warnings = audit_secrets_and_hygiene(REPO_ROOT)
    rules_errors = audit_firestore_rules(REPO_ROOT)
    wf_errors = audit_workflows_anti_loop(REPO_ROOT)

    hard_errors = sec_errors + rules_errors + wf_errors
    warnings = list(sec_warnings)

    summary_lines = [
        "## BiblioBF — Garde Sécurité, Stabilité & Auto-Correction",
        "",
        f"- **Scan secrets & dépôt open-source** : {'OK' if not sec_errors else f'{len(sec_errors)} erreur(s)'}",
        f"- **Validation `firestore.rules`** : {'OK' if not rules_errors else f'{len(rules_errors)} erreur(s)'}",
        f"- **Protection anti-boucle GitHub Actions** : {'OK' if not wf_errors else f'{len(wf_errors)} erreur(s)'}",
    ]

    if hard_errors:
        summary_lines.extend(["", "### Erreurs bloquantes détectées"])
        for err in hard_errors:
            summary_lines.append(f"- ❌ {err}")

    if args.cloud and not hard_errors:
        repo_slug = os.environ.get("GITHUB_REPOSITORY", "").strip()
        branch = os.environ.get("GITHUB_BRANCH", "main").strip() or "main"
        auto_fix = os.environ.get("AUTO_FIX_CLOUD", "true").strip().lower() == "true"
        auto_hide = os.environ.get("AUTO_HIDE_DEAD_DOCS", "false").strip().lower() == "true"
        try:
            cloud_lines, cloud_warnings = run_cloud_audit_and_fix(
                repo_slug=repo_slug,
                branch=branch,
                auto_fix=auto_fix,
                auto_hide_dead_docs=auto_hide,
            )
            summary_lines.extend([""] + cloud_lines)
            warnings.extend(cloud_warnings)
        except Exception as exc:
            msg = f"Audit cloud Firestore indisponible : {exc}"
            warnings.append(msg)
            summary_lines.extend(["", f"### Audit Cloud", f"- ⚠️ {msg}"])
            if args.strict_cloud:
                hard_errors.append(msg)

    if warnings:
        summary_lines.extend(["", "### Avertissements"])
        for w in warnings[:20]:
            summary_lines.append(f"- ⚠️ {w}")

    report = "\n".join(summary_lines)
    print(report)

    summary_file = os.environ.get("GITHUB_STEP_SUMMARY", "").strip()
    if summary_file:
        with open(summary_file, "a", encoding="utf-8") as fh:
            fh.write(report + "\n")

    return 1 if hard_errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
