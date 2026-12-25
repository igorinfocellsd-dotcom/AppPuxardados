# Acesso Externo às Fontes `.m3u8` (4G / 5G / Qualquer Rede) — StreamPulse

O StreamPulse oferece **3 formas reais** de usar suas fontes em apps externos (VLC, TiviMate, IPTV Smarters, Kodi, Smart TV, TV Box):

1. **Na mesma rede Wi-Fi / mesmo aparelho:** botão **Gerar e Ativar Link M3U8** dentro da fonte (`http://127.0.0.1:8787/...` ou `http://<IP_WIFI>:8787/...`).
2. **Em qualquer rede (4G/5G/Internet) via GitHub Gist (mais rápido e gratuito):**
   - Crie um *Personal Access Token (classic)* no GitHub com permissão apenas **`gist`**.
   - No app, abra sua fonte na nuvem → cartão **Publicar Link Externo (HTTPS)** → aba **GitHub Gist (HTTPS)**.
   - Cole seu token (ele fica salvo apenas localmente no aparelho, nunca no código) e toque em **Publicar Link Externo**.
   - O app gera um link secreto **HTTPS permanente** (`https://gist.githubusercontent.com/.../raw/<CODIGO>.m3u8`) que funciona mesmo com o celular desligado e é atualizado automaticamente quando a Captura 24h adiciona novos canais.
3. **Em qualquer rede via Cloudflare Worker próprio (24/7):**
   - Crie um Worker gratuito no Cloudflare usando o código pronto em `cloudflare-worker/worker.js`.
   - Crie um KV Namespace chamado **`PLAYLISTS`** e vincule ao Worker com esse mesmo nome.
   - Adicione uma variável secreta (Secret) chamada **`UPLOAD_TOKEN`**.
   - No app, abra sua fonte → aba **Cloudflare / Servidor** → informe `https://<seu-worker>.workers.dev/upload/` e o mesmo token `UPLOAD_TOKEN` → toque em **Publicar Link Externo**.

**Nota de segurança:** nunca compartilhe seus tokens pessoais nem URLs privadas com usuário/senha de listas `m3u_plus`.
