package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class ExternalPublishMode(val label: String) {
    GITHUB_GIST("GitHub Gist (HTTPS)"),
    CUSTOM_ENDPOINT("Cloudflare / Servidor"),
}

data class ExternalPublishConfig(
    val mode: ExternalPublishMode = ExternalPublishMode.GITHUB_GIST,
    val githubToken: String = "",
    val customEndpointUrl: String = "",
    val customBearerToken: String = "",
    val publishedUrl: String = "",
    val gistId: String = "",
    val lastPublishedAt: Long = 0L,
)

object ExternalPlaylistPublisher {
    private const val PREFS_NAME = "streampulse_external_publish"
    private const val KEY_MODE = "mode"
    private const val KEY_GITHUB_TOKEN = "github_token"
    private const val KEY_CUSTOM_URL = "custom_url"
    private const val KEY_CUSTOM_TOKEN = "custom_token"
    private const val KEY_PUBLISHED_URL_PREFIX = "pub_url_"
    private const val KEY_GIST_ID_PREFIX = "gist_id_"
    private const val KEY_PUBLISHED_AT_PREFIX = "pub_at_"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val m3uMediaType = "application/vnd.apple.mpegurl; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    fun loadConfig(context: Context, sourceId: String): ExternalPublishConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = runCatching {
            ExternalPublishMode.valueOf(prefs.getString(KEY_MODE, ExternalPublishMode.GITHUB_GIST.name).orEmpty())
        }.getOrDefault(ExternalPublishMode.GITHUB_GIST)
        return ExternalPublishConfig(
            mode = mode,
            githubToken = prefs.getString(KEY_GITHUB_TOKEN, "").orEmpty(),
            customEndpointUrl = prefs.getString(KEY_CUSTOM_URL, "").orEmpty(),
            customBearerToken = prefs.getString(KEY_CUSTOM_TOKEN, "").orEmpty(),
            publishedUrl = prefs.getString("$KEY_PUBLISHED_URL_PREFIX$sourceId", "").orEmpty(),
            gistId = prefs.getString("$KEY_GIST_ID_PREFIX$sourceId", "").orEmpty(),
            lastPublishedAt = prefs.getLong("$KEY_PUBLISHED_AT_PREFIX$sourceId", 0L),
        )
    }

    fun saveCredentials(
        context: Context,
        mode: ExternalPublishMode,
        githubToken: String,
        customEndpointUrl: String,
        customBearerToken: String,
    ) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .putString(KEY_GITHUB_TOKEN, githubToken.trim())
            .putString(KEY_CUSTOM_URL, customEndpointUrl.trim())
            .putString(KEY_CUSTOM_TOKEN, customBearerToken.trim())
            .apply()
    }

    private fun savePublishedResult(
        context: Context,
        sourceId: String,
        url: String,
        gistId: String,
    ) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("$KEY_PUBLISHED_URL_PREFIX$sourceId", url)
            .putString("$KEY_GIST_ID_PREFIX$sourceId", gistId)
            .putLong("$KEY_PUBLISHED_AT_PREFIX$sourceId", System.currentTimeMillis())
            .apply()
    }

    fun clearPublishedLink(context: Context, sourceId: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove("$KEY_PUBLISHED_URL_PREFIX$sourceId")
            .remove("$KEY_GIST_ID_PREFIX$sourceId")
            .remove("$KEY_PUBLISHED_AT_PREFIX$sourceId")
            .apply()
    }

    fun isAutoSyncReady(context: Context, sourceId: String): Boolean {
        val cfg = loadConfig(context, sourceId)
        return when (cfg.mode) {
            ExternalPublishMode.GITHUB_GIST -> cfg.githubToken.isNotBlank() && cfg.publishedUrl.isNotBlank()
            ExternalPublishMode.CUSTOM_ENDPOINT -> cfg.customEndpointUrl.startsWith("https://", true) && cfg.publishedUrl.isNotBlank()
        }
    }

    suspend fun publishIfConfigured(
        context: Context,
        source: CloudSource,
        channels: List<CloudSourceChannel>,
    ): Result<String>? {
        if (!isAutoSyncReady(context, source.id)) return null
        val cfg = loadConfig(context, source.id)
        return publish(context, source, channels, cfg)
    }

    suspend fun publish(
        context: Context,
        source: CloudSource,
        channels: List<CloudSourceChannel>,
        config: ExternalPublishConfig,
    ): Result<String> {
        val openCount = channels.count { it.hasStream && it.streamUrl.isNotBlank() }
        if (openCount == 0) {
            return Result.failure(IllegalArgumentException("Adicione ao menos 1 canal aberto antes de publicar."))
        }
        val fileName = M3u8LinkExporter.getPlaylistFileName(source)
        val m3uContent = CloudSourceUtils.buildSourceM3uExport(source, channels)
        return publishRaw(
            context = context,
            sourceId = source.id,
            sourceCode = source.code,
            sourceName = source.name,
            fileName = fileName,
            m3uContent = m3uContent,
            itemCount = openCount,
            config = config,
        )
    }

    suspend fun publishRaw(
        context: Context,
        sourceId: String,
        sourceCode: String,
        sourceName: String,
        fileName: String,
        m3uContent: String,
        itemCount: Int,
        config: ExternalPublishConfig,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (itemCount <= 0 || m3uContent.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Nenhum link disponível para publicar."))
        }

        saveCredentials(
            context = context,
            mode = config.mode,
            githubToken = config.githubToken,
            customEndpointUrl = config.customEndpointUrl,
            customBearerToken = config.customBearerToken,
        )

        val safeFileName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "streampulse.m3u8" }
            .let { if (it.endsWith(".m3u8", true) || it.endsWith(".m3u", true)) it else "$it.m3u8" }

        when (config.mode) {
            ExternalPublishMode.GITHUB_GIST -> publishToGitHubGist(
                context = context,
                sourceId = sourceId,
                sourceCode = sourceCode,
                sourceName = sourceName,
                fileName = safeFileName,
                m3uContent = m3uContent,
                token = config.githubToken.trim(),
                existingGistId = config.gistId.trim(),
            )
            ExternalPublishMode.CUSTOM_ENDPOINT -> publishToCustomEndpoint(
                context = context,
                sourceId = sourceId,
                sourceCode = sourceCode,
                fileName = safeFileName,
                m3uContent = m3uContent,
                endpointUrl = config.customEndpointUrl.trim(),
                bearerToken = config.customBearerToken.trim(),
            )
        }
    }

    private fun sanitizeToken(raw: String): String =
        raw.trim()
            .removePrefix("Bearer ")
            .removePrefix("bearer ")
            .removePrefix("token ")
            .removePrefix("Token ")
            .trim()
            .trim('"', '\'')
            .replace(Regex("\\s+"), "")

    private fun publishToGitHubGist(
        context: Context,
        sourceId: String,
        sourceCode: String,
        sourceName: String,
        fileName: String,
        m3uContent: String,
        token: String,
        existingGistId: String,
    ): Result<String> = runCatching {
        val cleanToken = sanitizeToken(token)
        require(cleanToken.isNotBlank()) { "Informe seu token pessoal do GitHub (permissão gist)." }

        val filesJson = JSONObject().apply {
            put(fileName, JSONObject().put("content", m3uContent))
        }
        val payload = JSONObject().apply {
            put("description", "StreamPulse Playlist — $sourceName ($sourceCode)")
            put("public", false)
            put("files", filesJson)
        }

        val cleanGistId = existingGistId.trim()
        val isUpdate = cleanGistId.isNotBlank()
        val url = if (isUpdate) "https://api.github.com/gists/$cleanGistId" else "https://api.github.com/gists"
        val body = payload.toString().toRequestBody(jsonMediaType)

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer $cleanToken")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "StreamPulse-Android/1.0")

        val request = if (isUpdate) reqBuilder.patch(body).build() else reqBuilder.post(body).build()

        client.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                if (isUpdate && response.code == 404) {
                    // Existing gist deleted on GitHub; clear saved link/id and recreate cleanly
                    clearPublishedLink(context, sourceId)
                    return@runCatching publishToGitHubGist(
                        context = context,
                        sourceId = sourceId,
                        sourceCode = sourceCode,
                        sourceName = sourceName,
                        fileName = fileName,
                        m3uContent = m3uContent,
                        token = cleanToken,
                        existingGistId = "",
                    ).getOrThrow()
                }
                val scopes = response.header("X-OAuth-Scopes").orEmpty().lowercase()
                val message = runCatching { JSONObject(responseText).optString("message") }.getOrDefault("")
                val friendlyError = when (response.code) {
                    401 -> "GitHub HTTP 401: token inválido ou expirado. Gere um novo Token (classic) com 'gist'."
                    403 -> "GitHub HTTP 403: sem permissão para criar Gist. Confirme o escopo 'gist' (Leitura e Escrita)."
                    404 -> {
                        if (cleanToken.startsWith("github_pat_")) {
                            "GitHub HTTP 404: tokens Fine-grained costumam falhar em Gist. Gere um Token (classic) começando com 'ghp_' e marque 'gist'."
                        } else if (scopes.isNotBlank() && "gist" !in scopes) {
                            "GitHub HTTP 404: seu token não tem a permissão 'gist' (escopos atuais: $scopes). Gere outro marcando 'gist'."
                        } else {
                            "GitHub HTTP 404: recurso não encontrado ou token sem escopo 'gist'. Verifique se o token 'ghp_' tem a caixinha 'gist' marcada."
                        }
                    }
                    else -> "GitHub HTTP ${response.code}${if (message.isNotBlank()) ": $message" else ""}"
                }
                error(friendlyError)
            }

            val json = JSONObject(responseText)
            val gistId = json.optString("id", cleanGistId)
            val ownerLogin = json.optJSONObject("owner")?.optString("login").orEmpty()
            val rawUrlFromApi = json.optJSONObject("files")
                ?.optJSONObject(fileName)
                ?.optString("raw_url")
                .orEmpty()

            // Prefer permanent raw URL without commit SHA so updates stay on the same link!
            val permanentRawUrl = if (ownerLogin.isNotBlank() && gistId.isNotBlank()) {
                "https://gist.githubusercontent.com/$ownerLogin/$gistId/raw/$fileName"
            } else {
                rawUrlFromApi
            }
            require(permanentRawUrl.startsWith("https://")) { "Não foi possível obter a URL raw do Gist." }
            savePublishedResult(context, sourceId, permanentRawUrl, gistId)
            permanentRawUrl
        }
    }

    private fun publishToCustomEndpoint(
        context: Context,
        sourceId: String,
        sourceCode: String,
        fileName: String,
        m3uContent: String,
        endpointUrl: String,
        bearerToken: String,
    ): Result<String> = runCatching {
        require(endpointUrl.startsWith("https://", ignoreCase = true)) {
            "Use uma URL HTTPS válida (ex.: https://seu-worker.workers.dev/upload/${fileName})."
        }

        val targetUrl = if (endpointUrl.endsWith("/")) {
            "$endpointUrl$fileName"
        } else {
            endpointUrl
        }

        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("Content-Type", "application/vnd.apple.mpegurl; charset=utf-8")
            .header("X-Playlist-Filename", fileName)
            .header("X-Source-Code", sourceCode)
            .put(m3uContent.toRequestBody(m3uMediaType))

        if (bearerToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $bearerToken")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty().trim()
            if (!response.isSuccessful) {
                error("Servidor externo HTTP ${response.code}.")
            }

            val returnedUrl = when {
                responseText.startsWith("{") -> runCatching {
                    JSONObject(responseText).optString("url", "")
                }.getOrDefault("")
                responseText.startsWith("https://") -> responseText.lineSequence().first().trim()
                else -> targetUrl
            }.ifBlank { targetUrl }

            savePublishedResult(context, sourceId, returnedUrl, "")
            returnedUrl
        }
    }
}
