/**
 * Worker Cloudflare complet pour BiblioBF
 * (https://bibliobf-upload.anvilindustie.workers.dev)
 *
 * Routes disponibles :
 * - GET /                                         : verification de sante (indique si D1 est lie).
 * - GET/HEAD /catalog.json (ou /catalog)          : catalogue statique GitHub (cache Edge 5 min + ETag/304).
 * - GET/HEAD /notifications.json (/notifications) : notifications publiques ALL/GRADE (cache Edge 1 min + ETag/304).
 * - GET/HEAD /api-keys.json                       : relais fallback api-keys.json GitHub (cache Edge 2 min).
 * - POST /upload                                  : publication PDF/images vers Releases de Bibliobf_docs.
 * - GET /ai-config                                : lecture privee des cles IA depuis D1 (X-App-Client requis).
 * - POST /ai-config                               : mise a jour des cles IA dans D1 + purge cache instantanee.
 * - GET/HEAD /meta/schools_config                 : lecture etablissements personnalises depuis D1 (app_meta).
 * - POST/PATCH /meta/schools_config               : mise a jour etablissements dans D1 + purge cache.
 * - GET/HEAD /meta/app_version                    : lecture version Play Store depuis D1 (app_meta).
 * - POST/PATCH /meta/app_version                  : mise a jour version Play Store dans D1 + purge cache.
 * - GET/HEAD /meta/ai_stats                       : lecture stats IA depuis D1 (app_meta).
 * - POST/PATCH /meta/ai_stats                     : mise a jour stats IA dans D1 (compteurs monotones).
 * - GET/HEAD /meta/app_analytics                  : lecture analytics app depuis D1 (app_meta).
 * - POST/PATCH /meta/app_analytics                : mise a jour analytics app dans D1 (compteurs monotones).
 * - GET  /comments?docId=...                      : lecture commentaires d'un document depuis D1.
 * - POST /comments                                : ajout/mise a jour commentaire dans D1.
 * - POST /comments/delete                         : suppression commentaire (auteur ou admin).
 * - GET  /notifications-db?grade=...&userId=...   : lecture notifications ciblees (7j) depuis D1.
 * - POST /notifications-db                        : diffusion notification (admin).
 * - POST /reading-sessions                        : sauvegarde session de lecture dans D1.
 * - GET  /app-errors?limit=...                    : lecture rapports d'erreurs (admin).
 * - POST /app-errors                              : signalement erreur avec compteur occurrences atomique.
 * - POST /app-errors/status                       : changement statut OPEN/RESOLVED (admin).
 * - POST /app-errors/delete                       : suppression rapport d'erreur (admin).
 * - POST /auth/signup                             : creation de compte dans D1 (indexe SQL, 0 quota Firestore).
 * - POST /auth/login                              : connexion multi-appareil par nom (accents/ordre geres) ou email.
 * - POST /auth/google                             : connexion / creation de compte Google dans D1.
 * - POST /auth/reset-lookup                       : recherche question secrete (sans exposer le hash).
 * - POST /auth/reset-password                     : reinitialisation mot de passe verifiee cote serveur.
 * - POST /auth/change-password                    : changement de mot de passe verifie cote serveur.
 * - POST /auth/secret-recovery                    : mise a jour question / reponse secrete.
 * - GET  /auth/user?id=...                        : lecture profil + stats depuis D1.
 * - POST /auth/profile                            : mise a jour / backfill profil + stats dans D1.
 * - POST /auth/delete                             : suppression de compte dans D1.
 * - GET  /auth/users                              : liste admin des comptes (protegee).
 *
 * Variables / Secrets / Bindings Cloudflare Workers :
 * - Binding D1 : Variable name = DB -> base D1 (ex: bibliobf-db)
 * - GITHUB_REPO         : "anvilindustie-coder/bibliobf"
 * - GITHUB_BRANCH       : "main"
 * - GITHUB_TOKEN        : Secret (Contents: Read and write sur Bibliobf_docs)
 * - GITHUB_CONFIG_TOKEN : Secret optionnel en lecture seule pour bibliobf
 * - ADMIN_SYNC_KEY      : Secret optionnel pour verrouiller POST /ai-config, POST /meta/* et GET /auth/users
 */

const OWNER = "anvilindustie-coder";
const REPO = "Bibliobf_docs";
const MAX_BYTES = 50 * 1024 * 1024;
const APP_CLIENT_HEADER = "BiblioBF-Android";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, POST, PATCH, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, X-App-Client, X-Admin-Key, If-None-Match",
  "Access-Control-Expose-Headers": "ETag, Cache-Control"
};

const STATIC_ROUTES = {
  "/catalog.json": { path: "catalog.json", ttl: 300 },
  "/catalog": { path: "catalog.json", ttl: 300 },
  "/notifications.json": { path: "notifications.json", ttl: 60 },
  "/notifications": { path: "notifications.json", ttl: 60 },
  "/api-keys.json": { path: "api-keys.json", ttl: 120 }
};

const ALLOWED_META_KEYS = new Set(["schools_config", "app_version", "ai_stats", "app_analytics"]);
const PUBLIC_TELEMETRY_META_KEYS = new Set(["ai_stats", "app_analytics"]);
const ALLOWED_ERROR_CATEGORIES = new Set(["CRASH", "AI", "DOCUMENT", "THUMBNAIL", "NETWORK", "PDF_LOAD", "AI_TUTOR", "QUIZ_FLASHCARD", "UPLOAD", "SYNC", "AUDIO"]);

let schemaInitialized = false;

function jsonResponse(data, status = 200, extraHeaders = {}) {
  return Response.json(data, {
    status,
    headers: { ...CORS_HEADERS, ...extraHeaders }
  });
}

function isAuthorizedClient(request) {
  return request.headers.get("X-App-Client") === APP_CLIENT_HEADER;
}

function timingSafeEqualStr(a, b) {
  const sA = String(a || "");
  const sB = String(b || "");
  if (sA.length !== sB.length) return false;
  let diff = 0;
  for (let i = 0; i < sA.length; i++) {
    diff |= sA.charCodeAt(i) ^ sB.charCodeAt(i);
  }
  return diff === 0;
}

function isAuthorizedAdminWrite(request, env) {
  if (!isAuthorizedClient(request)) return false;
  const required = String(env.ADMIN_SYNC_KEY || "").trim();
  if (!required) return false;
  const provided = String(request.headers.get("X-Admin-Key") || "").trim();
  return provided.length > 0 && timingSafeEqualStr(provided, required);
}

function sanitizeName(raw) {
  return String(raw || "document.pdf")
    .trim()
    .replace(/[^a-zA-Z0-9._-]/g, "_")
    .slice(0, 150);
}

function guessMime(name) {
  const low = name.toLowerCase();
  if (low.endsWith(".pdf")) return "application/pdf";
  if (low.endsWith(".webp")) return "image/webp";
  if (low.endsWith(".png")) return "image/png";
  if (low.endsWith(".jpg") || low.endsWith(".jpeg")) return "image/jpeg";
  return null;
}

function addTimestampSuffix(name) {
  const dot = name.lastIndexOf(".");
  if (dot <= 0) return `${name}_${Date.now()}`;
  return `${name.slice(0, dot)}_${Date.now()}${name.slice(dot)}`;
}

function normalizeLookupText(raw) {
  return String(raw || "")
    .trim()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/\s+/g, " ")
    .trim();
}

function sortedTokens(raw) {
  const norm = normalizeLookupText(raw);
  if (!norm) return "";
  return norm
    .split(" ")
    .filter((t) => t.length > 0)
    .sort()
    .join(" ");
}

function cleanStr(val, maxLen) {
  if (val === null || val === undefined) return "";
  return String(val).trim().slice(0, maxLen);
}

function cleanInt(val, minVal, fallback = 0) {
  const n = Number(val);
  if (!Number.isFinite(n)) return fallback;
  return Math.max(minVal, Math.floor(n));
}

function isUsableApiKey(k) {
  const s = String(k || "").trim();
  if (s.length < 20 || s.length > 256) return false;
  if (/[\s\r\n]/.test(s)) return false;
  const low = s.toLowerCase();
  if (low.includes("your_") || low.includes("placeholder") || low.includes("replace_me") || low.includes("remplacer")) {
    return false;
  }
  return true;
}

function sanitizeKeyList(input) {
  if (!Array.isArray(input)) return [];
  const seen = new Set();
  const out = [];
  for (const raw of input) {
    const k = String(raw || "").trim();
    if (isUsableApiKey(k) && !seen.has(k)) {
      seen.add(k);
      out.push(k);
      if (out.length >= 50) break;
    }
  }
  return out;
}

