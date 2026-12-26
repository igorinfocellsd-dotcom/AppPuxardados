package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

object StreamUtils {
    private val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    private val STREAM_URL_REGEX = Regex(
        pattern = """https?://[^\s"'<>\\()]+?\.(?:m3u8|m3u|mpd)(?:\?[^\s"'<>\\()]*)?""",
        option = RegexOption.IGNORE_CASE,
    )

    private val RELATIVE_M3U8_HINT_REGEX = Regex(
        pattern = """["']((?:https?://|/)[^"'<>\\]+?\.m3u8(?:\?[^"'<>\\]*)?)["']""",
        option = RegexOption.IGNORE_CASE,
    )

    fun generateRestreamCode(prefix: String = "RST"): String {
        val suffix = buildString {
            repeat(4) { append(CODE_CHARS[random.nextInt(CODE_CHARS.length)]) }
        }
        return "$prefix-$suffix"
    }

    fun extractHost(url: String): String {
        return runCatching {
            URI(url.trim()).host?.removePrefix("www.").orEmpty()
        }.getOrDefault("")
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else if (trimmed.contains('.') && !trimmed.contains(' ')) {
            "https://$trimmed"
        } else {
            "https://duckduckgo.com/?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    fun isStreamUrl(url: String, mimeType: String? = null): Boolean {
        val lower = url.lowercase().substringBefore('#')
        val pathPart = lower.substringBefore('?')
        val queryPart = if ('?' in lower) lower.substringAfter('?') else ""

        // Skip obvious non-stream static assets
        if (pathPart.endsWith(".css") || pathPart.endsWith(".js") || pathPart.endsWith(".png") ||
            pathPart.endsWith(".jpg") || pathPart.endsWith(".jpeg") || pathPart.endsWith(".webp") ||
            pathPart.endsWith(".svg") || pathPart.endsWith(".gif") || pathPart.endsWith(".woff2") ||
            pathPart.endsWith(".woff") || pathPart.endsWith(".ico")
        ) {
            return false
        }

        if (pathPart.endsWith(".m3u8") ||
            pathPart.endsWith(".m3u") ||
            pathPart.endsWith(".mpd")
        ) {
            return true
        }
        val mime = mimeType?.lowercase().orEmpty()
        if (mime.contains("mpegurl") || mime.contains("dash+xml") ||
            mime.contains("mp2t") || mime.contains("mpegts")
        ) {
            return true
        }
        if (lower.contains(".m3u8?") || lower.contains(".m3u8&") ||
            lower.contains("format=m3u8") || lower.contains("type=m3u8") ||
            lower.contains("output=m3u8") || lower.contains("output=hls") ||
            lower.contains("output=mpegts") || lower.contains("type=m3u_plus")
        ) {
            return true
        }
        // Catch direct live MPEG-TS streams without misclassifying TypeScript assets
        if (pathPart.endsWith(".ts") && (
                pathPart.contains("/live/") ||
                    queryPart.contains("token=") ||
                    queryPart.contains("stream=") ||
                    mime.contains("video/")
                )
        ) {
            return true
        }
        return false
    }

    fun detectStreamFormat(url: String): String {
        val lower = url.lowercase()
        val pathPart = lower.substringBefore('?')
        return when {
            lower.contains(".m3u8") || lower.contains("output=hls") || lower.contains("format=m3u8") -> "M3U8"
            lower.contains(".mpd") -> "DASH"
            pathPart.endsWith(".ts") || lower.contains("output=mpegts") -> "TS"
            lower.contains(".m3u") -> "M3U"
            else -> "HLS"
        }
    }

    fun extractStreamLinksFromText(body: String, basePageUrl: String): List<String> {
        val found = linkedSetOf<String>()
        STREAM_URL_REGEX.findAll(body).forEach { match ->
            val cleaned = cleanExtractedUrl(match.value)
            if (cleaned.startsWith("http")) found.add(cleaned)
        }
        RELATIVE_M3U8_HINT_REGEX.findAll(body).forEach { match ->
            val raw = match.groupValues.getOrNull(1).orEmpty()
            val resolved = resolveUrl(basePageUrl, raw)
            if (resolved.startsWith("http") && isStreamUrl(resolved)) {
                found.add(cleanExtractedUrl(resolved))
            }
        }
        return found.toList()
    }

    private fun cleanExtractedUrl(url: String): String {
        return url
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .trimEnd('.', ',', ';', ')', ']', '"', '\'')
    }

    fun resolveUrl(baseUrl: String, candidate: String): String {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            return trimmed
        }
        return runCatching {
            URI(baseUrl).resolve(trimmed).toString()
        }.getOrDefault(trimmed)
    }

