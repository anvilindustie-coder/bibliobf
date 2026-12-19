/**
 * Extrait prêt à coller dans votre Worker Cloudflare existant
 * (https://bibliobf-upload.anvilindustie.workers.dev)
 *
 * Fonctionne que votre dépôt GitHub soit PUBLIC ou PRIVÉ !
 * - `/catalog.json` (ou `/catalog`) : sert le catalogue statique avec cache Edge + ETag/304 (0 lecture Firestore).
 * - `/api-keys.json` : sert la configuration des clés IA (déjà interrogée par RemoteApiKeyManager).
 *
 * Variables / Secrets à définir dans Cloudflare Workers (Settings -> Variables and Secrets) :
 * - GITHUB_REPO   : "proprietaire/nom-du-depot" (ex: "anvilindustie-coder/BiblioBF")
 * - GITHUB_BRANCH : "main"
 * - GITHUB_TOKEN  : (OBLIGATOIRE dès que le dépôt passe en PRIVÉ)
 *                   GitHub Fine-grained PAT en lecture seule : Repository permissions -> Contents: Read-only
 */

async function proxyGithubJsonFile(request, env, repoPath, cacheTtlSeconds) {
  const repo = (env.GITHUB_REPO || "").trim();
  const branch = (env.GITHUB_BRANCH || "main").trim();
  if (!repo) {
    return new Response(JSON.stringify({ error: "GITHUB_REPO missing" }), {
      status: 500,
      headers: { "Content-Type": "application/json; charset=utf-8" },
    });
  }

  const rawUrl = `https://raw.githubusercontent.com/${repo}/${branch}/${repoPath}`;
  const headers = {
    "User-Agent": "BiblioBF-StaticRelay/1.0",
    "Accept": "application/json",
  };
  if (env.GITHUB_TOKEN) {
    headers["Authorization"] = `Bearer ${env.GITHUB_TOKEN}`;
  }

  const ifNoneMatch = request.headers.get("If-None-Match");
  if (ifNoneMatch) {
    headers["If-None-Match"] = ifNoneMatch;
  }

  const upstream = await fetch(rawUrl, {
    headers,
    cf: { cacheTtl: cacheTtlSeconds, cacheEverything: true },
  });

  if (upstream.status === 304) {
    return new Response(null, { status: 304 });
  }

  if (!upstream.ok) {
    return new Response(
      JSON.stringify({ error: `Upstream ${repoPath} HTTP ${upstream.status}` }),
      {
        status: upstream.status,
        headers: { "Content-Type": "application/json; charset=utf-8" },
      }
    );
  }

  const outHeaders = new Headers({
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": `public, max-age=180, s-maxage=${cacheTtlSeconds}`,
    "Access-Control-Allow-Origin": "*",
  });
  const etag = upstream.headers.get("ETag");
  if (etag) outHeaders.set("ETag", etag);

  return new Response(upstream.body, { status: 200, headers: outHeaders });
}

export async function handleStaticConfigRequest(request, env) {
  if (request.method !== "GET" && request.method !== "HEAD") {
    return null;
  }
  const url = new URL(request.url);
  if (url.pathname === "/catalog.json" || url.pathname === "/catalog") {
    return proxyGithubJsonFile(request, env, "catalog.json", 300);
  }
  if (url.pathname === "/api-keys.json") {
    return proxyGithubJsonFile(request, env, "api-keys.json", 120);
  }
  return null;
}

/**
 * Rappel d'intégration au tout début de votre `fetch(request, env, ctx)` existant :
 *
 *   const staticResp = await handleStaticConfigRequest(request, env);
 *   if (staticResp) return staticResp;
 *
 * (Ne modifie aucune de vos routes existantes `/upload`, miniatures, etc.)
 */