function safeParseJsonArray(raw) {
  try {
    const parsed = JSON.parse(String(raw || "[]"));
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function safeParseJsonObject(raw) {
  try {
    const parsed = JSON.parse(String(raw || "{}"));
    return parsed && typeof parsed === "object" && !Array.isArray(parsed) ? parsed : {};
  } catch {
    return {};
  }
}

function safeUserDto(row) {
  if (!row) return null;
  return {
    id: row.id || "",
    email: row.email || "",
    fullName: row.full_name || "Eleve BiblioBF",
    gradeLevel: row.grade_level || "3e",
    schoolName: row.school_name || "",
    city: row.city || "Ouagadougou",
    seriesOrOption: row.series_or_option || "Enseignement General",
    preferredSubjects: row.preferred_subjects || "",
    readingGoalPagesPerWeek: Number(row.reading_goal_pages_per_week || 30),
    secretQuestion: row.secret_question || "",
    hasSecretRecovery: Boolean(row.secret_question && row.secret_answer_hash),
    hasPassword: Boolean(row.password_hash),
    role: row.role === "ADMIN" ? "ADMIN" : "USER",
    isVerified: Boolean(row.is_verified),
    isProfileCompleted: Boolean(row.is_profile_completed),
    photoUrl: row.photo_url || "",
    createdAt: Number(row.created_at || 0),
    updatedAt: Number(row.updated_at || 0),
    totalXp: Number(row.total_xp || 0),
    currentLevel: Number(row.current_level || 1),
    activeStreakDays: Number(row.active_streak_days || 0),
    readingTimeMinutes: Number(row.reading_time_minutes || 0),
    documentsReadCount: Number(row.documents_read_count || 0),
    documentsDownloadedCount: Number(row.documents_downloaded_count || 0),
    documentsPublishedCount: Number(row.documents_published_count || 0),
    pagesReadCount: Number(row.pages_read_count || 0),
    quizzesCompleted: Number(row.quizzes_completed || 0),
    flashcardsMastered: Number(row.flashcards_mastered || 0),
    sharesCount: Number(row.shares_count || 0),
    corisBalance: Math.max(10, Number(row.coris_balance || 10)),
    favoriteDocIds: safeParseJsonArray(row.favorite_doc_ids_json),
    readingProgressJson: row.reading_progress_json || "[]",
    dailyActivityMap: safeParseJsonObject(row.daily_activity_json)
  };
}

async function sha256Hex(text) {
  const bytes = new TextEncoder().encode(String(text || ""));
  const buf = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(buf))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

async function passwordMatches(storedHash, candidateHash, candidatePlain) {
  const stored = String(storedHash || "").trim();
  if (!stored) return true;
  const cHash = String(candidateHash || "").trim();
  const cPlain = String(candidatePlain || "").trim();
  if (cHash && timingSafeEqualStr(stored, cHash)) return true;
  if (cPlain && timingSafeEqualStr(stored, cPlain)) return true;
  if (cPlain) {
    const computed = await sha256Hex(cPlain);
    if (timingSafeEqualStr(stored, computed)) return true;
  }
  return false;
}

async function ensureD1Schema(db) {
  if (!db) throw new Error("D1 binding DB missing");
  if (schemaInitialized) return;
  const stmts = [
    `CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY,
      email TEXT NOT NULL DEFAULT '',
      email_lower TEXT NOT NULL DEFAULT '',
      full_name TEXT NOT NULL,
      full_name_lower TEXT NOT NULL,
      full_name_norm TEXT NOT NULL,
      full_name_tokens_sorted TEXT NOT NULL,
      password_hash TEXT NOT NULL DEFAULT '',
      grade_level TEXT NOT NULL DEFAULT '3e',
      school_name TEXT NOT NULL DEFAULT '',
      city TEXT NOT NULL DEFAULT 'Ouagadougou',
      series_or_option TEXT NOT NULL DEFAULT 'Enseignement General',
      preferred_subjects TEXT NOT NULL DEFAULT '',
      reading_goal_pages_per_week INTEGER NOT NULL DEFAULT 30,
      secret_question TEXT NOT NULL DEFAULT '',
      secret_answer_hash TEXT NOT NULL DEFAULT '',
      role TEXT NOT NULL DEFAULT 'USER',
      is_verified INTEGER NOT NULL DEFAULT 1,
      is_profile_completed INTEGER NOT NULL DEFAULT 1,
      photo_url TEXT NOT NULL DEFAULT '',
      auth_uid TEXT NOT NULL DEFAULT '',
      created_at INTEGER NOT NULL DEFAULT 0,
      updated_at INTEGER NOT NULL DEFAULT 0,
      total_xp INTEGER NOT NULL DEFAULT 0,
      current_level INTEGER NOT NULL DEFAULT 1,
      active_streak_days INTEGER NOT NULL DEFAULT 0,
      reading_time_minutes INTEGER NOT NULL DEFAULT 0,
      documents_read_count INTEGER NOT NULL DEFAULT 0,
      documents_downloaded_count INTEGER NOT NULL DEFAULT 0,
      documents_published_count INTEGER NOT NULL DEFAULT 0,
      pages_read_count INTEGER NOT NULL DEFAULT 0,
      quizzes_completed INTEGER NOT NULL DEFAULT 0,
      flashcards_mastered INTEGER NOT NULL DEFAULT 0,
      shares_count INTEGER NOT NULL DEFAULT 0,
      coris_balance INTEGER NOT NULL DEFAULT 10,
      favorite_doc_ids_json TEXT NOT NULL DEFAULT '[]',
      reading_progress_json TEXT NOT NULL DEFAULT '[]',
      daily_activity_json TEXT NOT NULL DEFAULT '{}'
    )`,
    `CREATE INDEX IF NOT EXISTS idx_users_email_lower ON users(email_lower)`,
    `CREATE INDEX IF NOT EXISTS idx_users_name_lower ON users(full_name_lower)`,
    `CREATE INDEX IF NOT EXISTS idx_users_name_norm ON users(full_name_norm)`,
    `CREATE INDEX IF NOT EXISTS idx_users_tokens_sorted ON users(full_name_tokens_sorted)`,
    `CREATE TABLE IF NOT EXISTS ai_config (
      id TEXT PRIMARY KEY,
      api_keys_json TEXT NOT NULL DEFAULT '[]',
      disabled_keys_json TEXT NOT NULL DEFAULT '[]',
      remote_config_url TEXT NOT NULL DEFAULT '',
      updated_by TEXT NOT NULL DEFAULT '',
      updated_at INTEGER NOT NULL DEFAULT 0
    )`,
    `INSERT OR IGNORE INTO ai_config (id, api_keys_json, disabled_keys_json, remote_config_url, updated_by, updated_at) VALUES ('default', '[]', '[]', '', 'system', 0)`,
    `CREATE TABLE IF NOT EXISTS app_meta (
      id TEXT PRIMARY KEY,
      payload_json TEXT NOT NULL DEFAULT '{}',
      updated_at INTEGER NOT NULL DEFAULT 0
    )`,
    `CREATE TABLE IF NOT EXISTS comments (
      id TEXT PRIMARY KEY,
      doc_id TEXT NOT NULL,
      user_id TEXT NOT NULL DEFAULT 'user',
      user_name TEXT NOT NULL DEFAULT 'Eleve',
      user_grade TEXT NOT NULL DEFAULT '',
      text TEXT NOT NULL,
      parent_id TEXT,
      reply_to_user_name TEXT,
      created_at_millis INTEGER NOT NULL DEFAULT 0
    )`,
    `CREATE INDEX IF NOT EXISTS idx_comments_doc_id ON comments(doc_id)`,
    `CREATE INDEX IF NOT EXISTS idx_comments_created ON comments(created_at_millis)`,
    `CREATE TABLE IF NOT EXISTS notifications (
      id TEXT PRIMARY KEY,
      target_type TEXT NOT NULL DEFAULT 'ALL',
      target_grade TEXT,
      target_user_id TEXT,
      title TEXT NOT NULL,
      message TEXT NOT NULL DEFAULT '',
      category TEXT NOT NULL DEFAULT 'SYSTEM',
      target_doc_id TEXT,
      created_at INTEGER NOT NULL DEFAULT 0
    )`,
    `CREATE INDEX IF NOT EXISTS idx_notifications_created ON notifications(created_at)`,
    `CREATE TABLE IF NOT EXISTS reading_sessions (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      doc_id TEXT NOT NULL,
      page_number INTEGER NOT NULL DEFAULT 0,
      total_pages INTEGER NOT NULL DEFAULT 1,
      duration_seconds INTEGER NOT NULL DEFAULT 0,
      updated_at INTEGER NOT NULL DEFAULT 0
    )`,
    `CREATE INDEX IF NOT EXISTS idx_reading_sessions_user ON reading_sessions(user_id)`,
    `CREATE TABLE IF NOT EXISTS app_errors (
      id TEXT PRIMARY KEY,
      category TEXT NOT NULL DEFAULT 'NETWORK',
      title TEXT NOT NULL,
      details TEXT NOT NULL DEFAULT '',
      doc_id TEXT NOT NULL DEFAULT '',
      doc_title TEXT NOT NULL DEFAULT '',
      screen TEXT NOT NULL DEFAULT '',
      app_version TEXT NOT NULL DEFAULT '',
      device_brand TEXT NOT NULL DEFAULT '',
      device_model TEXT NOT NULL DEFAULT '',
      android_version TEXT NOT NULL DEFAULT '',
      user_id TEXT NOT NULL DEFAULT '',
      user_name TEXT NOT NULL DEFAULT '',
      user_grade TEXT NOT NULL DEFAULT '',
      status TEXT NOT NULL DEFAULT 'OPEN',
      occurrences INTEGER NOT NULL DEFAULT 1,
      created_at INTEGER NOT NULL DEFAULT 0,
      updated_at INTEGER NOT NULL DEFAULT 0
    )`,
    `CREATE INDEX IF NOT EXISTS idx_app_errors_updated ON app_errors(updated_at)`
  ];
  await db.batch(stmts.map((sql) => db.prepare(sql)));
  // Safe additive column upgrades for already-created live D1 databases.
  for (const colSql of [
    `ALTER TABLE app_errors ADD COLUMN device_brand TEXT NOT NULL DEFAULT ''`,
    `ALTER TABLE app_errors ADD COLUMN user_id TEXT NOT NULL DEFAULT ''`,
    `ALTER TABLE app_errors ADD COLUMN user_name TEXT NOT NULL DEFAULT ''`
  ]) {
    try {
      await db.prepare(colSql).run();
    } catch {
      // Column already exists.
    }
  }
  schemaInitialized = true;
}

async function readJsonBody(request) {
  try {
    const obj = await request.json();
    return obj && typeof obj === "object" ? obj : null;
  } catch {
    return null;
  }
}

async function findUsersByIdentifier(db, rawIdentifier) {
  const clean = String(rawIdentifier || "").trim().replace(/\s+/g, " ");
  if (!clean) return [];
  const lower = clean.toLowerCase();

  if (clean.includes("@")) {
    const { results } = await db
      .prepare(`SELECT * FROM users WHERE email_lower = ? OR full_name_lower = ? LIMIT 20`)
      .bind(lower, lower)
      .all();
    return results || [];
  }

  const norm = normalizeLookupText(clean);
  const tokens = sortedTokens(clean);
  const { results } = await db
    .prepare(
      `SELECT * FROM users
       WHERE full_name_lower = ?
          OR full_name_norm = ?
          OR (full_name_tokens_sorted = ? AND full_name_tokens_sorted != '')
       LIMIT 30`
    )
    .bind(lower, norm, tokens)
    .all();

  return (results || []).sort((a, b) => {
    const aExact = normalizeLookupText(a.full_name) === norm ? 2 : 1;
    const bExact = normalizeLookupText(b.full_name) === norm ? 2 : 1;
    if (bExact !== aExact) return bExact - aExact;
    return Number(b.updated_at || 0) - Number(a.updated_at || 0);
  });
}

async function handleAiConfigGet(request, env, ctx) {
  if (!isAuthorizedClient(request)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  const cache = caches.default;
  const cacheUrl = new URL(request.url);
  cacheUrl.pathname = "/ai-config";
  cacheUrl.search = "";
  const cacheKey = new Request(cacheUrl.toString(), { method: "GET" });

  const cached = await cache.match(cacheKey);
  if (cached) {
    const etag = cached.headers.get("ETag");
    const clientEtag = request.headers.get("If-None-Match");
    if (etag && clientEtag && clientEtag === etag) {
      return buildNotModified(etag, 20);
    }
    const headers = new Headers(cached.headers);
    Object.entries(CORS_HEADERS).forEach(([k, v]) => headers.set(k, v));
    return new Response(cached.body, { status: 200, headers });
  }

  const row = await env.DB
    .prepare(`SELECT api_keys_json, disabled_keys_json, remote_config_url, updated_by, updated_at FROM ai_config WHERE id = 'default' LIMIT 1`)
    .first();

  const payload = {
    apiKeys: sanitizeKeyList(safeParseJsonArray(row?.api_keys_json)),
    disabledKeys: sanitizeKeyList(safeParseJsonArray(row?.disabled_keys_json)),
    remoteConfigUrl: String(row?.remote_config_url || ""),
    updatedBy: String(row?.updated_by || ""),
    updatedAt: Number(row?.updated_at || 0)
  };
  const etag = `"ai-cfg-${payload.updatedAt}-${payload.apiKeys.length}-${payload.disabledKeys.length}"`;
  const clientEtag = request.headers.get("If-None-Match");
  if (clientEtag && clientEtag === etag) {
    return buildNotModified(etag, 20);
  }

  const res = jsonResponse(payload, 200, {
    "Cache-Control": "public, max-age=20",
    "ETag": etag
  });
  if (ctx && typeof ctx.waitUntil === "function") {
    ctx.waitUntil(cache.put(cacheKey, res.clone()));
  } else {
    await cache.put(cacheKey, res.clone());
  }
  return res;
}

async function handleAiConfigPost(request, env) {
  if (!isAuthorizedAdminWrite(request, env)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  const body = await readJsonBody(request);
  if (!body) {
    return jsonResponse({ error: "Invalid JSON body" }, 400);
  }

  const apiKeys = sanitizeKeyList(body.apiKeys);
  const disabledKeys = sanitizeKeyList(body.disabledKeys);
  const remoteConfigUrl = cleanStr(body.remoteConfigUrl, 500);
  const updatedBy = cleanStr(body.updatedBy || "admin", 120);
  const updatedAt = Date.now();

  await env.DB
    .prepare(
      `INSERT INTO ai_config (id, api_keys_json, disabled_keys_json, remote_config_url, updated_by, updated_at)
       VALUES ('default', ?, ?, ?, ?, ?)
       ON CONFLICT(id) DO UPDATE SET
         api_keys_json = excluded.api_keys_json,
         disabled_keys_json = excluded.disabled_keys_json,
         remote_config_url = excluded.remote_config_url,
         updated_by = excluded.updated_by,
         updated_at = excluded.updated_at`
    )
    .bind(JSON.stringify(apiKeys), JSON.stringify(disabledKeys), remoteConfigUrl, updatedBy, updatedAt)
    .run();

  const cacheUrl = new URL(request.url);
  cacheUrl.pathname = "/ai-config";
  cacheUrl.search = "";
  await caches.default.delete(new Request(cacheUrl.toString(), { method: "GET" }));

  return jsonResponse({
    ok: true,
    apiKeysCount: apiKeys.length,
    disabledCount: disabledKeys.length,
    updatedAt
  });
}

async function handleAppMetaGet(request, env, ctx, metaKey) {
  if (!ALLOWED_META_KEYS.has(metaKey)) {
    return jsonResponse({ error: "Not found" }, 404);
  }
  if (!isAuthorizedClient(request)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  const cache = caches.default;
  const cacheUrl = new URL(request.url);
  cacheUrl.pathname = `/meta/${metaKey}`;
  cacheUrl.search = "";
  const cacheKey = new Request(cacheUrl.toString(), { method: "GET" });

  const cached = await cache.match(cacheKey);
  if (cached) {
    const etag = cached.headers.get("ETag");
    const clientEtag = request.headers.get("If-None-Match");
    if (etag && clientEtag && clientEtag === etag) {
      return buildNotModified(etag, 30);
    }
    const headers = new Headers(cached.headers);
    Object.entries(CORS_HEADERS).forEach(([k, v]) => headers.set(k, v));
    return new Response(cached.body, { status: 200, headers });
  }

  const row = await env.DB
    .prepare(`SELECT payload_json, updated_at FROM app_meta WHERE id = ? LIMIT 1`)
    .bind(metaKey)
    .first();

  const data = safeParseJsonObject(row?.payload_json);
  const updatedAt = Number(row?.updated_at || 0);
  const etag = `"meta-${metaKey}-${updatedAt}"`;
  const clientEtag = request.headers.get("If-None-Match");
  if (clientEtag && clientEtag === etag) {
    return buildNotModified(etag, 30);
  }

  const res = jsonResponse({ ok: true, id: metaKey, data, updatedAt }, 200, {
    "Cache-Control": "public, max-age=30",
    "ETag": etag
  });
  if (ctx && typeof ctx.waitUntil === "function") {
    ctx.waitUntil(cache.put(cacheKey, res.clone()));
  } else {
    await cache.put(cacheKey, res.clone());
  }
  return res;
}

async function handleAppMetaPost(request, env, metaKey) {
  if (!ALLOWED_META_KEYS.has(metaKey)) {
    return jsonResponse({ error: "Not found" }, 404);
  }
  const isTelemetryKey = PUBLIC_TELEMETRY_META_KEYS.has(metaKey);
  if (isTelemetryKey) {
    if (!isAuthorizedClient(request)) {
      return jsonResponse({ error: "Forbidden" }, 403);
    }
  } else if (!isAuthorizedAdminWrite(request, env)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  const body = await readJsonBody(request);
  if (!body || typeof body !== "object" || Array.isArray(body)) {
    return jsonResponse({ error: "Invalid JSON body" }, 400);
  }

  let rawData = body.data && typeof body.data === "object" && !Array.isArray(body.data)
    ? { ...body.data }
    : { ...body };
  delete rawData.replace;

  // Keep scalar telemetry counters monotonic so concurrent client pushes cannot zero out global stats.
  const allowReplace = body.replace === true && isAuthorizedAdminWrite(request, env);
  if (isTelemetryKey && !allowReplace) {
    const existingRow = await env.DB
      .prepare(`SELECT payload_json FROM app_meta WHERE id = ? LIMIT 1`)
      .bind(metaKey)
      .first();
    const prev = safeParseJsonObject(existingRow?.payload_json);
    const monotonicKeys = metaKey === "ai_stats"
      ? ["totalRequests", "totalSuccesses", "totalQuota429s", "totalErrors"]
      : ["totalOpens", "totalNewOpens", "totalConsultations"];
    for (const k of monotonicKeys) {
      const prevVal = cleanInt(prev[k], 0, 0);
      const nextVal = cleanInt(rawData[k], 0, prevVal);
      rawData[k] = Math.max(prevVal, nextVal);
    }
  }

  const serialized = JSON.stringify(rawData);
  if (serialized.length > 200_000) {
    return jsonResponse({ error: "Payload too large" }, 413);
  }
  const updatedAt = Date.now();

  await env.DB
    .prepare(
      `INSERT INTO app_meta (id, payload_json, updated_at)
       VALUES (?, ?, ?)
       ON CONFLICT(id) DO UPDATE SET
         payload_json = excluded.payload_json,
         updated_at = excluded.updated_at`
    )
    .bind(metaKey, serialized, updatedAt)
    .run();

  const cacheUrl = new URL(request.url);
  cacheUrl.pathname = `/meta/${metaKey}`;
  cacheUrl.search = "";
  await caches.default.delete(new Request(cacheUrl.toString(), { method: "GET" }));

  return jsonResponse({ ok: true, id: metaKey, updatedAt });
}

async function handleCommentsRoutes(request, env, pathname) {
  if (!isAuthorizedClient(request)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  if (request.method === "GET" && pathname === "/comments") {
    const url = new URL(request.url);
    const docId = cleanStr(url.searchParams.get("docId"), 160);
    if (!docId) return jsonResponse({ error: "Missing docId" }, 400);
    const { results } = await env.DB
      .prepare(
        `SELECT id, doc_id, user_id, user_name, user_grade, text, parent_id, reply_to_user_name, created_at_millis
         FROM comments WHERE doc_id = ? ORDER BY created_at_millis ASC LIMIT 300`
      )
      .bind(docId)
      .all();
    const comments = (results || []).map((r) => ({
      id: r.id || "",
      docId: r.doc_id || docId,
      userId: r.user_id || "user",
      userName: r.user_name || "Eleve",
      userGrade: r.user_grade || "",
      text: r.text || "",
      parentId: r.parent_id || null,
      replyToUserName: r.reply_to_user_name || null,
      createdAtMillis: Number(r.created_at_millis || 0)
    }));
    return jsonResponse({ ok: true, comments });
  }

  if (request.method === "POST" && pathname === "/comments") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON body" }, 400);
    const text = cleanStr(body.text, 2000);
    const docId = cleanStr(body.docId, 160);
    if (!text || !docId) {
      return jsonResponse({ error: "Missing docId or text" }, 400);
    }
    const id = cleanStr(body.id, 160) || `cmt_${Date.now()}_${Math.floor(Math.random() * 10000)}`;
    const userId = cleanStr(body.userId || "user", 160);
    const userName = cleanStr(body.userName || "Eleve", 200);
    const userGrade = cleanStr(body.userGrade || "", 80);
    const parentId = cleanStr(body.parentId, 160) || null;
    const replyToUserName = cleanStr(body.replyToUserName, 200) || null;
    const createdAtMillis = cleanInt(body.createdAtMillis, 0, Date.now()) || Date.now();

    await env.DB
      .prepare(
        `INSERT INTO comments (id, doc_id, user_id, user_name, user_grade, text, parent_id, reply_to_user_name, created_at_millis)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           text = excluded.text,
           user_name = excluded.user_name,
           user_grade = excluded.user_grade`
      )
      .bind(id, docId, userId, userName, userGrade, text, parentId, replyToUserName, createdAtMillis)
      .run();
    return jsonResponse({ ok: true, id });
  }

  if (request.method === "POST" && pathname === "/comments/delete") {
    const body = await readJsonBody(request);
    const id = cleanStr(body?.id || body?.commentId, 160);
    if (!id) return jsonResponse({ error: "Missing comment id" }, 400);
    const isAdmin = isAuthorizedAdminWrite(request, env);
    if (!isAdmin) {
      const requesterId = cleanStr(body?.userId, 160);
      const row = await env.DB.prepare(`SELECT user_id FROM comments WHERE id = ? LIMIT 1`).bind(id).first();
      if (!row) return jsonResponse({ ok: true });
      if (!requesterId || row.user_id !== requesterId) {
        return jsonResponse({ error: "Forbidden" }, 403);
      }
    }
    await env.DB.prepare(`DELETE FROM comments WHERE id = ?`).bind(id).run();
    return jsonResponse({ ok: true });
  }

  return jsonResponse({ error: "Not found" }, 404);
}

async function handleNotificationsDbRoutes(request, env, ctx) {
  if (!isAuthorizedClient(request)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  const cacheUrl = new URL(request.url);
  cacheUrl.pathname = "/__cache/notifications-db-7d";
  cacheUrl.search = "";
  const cacheKey = new Request(cacheUrl.toString(), { method: "GET" });

  if (request.method === "GET") {
    const url = new URL(request.url);
    const userGrade = cleanStr(url.searchParams.get("grade"), 80).toLowerCase();
    const userId = cleanStr(url.searchParams.get("userId"), 160);
    const includeAll = url.searchParams.get("all") === "1" && isAuthorizedAdminWrite(request, env);
    let results = null;

    if (includeAll) {
      const q = await env.DB.prepare(`SELECT * FROM notifications ORDER BY created_at DESC LIMIT 100`).all();
      results = q.results || [];
    } else {
      const cached = await caches.default.match(cacheKey);
      if (cached) {
        try {
          const parsed = await cached.json();
          if (Array.isArray(parsed)) results = parsed;
        } catch {
          results = null;
        }
      }
      if (!results) {
        const sevenDaysAgo = Date.now() - 7 * 24 * 3600 * 1000;
        const q = await env.DB
          .prepare(`SELECT * FROM notifications WHERE created_at >= ? ORDER BY created_at DESC LIMIT 60`)
          .bind(sevenDaysAgo)
          .all();
        results = q.results || [];
        const cacheRes = new Response(JSON.stringify(results), {
          status: 200,
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": "public, max-age=30"
          }
        });
        if (ctx && typeof ctx.waitUntil === "function") {
          ctx.waitUntil(caches.default.put(cacheKey, cacheRes));
        } else {
          await caches.default.put(cacheKey, cacheRes);
        }
      }
    }

    const matched = [];
    for (const r of results || []) {
      const tType = String(r.target_type || "ALL").toUpperCase();
      const tGrade = String(r.target_grade || "").trim();
      const tUser = String(r.target_user_id || "").trim();
      const ok = includeAll ||
        tType === "ALL" ||
        (tType === "GRADE" && (tGrade.toLowerCase() === "tous" || (userGrade && tGrade.toLowerCase() === userGrade))) ||
        (tType === "USER" && userId && tUser === userId);
      if (ok) {
        matched.push({
          id: r.id || "",
          target_type: tType,
          target_grade: tGrade,
          target_user_id: tUser,
          title: r.title || "Nouvelle notification",
          message: r.message || "",
          category: r.category || "SYSTEM",
          target_doc_id: r.target_doc_id || "",
          created_at: Number(r.created_at || 0)
        });
        if (!includeAll && matched.length >= 30) break;
      }
    }
    return jsonResponse({ ok: true, notifications: matched }, 200, {
      "Cache-Control": includeAll ? "no-store" : "private, max-age=15"
    });
  }

  if (request.method === "POST") {
    if (!isAuthorizedAdminWrite(request, env)) {
      return jsonResponse({ error: "Forbidden" }, 403);
    }
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON body" }, 400);
    const id = cleanStr(body.id, 160) || `notif_cloud_${Date.now()}_${Math.floor(Math.random() * 9000 + 1000)}`;
    const rawType = cleanStr(body.targetType || body.target_type || "ALL", 20).toUpperCase();
    const targetType = rawType === "GRADE" || rawType === "USER" ? rawType : "ALL";
    const targetGrade = cleanStr(body.targetGrade ?? body.target_grade, 80) || null;
    const targetUserId = cleanStr(body.targetUserId ?? body.target_user_id, 160) || null;
    const title = cleanStr(body.title || "Nouvelle notification", 200) || "Nouvelle notification";
    const message = cleanStr(body.message || title, 2000);
    const category = cleanStr(body.category || "SYSTEM", 80) || "SYSTEM";
    const targetDocId = cleanStr(body.targetDocId ?? body.target_doc_id, 160) || null;
    const createdAt = cleanInt(body.createdAt ?? body.created_at, 0, Date.now()) || Date.now();

    await env.DB
      .prepare(
        `INSERT INTO notifications (id, target_type, target_grade, target_user_id, title, message, category, target_doc_id, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           target_type = excluded.target_type,
           target_grade = excluded.target_grade,
           target_user_id = excluded.target_user_id,
           title = excluded.title,
           message = excluded.message,
           category = excluded.category,
           target_doc_id = excluded.target_doc_id,
           created_at = excluded.created_at`
      )
      .bind(id, targetType, targetGrade, targetUserId, title, message, category, targetDocId, createdAt)
      .run();
    await caches.default.delete(cacheKey);
    return jsonResponse({ ok: true, id, createdAt });
  }

  return jsonResponse({ error: "Method not allowed" }, 405);
}

async function handleReadingSessionsRoutes(request, env) {
  if (!isAuthorizedClient(request)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  if (request.method === "POST") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON body" }, 400);
    const userId = cleanStr(body.userId, 160);
    const docId = cleanStr(body.docId, 160);
    if (!userId || !docId) {
      return jsonResponse({ error: "Missing userId or docId" }, 400);
    }
    const id = cleanStr(body.id, 160) || `${userId}_${docId}`.slice(0, 160);
    const pageNumber = cleanInt(body.pageNumber, 0, 0);
    const totalPages = cleanInt(body.totalPages, 1, 1);
    const durationSeconds = cleanInt(body.durationSeconds, 0, 0);
    const updatedAt = cleanInt(body.updatedAt, 0, Date.now()) || Date.now();

    await env.DB
      .prepare(
        `INSERT INTO reading_sessions (id, user_id, doc_id, page_number, total_pages, duration_seconds, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           page_number = MAX(reading_sessions.page_number, excluded.page_number),
           total_pages = MAX(reading_sessions.total_pages, excluded.total_pages),
           duration_seconds = MAX(reading_sessions.duration_seconds, excluded.duration_seconds),
           updated_at = MAX(reading_sessions.updated_at, excluded.updated_at)`
      )
      .bind(id, userId, docId, pageNumber, totalPages, durationSeconds, updatedAt)
      .run();
    return jsonResponse({ ok: true, id });
  }

  return jsonResponse({ error: "Method not allowed" }, 405);
}

async function handleAppErrorsRoutes(request, env, pathname) {
  if (!isAuthorizedClient(request)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  if (request.method === "GET" && pathname === "/app-errors") {
    if (!isAuthorizedAdminWrite(request, env)) {
      return jsonResponse({ error: "Forbidden" }, 403);
    }
    const url = new URL(request.url);
    const limit = Math.min(300, Math.max(10, cleanInt(url.searchParams.get("limit"), 10, 120)));
    const { results } = await env.DB
      .prepare(`SELECT * FROM app_errors ORDER BY updated_at DESC LIMIT ?`)
      .bind(limit)
      .all();
    const errors = (results || []).map((r) => ({
      id: r.id || "",
      category: r.category || "NETWORK",
      title: r.title || "Anomalie",
      details: r.details || "",
      docId: r.doc_id || "",
      docTitle: r.doc_title || "",
      screen: r.screen || "",
      appVersion: r.app_version || "",
      deviceBrand: r.device_brand || "",
      deviceModel: r.device_model || "",
      androidVersion: r.android_version || "",
      userId: r.user_id || "",
      userName: r.user_name || "",
      userGrade: r.user_grade || "",
      status: r.status || "OPEN",
      occurrences: Number(r.occurrences || 1),
      createdAt: Number(r.created_at || 0),
      updatedAt: Number(r.updated_at || 0)
    }));
    return jsonResponse({ ok: true, errors });
  }

  if (request.method === "POST" && pathname === "/app-errors") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON body" }, 400);
    const id = cleanStr(body.id, 160);
    if (!id) return jsonResponse({ error: "Missing id" }, 400);
    const rawCat = cleanStr(body.category || "NETWORK", 40).toUpperCase();
    const category = ALLOWED_ERROR_CATEGORIES.has(rawCat) ? rawCat : "NETWORK";
    const title = cleanStr(body.title || "Anomalie", 240) || "Anomalie";
    const details = cleanStr(body.details, 7500);
    const docId = cleanStr(body.docId, 150);
    const docTitle = cleanStr(body.docTitle, 280);
    const screen = cleanStr(body.screen, 110);
    const appVersion = cleanStr(body.appVersion, 55);
    const deviceBrand = cleanStr(body.deviceBrand, 60);
    const deviceModel = cleanStr(body.deviceModel, 110);
    const androidVersion = cleanStr(body.androidVersion, 38);
    const userId = cleanStr(body.userId, 120);
    const userName = cleanStr(body.userName, 120);
    const userGrade = cleanStr(body.userGrade, 75);
    const isAdminExact = body.exact === true && isAuthorizedAdminWrite(request, env);
    const status = isAdminExact && String(body.status || "").toUpperCase() === "RESOLVED" ? "RESOLVED" : "OPEN";
    const incomingOccurrences = cleanInt(body.occurrences, 1, 1);
    const now = Date.now();
    const createdAt = cleanInt(body.createdAt, 0, now) || now;
    const updatedAt = isAdminExact ? (cleanInt(body.updatedAt, 0, now) || now) : now;

    if (isAdminExact) {
      await env.DB
        .prepare(
          `INSERT INTO app_errors (
            id, category, title, details, doc_id, doc_title, screen,
            app_version, device_brand, device_model, android_version,
            user_id, user_name, user_grade,
            status, occurrences, created_at, updated_at
          ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
          ON CONFLICT(id) DO UPDATE SET
            category = excluded.category,
            title = excluded.title,
            details = excluded.details,
            doc_id = excluded.doc_id,
            doc_title = excluded.doc_title,
            screen = excluded.screen,
            app_version = excluded.app_version,
            device_brand = CASE WHEN excluded.device_brand != '' THEN excluded.device_brand ELSE app_errors.device_brand END,
            device_model = excluded.device_model,
            android_version = excluded.android_version,
            user_id = CASE WHEN excluded.user_id != '' THEN excluded.user_id ELSE app_errors.user_id END,
            user_name = CASE WHEN excluded.user_name != '' THEN excluded.user_name ELSE app_errors.user_name END,
            user_grade = excluded.user_grade,
            status = excluded.status,
            occurrences = MAX(app_errors.occurrences, excluded.occurrences),
            updated_at = MAX(app_errors.updated_at, excluded.updated_at)`
        )
        .bind(id, category, title, details, docId, docTitle, screen, appVersion, deviceBrand, deviceModel, androidVersion, userId, userName, userGrade, status, incomingOccurrences, createdAt, updatedAt)
        .run();
    } else {
      await env.DB
        .prepare(
          `INSERT INTO app_errors (
            id, category, title, details, doc_id, doc_title, screen,
            app_version, device_brand, device_model, android_version,
            user_id, user_name, user_grade,
            status, occurrences, created_at, updated_at
          ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?, ?, ?)
          ON CONFLICT(id) DO UPDATE SET
            details = excluded.details,
            screen = excluded.screen,
            app_version = excluded.app_version,
            device_brand = CASE WHEN excluded.device_brand != '' THEN excluded.device_brand ELSE app_errors.device_brand END,
            device_model = excluded.device_model,
            android_version = excluded.android_version,
            user_id = CASE WHEN excluded.user_id != '' THEN excluded.user_id ELSE app_errors.user_id END,
            user_name = CASE WHEN excluded.user_name != '' THEN excluded.user_name ELSE app_errors.user_name END,
            user_grade = CASE WHEN excluded.user_grade != '' THEN excluded.user_grade ELSE app_errors.user_grade END,
            status = 'OPEN',
            occurrences = app_errors.occurrences + excluded.occurrences,
            updated_at = excluded.updated_at`
        )
        .bind(id, category, title, details, docId, docTitle, screen, appVersion, deviceBrand, deviceModel, androidVersion, userId, userName, userGrade, incomingOccurrences, createdAt, updatedAt)
        .run();
    }
    return jsonResponse({ ok: true, id });
  }

  if (request.method === "POST" && pathname === "/app-errors/status") {
    if (!isAuthorizedAdminWrite(request, env)) {
      return jsonResponse({ error: "Forbidden" }, 403);
    }
    const body = await readJsonBody(request);
    const id = cleanStr(body?.id || body?.errorId, 160);
    if (!id) return jsonResponse({ error: "Missing id" }, 400);
    const status = String(body?.status || "").toUpperCase() === "RESOLVED" ? "RESOLVED" : "OPEN";
    await env.DB
      .prepare(`UPDATE app_errors SET status = ?, updated_at = ? WHERE id = ?`)
      .bind(status, Date.now(), id)
      .run();
    return jsonResponse({ ok: true, status });
  }

  if (request.method === "POST" && pathname === "/app-errors/delete") {
    if (!isAuthorizedAdminWrite(request, env)) {
      return jsonResponse({ error: "Forbidden" }, 403);
    }
    const body = await readJsonBody(request);
    const id = cleanStr(body?.id || body?.errorId, 160);
    if (!id) return jsonResponse({ error: "Missing id" }, 400);
    await env.DB.prepare(`DELETE FROM app_errors WHERE id = ?`).bind(id).run();
    return jsonResponse({ ok: true });
  }

  return jsonResponse({ error: "Not found" }, 404);
}

async function upsertUserRow(db, body, options = {}) {
  const now = Date.now();
  const id = cleanStr(body.id, 160);
  if (!id) throw new Error("Missing user id");

  const existing = await db.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(id).first();

  const fullName = cleanStr(body.fullName || existing?.full_name || "Eleve BiblioBF", 200)
    .replace(/\s+/g, " ");
  const email = cleanStr(body.email ?? existing?.email ?? "", 254).toLowerCase();
  const safeRole = existing?.role === "ADMIN" ? "ADMIN" : "USER";

  const incomingPass = cleanStr(body.passwordHash || body.password || "", 256);
  const finalPasswordHash = options.forcePasswordHash !== undefined
    ? options.forcePasswordHash
    : (incomingPass || existing?.password_hash || "");

  const gradeLevel = cleanStr(body.gradeLevel || existing?.grade_level || "3e", 80);
  const schoolName = cleanStr(body.schoolName ?? existing?.school_name ?? "", 250);
  const city = cleanStr(body.city || existing?.city || "Ouagadougou", 120);
  const seriesOrOption = cleanStr(body.seriesOrOption || existing?.series_or_option || "Enseignement General", 160);
  const preferredSubjects = cleanStr(body.preferredSubjects ?? existing?.preferred_subjects ?? "", 1000);
  const readingGoal = cleanInt(body.readingGoalPagesPerWeek ?? existing?.reading_goal_pages_per_week, 1, 30);
  const secretQuestion = cleanStr(body.secretQuestion ?? existing?.secret_question ?? "", 300);
  const secretAnswerHash = cleanStr(body.secretAnswerHash ?? existing?.secret_answer_hash ?? "", 256);
  const isVerified = body.isVerified === undefined ? (existing ? Number(existing.is_verified) : 1) : (body.isVerified ? 1 : 0);
  const isProfileCompleted = body.isProfileCompleted === undefined
    ? (existing ? Number(existing.is_profile_completed) : 1)
    : (body.isProfileCompleted ? 1 : 0);
  const incomingPhoto = body.photoUrl === undefined ? null : cleanStr(body.photoUrl, 300000);
  const photoUrl = body.clearPhoto === true
    ? ""
    : (incomingPhoto ? incomingPhoto : cleanStr(existing?.photo_url ?? "", 300000));
  const authUid = cleanStr(body.authUid ?? existing?.auth_uid ?? "", 160);
  const createdAt = existing ? Number(existing.created_at || now) : cleanInt(body.createdAt, 0, now);

  const favsIncoming = Array.isArray(body.favoriteDocIds) ? body.favoriteDocIds.slice(0, 2000) : null;
  const favsMerged = favsIncoming
    ? Array.from(new Set([...safeParseJsonArray(existing?.favorite_doc_ids_json), ...favsIncoming.map((x) => String(x || "").trim()).filter(Boolean)]))
    : safeParseJsonArray(existing?.favorite_doc_ids_json);

  const dailyIncoming = body.dailyActivityMap && typeof body.dailyActivityMap === "object" && !Array.isArray(body.dailyActivityMap)
    ? body.dailyActivityMap
    : null;
  const dailyMerged = { ...safeParseJsonObject(existing?.daily_activity_json) };
  if (dailyIncoming) {
    for (const [k, v] of Object.entries(dailyIncoming)) {
      const day = cleanStr(k, 32);
      const mins = cleanInt(v, 0, 0);
      if (day && mins > 0) {
        dailyMerged[day] = Math.max(Number(dailyMerged[day] || 0), mins);
      }
    }
  }

  const progressMap = new Map();
  const mergeProgressArray = (rawJson) => {
    const arr = safeParseJsonArray(rawJson);
    for (const item of arr) {
      if (!item || typeof item !== "object") continue;
      const docId = cleanStr(item.d, 160);
      if (!docId) continue;
      const prev = progressMap.get(docId);
      const p = cleanInt(item.p, 1, 1);
      const t = cleanInt(item.t, 1, 1);
      const c = Boolean(item.c);
      const ts = cleanInt(item.ts, 0, 0);
      const s = cleanInt(item.s, 0, 0);
      if (!prev) {
        progressMap.set(docId, { d: docId, p, t, c, ts, s });
      } else {
        const mergedP = Math.max(prev.p, p);
        const mergedT = Math.max(prev.t, t);
        progressMap.set(docId, {
          d: docId,
          p: mergedP,
          t: mergedT,
          c: prev.c || c || mergedP >= mergedT,
          ts: Math.max(prev.ts, ts),
          s: Math.max(prev.s, s)
        });
      }
    }
  };
  mergeProgressArray(existing?.reading_progress_json || "[]");
  mergeProgressArray(cleanStr(body.readingProgressJson ?? "", 400000) || "[]");
  const readingProgressJson = JSON.stringify(Array.from(progressMap.values())).slice(0, 400000);

  const maxInt = (fieldVal, exVal, minVal = 0) => Math.max(cleanInt(fieldVal, minVal, minVal), cleanInt(exVal, minVal, minVal));

  await db
    .prepare(
      `INSERT INTO users (
        id, email, email_lower, full_name, full_name_lower, full_name_norm, full_name_tokens_sorted,
        password_hash, grade_level, school_name, city, series_or_option, preferred_subjects,
        reading_goal_pages_per_week, secret_question, secret_answer_hash, role,
        is_verified, is_profile_completed, photo_url, auth_uid, created_at, updated_at,
        total_xp, current_level, active_streak_days, reading_time_minutes,
        documents_read_count, documents_downloaded_count, documents_published_count,
        pages_read_count, quizzes_completed, flashcards_mastered, shares_count,
        coris_balance, favorite_doc_ids_json, reading_progress_json, daily_activity_json
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT(id) DO UPDATE SET
        email = excluded.email,
        email_lower = excluded.email_lower,
        full_name = excluded.full_name,
        full_name_lower = excluded.full_name_lower,
        full_name_norm = excluded.full_name_norm,
        full_name_tokens_sorted = excluded.full_name_tokens_sorted,
        password_hash = excluded.password_hash,
        grade_level = excluded.grade_level,
        school_name = excluded.school_name,
        city = excluded.city,
        series_or_option = excluded.series_or_option,
        preferred_subjects = excluded.preferred_subjects,
        reading_goal_pages_per_week = excluded.reading_goal_pages_per_week,
        secret_question = excluded.secret_question,
        secret_answer_hash = excluded.secret_answer_hash,
        role = excluded.role,
        is_verified = excluded.is_verified,
        is_profile_completed = excluded.is_profile_completed,
        photo_url = excluded.photo_url,
        auth_uid = excluded.auth_uid,
        updated_at = excluded.updated_at,
        total_xp = excluded.total_xp,
        current_level = excluded.current_level,
        active_streak_days = excluded.active_streak_days,
        reading_time_minutes = excluded.reading_time_minutes,
        documents_read_count = excluded.documents_read_count,
        documents_downloaded_count = excluded.documents_downloaded_count,
        documents_published_count = excluded.documents_published_count,
        pages_read_count = excluded.pages_read_count,
        quizzes_completed = excluded.quizzes_completed,
        flashcards_mastered = excluded.flashcards_mastered,
        shares_count = excluded.shares_count,
        coris_balance = excluded.coris_balance,
        favorite_doc_ids_json = excluded.favorite_doc_ids_json,
        reading_progress_json = excluded.reading_progress_json,
        daily_activity_json = excluded.daily_activity_json`
    )
    .bind(
      id,
      email,
      email,
      fullName,
      fullName.toLowerCase(),
      normalizeLookupText(fullName),
      sortedTokens(fullName),
      finalPasswordHash,
      gradeLevel,
      schoolName,
      city,
      seriesOrOption,
      preferredSubjects,
      readingGoal,
      secretQuestion,
      secretAnswerHash,
      safeRole,
      isVerified,
      isProfileCompleted,
      photoUrl,
      authUid,
      createdAt,
      now,
      maxInt(body.totalXp, existing?.total_xp, 0),
      maxInt(body.currentLevel, existing?.current_level, 1),
      maxInt(body.activeStreakDays, existing?.active_streak_days, 0),
      maxInt(body.readingTimeMinutes, existing?.reading_time_minutes, 0),
      maxInt(body.documentsReadCount, existing?.documents_read_count, 0),
      maxInt(body.documentsDownloadedCount, existing?.documents_downloaded_count, 0),
      maxInt(body.documentsPublishedCount, existing?.documents_published_count, 0),
      maxInt(body.pagesReadCount, existing?.pages_read_count, 0),
      maxInt(body.quizzesCompleted, existing?.quizzes_completed, 0),
      maxInt(body.flashcardsMastered, existing?.flashcards_mastered, 0),
      maxInt(body.sharesCount, existing?.shares_count, 0),
      maxInt(body.corisBalance, existing?.coris_balance, 10),
      JSON.stringify(favsMerged),
      readingProgressJson,
      JSON.stringify(dailyMerged)
    )
    .run();

  return db.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(id).first();
}

async function handleAuthRoutes(request, env, pathname) {
  if (!isAuthorizedClient(request)) {
    return jsonResponse({ error: "Forbidden" }, 403);
  }
  if (!env.DB) {
    return jsonResponse({ error: "D1 database not bound" }, 503);
  }
  await ensureD1Schema(env.DB);

  if (request.method === "POST" && pathname === "/auth/signup") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON" }, 400);
    const fullName = cleanStr(body.fullName, 200).replace(/\s+/g, " ");
    const passHash = cleanStr(body.passwordHash || body.password, 256);
    if (!fullName || !passHash) {
      return jsonResponse({ error: "Nom et mot de passe requis." }, 400);
    }

    const candidates = await findUsersByIdentifier(env.DB, fullName);
    for (const cand of candidates) {
      if (await passwordMatches(cand.password_hash, passHash, body.passwordPlain)) {
        const updated = await upsertUserRow(env.DB, {
          ...body,
          id: cand.id,
          fullName: cand.full_name,
          email: cand.email
        }, { forcePasswordHash: cand.password_hash || passHash });
        return jsonResponse({ ok: true, existing: true, user: safeUserDto(updated) });
      }
    }

    const newId = cleanStr(body.id, 160) || crypto.randomUUID();
    const created = await upsertUserRow(env.DB, { ...body, id: newId, fullName, role: "USER" }, { forcePasswordHash: passHash });
    return jsonResponse({ ok: true, existing: false, user: safeUserDto(created) }, 201);
  }

  if (request.method === "POST" && pathname === "/auth/login") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON" }, 400);
    const identifier = cleanStr(body.identifier || body.fullName || body.email, 254);
    const passHash = cleanStr(body.passwordHash || "", 256);
    const passPlain = cleanStr(body.passwordPlain || "", 256);
    if (!identifier || (!passHash && !passPlain)) {
      return jsonResponse({ error: "Identifiant et mot de passe requis." }, 400);
    }

    const candidates = await findUsersByIdentifier(env.DB, identifier);
    if (!candidates.length) {
      return jsonResponse({ ok: false, reason: "NOT_FOUND" }, 404);
    }

    for (const cand of candidates) {
      if (await passwordMatches(cand.password_hash, passHash, passPlain)) {
        if (!cand.password_hash && passHash) {
          await env.DB
            .prepare(`UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?`)
            .bind(passHash, Date.now(), cand.id)
            .run();
        }
        const refreshed = await env.DB.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(cand.id).first();
        return jsonResponse({ ok: true, user: safeUserDto(refreshed || cand) });
      }
    }

    return jsonResponse({ ok: false, reason: "WRONG_PASSWORD" }, 401);
  }

  if (request.method === "POST" && pathname === "/auth/google") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON" }, 400);
    const email = cleanStr(body.email, 254).toLowerCase();
    const id = cleanStr(body.id, 160) || crypto.randomUUID();
    if (!email && !id) return jsonResponse({ error: "Missing email or id" }, 400);

    let existing = email
      ? await env.DB.prepare(`SELECT * FROM users WHERE email_lower = ? LIMIT 1`).bind(email).first()
      : null;
    if (!existing) {
      existing = await env.DB.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(id).first();
    }
    const targetId = existing ? existing.id : id;
    const saved = await upsertUserRow(env.DB, { ...body, id: targetId, email, role: "USER" });
    return jsonResponse({ ok: true, existing: Boolean(existing), user: safeUserDto(saved) });
  }

  if (request.method === "POST" && pathname === "/auth/reset-lookup") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON" }, 400);
    const identifier = cleanStr(body.fullName || body.identifier, 254);
    const candidates = await findUsersByIdentifier(env.DB, identifier);
    if (!candidates.length) {
      return jsonResponse({ ok: false, reason: "NOT_FOUND" }, 404);
    }
    const withQuestion = candidates.find((u) => u.secret_question && u.secret_answer_hash);
    if (!withQuestion) {
      return jsonResponse({ ok: false, reason: "NO_SECRET_QUESTION" }, 404);
    }
    return jsonResponse({
      ok: true,
      user: {
        id: withQuestion.id,
        fullName: withQuestion.full_name,
        gradeLevel: withQuestion.grade_level,
        secretQuestion: withQuestion.secret_question,
        hasSecretRecovery: true
      }
    });
  }

  if (request.method === "POST" && pathname === "/auth/reset-password") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON" }, 400);
    const userId = cleanStr(body.userId, 160);
    const answerHash = cleanStr(body.secretAnswerHash, 256);
    const newPassHash = cleanStr(body.newPasswordHash, 256);
    if (!userId || !answerHash || !newPassHash) {
      return jsonResponse({ error: "Donnees manquantes." }, 400);
    }
    const existing = await env.DB.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(userId).first();
    if (!existing) return jsonResponse({ ok: false, reason: "NOT_FOUND" }, 404);
    if (!existing.secret_answer_hash) return jsonResponse({ ok: false, reason: "NO_SECRET_QUESTION" }, 400);
    if (!timingSafeEqualStr(existing.secret_answer_hash, answerHash)) {
      return jsonResponse({ ok: false, reason: "WRONG_ANSWER" }, 401);
    }
    await env.DB
      .prepare(`UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?`)
      .bind(newPassHash, Date.now(), userId)
      .run();
    const updated = await env.DB.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(userId).first();
    return jsonResponse({ ok: true, user: safeUserDto(updated) });
  }

  if (request.method === "POST" && pathname === "/auth/change-password") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON" }, 400);
    const userId = cleanStr(body.userId, 160);
    const curHash = cleanStr(body.currentPasswordHash, 256);
    const curPlain = cleanStr(body.currentPasswordPlain, 256);
    const newHash = cleanStr(body.newPasswordHash, 256);
    if (!userId || !newHash) return jsonResponse({ error: "Donnees manquantes." }, 400);
    const existing = await env.DB.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(userId).first();
    if (!existing) return jsonResponse({ ok: false, reason: "NOT_FOUND" }, 404);
    if (!(await passwordMatches(existing.password_hash, curHash, curPlain))) {
      return jsonResponse({ ok: false, reason: "WRONG_PASSWORD" }, 401);
    }
    await env.DB
      .prepare(`UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?`)
      .bind(newHash, Date.now(), userId)
      .run();
    return jsonResponse({ ok: true });
  }

  if (request.method === "POST" && pathname === "/auth/secret-recovery") {
    const body = await readJsonBody(request);
    if (!body) return jsonResponse({ error: "Invalid JSON" }, 400);
    const userId = cleanStr(body.userId, 160);
    const q = cleanStr(body.secretQuestion, 300);
    const aHash = cleanStr(body.secretAnswerHash, 256);
    if (!userId || !q || !aHash) return jsonResponse({ error: "Donnees manquantes." }, 400);
    await env.DB
      .prepare(`UPDATE users SET secret_question = ?, secret_answer_hash = ?, updated_at = ? WHERE id = ?`)
      .bind(q, aHash, Date.now(), userId)
      .run();
    return jsonResponse({ ok: true });
  }

  if (request.method === "GET" && pathname === "/auth/user") {
    const url = new URL(request.url);
    const id = cleanStr(url.searchParams.get("id"), 160);
    if (!id) return jsonResponse({ error: "Missing id" }, 400);
    const row = await env.DB.prepare(`SELECT * FROM users WHERE id = ? LIMIT 1`).bind(id).first();
    if (!row) return jsonResponse({ ok: false, reason: "NOT_FOUND" }, 404);
    return jsonResponse({ ok: true, user: safeUserDto(row) });
  }

  if (request.method === "POST" && pathname === "/auth/profile") {
    const body = await readJsonBody(request);
    if (!body || !body.id) return jsonResponse({ error: "Missing user id" }, 400);
    const saved = await upsertUserRow(env.DB, body);
    return jsonResponse({ ok: true, user: safeUserDto(saved) });
  }

  if (request.method === "POST" && pathname === "/auth/delete") {
    const body = await readJsonBody(request);
    const userId = cleanStr(body?.userId || body?.id, 160);
    if (!userId) return jsonResponse({ error: "Missing userId" }, 400);
    await env.DB.prepare(`DELETE FROM users WHERE id = ?`).bind(userId).run();
    return jsonResponse({ ok: true });
  }

  if (request.method === "GET" && pathname === "/auth/users") {
    if (!isAuthorizedAdminWrite(request, env)) {
      return jsonResponse({ error: "Forbidden" }, 403);
    }
    const { results } = await env.DB
      .prepare(`SELECT * FROM users ORDER BY updated_at DESC LIMIT 500`)
      .all();
    return jsonResponse({
      ok: true,
      users: (results || []).map(safeUserDto)
    });
  }

  return jsonResponse({ error: "Not found" }, 404);
}

