# Robô 24h na Nuvem (GitHub Actions + Gist)

Este robô roda **24 horas por dia nos servidores do GitHub** (mesmo com seu celular desligado, sem bateria ou sem internet), testa todas as listas configuradas, mantém **apenas canais online** e atualiza automaticamente o seu link **HTTPS permanente** do GitHub Gist.

---

## 1. Cadastre os Secrets no seu repositório do GitHub

No GitHub, abra seu repositório → **Settings** (Configurações) → **Secrets and variables** → **Actions** → **New repository secret**.

Adicione estes secrets:

| Nome do Secret | O que colocar |
| --- | --- |
| `GIST_TOKEN` | Seu token pessoal do GitHub (`ghp_...`) com permissão **`gist`** |
| `GIST_ID` | O código do seu Gist (a sequência entre seu usuário e `/raw/` na URL do Gist) |
| `GIST_FILENAME` | O nome do arquivo `.m3u8` no Gist (ex.: `SRC-LFDM.m3u8`) |
| `PLAYLIST_URLS` | Suas URLs de lista M3U / M3U_Plus (uma por linha ou separadas por vírgula) |
| `PUBLIC_M3U_URLS` *(opcional)* | URLs públicas abertas extras (uma por linha) para somar ao catálogo |

> **Segurança:** nunca cole suas URLs com usuário/senha ou seu token dentro do código. Os GitHub Secrets ficam criptografados e não aparecem nos logs.

---

## 2. Teste na hora (sem esperar 30 minutos)

1. No repositório do GitHub, abra a aba **Actions**.
2. No menu esquerdo, clique em **StreamPulse 24h Online Sync**.
3. Clique em **Run workflow** → **Run workflow**.
4. Ao terminar com ícone verde, sua URL permanente `https://gist.githubusercontent.com/.../raw/...m3u8` já estará atualizada só com canais online.

---

## 3. Como funciona o agendamento 24h

- O robô executa automaticamente **a cada 30 minutos** (`*/30 * * * *`).
- Ignora páginas HTML de erro, links fora do ar e streams HLS criptografados.
- **Proteção contra queda temporária:** se uma rodada retornar 0 canais online (por instabilidade momentânea), ele **não apaga** a lista anterior do Gist.
- Todos os players externos (VLC, TiviMate, IPTV Smarters, Kodi, Smart TV) continuam usando **exatamente o mesmo link**.
