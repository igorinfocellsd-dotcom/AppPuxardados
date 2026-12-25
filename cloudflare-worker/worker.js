// Cloudflare Worker pronto para hospedar playlists .m3u8 externas do StreamPulse (HTTPS 24/7)
// Configure no Cloudflare:
// 1. Crie um KV Namespace chamado PLAYLISTS
// 2. Defina uma variável secreta (Secret) chamada UPLOAD_TOKEN
// 3. No app StreamPulse -> Fonte -> Publicar Link Externo -> Cloudflare / Servidor:
//    - URL: https://seu-worker.seu-subdominio.workers.dev/upload/
//    - Token: o mesmo valor de UPLOAD_TOKEN

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;

    if (request.method === "OPTIONS") {
      return new Response(null, {
        headers: {
          "Access-Control-Allow-Origin": "*",
          "Access-Control-Allow-Methods": "GET, PUT, OPTIONS",
          "Access-Control-Allow-Headers": "Content-Type, Authorization, X-Playlist-Filename, X-Source-Code",
        },
      });
    }

    // Upload autenticado pelo app StreamPulse: PUT /upload/<CODIGO>.m3u8
    if (request.method === "PUT" && path.startsWith("/upload/")) {
      const auth = request.headers.get("Authorization") || "";
      const expected = `Bearer ${env.UPLOAD_TOKEN}`;
      if (!env.UPLOAD_TOKEN || auth !== expected) {
        return new Response("Unauthorized", { status: 401 });
      }

      const fileName = path.replace("/upload/", "").replace(/[^A-Za-z0-9_.-]/g, "");
      if (!fileName || !fileName.endsWith(".m3u8")) {
        return new Response("Invalid filename", { status: 400 });
      }

      const body = await request.text();
      if (!body.startsWith("#EXTM3U")) {
        return new Response("Invalid M3U8 payload", { status: 400 });
      }

      await env.PLAYLISTS.put(fileName, body);
      const publicUrl = `${url.origin}/playlist/${fileName}`;
      return new Response(JSON.stringify({ ok: true, url: publicUrl }), {
        headers: { "Content-Type": "application/json; charset=utf-8" },
      });
    }

    // Leitura pública por players externos (VLC, TiviMate, IPTV Smarters, Kodi): GET /playlist/<CODIGO>.m3u8
    if ((request.method === "GET" || request.method === "HEAD") && path.startsWith("/playlist/")) {
      const fileName = path.replace("/playlist/", "").replace(/[^A-Za-z0-9_.-]/g, "");
      const content = await env.PLAYLISTS.get(fileName);
      if (!content) {
        return new Response("Playlist not found", { status: 404 });
      }

      return new Response(request.method === "HEAD" ? null : content, {
        headers: {
          "Content-Type": "application/vnd.apple.mpegurl; charset=utf-8",
          "Content-Disposition": `inline; filename="${fileName}"`,
          "Access-Control-Allow-Origin": "*",
          "Cache-Control": "no-cache, no-store, must-revalidate",
        },
      });
    }

    return new Response("StreamPulse External Playlist Worker OK", { status: 200 });
  },
};
