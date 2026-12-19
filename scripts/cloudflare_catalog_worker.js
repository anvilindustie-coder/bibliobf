/**
 * Worker Cloudflare complet pour BiblioBF
 * (https://bibliobf-upload.anvilindustie.workers.dev)
 *
 * Routes disponibles :
 * - GET /                                     : verification rapide de sante.
 * - GET/HEAD /catalog.json (ou /catalog)      : catalogue statique (cache Edge 5 min + ETag/304, 0 lecture Firestore).
 * - GET/HEAD /notifications.json (/notifications) : notifications publiques ALL/GRADE (cache Edge 1 min + ETag/304).
 * - GET/HEAD /api-keys.json                   : configuration des cles IA (cache Edge 2 min).
 * - POST /upload                              : publication de PDF/images vers les Releases de Bibliobf_docs.
 *
 * Variables / Secrets dans Cloudflare Workers (Settings -> Variables and Secrets) :
 * - GITHUB_REPO         : "anvilindustie-coder/bibliobf" (depot du code, PAS Bibliobf_docs)
 * - GITHUB_BRANCH       : "main"
 * - GITHUB_TOKEN        : Secret (Contents: Read and write sur Bibliobf_docs ; Read-only sur bibliobf si prive)
 * - GITHUB_CONFIG_TOKEN : Secret optionnel en lecture seule uniquement pour bibliobf (remplace GITHUB_TOKEN pour les JSON)
 */

const OWNER = "anvilindustie-coder";
const REPO = "Bibliobf_docs";
const MAX_BYTES = 50 * 1024 * 1024;

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, X-App-Client, If-None-Match",
  "Access-Control-Expose-Headers": "ETag, Cache-Control"
};

const STATIC_ROUTES = {
  "/catalog.json": { path: "catalog.json", ttl: 300 },
  "/catalog": { path: "catalog.json", ttl: 300 },
  "/notifications.json": { path: "notifications.json", ttl: 60 },
  "/notifications": { path: "notifications.json", ttl: 60 },
  "/api-keys.json": { path: "api-keys.json", ttl: 120 }
};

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
    return Response.json(
      { error: "Missing or invalid GITHUB_REPO variable (expected owner/repo)" },
      { status: 500, headers: CORS_HEADERS }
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
    return Response.json(
      { error: `GitHub upstream error ${upstream.status}`, file: route.path },
      { status: upstream.status === 404 ? 404 : 502, headers: CORS_HEADERS }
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
  if (request.headers.get("X-App-Client") !== "BiblioBF-Android") {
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
    return Response.json(
      { url: asset.browser_download_url, tag: release.tag },
      { headers: CORS_HEADERS }
    );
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

    if (request.method === "GET" && url.pathname === "/") {
      return Response.json(
        { ok: true, service: "BiblioBF Worker" },
        { headers: CORS_HEADERS }
      );
    }

    if ((request.method === "GET" || request.method === "HEAD") && STATIC_ROUTES[url.pathname]) {
      return handleStaticJson(request, env, ctx, STATIC_ROUTES[url.pathname]);
    }

    if (request.method === "POST" && url.pathname === "/upload") {
      return handleUpload(request, env);
    }

    return new Response("Not found", { status: 404, headers: CORS_HEADERS });
  }
};
