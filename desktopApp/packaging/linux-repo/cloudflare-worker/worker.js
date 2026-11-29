/**
 * Stateless Cloudflare Worker proxy + 302 redirector for BitChord Desktop APT & DNF repos.
 *
 * - Requests under /pool/<tag>/<asset> receive an HTTP 302 redirect directly to GitHub Releases
 *   so >300 MB .deb / .rpm files never touch GitHub Pages' 100 MB git object limit.
 * - All metadata requests (KEY.gpg, dists/*, rpm/*, *.repo, index.html) proxy cleanly from
 *   GitHub Pages (https://efzynx.github.io/BitChord-linux-repo).
 */
export default {
  async fetch(request) {
    const url = new URL(request.url);
    const poolMatch = url.pathname.match(/^\/pool\/([^/]+)\/([^/]+)$/);
    if (poolMatch) {
      const tag = encodeURIComponent(decodeURIComponent(poolMatch[1]));
      const asset = encodeURIComponent(decodeURIComponent(poolMatch[2]));
      const target = `https://github.com/efzynx/BitChord-Desktop/releases/download/${tag}/${asset}`;
      return Response.redirect(target, 302);
    }

    const pagesBase = "https://efzynx.github.io/BitChord-linux-repo";
    const upstreamPath = url.pathname === "/" ? "/index.html" : url.pathname;
    const upstreamUrl = `${pagesBase}${upstreamPath}${url.search}`;

    const upstream = await fetch(upstreamUrl, {
      method: request.method,
      headers: {
        "User-Agent": "BitChord-Linux-Repo-Proxy/1.0",
      },
      redirect: "follow",
    });

    const headers = new Headers(upstream.headers);
    if (upstreamPath.endsWith(".gpg") || upstreamPath.endsWith(".repo")) {
      headers.set("Cache-Control", "public, max-age=3600");
    } else if (upstreamPath.includes("/InRelease") || upstreamPath.includes("/Release") || upstreamPath.includes("repomd.xml")) {
      headers.set("Cache-Control", "public, max-age=120");
    }

    return new Response(upstream.body, {
      status: upstream.status,
      statusText: upstream.statusText,
      headers,
    });
  },
};
