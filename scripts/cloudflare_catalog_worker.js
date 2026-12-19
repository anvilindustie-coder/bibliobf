/**
 * Optionnel : extrait a ajouter dans votre Worker Cloudflare existant
 * (https://bibliobf-upload.anvilindustie.workers.dev)
 *
 * Avantages :
 * - Sert catalog.json en cache Edge (très rapide sur 3G/4G et 0 lecture Firestore).
 * - Supporte ETag / HTTP 304 (0 octet telecharge si rien n'a change).
 * - Fonctionne aussi si votre depot GitHub est PRIVE (grace au secret GITHUB_TOKEN cote Cloudflare).
 *
 * Variables/Secrets attendus dans Cloudflare Workers :
 * - GITHUB_REPO   : "proprietaire/nom-du-depot" (ex: "mohamedsissaogo/bibliobf")
 * - GITHUB_BRANCH : "main"
 * - GITHUB_TOKEN  : (obligatoire si depot prive) Fine-grained PAT avec Contents: Read
 */

export async function handleCatalogRequest(request, env) {
  const url = new URL(request.url);
  if (url.pathname !== "/catalog.json" && url.pathname !== "/catalog") {
    return null;
  }

  const repo = (env.GITHUB_REPO || "").trim();
  const branch = (env.GITHUB_BRANCH || "main").trim();
  if (!repo) {
    return new Response(JSON.stringify({ error: "GITHUB_REPO missing" }), {
      status: 500,
      headers: { "Content-Type": "application/json; charset=utf-8" },
    });
  }

  const rawUrl = `https://raw.githubusercontent.com/${repo}/${branch}/catalog.json`;
  const headers = { "User-Agent": "BiblioBF-CatalogRelay/1.0" };
  if (env.GITHUB_TOKEN) {
    headers["Authorization"] = `Bearer ${env.GITHUB_TOKEN}`;
  }

  const ifNoneMatch = request.headers.get("If-None-Match");
  if (ifNoneMatch) {
    headers["If-None-Match"] = ifNoneMatch;
  }

  const upstream = await fetch(rawUrl, {
    headers,
    cf: { cacheTtl: 300, cacheEverything: true },
  });

  if (upstream.status === 304) {
    return new Response(null, { status: 304 });
  }

  if (!upstream.ok) {
    return new Response(
      JSON.stringify({ error: `Upstream catalog HTTP ${upstream.status}` }),
      {
        status: upstream.status,
        headers: { "Content-Type": "application/json; charset=utf-8" },
      }
    );
  }

  const outHeaders = new Headers({
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "public, max-age=180, s-maxage=300",
    "Access-Control-Allow-Origin": "*",
  });
  const etag = upstream.headers.get("ETag");
  if (etag) outHeaders.set("ETag", etag);

  return new Response(upstream.body, { status: 200, headers: outHeaders });
}