function buildNotModified(etag, ttl) {
  const headers = new Headers({
    ...CORS_HEADERS,
    "Cache-Control": `public, max-age=${ttl}`
  });
  if (etag) headers.set("ETag", etag);
  return new Response(null, { status: 304, headers });
}

function finalizeStaticResponse(baseRes, request, ttl) {
  const etag = baseRes.headers.get("ETag");
  const clientEtag = request.headers.get("If-None-Match");
  if (etag && clientEtag && clientEtag === etag) {
    return buildNotModified(etag, ttl);
  }
  const headers = new Headers(baseRes.headers);
  Object.entries(CORS_HEADERS).forEach(([k, v]) => headers.set(k, v));
  headers.set("Cache-Control", `public, max-age=${ttl}`);
  if (request.method === "HEAD") {
    return new Response(null, { status: 200, headers });
  }
  return new Response(baseRes.body, { status: 200, headers });
}

async function handleStaticJson(request, env, ctx, route) {
  const repo = String(env.GITHUB_REPO || "").trim();
  const branch = String(env.GITHUB_BRANCH || "main").trim();
  if (!repo || !repo.includes("/")) {
    return jsonResponse(
      { error: "Missing or invalid GITHUB_REPO variable (expected owner/repo)" },
      500
    );
  }

  const cache = caches.default;
  const cacheUrl = new URL(request.url);
  cacheUrl.pathname = `/${route.path}`;
  cacheUrl.search = "";
  const cacheKey = new Request(cacheUrl.toString(), { method: "GET" });

  const cached = await cache.match(cacheKey);
  if (cached) {
    return finalizeStaticResponse(cached, request, route.ttl);
  }

  const rawUrl = `https://raw.githubusercontent.com/${repo}/${branch}/${route.path}`;
  const upstreamHeaders = {
    Accept: "application/json",
    "User-Agent": "BiblioBF-Catalog-Worker"
  };
  const readToken = String(env.GITHUB_CONFIG_TOKEN || env.GITHUB_TOKEN || "").trim();
  if (readToken) {
    upstreamHeaders.Authorization = `Bearer ${readToken}`;
  }

  const upstream = await fetch(rawUrl, { headers: upstreamHeaders });
  if (!upstream.ok) {
    return jsonResponse(
      { error: `GitHub upstream error ${upstream.status}`, file: route.path },
      upstream.status === 404 ? 404 : 502
    );
  }

  const body = await upstream.text();
  const responseHeaders = new Headers({
    ...CORS_HEADERS,
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": `public, max-age=${route.ttl}`
  });
  const etag = upstream.headers.get("ETag");
  if (etag) responseHeaders.set("ETag", etag);

  const responseToCache = new Response(body, {
    status: 200,
    headers: responseHeaders
  });

  if (ctx && typeof ctx.waitUntil === "function") {
    ctx.waitUntil(cache.put(cacheKey, responseToCache.clone()));
  } else {
    await cache.put(cacheKey, responseToCache.clone());
  }

  return finalizeStaticResponse(responseToCache, request, route.ttl);
}