    fun parseM3uPlaylistText(
        rawText: String,
        baseUrl: String = "",
    ): List<RestreamChannel> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<RestreamChannel>()
        var pendingName = ""
        var pendingCategory = "Geral"

        val groupRegex = Regex("""group-title="([^"]+)"""", RegexOption.IGNORE_CASE)

        for (line in lines) {
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingName = line.substringAfterLast(',', "").trim()
                    val groupMatch = groupRegex.find(line)
                    pendingCategory = groupMatch?.groupValues?.getOrNull(1)
                        ?.trim()
                        ?.ifEmpty { "Geral" } ?: "Geral"
                }

                line.startsWith("#") -> Unit

                line.startsWith("http://", true) ||
                    line.startsWith("https://", true) ||
                    (baseUrl.isNotEmpty() && (line.contains(".m3u8", true) || line.contains(".ts", true))) -> {
                    val resolvedUrl = resolveUrl(baseUrl, line)
                    if (resolvedUrl.startsWith("http")) {
                        val host = extractHost(resolvedUrl)
                        val title = pendingName.ifEmpty {
                            resolvedUrl.substringAfterLast('/').substringBefore('?')
                                .ifEmpty { host.ifEmpty { "Canal HLS" } }
                        }
                        result.add(
                            RestreamChannel(
                                name = title.take(80),
                                code = generateRestreamCode(),
                                streamUrl = resolvedUrl,
                                category = pendingCategory.take(32),
                                sourceHost = host,
                                status = StreamStatus.UNKNOWN.name,
                            )
                        )
                        pendingName = ""
                        pendingCategory = "Geral"
                    }
                }
            }
        }
        return result
    }

    fun buildM3uExport(channels: List<RestreamChannel>): String {
        return buildString {
            appendLine("#EXTM3U")
            channels.forEach { ch ->
                val safeGroup = ch.category.replace("\"", "'")
                val safeCode = ch.code.replace("\"", "'")
                val safeTvgId = ch.tvgId.ifEmpty { ch.code }.replace("\"", "'")
                val safeName = ch.name.replace(",", " ").replace("\"", "'")
                val logoAttr = if (ch.logoUrl.isNotEmpty()) """ tvg-logo="${ch.logoUrl.replace("\"", "")}"""" else ""
                val countryAttr = if (ch.country.isNotEmpty()) """ tvg-country="${ch.country}"""" else ""
                appendLine("""#EXTINF:-1 tvg-id="$safeTvgId" tvg-name="$safeName"$logoAttr$countryAttr group-title="$safeGroup",$safeName [$safeCode]""")
                appendLine(ch.streamUrl)
            }
        }.trimEnd()
    }

    fun buildM3uExportWithBase(channels: List<RestreamChannel>, baseUrl: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        return buildString {
            appendLine("#EXTM3U")
            channels.forEach { ch ->
                val safeGroup = ch.category.replace("\"", "'")
                val safeCode = ch.code.replace("\"", "'")
                val safeTvgId = ch.tvgId.ifEmpty { ch.code }.replace("\"", "'")
                val safeName = ch.name.replace(",", " ").replace("\"", "'")
                val logoAttr = if (ch.logoUrl.isNotEmpty()) """ tvg-logo="${ch.logoUrl.replace("\"", "")}"""" else ""
                val countryAttr = if (ch.country.isNotEmpty()) """ tvg-country="${ch.country}"""" else ""
                appendLine("""#EXTINF:-1 tvg-id="$safeTvgId" tvg-name="$safeName"$logoAttr$countryAttr group-title="$safeGroup",$safeName [$safeCode]""")
                appendLine("$cleanBase/r/${ch.code.uppercase()}")
            }
        }.trimEnd()
    }

    fun buildJsonExport(channels: List<RestreamChannel>): String {
        return buildString {
            appendLine("{")
            appendLine("""  "generator": "StreamPulse",""")
            appendLine("""  "count": ${channels.size},""")
            appendLine("""  "channels": [""")
            channels.forEachIndexed { idx, ch ->
                val comma = if (idx < channels.lastIndex) "," else ""
                appendLine(
                    """    {"code":"${escapeJson(ch.code)}","tvgId":"${escapeJson(ch.tvgId)}","name":"${escapeJson(ch.name)}","category":"${escapeJson(ch.category)}","country":"${escapeJson(ch.country)}","logo":"${escapeJson(ch.logoUrl)}","url":"${escapeJson(ch.streamUrl)}","status":"${ch.status}"}$comma"""
                )
            }
            appendLine("  ]")
            append("}")
        }
    }

    fun escapeJsonValue(value: String): String = escapeJson(value)

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    fun formatBandwidth(bps: Long): String {
        return when {
            bps >= 1_000_000 -> String.format("%.2f Mbps", bps / 1_000_000.0)
            bps >= 1_000 -> "${bps / 1_000} kbps"
            bps > 0 -> "$bps bps"
            else -> "—"
        }
    }

    fun formatDuration(seconds: Double): String {
        val total = seconds.toLong().coerceAtLeast(0L)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
        else String.format("%02d:%02d", m, s)
    }
}

