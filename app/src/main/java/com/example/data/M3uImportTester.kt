package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class ParsedM3uEntry(
    val id: String,
    val name: String,
    val originalUrl: String,
    val category: String,
    val tvgId: String = "",
    val logoUrl: String = "",
    val country: String = "",
    val qualityHint: String = "",
    val isLiveChannel: Boolean = true,
)

data class TestedM3uChannel(
    val entry: ParsedM3uEntry,
    val finalUrl: String,
    val host: String,
    val resolvedIp: String,
    val allIps: List<String>,
    val wasRedirected: Boolean,
    val httpCode: Int,
    val latencyMs: Long,
    val isOnline: Boolean,
    val isEncrypted: Boolean,
    val quality: String,
    val error: String? = null,
) {
    fun toScannedStreamItem(): ScannedStreamItem {
        val urlToUse = finalUrl.ifBlank { entry.originalUrl }
        val networkLabel = buildString {
            if (resolvedIp.isNotBlank()) append("IP $resolvedIp")
            if (host.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(host)
            }
        }
        return ScannedStreamItem(
            url = urlToUse,
            name = entry.name,
            category = ChannelCategoryCatalog.normalize(entry.category),
            sourceLabel = "Importação M3U_Plus",
            sourcePageUrl = M3uImportTester.maskCredentials(entry.originalUrl),
            format = StreamUtils.detectStreamFormat(urlToUse),
            httpCode = httpCode,
            latencyMs = latencyMs,
            isOnline = isOnline,
            isEncrypted = isEncrypted,
            channelId = entry.tvgId,
            country = entry.country,
            network = networkLabel.take(120),
            logoUrl = entry.logoUrl,
            quality = quality.ifBlank { entry.qualityHint },
            hasPublicStream = urlToUse.startsWith("http://", true) || urlToUse.startsWith("https://", true),
        )
    }
}