async function getOrCreateActiveRelease(token) {
  const now = new Date();
  const baseTag = `uploads-${now.getUTCFullYear()}-${String(now.getUTCMonth() + 1).padStart(2, "0")}`;
  const headers = {
    Authorization: `Bearer ${token}`,
    Accept: "application/vnd.github+json",
    "User-Agent": "BiblioBF-Upload-Worker"
  };

  for (let lot = 1; lot <= 20; lot++) {
    const tag = lot === 1 ? baseTag : `${baseTag}-lot${lot}`;
    let res = await fetch(`https://api.github.com/repos/${OWNER}/${REPO}/releases/tags/${tag}`, { headers });
    if (res.status === 404) {
      res = await fetch(`https://api.github.com/repos/${OWNER}/${REPO}/releases`, {
        method: "POST",
        headers: { ...headers, "Content-Type": "application/json" },
        body: JSON.stringify({
          tag_name: tag,
          target_commitish: "main",
          name: `BiblioBF Uploads (${tag})`,
          body: "Documents publies depuis l'application BiblioBF.",
          draft: false,
          prerelease: false
        })
      });
    }
    if (!res.ok) throw new Error(`GitHub release error ${res.status}`);
    const rel = await res.json();
    if ((rel.assets?.length || 0) < 900) return { id: rel.id, tag };
  }
  throw new Error("No available upload release slot");
}

