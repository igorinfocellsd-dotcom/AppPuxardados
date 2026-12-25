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
            sourceLabel = "Importação M3U8",
            sourcePageUrl = entry.originalUrl,
            format = StreamUtils.detectStreamFormat(urlToUse),
            httpCode = httpCode,
            latencyMs = latencyMs,
            isOnline = isOnline,
            isEncrypted = isEncrypted,
            channelId = entry.tvgId,
            country = entry.country,
            network = networkLabel.take(120),
            logoUrl = entry.logoUrl,
            quality = quality,
            hasPublicStream = urlToUse.startsWith("http://", true) || urlToUse.startsWith("https://", true),
        )
    }
}

object M3uImportTester {
    private const val MAX_ENTRIES = 150
    private val groupRegex = Regex("""group-title="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val logoRegex = Regex("""tvg-logo="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val tvgIdRegex = Regex("""tvg-id="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val countryRegex = Regex("""tvg-country="([^"]+)"""", RegexOption.IGNORE_CASE)

    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36 StreamPulse/1.0"

    fun parsePastedList(rawText: String): List<ParsedM3uEntry> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<ParsedM3uEntry>()
        val seenUrls = linkedSetOf<String>()

        var pendingName = ""
        var pendingCategory = "Geral"
        var pendingTvgId = ""
        var pendingLogo = ""
        var pendingCountry = ""

        for (line in lines) {
            if (result.size >= MAX_ENTRIES) break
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
                    if (seenUrls.add(cleanUrl)) {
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

    suspend fun resolveAndTestAll(
        entries: List<ParsedM3uEntry>,
        onProgress: (done: Int, total: Int, currentName: String, onlineCount: Int) -> Unit,
    ): List<TestedM3uChannel> = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(5)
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

            client.newCall(request).execute().use { response ->
                val latency = (System.nanoTime() - startNs) / 1_000_000L
                val finalUrl = response.request.url.toString()
                val finalHost = response.request.url.host.ifBlank { originalHost }
                val redirected = !finalUrl.equals(entry.originalUrl, ignoreCase = true)

                val allIps = resolveHostIps(finalHost)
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

                val looksLikeHls = sample.contains("#EXTM3U", true)
                val looksLikeVideo = contentType.contains("mpegurl") ||
                    contentType.contains("video/") ||
                    contentType.contains("dash+xml") ||
                    contentType.contains("octet-stream")
                val validStream = response.isSuccessful && (looksLikeHls || looksLikeVideo || !sample.contains("<html", true))
                val encrypted = sample.contains("#EXT-X-KEY", true) &&
                    !sample.contains("METHOD=NONE", true)
                val height = StreamQualityUtils.extractBestHeight(sample, "")
                val qualityLabel = StreamQualityUtils.formatQualityLabel(height, "")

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
            val allIps = resolveHostIps(originalHost)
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
                quality = "",
                error = e.localizedMessage?.take(80) ?: "Falha de conexão",
            )
        }
    }

    private fun resolveHostIps(host: String): List<String> {
        val clean = host.trim()
        if (clean.isEmpty()) return emptyList()
        // If already an IPv4 literal, return immediately
        if (clean.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))) {
            return listOf(clean)
        }
        return runCatching {
            val addresses = InetAddress.getAllByName(clean)
            val ipv4 = addresses.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
            val others = addresses.filterNot { it is Inet4Address }.mapNotNull { it.hostAddress }
            (ipv4 + others).distinct().take(4)
        }.getOrDefault(emptyList())
    }

    private fun extractHost(url: String): String = runCatching {
        URI(url).host.orEmpty()
    }.getOrDefault("")
}
