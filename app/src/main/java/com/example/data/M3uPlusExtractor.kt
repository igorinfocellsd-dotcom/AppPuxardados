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

enum class VaultContentType(val label: String) {
    LIVE("Ao Vivo"),
    MOVIE("Filme"),
    SERIES("Série"),
}

data class ExtractedVaultItem(
    val id: String,
    val name: String,
    val originalUrl: String,
    val finalUrl: String = originalUrl,
    val category: String,
    val contentType: VaultContentType,
    val format: String,
    val quality: String,
    val logoUrl: String = "",
    val tvgId: String = "",
    val country: String = "",
    val host: String = "",
    val resolvedIp: String = "",
    val wasRedirected: Boolean = false,
    val httpCode: Int = 0,
    val latencyMs: Long = 0L,
    val isOnline: Boolean? = null,
    val isEncrypted: Boolean = false,
) {
    fun playbackUrl(): String = finalUrl.ifBlank { originalUrl }

    fun toScannedStreamItem(): ScannedStreamItem {
        val urlToUse = playbackUrl()
        val networkLabel = buildString {
            if (resolvedIp.isNotBlank()) append("IP $resolvedIp")
            if (host.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(host)
            }
        }
        return ScannedStreamItem(
            url = urlToUse,
            name = name,
            category = ChannelCategoryCatalog.normalize(category),
            sourceLabel = "Cofre M3U+",
            sourcePageUrl = M3uImportTester.maskCredentials(originalUrl),
            format = format,
            httpCode = httpCode,
            latencyMs = latencyMs,
            isOnline = isOnline,
            isEncrypted = isEncrypted,
            channelId = tvgId,
            country = country,
            network = networkLabel.take(120),
            logoUrl = logoUrl,
            quality = quality,
            hasPublicStream = urlToUse.startsWith("http://", true) || urlToUse.startsWith("https://", true),
        )
    }
}

data class M3uPlusSummary(
    val totalCount: Int,
    val liveCount: Int,
    val movieCount: Int,
    val seriesCount: Int,
    val categoryCounts: List<Pair<String, Int>>,
    val formatCounts: List<Pair<String, Int>>,
    val uniqueHostCount: Int,
)

