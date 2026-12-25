package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class ScanMode(val label: String, val description: String) {
    TV_CATALOG(
        "Catálogo TV",
        "Puxa metadados de canais abertos e fechados (logo, rede, país, categoria, site) e vincula streams públicos abertos.",
    ),
    PUBLIC_DIRECTORY(
        "Listas M3U",
        "Busca transmissões em listas públicas M3U (Brasil, Notícias, Música, Ciência e Índice Global).",
    ),
    WEB_KEYWORD(
        "Busca na Web",
        "Pesquisa páginas públicas pela palavra-chave e extrai links .m3u8 encontrados.",
    ),
    SITE_CRAWL(
        "Varredura de Site",
        "Rastreia uma página inicial e links internos em busca de streams .m3u8/.m3u/.mpd.",
    ),
}

enum class CatalogAccessFilter(val label: String) {
    ALL("Todos"),
    OPEN_WITH_STREAM("Com stream aberto"),
    CATALOG_ONLY("Sem stream / Fechados"),
}

data class CountryFilter(val code: String, val label: String)

object TvCatalogFilters {
    val countries = listOf(
        CountryFilter("ALL", "🌐 Mundo todo"),
        CountryFilter("BR", "Brasil (BR)"),
        CountryFilter("PT", "Portugal (PT)"),
        CountryFilter("AO", "Angola (AO)"),
        CountryFilter("MZ", "Moçambique (MZ)"),
        CountryFilter("US", "EUA (US)"),
        CountryFilter("GB", "Reino Unido (GB)"),
        CountryFilter("CA", "Canadá (CA)"),
        CountryFilter("ES", "Espanha (ES)"),
        CountryFilter("AR", "Argentina (AR)"),
        CountryFilter("MX", "México (MX)"),
        CountryFilter("CO", "Colômbia (CO)"),
        CountryFilter("CL", "Chile (CL)"),
        CountryFilter("UY", "Uruguai (UY)"),
        CountryFilter("PE", "Peru (PE)"),
        CountryFilter("FR", "França (FR)"),
        CountryFilter("IT", "Itália (IT)"),
        CountryFilter("DE", "Alemanha (DE)"),
        CountryFilter("NL", "Holanda (NL)"),
        CountryFilter("CH", "Suíça (CH)"),
        CountryFilter("BE", "Bélgica (BE)"),
        CountryFilter("IE", "Irlanda (IE)"),
        CountryFilter("PL", "Polônia (PL)"),
        CountryFilter("RU", "Rússia (RU)"),
        CountryFilter("TR", "Turquia (TR)"),
        CountryFilter("JP", "Japão (JP)"),
        CountryFilter("KR", "Coreia do Sul (KR)"),
        CountryFilter("IN", "Índia (IN)"),
        CountryFilter("AU", "Austrália (AU)"),
        CountryFilter("NZ", "Nova Zelândia (NZ)"),
        CountryFilter("ZA", "África do Sul (ZA)"),
        CountryFilter("AE", "Emirados Árabes (AE)"),
        CountryFilter("SA", "Arábia Saudita (SA)"),
        CountryFilter("EG", "Egito (EG)"),
    )

    val categories = listOf(
        "all" to "Todas",
        "general" to "Geral",
        "news" to "Notícias",
        "sports" to "Esportes",
        "movies" to "Filmes",
        "series" to "Séries",
        "entertainment" to "Entretenimento",
        "music" to "Música",
        "kids" to "Infantil",
        "animation" to "Animação",
        "documentary" to "Documentários",
        "education" to "Educação",
        "culture" to "Cultura",
        "business" to "Negócios",
        "science" to "Ciência",
        "religious" to "Religioso",
        "comedy" to "Comédia",
        "cooking" to "Culinária",
        "lifestyle" to "Estilo de Vida",
        "travel" to "Viagens",
        "weather" to "Clima",
        "classic" to "Clássicos",
        "legislative" to "Público",
    )
}

data class PublicDirectorySource(
    val id: String,
    val label: String,
    val url: String,
)