async function uploadReleaseAsset(releaseId, name, mime, bytes, token) {
  return fetch(
    `https://uploads.github.com/repos/${OWNER}/${REPO}/releases/${releaseId}/assets?name=${encodeURIComponent(name)}`,
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: "application/vnd.github+json",
        "Content-Type": mime,
        "User-Agent": "BiblioBF-Upload-Worker"
      },
      body: bytes
    }
  );
}

async function handleUpload(request, env) {
  if (!isAuthorizedClient(request)) {
    return new Response("Forbidden", { status: 403, headers: CORS_HEADERS });
  }
  if (!env.GITHUB_TOKEN) {
    return new Response("Missing GITHUB_TOKEN", { status: 500, headers: CORS_HEADERS });
  }

  const url = new URL(request.url);
  const rawName = sanitizeName(url.searchParams.get("name"));
  const mime = guessMime(rawName);
  if (!mime) {
    return new Response("Unsupported file type", { status: 400, headers: CORS_HEADERS });
  }

  const bytes = await request.arrayBuffer();
  if (!bytes.byteLength || bytes.byteLength > MAX_BYTES) {
    return new Response("Invalid file size", { status: 400, headers: CORS_HEADERS });
  }

  try {
    const release = await getOrCreateActiveRelease(env.GITHUB_TOKEN);
    let uploadRes = await uploadReleaseAsset(release.id, rawName, mime, bytes, env.GITHUB_TOKEN);
    if (uploadRes.status === 422) {
      const renamed = addTimestampSuffix(rawName);
      uploadRes = await uploadReleaseAsset(release.id, renamed, mime, bytes, env.GITHUB_TOKEN);
    }
    if (!uploadRes.ok) {
      const errText = await uploadRes.text();
      return new Response(`GitHub upload error ${uploadRes.status}: ${errText}`, {
        status: uploadRes.status,
        headers: CORS_HEADERS
      });
    }
    const asset = await uploadRes.json();
    return jsonResponse({ url: asset.browser_download_url, tag: release.tag });
  } catch (err) {
    return new Response(String(err?.message || "Upload failed"), {
      status: 500,
      headers: CORS_HEADERS
    });
  }
}