object M3uPlusExtractor {
    private const val MAX_ITEMS = 5000
    private val groupRegex = Regex("""group-title="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val logoRegex = Regex("""tvg-logo="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val tvgIdRegex = Regex("""tvg-id="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val countryRegex = Regex("""tvg-country="([^"]+)"""", RegexOption.IGNORE_CASE)

    private val dnsCache = ConcurrentHashMap<String, List<String>>()

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36 StreamPulse/1.0"

    suspend fun fetchAndExtract(rawUrl: String): Result<Pair<List<ExtractedVaultItem>, M3uPlusSummary>> {
        val dl = M3uImportTester.fetchPlaylistFromUrl(rawUrl)
        val rawText = dl.getOrElse { return Result.failure(it) }
        return withContext(Dispatchers.Default) {
            val items = parseAllEntries(rawText)
            if (items.isEmpty()) {
                Result.failure(IllegalStateException("Nenhum link de reprodução HTTP/HTTPS encontrado na lista."))
            } else {
                Result.success(items to summarize(items))
            }
        }
    }

    fun parseAllEntries(rawText: String): List<ExtractedVaultItem> {
        val lines = rawText.lines()
        val result = ArrayList<ExtractedVaultItem>(minOf(lines.size / 2, 1024))
        val seenUrls = HashSet<String>()

        var pendingName = ""
        var pendingCategory = "Geral"
        var pendingTvgId = ""
        var pendingLogo = ""
        var pendingCountry = ""

        for (rawLine in lines) {
            if (result.size >= MAX_ITEMS) break
            val line = rawLine.trim()
            if (line.isEmpty()) continue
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

                line.startsWith("http://", true) || line.startsWith("https://", true) -> {
                    val cleanUrl = line.take(1200)
                    if (seenUrls.add(cleanUrl)) {
                        val host = extractHost(cleanUrl)
                        val title = pendingName.ifEmpty {
                            cleanUrl.substringAfterLast('/').substringBefore('?')
                                .ifEmpty { host.ifEmpty { "Stream ${result.size + 1}" } }
                        }.take(120)
                        val contentType = detectContentType(cleanUrl, pendingCategory)
                        val format = detectMediaFormat(cleanUrl)
                        val quality = detectQualityFromName(title)
                        val normalizedCategory = ChannelCategoryCatalog.normalize(pendingCategory)
                        result.add(
                            ExtractedVaultItem(
                                id = "v_${result.size}_${cleanUrl.hashCode()}",
                                name = title,
                                originalUrl = cleanUrl,
                                finalUrl = cleanUrl,
                                category = normalizedCategory,
                                contentType = contentType,
                                format = format,
                                quality = quality,
                                logoUrl = pendingLogo.take(600),
                                tvgId = pendingTvgId.take(120),
                                country = pendingCountry,
                                host = host,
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

    fun summarize(items: List<ExtractedVaultItem>): M3uPlusSummary {
        val live = items.count { it.contentType == VaultContentType.LIVE }
        val movies = items.count { it.contentType == VaultContentType.MOVIE }
        val series = items.count { it.contentType == VaultContentType.SERIES }
        val categories = items.groupingBy { it.category }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
        val formats = items.groupingBy { it.format }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
        val hosts = items.map { it.host.lowercase() }.filter { it.isNotBlank() }.toSet().size
        return M3uPlusSummary(
            totalCount = items.size,
            liveCount = live,
            movieCount = movies,
            seriesCount = series,
            categoryCounts = categories,
            formatCounts = formats,
            uniqueHostCount = hosts,
        )
    }

    suspend fun probeBatch(
        items: List<ExtractedVaultItem>,
        maxProbe: Int = 120,
        onProgress: (done: Int, total: Int, currentName: String, onlineCount: Int) -> Unit,
    ): Map<String, ExtractedVaultItem> = withContext(Dispatchers.IO) {
        val targets = items.take(maxProbe.coerceIn(1, 500))
        if (targets.isEmpty()) return@withContext emptyMap()
        dnsCache.clear()
        val semaphore = Semaphore(6)
        val doneCounter = AtomicInteger(0)
        val onlineCounter = AtomicInteger(0)
        val total = targets.size

        val probedList = coroutineScope {
            targets.map { item ->
                async {
                    semaphore.withPermit {
                        val updated = probeSingle(item)
                        val done = doneCounter.incrementAndGet()
                        val online = if (updated.isOnline == true) onlineCounter.incrementAndGet() else onlineCounter.get()
                        onProgress(done, total, item.name, online)
                        updated
                    }
                }
            }.awaitAll()
        }
        probedList.associateBy { it.id }
    }

    private fun probeSingle(item: ExtractedVaultItem): ExtractedVaultItem {
        val startNs = System.nanoTime()
        return try {
            val request = Request.Builder()
                .url(item.originalUrl)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=0-8192")
                .get()
                .build()
            probeClient.newCall(request).execute().use { response ->
                val latency = (System.nanoTime() - startNs) / 1_000_000L
                val finalUrl = response.request.url.toString()
                val finalHost = response.request.url.host.ifBlank { item.host }
                val redirected = !finalUrl.equals(item.originalUrl, ignoreCase = true)
                val ip = resolveHostIpCached(finalHost)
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
                val isHls = sample.contains("#EXTM3U", true)
                val isTs = contentType.contains("mp2t") ||
                    contentType.contains("mpegts") ||
                    (rawBytes.isNotEmpty() && rawBytes[0] == 0x47.toByte())
                val looksLikeMedia = isHls || isTs ||
                    contentType.contains("mpegurl") ||
                    contentType.contains("video/") ||
                    contentType.contains("octet-stream")
                val valid = response.isSuccessful && (looksLikeMedia || (rawBytes.isNotEmpty() && !sample.contains("<html", true)))
                val encrypted = isHls && sample.contains("#EXT-X-KEY", true) && !sample.contains("METHOD=NONE", true)
                val height = StreamQualityUtils.extractBestHeight(if (isHls) sample else "", item.quality)
                val qLabel = StreamQualityUtils.formatQualityLabel(height, item.quality)

                item.copy(
                    finalUrl = finalUrl,
                    host = finalHost,
                    resolvedIp = ip,
                    wasRedirected = redirected,
                    httpCode = response.code,
                    latencyMs = latency,
                    isOnline = valid,
                    isEncrypted = encrypted,
                    quality = if (qLabel != "AUTO") qLabel else item.quality,
                )
            }
        } catch (_: Exception) {
            val latency = (System.nanoTime() - startNs) / 1_000_000L
            item.copy(
                resolvedIp = resolveHostIpCached(item.host),
                httpCode = 0,
                latencyMs = latency,
                isOnline = false,
            )
        }
    }

    fun buildDirectLinksText(items: List<ExtractedVaultItem>): String =
        items.joinToString("\n") { it.playbackUrl() }

    fun buildFilteredM3u8(items: List<ExtractedVaultItem>, title: String = "Cofre M3U+"): String = buildString {
        appendLine("#EXTM3U x-source-name=\"${title.replace("\"", "'")}\"")
        val grouped = items.groupBy { it.category }.entries.sortedBy { it.key.lowercase() }
        grouped.forEach { (cat, list) ->
            appendLine()
            appendLine("# === $cat (${list.size}) ===")
            list.forEach { ch ->
                val attrs = buildString {
                    if (ch.tvgId.isNotBlank()) append(""" tvg-id="${ch.tvgId.replace("\"", "")}"""")
                    if (ch.logoUrl.isNotBlank()) append(""" tvg-logo="${ch.logoUrl.replace("\"", "")}"""")
                    if (ch.country.isNotBlank()) append(""" tvg-country="${ch.country.replace("\"", "")}"""")
                    append(""" group-title="${cat.replace("\"", "")}"""")
                }
                appendLine("#EXTINF:-1$attrs,${ch.name}")
                appendLine(ch.playbackUrl())
            }
        }
    }

    private fun detectContentType(url: String, category: String): VaultContentType {
        val lowerUrl = url.lowercase().substringBefore('?')
        val lowerCat = category.lowercase()
        return when {
            lowerUrl.contains("/series/") || lowerCat.contains("serie") || lowerCat.contains("série") -> VaultContentType.SERIES
            lowerUrl.contains("/movie/") || lowerUrl.endsWith(".mp4") || lowerUrl.endsWith(".mkv") || lowerUrl.endsWith(".avi") || lowerCat.startsWith("filmes |") -> VaultContentType.MOVIE
            else -> VaultContentType.LIVE
        }
    }

    private fun detectMediaFormat(url: String): String {
        val clean = url.lowercase().substringBefore('?')
        return when {
            clean.endsWith(".m3u8") -> "HLS"
            clean.endsWith(".ts") -> "TS"
            clean.endsWith(".mp4") -> "MP4"
            clean.endsWith(".mkv") -> "MKV"
            clean.endsWith(".mpd") -> "DASH"
            url.contains("output=mpegts", true) -> "TS"
            url.contains("output=hls", true) -> "HLS"
            else -> "STREAM"
        }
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

    private fun resolveHostIpCached(host: String): String {
        val clean = host.trim().lowercase()
        if (clean.isEmpty()) return ""
        val ips = dnsCache.getOrPut(clean) {
            if (clean.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))) {
                listOf(clean)
            } else {
                runCatching {
                    val addresses = InetAddress.getAllByName(clean)
                    val ipv4 = addresses.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
                    val others = addresses.filterNot { it is Inet4Address }.mapNotNull { it.hostAddress }
                    (ipv4 + others).distinct().take(2)
                }.getOrDefault(emptyList())
            }
        }
        return ips.firstOrNull().orEmpty()
    }

    private fun extractHost(url: String): String = runCatching {
        URI(url).host.orEmpty()
    }.getOrDefault("")
}
