package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.SecureRandom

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
        appendLine("#EXTM3U x-source-code=\"${source.code}\" x-source-name=\"${source.name.replace("\"", "'")}\"")
        channels.filter { it.hasStream && it.streamUrl.isNotBlank() }.forEach { ch ->
            val attrs = buildString {
                if (ch.tvgId.isNotBlank()) append(""" tvg-id="${ch.tvgId.replace("\"", "")}"""")
                if (ch.logoUrl.isNotBlank()) append(""" tvg-logo="${ch.logoUrl.replace("\"", "")}"""")
                if (ch.country.isNotBlank()) append(""" tvg-country="${ch.country.replace("\"", "")}"""")
                append(""" group-title="${ch.category.replace("\"", "")}"""")
                append(""" x-code="${ch.code}"""")
            }
            appendLine("#EXTINF:-1$attrs,${ch.name}")
            appendLine(ch.streamUrl)
        }
    }

    fun buildSourceJsonExport(source: CloudSource, channels: List<CloudSourceChannel>): String {
        val e = StreamUtils::escapeJsonValue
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
            appendLine("""    "catalogMetaCount": ${channels.count { !it.hasStream }}""")
            appendLine("  },")
            appendLine("""  "channels": [""")
            channels.forEachIndexed { idx, ch ->
                val comma = if (idx < channels.lastIndex) "," else ""
                appendLine(
                    """    {"code":"${e(ch.code)}","name":"${e(ch.name)}","tvgId":"${e(ch.tvgId)}","country":"${e(ch.country)}","category":"${e(ch.category)}","network":"${e(ch.network)}","logoUrl":"${e(ch.logoUrl)}","website":"${e(ch.website)}","quality":"${e(ch.quality)}","hasStream":${ch.hasStream},"streamUrl":"${e(ch.streamUrl)}","status":"${e(ch.status)}"}$comma"""
                )
            }
            appendLine("  ]")
            append("}")
        }
    }
}