export default {
  async fetch(request, env, ctx) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    const url = new URL(request.url);

    try {
      if (request.method === "GET" && url.pathname === "/") {
        return jsonResponse({
          ok: true,
          service: "BiblioBF Worker",
          d1Connected: Boolean(env.DB)
        });
      }

      if (url.pathname === "/ai-config") {
        if (request.method === "GET" || request.method === "HEAD") {
          return await handleAiConfigGet(request, env, ctx);
        }
        if (request.method === "POST" || request.method === "PATCH") {
          return await handleAiConfigPost(request, env);
        }
      }

      if (url.pathname.startsWith("/meta/")) {
        const metaKey = url.pathname.slice("/meta/".length).trim();
        if (request.method === "GET" || request.method === "HEAD") {
          return await handleAppMetaGet(request, env, ctx, metaKey);
        }
        if (request.method === "POST" || request.method === "PATCH") {
          return await handleAppMetaPost(request, env, metaKey);
        }
      }

      if (url.pathname.startsWith("/auth/")) {
        return await handleAuthRoutes(request, env, url.pathname);
      }

      if (url.pathname === "/comments" || url.pathname === "/comments/delete") {
        return await handleCommentsRoutes(request, env, url.pathname);
      }

      if (url.pathname === "/notifications-db") {
        return await handleNotificationsDbRoutes(request, env, ctx);
      }

      if (url.pathname === "/reading-sessions") {
        return await handleReadingSessionsRoutes(request, env);
      }

      if (url.pathname === "/app-errors" || url.pathname === "/app-errors/status" || url.pathname === "/app-errors/delete") {
        return await handleAppErrorsRoutes(request, env, url.pathname);
      }

      if ((request.method === "GET" || request.method === "HEAD") && STATIC_ROUTES[url.pathname]) {
        return await handleStaticJson(request, env, ctx, STATIC_ROUTES[url.pathname]);
      }

      if (request.method === "POST" && url.pathname === "/upload") {
        return await handleUpload(request, env);
      }

      return new Response("Not found", { status: 404, headers: CORS_HEADERS });
    } catch (err) {
      return jsonResponse(
        { error: "Internal worker error", detail: String(err?.message || "unknown").slice(0, 180) },
        500
      );
    }
  }
};
