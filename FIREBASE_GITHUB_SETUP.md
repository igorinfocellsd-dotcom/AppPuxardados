# Configuração do Firebase para Build no GitHub Actions — StreamPulse

Todos os arquivos necessários do projeto já estão prontos neste repositório:

- `app/src/main/res/values/firebase_applet_config.xml` (ID do banco Firestore nomeado)
- `firestore.rules`, `firebase.json` e `firebase-blueprint.json` (regras e esquema já implantados)
- `.github/workflows/blank.yml` (workflow **Build StreamPulse APK**, que gera o `StreamPulse-debug-apk`)
- `debug.keystore.base64` (assinatura do APK de debug)
- `app/google-services.json` (presente localmente no AI Studio, mas omitido no envio ou bloqueado por segurança no GitHub)

Por segurança, o arquivo `app/google-services.json` contém a chave do projeto Firebase e **não deve ser colado diretamente no código**. Para que o APK compilado pelo GitHub Actions conecte corretamente ao Firebase, siga os 3 passos abaixo uma única vez:

## 1. Adicionar o Secret `GOOGLE_SERVICES_JSON` no GitHub

1. Copie todo o conteúdo do arquivo **`app/google-services.json`**:
   - Pelo explorador de arquivos do AI Studio (`app/google-services.json`), **ou**
   - Baixando pelo [Firebase Console](https://console.firebase.google.com/) no projeto **`gen-lang-client-0587629768`**, app Android **`com.aistudio.streampulse.kvnrtx`**.
2. No seu repositório do GitHub, acesse:
   **Settings → Secrets and variables → Actions → New repository secret**.
3. Preencha:
   - **Name:** `GOOGLE_SERVICES_JSON`
   - **Secret:** cole o conteúdo completo do `app/google-services.json` (JSON puro ou codificado em Base64 — o workflow aceita ambos).
4. Clique em **Add secret**.

## 2. Ativar login por E-mail e Senha no Firebase

1. Abra o [Firebase Console](https://console.firebase.google.com/) e selecione o projeto **`gen-lang-client-0587629768`**.
2. Vá em **Authentication → Sign-in method**.
3. Ative o provedor **E-mail/senha** (*Email/Password*) e salve.

## 3. Gerar o novo APK no GitHub Actions

1. Envie as alterações para o GitHub (ou acesse a aba **Actions** no repositório).
2. Execute o workflow **Build StreamPulse APK** (**Run workflow** ou novo push em `main`).
3. O passo **Prepare Firebase google-services.json** restaurará automaticamente o arquivo e falhará com aviso claro caso o secret ainda não esteja configurado.
4. Ao finalizar, baixe o artefato **`StreamPulse-debug-apk`** e instale no dispositivo.

## Dados de referência

- **Projeto Firebase:** `gen-lang-client-0587629768`
- **Package Name (applicationId):** `com.aistudio.streampulse.kvnrtx`
- **Banco Firestore nomeado:** `ai-studio-android-streampu-5482c341-2f20-4f70-baa7-042c792372af`