object M3uImportTester {
    private const val MAX_PLAYLIST_BYTES = 16_000_000
    private val groupRegex = Regex("""group-title="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val logoRegex = Regex("""tvg-logo="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val tvgIdRegex = Regex("""tvg-id="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val countryRegex = Regex("""tvg-country="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val sensitiveQueryRegex = Regex("""([?&](?:username|password|user|pass|token|auth)=)[^&]+""", RegexOption.IGNORE_CASE)

    private val dnsCache = ConcurrentHashMap<String, List<String>>()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36 StreamPulse/1.0"

    fun maskCredentials(rawUrl: String): String =
        sensitiveQueryRegex.replace(rawUrl) { "${it.groupValues[1]}•••" }

    suspend fun fetchPlaylistFromUrl(rawUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
            return@withContext Result.failure(IllegalArgumentException("Informe uma URL HTTP ou HTTPS válida."))
        }

        runCatching {
            val request = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", userAgent)
                .header("Accept", "application/vnd.apple.mpegurl,audio/x-mpegurl,text/plain,*/*")
                .get()
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Servidor respondeu HTTP ${response.code}.")
                }
                val body = response.body ?: error("Resposta vazia do servidor.")
                val bytes = body.byteStream().use { stream ->
                    val chunk = ByteArray(16 * 1024)
                    val out = java.io.ByteArrayOutputStream()
                    while (out.size() < MAX_PLAYLIST_BYTES) {
                        val remaining = MAX_PLAYLIST_BYTES - out.size()
                        val read = stream.read(chunk, 0, minOf(chunk.size, remaining))
                        if (read <= 0) break
                        out.write(chunk, 0, read)
                    }
                    out.toByteArray()
                }
                val text = bytes.toString(Charsets.UTF_8)
                if (text.isBlank()) error("A lista retornada está vazia.")
                text
            }
        }.recoverCatching { err ->
            val safeMsg = err.localizedMessage
                ?.let { sensitiveQueryRegex.replace(it) { m -> "${m.groupValues[1]}•••" } }
                ?.take(140)
                ?: "Falha ao baixar a lista."
            throw IllegalStateException(safeMsg)
        }
    }

    fun parsePastedList(
        rawText: String,
        onlyLiveChannels: Boolean = false,
        maxEntries: Int = 200,
    ): List<ParsedM3uEntry> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<ParsedM3uEntry>()
        val seenUrls = linkedSetOf<String>()
        val safeMax = maxEntries.coerceIn(1, 500)

        var pendingName = ""
        var pendingCategory = "Geral"
        var pendingTvgId = ""
        var pendingLogo = ""
        var pendingCountry = ""

        for (line in lines) {
            if (result.size >= safeMax) break
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingName = line.substringAfterLast(',', "").trim()
                    pendingCategory = groupRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "Geral" }
                    pendingTvgId = tvgIdRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    pendingLogo = logoRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        .takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                        .orEmpty()
                    pendingCountry = countryRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty().uppercase().take(16)
                }

                line.startsWith("#") -> Unit

                line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true) -> {
                    val cleanUrl = line.trim().take(1200)
                    val isLive = isLikelyLiveChannel(cleanUrl, pendingCategory)
                    if ((!onlyLiveChannels || isLive) && seenUrls.add(cleanUrl)) {
                        val host = extractHost(cleanUrl)
                        val title = pendingName.ifEmpty {
                            cleanUrl.substringAfterLast('/').substringBefore('?')
                                .ifEmpty { host.ifEmpty { "Canal ${result.size + 1}" } }
                        }
                        result.add(
                            ParsedM3uEntry(
                                id = "${result.size}_${cleanUrl.hashCode()}",
                                name = title.take(120),
                                originalUrl = cleanUrl,
                                category = ChannelCategoryCatalog.normalize(pendingCategory),
                                tvgId = pendingTvgId.take(120),
                                logoUrl = pendingLogo.take(600),
                                country = pendingCountry,
                                qualityHint = detectQualityFromName(title),
                                isLiveChannel = isLive,
                            )
                        )
                    }
                    pendingName = ""
                    pendingCategory = "Geral"
                    pendingTvgId = ""
                    pendingLogo = ""
                    pendingCountry = ""
                }
            }
        }
        return result
    }

    fun countChannelsInList(rawText: String, onlyLiveChannels: Boolean): Int {
        val lines = rawText.lines()
        var pendingCategory = "Geral"
        var count = 0
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingCategory = groupRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "Geral" }
                }
                line.startsWith("#") -> Unit
                line.startsWith("http://", true) || line.startsWith("https://", true) -> {
                    if (!onlyLiveChannels || isLikelyLiveChannel(line, pendingCategory)) count++
                    pendingCategory = "Geral"
                }
            }
        }
        return count
    }

    suspend fun resolveAndTestAll(
        entries: List<ParsedM3uEntry>,
        onProgress: (done: Int, total: Int, currentName: String, onlineCount: Int) -> Unit,
    ): List<TestedM3uChannel> = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext emptyList()
        dnsCache.clear()
        val semaphore = Semaphore(6)
        val doneCounter = AtomicInteger(0)
        val onlineCounter = AtomicInteger(0)
        val total = entries.size

        coroutineScope {
            entries.map { entry ->
                async {
                    semaphore.withPermit {
                        val tested = resolveAndTestSingle(entry)
                        val done = doneCounter.incrementAndGet()
                        val online = if (tested.isOnline) onlineCounter.incrementAndGet() else onlineCounter.get()
                        onProgress(done, total, entry.name, online)
                        tested
                    }
                }
            }.awaitAll()
        }
    }

    private fun resolveAndTestSingle(entry: ParsedM3uEntry): TestedM3uChannel {
        val originalHost = extractHost(entry.originalUrl)
        val startNs = System.nanoTime()

        return try {
            val request = Request.Builder()
                .url(entry.originalUrl)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=0-8192")
                .get()
                .build()

            probeClient.newCall(request).execute().use { response ->
                val latency = (System.nanoTime() - startNs) / 1_000_000L
                val finalUrl = response.request.url.toString()
                val finalHost = response.request.url.host.ifBlank { originalHost }
                val redirected = !finalUrl.equals(entry.originalUrl, ignoreCase = true)

                val allIps = resolveHostIpsCached(finalHost)
                val primaryIp = allIps.firstOrNull().orEmpty()

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val rawBytes = response.body?.byteStream()?.use { stream ->
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (total < buffer.size) {
                        val read = stream.read(buffer, total, buffer.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    buffer.copyOf(total)
                } ?: ByteArray(0)
                val sample = rawBytes.toString(Charsets.UTF_8)

                val isMpegTs = contentType.contains("mp2t") ||
                    contentType.contains("mpegts") ||
                    finalUrl.substringBefore('?').endsWith(".ts", true) ||
                    (rawBytes.isNotEmpty() && rawBytes[0] == 0x47.toByte())
                val looksLikeHls = sample.contains("#EXTM3U", true)
                val looksLikeVideo = isMpegTs ||
                    contentType.contains("mpegurl") ||
                    contentType.contains("video/") ||
                    contentType.contains("dash+xml") ||
                    contentType.contains("octet-stream")
                val validStream = response.isSuccessful && (looksLikeHls || looksLikeVideo || (rawBytes.isNotEmpty() && !sample.contains("<html", true)))
                val encrypted = looksLikeHls &&
                    sample.contains("#EXT-X-KEY", true) &&
                    !sample.contains("METHOD=NONE", true)
                val height = StreamQualityUtils.extractBestHeight(if (looksLikeHls) sample else "", entry.qualityHint)
                val qualityLabel = StreamQualityUtils.formatQualityLabel(height, entry.qualityHint)

                TestedM3uChannel(
                    entry = entry,
                    finalUrl = finalUrl,
                    host = finalHost,
                    resolvedIp = primaryIp,
                    allIps = allIps,
                    wasRedirected = redirected,
                    httpCode = response.code,
                    latencyMs = latency,
                    isOnline = validStream,
                    isEncrypted = encrypted,
                    quality = qualityLabel,
                    error = if (!validStream && response.isSuccessful) "Resposta não parece stream válido (HTML)" else null,
                )
            }
        } catch (e: Exception) {
            val latency = (System.nanoTime() - startNs) / 1_000_000L
            val allIps = resolveHostIpsCached(originalHost)
            val safeError = e.localizedMessage
                ?.let { sensitiveQueryRegex.replace(it) { m -> "${m.groupValues[1]}•••" } }
                ?.take(80)
                ?: "Falha de conexão"
            TestedM3uChannel(
                entry = entry,
                finalUrl = entry.originalUrl,
                host = originalHost,
                resolvedIp = allIps.firstOrNull().orEmpty(),
                allIps = allIps,
                wasRedirected = false,
                httpCode = 0,
                latencyMs = latency,
                isOnline = false,
                isEncrypted = false,
                quality = entry.qualityHint,
                error = safeError,
            )
        }
    }

    private fun isLikelyLiveChannel(url: String, category: String): Boolean {
        val lowerUrl = url.lowercase().substringBefore('?')
        if (lowerUrl.contains("/movie/") ||
            lowerUrl.contains("/series/") ||
            lowerUrl.endsWith(".mp4") ||
            lowerUrl.endsWith(".mkv") ||
            lowerUrl.endsWith(".avi") ||
            lowerUrl.endsWith(".wmv") ||
            lowerUrl.endsWith(".mov")
        ) {
            return false
        }
        val lowerCat = category.lowercase()
        if (lowerCat.contains("vod") || lowerCat.startsWith("filmes |") || lowerCat.startsWith("series |")) {
            return false
        }
        return true
    }

    private fun detectQualityFromName(name: String): String {
        val upper = " ${name.uppercase()} "
        return when {
            upper.contains(" 4K ") || upper.contains(" UHD ") || upper.contains(" 2160") -> "4K"
            upper.contains(" FHD ") || upper.contains(" FULL HD ") || upper.contains(" 1080") -> "1080p"
            upper.contains(" HD ") || upper.contains(" 720") -> "720p"
            upper.contains(" SD ") || upper.contains(" 480") -> "480p"
            else -> ""
        }
    }

    private fun resolveHostIpsCached(host: String): List<String> {
        val clean = host.trim().lowercase()
        if (clean.isEmpty()) return emptyList()
        return dnsCache.getOrPut(clean) {
            if (clean.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))) {
                listOf(clean)
            } else {
                runCatching {
                    val addresses = InetAddress.getAllByName(clean)
                    val ipv4 = addresses.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
                    val others = addresses.filterNot { it is Inet4Address }.mapNotNull { it.hostAddress }
                    (ipv4 + others).distinct().take(4)
                }.getOrDefault(emptyList())
            }
        }
    }

    private fun extractHost(url: String): String = runCatching {
        URI(url).host.orEmpty()
    }.getOrDefault("")
}
