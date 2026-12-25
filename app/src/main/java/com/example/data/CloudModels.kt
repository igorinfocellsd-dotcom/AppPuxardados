package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.SecureRandom
import java.util.Locale

enum class CloudSourceStatus(val label: String) {
    ACTIVE("ATIVA NA NUVEM"),
    PAUSED("PAUSADA"),
}

enum class CloudChannelStatus(val label: String) {
    ONLINE("Online"),
    OFFLINE("Offline"),
    ENCRYPTED("Protegido"),
    UNKNOWN("Pendente"),
    CATALOG("Catálogo"),
    ERROR("Erro"),
}

@Keep
@IgnoreExtraProperties
data class CloudSource(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val code: String = "",
    val country: String = "BR",
    val category: String = "all",
    val status: String = CloudSourceStatus.ACTIVE.name,
    val channelCount: Int = 0,
    val openStreamCount: Int = 0,
    val catalogMetaCount: Int = 0,
    val description: String = "",
    val includeClosedMeta: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun statusEnum(): CloudSourceStatus =
        runCatching { CloudSourceStatus.valueOf(status) }.getOrDefault(CloudSourceStatus.ACTIVE)

    fun activeState(): Boolean = statusEnum() == CloudSourceStatus.ACTIVE
}

@Keep
@IgnoreExtraProperties
data class CloudSourceChannel(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sourceId: String = "",
    val name: String = "",
    val code: String = "",
    val streamUrl: String = "",
    val category: String = "Geral",
    val country: String = "",
    val tvgId: String = "",
    val logoUrl: String = "",
    val network: String = "",
    val website: String = "",
    val quality: String = "",
    val status: String = CloudChannelStatus.UNKNOWN.name,
    val hasStream: Boolean = false,
    val latencyMs: Long = 0L,
    val httpCode: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun statusEnum(): CloudChannelStatus =
        runCatching { CloudChannelStatus.valueOf(status) }.getOrDefault(CloudChannelStatus.UNKNOWN)
}

object ChannelCategoryCatalog {
    val orderedCategories = listOf(
        "Notícias",
        "Esportes",
        "Filmes",
        "Séries",
        "Entretenimento",
        "Música",
        "Infantil",
        "Documentários",
        "Educação",
        "Cultura",
        "Negócios",
        "Ciência",
        "Religioso",
        "Comédia",
        "Culinária",
        "Estilo de Vida",
        "Viagens",
        "Clima",
        "Clássicos",
        "Público",
        "Geral",
    )

    fun normalize(rawCategory: String): String {
        val token = rawCategory
            .substringBefore(',')
            .substringBefore(';')
            .trim()
            .lowercase(Locale.ROOT)

        return when {
            token.isEmpty() || token in setOf("all", "tv", "general", "varredura", "geral", "undefined", "auto") -> "Geral"
            token.contains("news") || token.contains("notic") || token.contains("jornal") -> "Notícias"
            token.contains("sport") || token.contains("esport") -> "Esportes"
            token.contains("movie") || token.contains("film") || token.contains("cinema") -> "Filmes"
            token.contains("series") || token.contains("série") || token.contains("serie") -> "Séries"
            token.contains("entertain") || token.contains("entreten") -> "Entretenimento"
            token.contains("music") || token.contains("músic") -> "Música"
            token.contains("kid") || token.contains("infant") || token.contains("animat") || token.contains("cartoon") -> "Infantil"
            token.contains("docum") -> "Documentários"
            token.contains("educ") -> "Educação"
            token.contains("cultur") -> "Cultura"
            token.contains("business") || token.contains("negóc") || token.contains("econom") -> "Negócios"
            token.contains("scien") || token.contains("ciênc") || token.contains("tech") -> "Ciência"
            token.contains("relig") || token.contains("gospel") || token.contains("church") -> "Religioso"
            token.contains("comed") || token.contains("humor") -> "Comédia"
            token.contains("cook") || token.contains("culin") || token.contains("food") -> "Culinária"
            token.contains("life") || token.contains("estilo") || token.contains("family") || token.contains("relax") -> "Estilo de Vida"
            token.contains("travel") || token.contains("viag") || token.contains("outdoor") -> "Viagens"
            token.contains("weather") || token.contains("clima") || token.contains("tempo") -> "Clima"
            token.contains("classic") || token.contains("cláss") -> "Clássicos"
            token.contains("legislat") || token.contains("public") || token.contains("gov") || token.contains("públ") -> "Público"
            else -> token.replaceFirstChar { it.titlecase(Locale.ROOT) }.take(40)
        }
    }

    fun sortKey(normalizedCategory: String): Int {
        val idx = orderedCategories.indexOf(normalizedCategory)
        return if (idx >= 0) idx else orderedCategories.size
    }

