#!/usr/bin/env python3
"""
Migration unique des utilisateurs existants Firestore (`bibliobf_users`)
vers la base Cloudflare D1 via le Worker (`/auth/profile`).

- N'ecrit AUCUN mot de passe ni profil dans le depot GitHub.
- Gere HTTP 429 proprement (s'arrete sans rien casser si le quota Firestore est epuise).
- Idempotent : peut etre relance plusieurs fois sans creer de doublons.

Variables d'environnement :
  WORKER_URL       (defaut: https://bibliobf-upload.anvilindustie.workers.dev)
  ADMIN_SYNC_KEY   (optionnel: envoye dans X-Admin-Key si configure sur Cloudflare)
  FIREBASE_PROJECT_ID (defaut: lu dans app/google-services.json)
  FIREBASE_DB_ID      (defaut: lu dans app/src/main/res/values/firebase_applet_config.xml)
  FIREBASE_API_KEY    (defaut: lu dans app/google-services.json)
"""

import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any, Dict, List, Optional

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_WORKER_URL = "https://bibliobf-upload.anvilindustie.workers.dev"
APP_CLIENT_HEADER = "BiblioBF-Android"


def load_firebase_config() -> tuple[str, str, str]:
    project_id = os.environ.get("FIREBASE_PROJECT_ID", "").strip()
    api_key = os.environ.get("FIREBASE_API_KEY", "").strip()
    db_id = os.environ.get("FIREBASE_DB_ID", "").strip()

    gs_path = REPO_ROOT / "app" / "google-services.json"
    if gs_path.exists() and (not project_id or not api_key):
        data = json.loads(gs_path.read_text(encoding="utf-8"))
        if not project_id:
            project_id = str(data.get("project_info", {}).get("project_id", "")).strip()
        if not api_key:
            clients = data.get("client") or []
            if clients and clients[0].get("api_key"):
                api_key = str(clients[0]["api_key"][0].get("current_key", "")).strip()

    cfg_xml = REPO_ROOT / "app" / "src" / "main" / "res" / "values" / "firebase_applet_config.xml"
    if cfg_xml.exists() and not db_id:
        root = ET.parse(cfg_xml).getroot()
        node = root.find("./string[@name='firestore_database_id']")
        if node is not None and node.text:
            db_id = node.text.strip()

    if not db_id:
        db_id = "(default)"
    return project_id, db_id, api_key


def _str(fields: Dict[str, Any], key: str, default: str = "") -> str:
    obj = fields.get(key)
    if isinstance(obj, dict) and "stringValue" in obj:
        return str(obj["stringValue"])
    return default


def _int(fields: Dict[str, Any], key: str, default: int = 0) -> int:
    obj = fields.get(key)
    if not isinstance(obj, dict):
        return default
    if "integerValue" in obj:
        try:
            return int(obj["integerValue"])
        except Exception:
            return default
    if "doubleValue" in obj:
        try:
            return int(float(obj["doubleValue"]))
        except Exception:
            return default
    return default


def _bool(fields: Dict[str, Any], key: str, default: bool = False) -> bool:
    obj = fields.get(key)
    if isinstance(obj, dict) and "booleanValue" in obj:
        return bool(obj["booleanValue"])
    return default


def _string_list(fields: Dict[str, Any], key: str) -> List[str]:
    obj = fields.get(key)
    if not isinstance(obj, dict):
        return []
    values = obj.get("arrayValue", {}).get("values") or []
    out: List[str] = []
    for item in values:
        if isinstance(item, dict) and "stringValue" in item:
            val = str(item["stringValue"]).strip()
            if val:
                out.append(val)
    return out


def _int_map(fields: Dict[str, Any], key: str) -> Dict[str, int]:
    obj = fields.get(key)
    if not isinstance(obj, dict):
        return {}
    raw_fields = obj.get("mapValue", {}).get("fields") or {}
    out: Dict[str, int] = {}
    for k, v in raw_fields.items():
        if isinstance(v, dict):
            if "integerValue" in v:
                try:
                    out[str(k)] = int(v["integerValue"])
                except Exception:
                    pass
            elif "doubleValue" in v:
                try:
                    out[str(k)] = int(float(v["doubleValue"]))
                except Exception:
                    pass
    return out