object OpenDirectorySources {
    val sources = listOf(
        PublicDirectorySource("all", "🌐 Índice Global", "https://iptv-org.github.io/iptv/index.m3u"),
        PublicDirectorySource("br", "Brasil (BR)", "https://iptv-org.github.io/iptv/countries/br.m3u"),
        PublicDirectorySource("pt", "Portugal (PT)", "https://iptv-org.github.io/iptv/countries/pt.m3u"),
        PublicDirectorySource("us", "EUA (US)", "https://iptv-org.github.io/iptv/countries/us.m3u"),
        PublicDirectorySource("gb", "Reino Unido (GB)", "https://iptv-org.github.io/iptv/countries/uk.m3u"),
        PublicDirectorySource("es", "Espanha (ES)", "https://iptv-org.github.io/iptv/countries/es.m3u"),
        PublicDirectorySource("ar", "Argentina (AR)", "https://iptv-org.github.io/iptv/countries/ar.m3u"),
        PublicDirectorySource("mx", "México (MX)", "https://iptv-org.github.io/iptv/countries/mx.m3u"),
        PublicDirectorySource("fr", "França (FR)", "https://iptv-org.github.io/iptv/countries/fr.m3u"),
        PublicDirectorySource("it", "Itália (IT)", "https://iptv-org.github.io/iptv/countries/it.m3u"),
        PublicDirectorySource("de", "Alemanha (DE)", "https://iptv-org.github.io/iptv/countries/de.m3u"),
        PublicDirectorySource("jp", "Japão (JP)", "https://iptv-org.github.io/iptv/countries/jp.m3u"),
        PublicDirectorySource("pt_lang", "Idioma Português", "https://iptv-org.github.io/iptv/languages/por.m3u"),
        PublicDirectorySource("es_lang", "Idioma Espanhol", "https://iptv-org.github.io/iptv/languages/spa.m3u"),
        PublicDirectorySource("en_lang", "Idioma Inglês", "https://iptv-org.github.io/iptv/languages/eng.m3u"),
        PublicDirectorySource("sports", "Esportes", "https://iptv-org.github.io/iptv/categories/sports.m3u"),
        PublicDirectorySource("movies", "Filmes", "https://iptv-org.github.io/iptv/categories/movies.m3u"),
        PublicDirectorySource("series", "Séries", "https://iptv-org.github.io/iptv/categories/series.m3u"),
        PublicDirectorySource("entertainment", "Entretenimento", "https://iptv-org.github.io/iptv/categories/entertainment.m3u"),
        PublicDirectorySource("kids", "Infantil", "https://iptv-org.github.io/iptv/categories/kids.m3u"),
        PublicDirectorySource("news", "Notícias", "https://iptv-org.github.io/iptv/categories/news.m3u"),
        PublicDirectorySource("music", "Música", "https://iptv-org.github.io/iptv/categories/music.m3u"),
        PublicDirectorySource("documentary", "Documentários", "https://iptv-org.github.io/iptv/categories/documentary.m3u"),
        PublicDirectorySource("science", "Ciência", "https://iptv-org.github.io/iptv/categories/science.m3u"),
        PublicDirectorySource("education", "Educação", "https://iptv-org.github.io/iptv/categories/education.m3u"),
        PublicDirectorySource("culture", "Cultura", "https://iptv-org.github.io/iptv/categories/culture.m3u"),
    )
}

data class ScannedStreamItem(
    val url: String,
    val name: String,
    val category: String,
    val sourceLabel: String,
    val sourcePageUrl: String,
    val format: String = if (url.isNotEmpty()) StreamUtils.detectStreamFormat(url) else "CATÁLOGO",
    val httpCode: Int = 0,
    val latencyMs: Long = 0L,
    val isOnline: Boolean? = null,
    val isEncrypted: Boolean = false,
    // Extended TV catalog metadata (for both open and closed/subscription channels)
    val channelId: String = "",
    val country: String = "",
    val network: String = "",
    val owners: String = "",
    val logoUrl: String = "",
    val website: String = "",
    val quality: String = "",
    val closedDate: String = "",
    val streamLabels: String = "",
    val hasPublicStream: Boolean = url.isNotEmpty(),
)

data class TvCatalogStats(
    val totalMatched: Int = 0,
    val openStreamCount: Int = 0,
    val catalogOnlyCount: Int = 0,
    val globalTotalChannels: Int = 0,
)

data class ScanProgress(
    val isRunning: Boolean = false,
    val pagesChecked: Int = 0,
    val totalPages: Int = 0,
    val currentTarget: String = "",
    val foundCount: Int = 0,
    val statusText: String = "",
)

enum class CaptureQualityFilter(val label: String, val minHeight: Int) {
    ALL_ONLINE("Todos online", 0),
    HD_720("HD+ (720p+)", 720),
    FHD_1080("Full HD+ (1080p+)", 1080),
}