    fun groupAndSort(channels: List<CloudSourceChannel>): List<Pair<String, List<CloudSourceChannel>>> =
        channels
            .groupBy { normalize(it.category) }
            .entries
            .sortedWith(compareBy({ sortKey(it.key) }, { it.key.lowercase(Locale.ROOT) }))
            .map { (cat, list) ->
                cat to list.sortedWith(compareByDescending<CloudSourceChannel> { it.hasStream }.thenBy { it.name.lowercase(Locale.ROOT) })
            }
}

object CloudSourceUtils {
    private val random = SecureRandom()
    private val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun generateSourceCode(): String {
        val suffix = buildString {
            repeat(4) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
        return "SRC-$suffix"
    }

    fun generateDocId(prefix: String = "src"): String {
        val suffix = buildString {
            repeat(12) { append(alphabet[random.nextInt(alphabet.length)].lowercaseChar()) }
        }
        return "${prefix}_${System.currentTimeMillis()}_$suffix"
    }

    fun buildSourceM3uExport(source: CloudSource, channels: List<CloudSourceChannel>): String = buildString {
        val grouped = ChannelCategoryCatalog.groupAndSort(
            channels.filter { it.hasStream && it.streamUrl.isNotBlank() }
        )
        appendLine("#EXTM3U x-source-code=\"${source.code}\" x-source-name=\"${source.name.replace("\"", "'")}\"")
        if (grouped.isNotEmpty()) {
            val summary = grouped.joinToString(", ") { (cat, list) -> "$cat (${list.size})" }
            appendLine("# Categorias: $summary")
        }
        grouped.forEach { (categoryName, items) ->
            appendLine()
            appendLine("# === $categoryName (${items.size}) ===")
            items.forEach { ch ->
                val attrs = buildString {
                    if (ch.tvgId.isNotBlank()) append(""" tvg-id="${ch.tvgId.replace("\"", "")}"""")
                    if (ch.logoUrl.isNotBlank()) append(""" tvg-logo="${ch.logoUrl.replace("\"", "")}"""")
                    if (ch.country.isNotBlank()) append(""" tvg-country="${ch.country.replace("\"", "")}"""")
                    append(""" group-title="${categoryName.replace("\"", "")}"""")
                    append(""" x-code="${ch.code}"""")
                }
                appendLine("#EXTINF:-1$attrs,${ch.name}")
                appendLine(ch.streamUrl)
            }
        }
    }

    fun buildSourceJsonExport(source: CloudSource, channels: List<CloudSourceChannel>): String {
        val e = StreamUtils::escapeJsonValue
        val grouped = ChannelCategoryCatalog.groupAndSort(channels)
        return buildString {
            appendLine("{")
            appendLine("""  "cloudSource": {""")
            appendLine("""    "id": "${e(source.id)}",""")
            appendLine("""    "code": "${e(source.code)}",""")
            appendLine("""    "name": "${e(source.name)}",""")
            appendLine("""    "country": "${e(source.country)}",""")
            appendLine("""    "category": "${e(source.category)}",""")
            appendLine("""    "status": "${e(source.status)}",""")
            appendLine("""    "channelCount": ${channels.size},""")
            appendLine("""    "openStreamCount": ${channels.count { it.hasStream }},""")
            appendLine("""    "catalogMetaCount": ${channels.count { !it.hasStream }},""")
            appendLine("""    "totalCategories": ${grouped.size}""")
            appendLine("  },")
            appendLine("""  "categories": {""")
            grouped.forEachIndexed { idx, (cat, items) ->
                val comma = if (idx < grouped.lastIndex) "," else ""
                appendLine("""    "${e(cat)}": ${items.size}$comma""")
            }
            appendLine("  },")
            appendLine("""  "channelsByCategory": {""")
            grouped.forEachIndexed { gIdx, (cat, items) ->
                val gComma = if (gIdx < grouped.lastIndex) "," else ""
                appendLine("""    "${e(cat)}": [""")
                items.forEachIndexed { idx, ch ->
                    val comma = if (idx < items.lastIndex) "," else ""
                    appendLine(
                        """      {"code":"${e(ch.code)}","name":"${e(ch.name)}","tvgId":"${e(ch.tvgId)}","country":"${e(ch.country)}","category":"${e(cat)}","network":"${e(ch.network)}","logoUrl":"${e(ch.logoUrl)}","website":"${e(ch.website)}","quality":"${e(ch.quality)}","hasStream":${ch.hasStream},"streamUrl":"${e(ch.streamUrl)}","status":"${e(ch.status)}"}$comma"""
                    )
                }
                appendLine("    ]$gComma")
            }
            appendLine("  }")
            append("}")
        }
    }
}