class HlsInspectorService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val defaultUserAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36 StreamPulse/1.0"

    suspend fun inspectManifest(rawUrl: String): HlsManifestReport = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return@withContext HlsManifestReport(
                sourceUrl = url,
                httpCode = 0,
                latencyMs = 0L,
                contentType = "",
                isValidHls = false,
                isMasterPlaylist = false,
                isLive = false,
                isEncrypted = false,
                errorMessage = "Informe uma URL HTTP ou HTTPS válida.",
            )
        }

        val startNs = System.nanoTime()
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", defaultUserAgent)
                .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegURL, text/plain, */*")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
                val code = response.code
                val contentType = response.header("Content-Type").orEmpty()
                val rawBody = response.body?.string().orEmpty()
                val truncatedBody = if (rawBody.length > 60_000) rawBody.take(60_000) else rawBody

                if (!response.isSuccessful) {
                    return@withContext HlsManifestReport(
                        sourceUrl = url,
                        httpCode = code,
                        latencyMs = latencyMs,
                        contentType = contentType,
                        isValidHls = false,
                        isMasterPlaylist = false,
                        isLive = false,
                        isEncrypted = false,
                        rawManifest = truncatedBody,
                        errorMessage = "Servidor respondeu com HTTP $code.",
                    )
                }

                parseManifestBody(
                    sourceUrl = response.request.url.toString(),
                    httpCode = code,
                    latencyMs = latencyMs,
                    contentType = contentType,
                    body = truncatedBody,
                )
            }
        }.getOrElse { error ->
            val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
            HlsManifestReport(
                sourceUrl = url,
                httpCode = 0,
                latencyMs = latencyMs,
                contentType = "",
                isValidHls = false,
                isMasterPlaylist = false,
                isLive = false,
                isEncrypted = false,
                errorMessage = error.localizedMessage ?: "Falha de conexão ao acessar o stream.",
            )
        }
    }

    suspend fun scanPageForStreams(pageUrl: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val normalized = StreamUtils.normalizeUrl(pageUrl)
        if (!normalized.startsWith("http", true)) {
            return@withContext Result.failure(IllegalArgumentException("URL inválida."))
        }

        runCatching {
            val request = Request.Builder()
                .url(normalized)
                .header("User-Agent", defaultUserAgent)
                .header("Accept", "text/html,application/xhtml+xml,text/plain,application/json,*/*")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                val contentType = response.header("Content-Type").orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Página retornou HTTP ${response.code}")
                }
                if (StreamUtils.isStreamUrl(finalUrl, contentType)) {
                    return@use listOf(finalUrl)
                }
                val body = response.body?.string().orEmpty().take(500_000)
                if (body.trimStart().startsWith("#EXTM3U")) {
                    return@use listOf(finalUrl)
                }
                StreamUtils.extractStreamLinksFromText(body, finalUrl)
            }
        }
    }

    suspend fun fetchRawText(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url.trim())
                .header("User-Agent", defaultUserAgent)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Erro HTTP ${response.code}")
                }
                response.body?.string().orEmpty()
            }
        }
    }

    private fun parseManifestBody(
        sourceUrl: String,
        httpCode: Int,
        latencyMs: Long,
        contentType: String,
        body: String,
    ): HlsManifestReport {
        val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val isValidHls = lines.firstOrNull()?.startsWith("#EXTM3U") == true ||
            lines.any { it.startsWith("#EXT-X-STREAM-INF") || it.startsWith("#EXTINF") }

        var isMaster = false
        var hasEndList = false
        var isEncrypted = false
        var encryptionMethod = ""
        var hlsVersion = ""
        var targetDuration = ""
        var segmentCount = 0
        var totalDuration = 0.0

        val variants = mutableListOf<HlsVariant>()
        val mediaTracks = mutableListOf<HlsMediaTrack>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.startsWith("#EXT-X-VERSION:") -> {
                    hlsVersion = line.substringAfter(':').trim()
                }

                line.startsWith("#EXT-X-TARGETDURATION:") -> {
                    targetDuration = line.substringAfter(':').trim()
                }

                line.startsWith("#EXT-X-ENDLIST") -> {
                    hasEndList = true
                }

                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"].orEmpty()
                    if (method.isNotEmpty() && !method.equals("NONE", ignoreCase = true)) {
                        isEncrypted = true
                        encryptionMethod = method
                    }
                }

                line.startsWith("#EXT-X-MEDIA:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val type = attrs["TYPE"].orEmpty()
                    val name = attrs["NAME"].orEmpty().ifEmpty { type }
                    val lang = attrs["LANGUAGE"].orEmpty()
                    val uri = attrs["URI"]?.let { StreamUtils.resolveUrl(sourceUrl, it) }.orEmpty()
                    val isDefault = attrs["DEFAULT"].equals("YES", true)
                    mediaTracks.add(HlsMediaTrack(type, name, lang, uri, isDefault))
                }

                line.startsWith("#EXT-X-STREAM-INF:") -> {
                    isMaster = true
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val nextUrl = lines.getOrNull(i + 1)
                        ?.takeIf { !it.startsWith('#') }
                        ?.let { StreamUtils.resolveUrl(sourceUrl, it) }
                        .orEmpty()
                    val resolution = attrs["RESOLUTION"].orEmpty()
                    val bandwidth = (attrs["AVERAGE-BANDWIDTH"] ?: attrs["BANDWIDTH"])
                        ?.toLongOrNull() ?: 0L
                    val fps = attrs["FRAME-RATE"].orEmpty()
                    val codecs = attrs["CODECS"].orEmpty()
                    val label = buildString {
                        if (resolution.isNotEmpty()) append(resolution)
                        else if (bandwidth > 0) append(StreamUtils.formatBandwidth(bandwidth))
                        else append("Variante")
                        if (fps.isNotEmpty()) append(" • ${fps.substringBefore('.')}fps")
                    }
                    if (nextUrl.isNotEmpty()) {
                        variants.add(HlsVariant(nextUrl, resolution, bandwidth, fps, codecs, label))
                        i++
                    }
                }

                line.startsWith("#EXTINF:") -> {
                    segmentCount++
                    val durationStr = line.substringAfter(':').substringBefore(',').trim()
                    totalDuration += durationStr.toDoubleOrNull() ?: 0.0
                }
            }
            i++
        }

        val sortedVariants = variants.sortedByDescending { it.bandwidthBps }
        val isLive = isValidHls && !isMaster && !hasEndList && segmentCount > 0

        return HlsManifestReport(
            sourceUrl = sourceUrl,
            httpCode = httpCode,
            latencyMs = latencyMs,
            contentType = contentType,
            isValidHls = isValidHls,
            isMasterPlaylist = isMaster,
            isLive = isLive,
            isEncrypted = isEncrypted,
            encryptionMethod = encryptionMethod,
            hlsVersion = hlsVersion,
            targetDurationSec = targetDuration,
            segmentCount = segmentCount,
            totalDurationSec = totalDuration,
            variants = sortedVariants,
            mediaTracks = mediaTracks,
            rawManifest = body,
            errorMessage = if (!isValidHls) "O conteúdo retornado não parece ser um manifesto #EXTM3U válido." else null,
        )
    }

    private fun parseAttributes(input: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val regex = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")
        regex.findAll(input).forEach { match ->
            val key = match.groupValues[1].uppercase()
            val value = match.groupValues[2].trim().removeSurrounding("\"")
            map[key] = value
        }
        return map
    }
}