def parse_firestore_user(doc: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    fields = doc.get("fields") or {}
    doc_name = str(doc.get("name", ""))
    fallback_id = doc_name.rsplit("/", 1)[-1].strip()
    uid = _str(fields, "id", fallback_id).strip()
    if not uid:
        return None
    return {
        "id": uid,
        "email": _str(fields, "email"),
        "fullName": _str(fields, "fullName", "Eleve BiblioBF"),
        "passwordHash": _str(fields, "password"),
        "gradeLevel": _str(fields, "gradeLevel", "3e"),
        "schoolName": _str(fields, "schoolName"),
        "city": _str(fields, "city", "Ouagadougou"),
        "seriesOrOption": _str(fields, "seriesOrOption", "Enseignement General"),
        "preferredSubjects": _str(fields, "preferredSubjects"),
        "readingGoalPagesPerWeek": max(1, _int(fields, "readingGoalPagesPerWeek", 30)),
        "secretQuestion": _str(fields, "secretQuestion"),
        "secretAnswerHash": _str(fields, "secretAnswerHash"),
        "role": _str(fields, "role", "USER"),
        "isVerified": _bool(fields, "isVerified", True),
        "isProfileCompleted": _bool(fields, "isProfileCompleted", True),
        "photoUrl": _str(fields, "photoUrl"),
        "authUid": _str(fields, "authUid"),
        "createdAt": max(0, _int(fields, "createdAt", 0)),
        "totalXp": max(0, _int(fields, "totalXp", 0)),
        "currentLevel": max(1, _int(fields, "currentLevel", 1)),
        "activeStreakDays": max(0, _int(fields, "activeStreakDays", 0)),
        "readingTimeMinutes": max(0, _int(fields, "readingTimeMinutes", 0)),
        "documentsReadCount": max(0, _int(fields, "documentsReadCount", 0)),
        "documentsDownloadedCount": max(0, _int(fields, "documentsDownloadedCount", 0)),
        "documentsPublishedCount": max(0, _int(fields, "documentsPublishedCount", 0)),
        "pagesReadCount": max(0, _int(fields, "pagesReadCount", 0)),
        "quizzesCompleted": max(0, _int(fields, "quizzesCompleted", 0)),
        "flashcardsMastered": max(0, _int(fields, "flashcardsMastered", 0)),
        "sharesCount": max(0, _int(fields, "sharesCount", 0)),
        "corisBalance": max(10, _int(fields, "corisBalance", 10)),
        "favoriteDocIds": _string_list(fields, "favoriteDocIds"),
        "readingProgressJson": _str(fields, "readingProgressJson", "[]"),
        "dailyActivityMap": _int_map(fields, "dailyActivityMap"),
    }


def fetch_all_firestore_collection(project_id: str, db_id: str, api_key: str, collection_id: str) -> List[Dict[str, Any]]:
    docs: List[Dict[str, Any]] = []
    q_url = (
        f"https://firestore.googleapis.com/v1/projects/{urllib.parse.quote(project_id)}"
        f"/databases/{urllib.parse.quote(db_id)}/documents:runQuery?key={urllib.parse.quote(api_key)}"
    )
    offset = 0
    page_size = 200
    while True:
        query = {
            "structuredQuery": {
                "from": [{"collectionId": collection_id}],
                "limit": page_size,
                "offset": offset,
            }
        }
        req = urllib.request.Request(
            q_url,
            data=json.dumps(query).encode("utf-8"),
            method="POST",
            headers={"Content-Type": "application/json"},
        )
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                rows = json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            body = exc.read().decode("utf-8", "ignore")
            if exc.code == 429 or "RESOURCE_EXHAUSTED" in body:
                print("[QUOTA] Quota Firestore temporairement atteint (HTTP 429). Relance ce script apres reinitialisation.")
                sys.exit(2)
            print(f"[ERROR] Firestore ({collection_id}) HTTP {exc.code}: {body[:260]}")
            sys.exit(1)

        page_docs = [r["document"] for r in (rows or []) if isinstance(r, dict) and "document" in r]
        docs.extend(page_docs)

        if len(page_docs) < page_size:
            break
        offset += len(page_docs)
    return docs


def fetch_all_firestore_users(project_id: str, db_id: str, api_key: str) -> List[Dict[str, Any]]:
    raw_docs = fetch_all_firestore_collection(project_id, db_id, api_key, "bibliobf_users")
    users: List[Dict[str, Any]] = []
    for doc in raw_docs:
        parsed = parse_firestore_user(doc)
        if parsed:
            users.append(parsed)
    return users


def _worker_headers(admin_key: str = "") -> Dict[str, str]:
    headers = {
        "Content-Type": "application/json",
        "X-App-Client": APP_CLIENT_HEADER,
        "User-Agent": "BiblioBF-Migration/1.0",
    }
    if admin_key:
        headers["X-Admin-Key"] = admin_key
    return headers


def fetch_firestore_doc(project_id: str, db_id: str, api_key: str, doc_path: str) -> Optional[Dict[str, Any]]:
    url = (
        f"https://firestore.googleapis.com/v1/projects/{urllib.parse.quote(project_id)}"
        f"/databases/{urllib.parse.quote(db_id)}/documents/{doc_path}?key={urllib.parse.quote(api_key)}"
    )
    req = urllib.request.Request(url, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", "ignore")
        if exc.code == 404:
            return None
        if exc.code == 429 or "RESOURCE_EXHAUSTED" in body:
            print(f"[QUOTA] Quota Firestore temporairement atteint (HTTP 429) sur {doc_path}.")
            sys.exit(2)
        print(f"[WARN] Lecture Firestore {doc_path} HTTP {exc.code}: {body[:200]}")
        return None


def post_worker_json(worker_url: str, path: str, payload: Dict[str, Any], admin_key: str = "") -> bool:
    endpoint = worker_url.rstrip("/") + path
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        endpoint,
        data=data,
        method="POST",
        headers=_worker_headers(admin_key),
    )
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return 200 <= resp.status < 300
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", "ignore")
        print(f"[WARN] Echec POST {path}: HTTP {exc.code} {body[:160]}")
        return False
    except Exception as exc:
        print(f"[WARN] Echec POST {path}: {exc}")
        return False


def push_user_to_d1(worker_url: str, user_payload: Dict[str, Any], admin_key: str = "") -> bool:
    return post_worker_json(worker_url, "/auth/profile", user_payload, admin_key=admin_key)


def migrate_meta_docs(worker_url: str, project_id: str, db_id: str, api_key: str, admin_key: str) -> None:
    # 1. ai_config -> /ai-config
    ai_doc = fetch_firestore_doc(project_id, db_id, api_key, "bibliobf_meta/ai_config")
    if ai_doc and ai_doc.get("fields"):
        f = ai_doc["fields"]
        keys = _string_list(f, "apiKeys")
        disabled = _string_list(f, "disabledKeys")
        remote_url = _str(f, "remoteConfigUrl")
        ok = post_worker_json(
            worker_url,
            "/ai-config",
            {
                "apiKeys": keys,
                "disabledKeys": disabled,
                "remoteConfigUrl": remote_url,
                "updatedBy": "migration",
            },
            admin_key=admin_key,
        )
        print(f"[{'OK' if ok else 'WARN'}] ai_config -> D1 ({len(keys)} cle(s))")
    else:
        print("[INFO] ai_config absent ou vide sur Firestore.")

    # 2. schools_config -> /meta/schools_config
    schools_doc = fetch_firestore_doc(project_id, db_id, api_key, "bibliobf_meta/schools_config")
    if schools_doc and schools_doc.get("fields"):
        f = schools_doc["fields"]
        data = {
            "customSchoolsJson": _str(f, "customSchoolsJson", "{}"),
            "updatedAt": max(0, _int(f, "updatedAt", 0)),
        }
        ok = post_worker_json(worker_url, "/meta/schools_config", {"data": data}, admin_key=admin_key)
        print(f"[{'OK' if ok else 'WARN'}] schools_config -> D1")
    else:
        print("[INFO] schools_config absent ou vide sur Firestore.")

    # 3. app_version -> /meta/app_version
    ver_doc = fetch_firestore_doc(project_id, db_id, api_key, "bibliobf_meta/app_version")
    if ver_doc and ver_doc.get("fields"):
        f = ver_doc["fields"]
        data = {
            "latestVersionCode": _int(f, "latestVersionCode", 0),
            "latestVersionName": _str(f, "latestVersionName"),
            "releaseNotes": _str(f, "releaseNotes"),
            "playStoreUrl": _str(f, "playStoreUrl"),
            "updatedAt": max(0, _int(f, "updatedAt", 0)),
        }
        ok = post_worker_json(worker_url, "/meta/app_version", {"data": data}, admin_key=admin_key)
        print(f"[{'OK' if ok else 'WARN'}] app_version -> D1")
    else:
        print("[INFO] app_version absent ou vide sur Firestore.")

    # 4. ai_stats -> /meta/ai_stats
    ai_stats_doc = fetch_firestore_doc(project_id, db_id, api_key, "bibliobf_meta/ai_stats")
    if ai_stats_doc and ai_stats_doc.get("fields"):
        f = ai_stats_doc["fields"]
        data = {
            "totalRequests": max(0, _int(f, "totalRequests", 0)),
            "totalSuccesses": max(0, _int(f, "totalSuccesses", 0)),
            "totalQuota429s": max(0, _int(f, "totalQuota429s", 0)),
            "totalErrors": max(0, _int(f, "totalErrors", 0)),
            "keyMetricsJson": _str(f, "keyMetricsJson", "[]"),
            "updatedAt": max(0, _int(f, "updatedAt", 0)),
        }
        ok = post_worker_json(worker_url, "/meta/ai_stats", {"data": data, "replace": True}, admin_key=admin_key)
        print(f"[{'OK' if ok else 'WARN'}] ai_stats -> D1")
    else:
        print("[INFO] ai_stats absent ou vide sur Firestore.")

    # 5. app_analytics -> /meta/app_analytics
    analytics_doc = fetch_firestore_doc(project_id, db_id, api_key, "bibliobf_meta/app_analytics")
    if analytics_doc and analytics_doc.get("fields"):
        f = analytics_doc["fields"]
        data = {
            "totalOpens": max(0, _int(f, "totalOpens", 0)),
            "totalNewOpens": max(0, _int(f, "totalNewOpens", 0)),
            "totalConsultations": max(0, _int(f, "totalConsultations", 0)),
            "dailyOpensJson": _str(f, "dailyOpensJson", "{}"),
            "dailyNewOpensJson": _str(f, "dailyNewOpensJson", "{}"),
            "dailyConsultationsJson": _str(f, "dailyConsultationsJson", "{}"),
            "cityStatsJson": _str(f, "cityStatsJson", "{}"),
            "searchQueriesJson": _str(f, "searchQueriesJson", "{}"),
            "docReadsJson": _str(f, "docReadsJson", "{}"),
            "updatedAt": max(0, _int(f, "updatedAt", 0)),
        }
        ok = post_worker_json(worker_url, "/meta/app_analytics", {"data": data, "replace": True}, admin_key=admin_key)
        print(f"[{'OK' if ok else 'WARN'}] app_analytics -> D1")
    else:
        print("[INFO] app_analytics absent ou vide sur Firestore.")


def migrate_extra_collections(worker_url: str, project_id: str, db_id: str, api_key: str, admin_key: str) -> None:
    # 1. comments
    comments = fetch_all_firestore_collection(project_id, db_id, api_key, "bibliobf_comments")
    ok_c = 0
    for doc in comments:
        f = doc.get("fields") or {}
        fallback_id = str(doc.get("name", "")).rsplit("/", 1)[-1].strip()
        payload = {
            "id": _str(f, "id", fallback_id).strip(),
            "docId": _str(f, "docId").strip(),
            "userId": _str(f, "userId", "user").strip(),
            "userName": _str(f, "userName", "Eleve").strip(),
            "userGrade": _str(f, "userGrade").strip(),
            "text": _str(f, "text").strip(),
            "parentId": _str(f, "parentId").strip() or None,
            "replyToUserName": _str(f, "replyToUserName").strip() or None,
            "createdAtMillis": max(0, _int(f, "createdAtMillis", 0)),
        }
        if payload["id"] and payload["docId"] and payload["text"]:
            if post_worker_json(worker_url, "/comments", payload, admin_key=admin_key):
                ok_c += 1
    print(f"[INFO] comments -> D1 : {ok_c}/{len(comments)}")

    # 2. notifications
    notifs = fetch_all_firestore_collection(project_id, db_id, api_key, "bibliobf_notifications")
    ok_n = 0
    for doc in notifs:
        f = doc.get("fields") or {}
        fallback_id = str(doc.get("name", "")).rsplit("/", 1)[-1].strip()
        payload = {
            "id": _str(f, "id", fallback_id).strip(),
            "targetType": _str(f, "targetType", "ALL").strip(),
            "targetGrade": _str(f, "targetGrade").strip() or None,
            "targetUserId": _str(f, "targetUserId").strip() or None,
            "title": _str(f, "title", "Nouvelle notification").strip(),
            "message": _str(f, "message").strip(),
            "category": _str(f, "category", "SYSTEM").strip(),
            "targetDocId": _str(f, "targetDocId").strip() or None,
            "createdAt": max(0, _int(f, "createdAt", 0)),
        }
        if payload["id"] and post_worker_json(worker_url, "/notifications-db", payload, admin_key=admin_key):
            ok_n += 1
    print(f"[INFO] notifications -> D1 : {ok_n}/{len(notifs)}")

    # 3. reading_sessions
    sessions = fetch_all_firestore_collection(project_id, db_id, api_key, "bibliobf_reading_sessions")
    ok_s = 0
    for doc in sessions:
        f = doc.get("fields") or {}
        fallback_id = str(doc.get("name", "")).rsplit("/", 1)[-1].strip()
        payload = {
            "id": _str(f, "id", fallback_id).strip(),
            "userId": _str(f, "userId").strip(),
            "docId": _str(f, "docId").strip(),
            "pageNumber": max(0, _int(f, "pageNumber", 0)),
            "totalPages": max(1, _int(f, "totalPages", 1)),
            "durationSeconds": max(0, _int(f, "durationSeconds", 0)),
            "updatedAt": max(0, _int(f, "updatedAt", 0)),
        }
        if payload["userId"] and payload["docId"] and post_worker_json(worker_url, "/reading-sessions", payload, admin_key=admin_key):
            ok_s += 1
    print(f"[INFO] reading_sessions -> D1 : {ok_s}/{len(sessions)}")

    # 4. app_errors
    errors = fetch_all_firestore_collection(project_id, db_id, api_key, "bibliobf_app_errors")
    ok_e = 0
    for doc in errors:
        f = doc.get("fields") or {}
        fallback_id = str(doc.get("name", "")).rsplit("/", 1)[-1].strip()
        payload = {
            "id": _str(f, "id", fallback_id).strip(),
            "category": _str(f, "category", "NETWORK").strip(),
            "title": _str(f, "title", "Anomalie").strip(),
            "details": _str(f, "details"),
            "docId": _str(f, "docId").strip(),
            "docTitle": _str(f, "docTitle").strip(),
            "screen": _str(f, "screen").strip(),
            "appVersion": _str(f, "appVersion").strip(),
            "deviceModel": _str(f, "deviceModel").strip(),
            "androidVersion": _str(f, "androidVersion").strip(),
            "userGrade": _str(f, "userGrade").strip(),
            "status": _str(f, "status", "OPEN").strip(),
            "occurrences": max(1, _int(f, "occurrences", 1)),
            "createdAt": max(0, _int(f, "createdAt", 0)),
            "updatedAt": max(0, _int(f, "updatedAt", 0)),
            "exact": True,
        }
        if payload["id"] and post_worker_json(worker_url, "/app-errors", payload, admin_key=admin_key):
            ok_e += 1
    print(f"[INFO] app_errors -> D1 : {ok_e}/{len(errors)}")


def main() -> int:
    worker_url = os.environ.get("WORKER_URL", DEFAULT_WORKER_URL).strip() or DEFAULT_WORKER_URL
    admin_key = os.environ.get("ADMIN_SYNC_KEY", "").strip()
    project_id, db_id, api_key = load_firebase_config()
    if not project_id or not api_key:
        print("[ERROR] Configuration Firebase introuvable.")
        return 1

    print(f"[INFO] Migration des metadonnees (ai_config, schools_config, app_version, ai_stats, app_analytics) depuis Firestore...")
    migrate_meta_docs(worker_url, project_id, db_id, api_key, admin_key)

    print(f"[INFO] Migration des collections secondaires (comments, notifications, reading_sessions, app_errors)...")
    migrate_extra_collections(worker_url, project_id, db_id, api_key, admin_key)

    print(f"[INFO] Lecture des comptes depuis Firestore ({project_id} / {db_id})...")
    users = fetch_all_firestore_users(project_id, db_id, api_key)
    print(f"[INFO] {len(users)} comptes trouves. Import vers Cloudflare D1 ({worker_url})...")

    ok_count = 0
    for u in users:
        if push_user_to_d1(worker_url, u, admin_key=admin_key):
            ok_count += 1

    print(f"[OK] Migration terminee : {ok_count}/{len(users)} comptes importes dans D1.")
    return 0 if ok_count == len(users) else 1


if __name__ == "__main__":
    raise SystemExit(main())