object StreamQualityUtils {
    private val resolutionRegex = Regex("""RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE)
    private val heightLabelRegex = Regex("""(\d{3,4})\s*[pi]""", RegexOption.IGNORE_CASE)
    private val bandwidthRegex = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)

    fun extractBestHeight(manifestSample: String, declaredQuality: String): Int {
        val fromManifest = resolutionRegex.findAll(manifestSample)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull() ?: 0
        if (fromManifest > 0) return fromManifest

        val lower = declaredQuality.lowercase()
        if (lower.contains("4k") || lower.contains("uhd") || lower.contains("2160")) return 2160
        if (lower.contains("1440") || lower.contains("2k") || lower.contains("qhd")) return 1440
        if (lower.contains("1080") || lower.contains("fhd") || lower.contains("full")) return 1080
        if (lower.contains("720") || lower.contains("hd")) return 720
        val regexHeight = heightLabelRegex.find(declaredQuality)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        if (regexHeight > 0) return regexHeight

        val maxBw = bandwidthRegex.findAll(manifestSample)
            .mapNotNull { it.groupValues[1].toLongOrNull() }
            .maxOrNull() ?: 0L
        return when {
            maxBw >= 8_000_000L -> 1080
            maxBw >= 2_500_000L -> 720
            maxBw >= 1_000_000L -> 480
            else -> 0
        }
    }

    fun formatQualityLabel(height: Int, fallback: String = ""): String = when {
        height >= 2160 -> "4K"
        height >= 1440 -> "1440p"
        height >= 1080 -> "1080p"
        height >= 720 -> "720p"
        height >= 480 -> "480p"
        height >= 360 -> "360p"
        fallback.isNotBlank() -> fallback.trim().take(16)
        else -> "AUTO"
    }

    fun matchesFilter(item: ScannedStreamItem, filter: CaptureQualityFilter): Boolean {
        if (filter == CaptureQualityFilter.ALL_ONLINE) return true
        val height = extractBestHeight("", item.quality)
        return height >= filter.minHeight
    }

    fun matchesQualityHeight(height: Int, declaredQuality: String, filter: CaptureQualityFilter): Boolean {
        if (filter == CaptureQualityFilter.ALL_ONLINE) return true
        val effective = maxOf(height, extractBestHeight("", declaredQuality))
        return effective >= filter.minHeight
    }
}

private data class RawStreamInfo(
    val url: String,
    val quality: String,
    val labels: String,
)

class InternetScannerService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36 StreamPulse/1.0"

    private val hrefRegex = Regex(
        pattern = """href=["']([^"'#]+)["']""",
        option = RegexOption.IGNORE_CASE,
    )

    private val ddgResultRegex = Regex(
        pattern = """class="result__a"[^>]*href="([^"]+)"""",
        option = RegexOption.IGNORE_CASE,
    )

    @Volatile
    private var cachedCatalog: List<ScannedStreamItem>? = null

    fun hasCachedCatalog(): Boolean = cachedCatalog != null

    suspend fun loadTvCatalog(
        forceRefresh: Boolean,
        countryCode: String,
        categoryId: String,
        accessFilter: CatalogAccessFilter,
        keyword: String,
        maxResults: Int = 400,
        onProgress: (ScanProgress) -> Unit,
    ): Pair<List<ScannedStreamItem>, TvCatalogStats> = withContext(Dispatchers.IO) {
        val fullCatalog = if (!forceRefresh && cachedCatalog != null) {
            cachedCatalog!!
        } else {
            onProgress(
                ScanProgress(
                    isRunning = true,
                    pagesChecked = 0,
                    totalPages = 3,
                    statusText = "Baixando catálogo global de canais, streams abertos e logos...",
                )
            )
            val built = fetchAndMergeTvCatalog(onProgress)
            cachedCatalog = built
            built
        }

        val filtered = filterTvCatalog(
            catalog = fullCatalog,
            countryCode = countryCode,
            categoryId = categoryId,
            accessFilter = accessFilter,
            keyword = keyword,
        )

        val openCount = filtered.count { it.hasPublicStream }
        val closedOnlyCount = filtered.size - openCount
        val stats = TvCatalogStats(
            totalMatched = filtered.size,
            openStreamCount = openCount,
            catalogOnlyCount = closedOnlyCount,
            globalTotalChannels = fullCatalog.size,
        )

        val visible = filtered.take(maxResults)
        onProgress(
            ScanProgress(
                isRunning = false,
                pagesChecked = 3,
                totalPages = 3,
                foundCount = visible.size,
                statusText = "Catálogo carregado: ${stats.totalMatched} canal(is) (${stats.openStreamCount} com stream aberto, ${stats.catalogOnlyCount} apenas catálogo/fechados).",
            )
        )
        visible to stats
    }

    fun filterCachedCatalog(
        countryCode: String,
        categoryId: String,
        accessFilter: CatalogAccessFilter,
        keyword: String,
        maxResults: Int = 400,
    ): Pair<List<ScannedStreamItem>, TvCatalogStats>? {
        val full = cachedCatalog ?: return null
        val filtered = filterTvCatalog(full, countryCode, categoryId, accessFilter, keyword)
        val openCount = filtered.count { it.hasPublicStream }
        val stats = TvCatalogStats(
            totalMatched = filtered.size,
            openStreamCount = openCount,
            catalogOnlyCount = filtered.size - openCount,
            globalTotalChannels = full.size,
        )
        return filtered.take(maxResults) to stats
    }

    fun getAllAvailableOpenFromCatalog(
        countryCode: String,
        categoryId: String,
        keyword: String,
    ): List<ScannedStreamItem> {
        val full = cachedCatalog ?: return emptyList()
        return filterTvCatalog(
            catalog = full,
            countryCode = countryCode,
            categoryId = categoryId,
            accessFilter = CatalogAccessFilter.OPEN_WITH_STREAM,
            keyword = keyword,
        )
    }

    fun getAllFromCatalog(
        countryCode: String,
        categoryId: String,
        includeClosedMeta: Boolean,
        keyword: String,
    ): List<ScannedStreamItem> {
        val full = cachedCatalog ?: return emptyList()
        return filterTvCatalog(
            catalog = full,
            countryCode = countryCode,
            categoryId = categoryId,
            accessFilter = if (includeClosedMeta) CatalogAccessFilter.ALL else CatalogAccessFilter.OPEN_WITH_STREAM,
            keyword = keyword,
        )
    }

    fun buildFullCatalogMetadataJson(
        countryCode: String,
        categoryId: String,
        keyword: String,
    ): String {
        val full = cachedCatalog ?: return ""
        val filtered = filterTvCatalog(
            catalog = full,
            countryCode = countryCode,
            categoryId = categoryId,
            accessFilter = CatalogAccessFilter.ALL,
            keyword = keyword,
        )
        return buildString {
            appendLine("{")
            appendLine("""  "source": "StreamPulse / iptv-org public catalog",""")
            appendLine("""  "country": "$countryCode",""")
            appendLine("""  "totalChannels": ${filtered.size},""")
            appendLine("""  "withPublicStream": ${filtered.count { it.hasPublicStream }},""")
            appendLine("""  "catalogOnlyOrClosed": ${filtered.count { !it.hasPublicStream }},""")
            appendLine("""  "channels": [""")
            filtered.forEachIndexed { idx, ch ->
                val comma = if (idx < filtered.lastIndex) "," else ""
                val e = StreamUtils::escapeJsonValue
                appendLine(
                    """    {"id":"${e(ch.channelId)}","name":"${e(ch.name)}","country":"${e(ch.country)}","network":"${e(ch.network)}","owners":"${e(ch.owners)}","categories":"${e(ch.category)}","logo":"${e(ch.logoUrl)}","website":"${e(ch.website)}","closed":"${e(ch.closedDate)}","hasPublicStream":${ch.hasPublicStream},"streamUrl":"${e(ch.url)}","quality":"${e(ch.quality)}"}$comma"""
                )
            }
            appendLine("  ]")
            append("}")
        }
    }

    private fun filterTvCatalog(
        catalog: List<ScannedStreamItem>,
        countryCode: String,
        categoryId: String,
        accessFilter: CatalogAccessFilter,
        keyword: String,
    ): List<ScannedStreamItem> {
        val q = keyword.trim().lowercase()
        val cc = countryCode.uppercase()
        val cat = categoryId.lowercase()

        return catalog.asSequence()
            .filter { ch ->
                if (cc == "ALL") true else ch.country.equals(cc, ignoreCase = true)
            }
            .filter { ch ->
                if (cat == "all") true else ch.category.lowercase().contains(cat)
            }
            .filter { ch ->
                when (accessFilter) {
                    CatalogAccessFilter.ALL -> true
                    CatalogAccessFilter.OPEN_WITH_STREAM -> ch.hasPublicStream
                    CatalogAccessFilter.CATALOG_ONLY -> !ch.hasPublicStream
                }
            }
            .filter { ch ->
                if (q.isEmpty()) true
                else {
                    ch.name.lowercase().contains(q) ||
                        ch.channelId.lowercase().contains(q) ||
                        ch.network.lowercase().contains(q) ||
                        ch.owners.lowercase().contains(q) ||
                        ch.category.lowercase().contains(q)
                }
            }
            .sortedWith(
                compareByDescending<ScannedStreamItem> { it.hasPublicStream }
                    .thenBy { it.name.lowercase() }
            )
            .toList()
    }

    private suspend fun fetchAndMergeTvCatalog(
        onProgress: (ScanProgress) -> Unit,
    ): List<ScannedStreamItem> = coroutineScope {
        val channelsDeferred = async(Dispatchers.IO) {
            fetchText("https://iptv-org.github.io/api/channels.json", maxBytes = 12_000_000)
        }
        val streamsDeferred = async(Dispatchers.IO) {
            runCatching {
                fetchText("https://iptv-org.github.io/api/streams.json", maxBytes = 12_000_000)
            }.getOrDefault("[]")
        }
        val logosDeferred = async(Dispatchers.IO) {
            runCatching {
                fetchText("https://iptv-org.github.io/api/logos.json", maxBytes = 12_000_000)
            }.getOrDefault("[]")
        }

        val channelsJson = channelsDeferred.await()
        onProgress(
            ScanProgress(
                isRunning = true,
                pagesChecked = 1,
                totalPages = 3,
                statusText = "Processando lista de streams abertos...",
            )
        )
        val streamsJson = streamsDeferred.await()
        onProgress(
            ScanProgress(
                isRunning = true,
                pagesChecked = 2,
                totalPages = 3,
                statusText = "Vinculando logos e metadados...",
            )
        )
        val logosJson = logosDeferred.await()

        val streamMap = HashMap<String, RawStreamInfo>(8192)
        val streamsArr = JSONArray(streamsJson)
        for (i in 0 until streamsArr.length()) {
            val obj = streamsArr.optJSONObject(i) ?: continue
            val chId = obj.optString("channel", "").trim()
            val url = obj.optString("url", "").trim()
            if (chId.isEmpty() || url.isEmpty()) continue
            val quality = obj.optString("quality", "").takeIf { it != "null" }.orEmpty()
            val labelsArr = obj.optJSONArray("labels")
            val labels = buildString {
                if (labelsArr != null) {
                    for (j in 0 until labelsArr.length()) {
                        if (j > 0) append(", ")
                        append(labelsArr.optString(j))
                    }
                }
            }
            val existing = streamMap[chId]
            if (existing == null || (existing.quality.isEmpty() && quality.isNotEmpty())) {
                streamMap[chId] = RawStreamInfo(url, quality, labels)
            }
        }

        val logoMap = HashMap<String, String>(8192)
        val logosArr = JSONArray(logosJson)
        for (i in 0 until logosArr.length()) {
            val obj = logosArr.optJSONObject(i) ?: continue
            val chId = obj.optString("channel", "").trim()
            val url = obj.optString("url", "").trim()
            val format = obj.optString("format", "").uppercase()
            if (chId.isEmpty() || !url.startsWith("http")) continue
            // Prefer PNG/WebP/JPEG over SVG for reliable Coil rendering
            val current = logoMap[chId]
            if (current == null || (current.endsWith(".svg", true) && format != "SVG")) {
                logoMap[chId] = url
            }
        }

        val channelsArr = JSONArray(channelsJson)
        val out = ArrayList<ScannedStreamItem>(channelsArr.length())
        for (i in 0 until channelsArr.length()) {
            val obj = channelsArr.optJSONObject(i) ?: continue
            if (obj.optBoolean("is_nsfw", false)) continue
            val id = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim()
            if (id.isEmpty() || name.isEmpty()) continue

            val country = obj.optString("country", "").uppercase()
            val network = obj.optString("network", "").takeIf { it != "null" }.orEmpty()
            val website = obj.optString("website", "").takeIf { it != "null" }.orEmpty()
            val closedDate = obj.optString("closed", "").takeIf { it != "null" }.orEmpty()

            val ownersArr = obj.optJSONArray("owners")
            val owners = buildString {
                if (ownersArr != null) {
                    for (j in 0 until ownersArr.length()) {
                        if (j > 0) append(", ")
                        append(ownersArr.optString(j))
                    }
                }
            }

            val catArr = obj.optJSONArray("categories")
            val categories = buildString {
                if (catArr != null) {
                    for (j in 0 until catArr.length()) {
                        if (j > 0) append(", ")
                        append(catArr.optString(j))
                    }
                }
            }.ifEmpty { "general" }

            val streamInfo = streamMap[id]
            val logoUrl = logoMap[id].orEmpty()

            out.add(
                ScannedStreamItem(
                    url = streamInfo?.url.orEmpty(),
                    name = name,
                    category = categories,
                    sourceLabel = if (streamInfo != null) "IPTV-org (Stream Aberto)" else "IPTV-org (Catálogo)",
                    sourcePageUrl = website.ifEmpty { "https://iptv-org.github.io/" },
                    format = if (streamInfo != null) StreamUtils.detectStreamFormat(streamInfo.url) else "CATÁLOGO",
                    channelId = id,
                    country = country,
                    network = network,
                    owners = owners,
                    logoUrl = logoUrl,
                    website = website,
                    quality = streamInfo?.quality.orEmpty(),
                    closedDate = closedDate,
                    streamLabels = streamInfo?.labels.orEmpty(),
                    hasPublicStream = streamInfo != null,
                )
            )
        }
        out
    }

    suspend fun scanPublicDirectory(
        source: PublicDirectorySource,
        keyword: String,
        maxResults: Int,
        verifyOnline: Boolean,
        onProgress: (ScanProgress) -> Unit,
        onBatchFound: (List<ScannedStreamItem>) -> Unit,
    ) = withContext(Dispatchers.IO) {
        onProgress(
            ScanProgress(
                isRunning = true,
                pagesChecked = 0,
                totalPages = 1,
                currentTarget = source.label,
                foundCount = 0,
                statusText = "Baixando lista pública ${source.label}...",
            )
        )

        val rawText = fetchText(source.url)
        val parsed = StreamUtils.parseM3uPlaylistText(rawText, source.url)
        val query = keyword.trim().lowercase()

        val matched = parsed.asSequence()
            .filter { ch ->
                if (query.isEmpty()) true
                else {
                    ch.name.lowercase().contains(query) ||
                        ch.category.lowercase().contains(query) ||
                        ch.streamUrl.lowercase().contains(query) ||
                        ch.sourceHost.lowercase().contains(query)
                }
            }
            .distinctBy { it.streamUrl }
            .take(maxResults)
            .toList()

        val initialItems = matched.map { ch ->
            ScannedStreamItem(
                url = ch.streamUrl,
                name = ch.name,
                category = ch.category,
                sourceLabel = source.label,
                sourcePageUrl = source.url,
                format = StreamUtils.detectStreamFormat(ch.streamUrl),
            )
        }

        if (!verifyOnline) {
            onBatchFound(initialItems)
            onProgress(
                ScanProgress(
                    isRunning = false,
                    pagesChecked = 1,
                    totalPages = 1,
                    foundCount = initialItems.size,
                    statusText = "Concluído: ${initialItems.size} stream(s) encontrado(s) em ${source.label}.",
                )
            )
            return@withContext
        }

        val results = mutableListOf<ScannedStreamItem>()
        initialItems.forEachIndexed { idx, item ->
            currentCoroutineContext().ensureActive()
            onProgress(
                ScanProgress(
                    isRunning = true,
                    pagesChecked = idx + 1,
                    totalPages = initialItems.size,
                    currentTarget = item.name,
                    foundCount = results.size,
                    statusText = "Validando ${idx + 1}/${initialItems.size}: ${item.name}",
                )
            )
            val checked = probeStream(item)
            if (checked.isOnline == true) {
                results.add(checked)
                onBatchFound(results.toList())
            }
        }

        onProgress(
            ScanProgress(
                isRunning = false,
                pagesChecked = initialItems.size,
                totalPages = initialItems.size,
                foundCount = results.size,
                statusText = "Concluído: ${results.size} online de ${initialItems.size} testado(s).",
            )
        )
    }

    suspend fun scanWebByKeyword(
        keyword: String,
        maxPages: Int,
        verifyOnline: Boolean,
        onProgress: (ScanProgress) -> Unit,
        onBatchFound: (List<ScannedStreamItem>) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val cleanQuery = keyword.trim()
        require(cleanQuery.isNotEmpty()) { "Digite uma palavra-chave para buscar." }

        val searchQuery = if (cleanQuery.contains("m3u8", true) || cleanQuery.contains(".m3u", true)) {
            cleanQuery
        } else {
            "$cleanQuery m3u8 stream"
        }

        onProgress(
            ScanProgress(
                isRunning = true,
                pagesChecked = 0,
                totalPages = maxPages,
                currentTarget = searchQuery,
                statusText = "Pesquisando páginas públicas na web...",
            )
        )

        val encoded = URLEncoder.encode(searchQuery, "UTF-8")
        val searchUrl = "https://html.duckduckgo.com/html/?q=$encoded"
        val html = fetchText(searchUrl)
        val candidateUrls = extractSearchResultUrls(html, maxPages)

        if (candidateUrls.isEmpty()) {
            onProgress(
                ScanProgress(
                    isRunning = false,
                    pagesChecked = 0,
                    totalPages = 0,
                    foundCount = 0,
                    statusText = "Nenhuma página pública retornada. Tente outra palavra-chave ou use o Catálogo TV.",
                )
            )
            return@withContext
        }

        crawlPages(
            urls = candidateUrls,
            sourcePrefix = "Web",
            verifyOnline = verifyOnline,
            onProgress = onProgress,
            onBatchFound = onBatchFound,
        )
    }

    suspend fun crawlSite(
        startUrl: String,
        maxPages: Int,
        verifyOnline: Boolean,
        onProgress: (ScanProgress) -> Unit,
        onBatchFound: (List<ScannedStreamItem>) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val normalized = StreamUtils.normalizeUrl(startUrl)
        require(normalized.startsWith("http://", true) || normalized.startsWith("https://", true)) {
            "Informe uma URL HTTP ou HTTPS válida."
        }

        val queue = ArrayDeque<String>()
        val visited = linkedSetOf<String>()
        val collected = linkedMapOf<String, ScannedStreamItem>()
        val startHost = StreamUtils.extractHost(normalized)

        queue.add(normalized)
        var checked = 0

        while (queue.isNotEmpty() && checked < maxPages) {
            currentCoroutineContext().ensureActive()
            val current = queue.removeFirst()
            if (!visited.add(current)) continue
            checked++

            onProgress(
                ScanProgress(
                    isRunning = true,
                    pagesChecked = checked,
                    totalPages = maxPages,
                    currentTarget = StreamUtils.extractHost(current).ifEmpty { current },
                    foundCount = collected.size,
                    statusText = "Varrendo página $checked/$maxPages...",
                )
            )

            try {
                val body = fetchText(current, maxBytes = 400_000)
                if (body.trimStart().startsWith("#EXTM3U")) {
                    val parsed = StreamUtils.parseM3uPlaylistText(body, current)
                    if (parsed.isNotEmpty()) {
                        parsed.take(60).forEach { ch ->
                            if (!collected.containsKey(ch.streamUrl)) {
                                val item = ScannedStreamItem(
                                    url = ch.streamUrl,
                                    name = ch.name,
                                    category = ch.category,
                                    sourceLabel = "Playlist: $startHost",
                                    sourcePageUrl = current,
                                )
                                collected[ch.streamUrl] = maybeProbe(item, verifyOnline)
                            }
                        }
                    } else {
                        val item = ScannedStreamItem(
                            url = current,
                            name = current.substringAfterLast('/').substringBefore('?').ifEmpty { startHost },
                            category = "Varredura",
                            sourceLabel = "Site: $startHost",
                            sourcePageUrl = current,
                        )
                        collected[current] = maybeProbe(item, verifyOnline)
                    }
                    onBatchFound(filterVisible(collected.values.toList(), verifyOnline))
                    continue
                }

                val links = StreamUtils.extractStreamLinksFromText(body, current)
                links.forEach { link ->
                    if (!collected.containsKey(link)) {
                        val host = StreamUtils.extractHost(link)
                        val title = link.substringAfterLast('/').substringBefore('?')
                            .ifEmpty { host.ifEmpty { "Stream HLS" } }
                        val item = ScannedStreamItem(
                            url = link,
                            name = title.take(70),
                            category = "Varredura",
                            sourceLabel = "Site: $startHost",
                            sourcePageUrl = current,
                        )
                        collected[link] = maybeProbe(item, verifyOnline)
                    }
                }
                if (links.isNotEmpty()) {
                    onBatchFound(filterVisible(collected.values.toList(), verifyOnline))
                }

                if (visited.size + queue.size < maxPages * 2) {
                    hrefRegex.findAll(body).forEach { match ->
                        val rawHref = match.groupValues[1].trim()
                        if (rawHref.startsWith("javascript:", true) ||
                            rawHref.startsWith("mailto:", true) ||
                            rawHref.endsWith(".png", true) ||
                            rawHref.endsWith(".jpg", true) ||
                            rawHref.endsWith(".css", true) ||
                            rawHref.endsWith(".js", true)
                        ) {
                            return@forEach
                        }
                        val resolved = StreamUtils.resolveUrl(current, rawHref)
                        if (resolved.startsWith("http", true) &&
                            StreamUtils.extractHost(resolved).equals(startHost, ignoreCase = true) &&
                            resolved !in visited &&
                            resolved !in queue &&
                            queue.size < maxPages * 2
                        ) {
                            queue.add(resolved)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Skip unreachable pages during crawl
            }
        }

        val finalList = filterVisible(collected.values.toList(), verifyOnline)
        onBatchFound(finalList)
        onProgress(
            ScanProgress(
                isRunning = false,
                pagesChecked = checked,
                totalPages = checked,
                foundCount = finalList.size,
                statusText = "Varredura concluída: ${finalList.size} stream(s) em $checked página(s).",
            )
        )
    }

    private suspend fun crawlPages(
        urls: List<String>,
        sourcePrefix: String,
        verifyOnline: Boolean,
        onProgress: (ScanProgress) -> Unit,
        onBatchFound: (List<ScannedStreamItem>) -> Unit,
    ) {
        val collected = linkedMapOf<String, ScannedStreamItem>()
        urls.forEachIndexed { idx, url ->
            currentCoroutineContext().ensureActive()
            val host = StreamUtils.extractHost(url)
            onProgress(
                ScanProgress(
                    isRunning = true,
                    pagesChecked = idx + 1,
                    totalPages = urls.size,
                    currentTarget = host.ifEmpty { url },
                    foundCount = collected.size,
                    statusText = "Analisando ${idx + 1}/${urls.size}: $host",
                )
            )
            try {
                if (StreamUtils.isStreamUrl(url)) {
                    if (!collected.containsKey(url)) {
                        val item = ScannedStreamItem(
                            url = url,
                            name = host.ifEmpty { "Stream Web" },
                            category = "Web",
                            sourceLabel = "$sourcePrefix: $host",
                            sourcePageUrl = url,
                        )
                        collected[url] = maybeProbe(item, verifyOnline)
                        onBatchFound(filterVisible(collected.values.toList(), verifyOnline))
                    }
                    return@forEachIndexed
                }

                val body = fetchText(url, maxBytes = 350_000)
                val links = if (body.trimStart().startsWith("#EXTM3U")) {
                    StreamUtils.parseM3uPlaylistText(body, url).take(30).map { it.streamUrl }
                } else {
                    StreamUtils.extractStreamLinksFromText(body, url)
                }

                links.forEach { link ->
                    if (!collected.containsKey(link)) {
                        val title = link.substringAfterLast('/').substringBefore('?')
                            .ifEmpty { StreamUtils.extractHost(link).ifEmpty { "Stream Web" } }
                        val item = ScannedStreamItem(
                            url = link,
                            name = title.take(70),
                            category = "Web",
                            sourceLabel = "$sourcePrefix: $host",
                            sourcePageUrl = url,
                        )
                        collected[link] = maybeProbe(item, verifyOnline)
                    }
                }
                if (links.isNotEmpty()) {
                    onBatchFound(filterVisible(collected.values.toList(), verifyOnline))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Skip individual failing pages
            }
        }

        val finalList = filterVisible(collected.values.toList(), verifyOnline)
        onBatchFound(finalList)
        onProgress(
            ScanProgress(
                isRunning = false,
                pagesChecked = urls.size,
                totalPages = urls.size,
                foundCount = finalList.size,
                statusText = "Busca concluída: ${finalList.size} stream(s) em ${urls.size} página(s).",
            )
        )
    }

    private suspend fun maybeProbe(item: ScannedStreamItem, verifyOnline: Boolean): ScannedStreamItem {
        return if (verifyOnline && item.hasPublicStream) probeStream(item) else item
    }

    private fun filterVisible(list: List<ScannedStreamItem>, onlyOnline: Boolean): List<ScannedStreamItem> {
        return if (onlyOnline) list.filter { it.isOnline == true } else list
    }

    private val probeClient = client.newBuilder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .build()

    suspend fun probeStream(item: ScannedStreamItem): ScannedStreamItem = withContext(Dispatchers.IO) {
        if (!item.hasPublicStream || item.url.isEmpty()) return@withContext item
        val startNs = System.nanoTime()
        runCatching {
            val request = Request.Builder()
                .url(item.url)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=0-8192")
                .get()
                .build()

            probeClient.newCall(request).execute().use { response ->
                val latency = (System.nanoTime() - startNs) / 1_000_000L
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
                val detectedHeight = StreamQualityUtils.extractBestHeight(sample, item.quality)
                val detectedQuality = StreamQualityUtils.formatQualityLabel(detectedHeight, item.quality)
                item.copy(
                    httpCode = response.code,
                    latencyMs = latency,
                    isOnline = validStream,
                    isEncrypted = encrypted,
                    quality = if (detectedQuality != "AUTO" || item.quality.isBlank()) detectedQuality else item.quality,
                )
            }
        }.getOrElse {
            val latency = (System.nanoTime() - startNs) / 1_000_000L
            item.copy(
                httpCode = 0,
                latencyMs = latency,
                isOnline = false,
            )
        }
    }

    private fun fetchText(url: String, maxBytes: Int = 2_000_000): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json,text/html,application/vnd.apple.mpegurl,text/plain,*/*")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            val body = response.body ?: return ""
            val bytes = body.source().readByteArray().let {
                if (it.size > maxBytes) it.copyOf(maxBytes) else it
            }
            return bytes.toString(Charsets.UTF_8)
        }
    }

    private fun extractSearchResultUrls(html: String, maxPages: Int): List<String> {
        val out = linkedSetOf<String>()
        ddgResultRegex.findAll(html).forEach { match ->
            val raw = match.groupValues[1].replace("&amp;", "&")
            val decoded = decodeDuckDuckGoRedirect(raw)
            if (decoded.startsWith("http://", true) || decoded.startsWith("https://", true)) {
                out.add(decoded)
            }
            if (out.size >= maxPages) return@forEach
        }
        return out.toList().take(maxPages)
    }

    private fun decodeDuckDuckGoRedirect(raw: String): String {
        return runCatching {
            val full = if (raw.startsWith("//")) "https:$raw" else raw
            val uri = URI(full)
            val query = uri.rawQuery.orEmpty()
            val uddgParam = query.split('&')
                .firstOrNull { it.startsWith("uddg=") }
                ?.substringAfter("uddg=")
            if (!uddgParam.isNullOrEmpty()) {
                java.net.URLDecoder.decode(uddgParam, "UTF-8")
            } else {
                full
            }
        }.getOrDefault(raw)
    }
}
