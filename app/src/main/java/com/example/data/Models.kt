package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AppTab(val label: String) {
    DASHBOARD("Painel"),
    CAPTURE("Navegador"),
    SOURCE("Fonte"),
    CODES("Códigos"),
    INSPECTOR("Inspetor"),
}

enum class StreamStatus(val label: String) {
    UNKNOWN("Pendente"),
    ONLINE("Online"),
    OFFLINE("Offline"),
    ENCRYPTED("Protegido"),
    ERROR("Erro"),
}

object StreamCategories {
    val ALL = listOf("Todos", "Ao Vivo", "VOD", "Testes", "Eventos", "Áudio", "Geral")
    val EDITABLE = listOf("Ao Vivo", "VOD", "Testes", "Eventos", "Áudio", "Geral")
}

@Entity(tableName = "restream_channels")
data class RestreamChannel(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val code: String,
    val streamUrl: String,
    val category: String = "Geral",
    val sourceHost: String = "",
    val status: String = StreamStatus.UNKNOWN.name,
    val resolution: String = "",
    val bandwidthKbps: Int = 0,
    val isLive: Boolean = false,
    val latencyMs: Long = 0L,
    val httpCode: Int = 0,
    val lastCheckedAt: Long = 0L,
    val notes: String = "",
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val tvgId: String = "",
    val logoUrl: String = "",
    val country: String = "",
) {
    fun statusEnum(): StreamStatus =
        runCatching { StreamStatus.valueOf(status) }.getOrDefault(StreamStatus.UNKNOWN)
}

@Entity(tableName = "captured_streams")
data class CapturedStream(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val pageTitle: String = "",
    val pageUrl: String = "",
    val format: String = "M3U8",
    val detectedAt: Long = System.currentTimeMillis(),
    val sourceMethod: String = "WebView",
)

data class HlsVariant(
    val url: String,
    val resolution: String = "",
    val bandwidthBps: Long = 0L,
    val frameRate: String = "",
    val codecs: String = "",
    val label: String = "",
)

data class HlsMediaTrack(
    val type: String,
    val name: String,
    val language: String,
    val uri: String,
    val isDefault: Boolean,
)

data class HlsManifestReport(
    val sourceUrl: String,
    val httpCode: Int,
    val latencyMs: Long,
    val contentType: String,
    val isValidHls: Boolean,
    val isMasterPlaylist: Boolean,
    val isLive: Boolean,
    val isEncrypted: Boolean,
    val encryptionMethod: String = "",
    val hlsVersion: String = "",
    val targetDurationSec: String = "",
    val segmentCount: Int = 0,
    val totalDurationSec: Double = 0.0,
    val variants: List<HlsVariant> = emptyList(),
    val mediaTracks: List<HlsMediaTrack> = emptyList(),
    val rawManifest: String = "",
    val errorMessage: String? = null,
)

data class QuickBookmark(
    val title: String,
    val subtitle: String,
    val url: String,
    val isDirectStream: Boolean = false,
)

data class PlayerTarget(
    val title: String,
    val url: String,
    val code: String = "",
    val category: String = "",
    val isLive: Boolean = false,
)

object PublicTestCatalog {
    val bookmarks = listOf(
        QuickBookmark(
            title = "Mux HLS Demo",
            subtitle = "Stream adaptativo Big Buck Bunny (público)",
            url = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            isDirectStream = true,
        ),
        QuickBookmark(
            title = "Tears of Steel",
            subtitle = "VOD 1080p aberto (Blender Foundation)",
            url = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
            isDirectStream = true,
        ),
        QuickBookmark(
            title = "Apple BipBop",
            subtitle = "Fluxo oficial de teste HLS Apple",
            url = "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
            isDirectStream = true,
        ),
        QuickBookmark(
            title = "HLS.js Demo Page",
            subtitle = "Página web para testar captura automática",
            url = "https://hlsjs.video-dev.org/demo/",
            isDirectStream = false,
        ),
        QuickBookmark(
            title = "Mux Test Streams",
            subtitle = "Índice web de links .m3u8 abertos",
            url = "https://test-streams.mux.dev/",
            isDirectStream = false,
        ),
        QuickBookmark(
            title = "Shaka Player Demo",
            subtitle = "Referência pública de streaming web",
            url = "https://shaka-player-demo.appspot.com/",
            isDirectStream = false,
        ),
    )

    val seedChannels = listOf(
        RestreamChannel(
            name = "Big Buck Bunny (Demo)",
            code = "RST-MUX1",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            category = "Testes",
            sourceHost = "test-streams.mux.dev",
            status = StreamStatus.ONLINE.name,
            resolution = "1920x1080",
            bandwidthKbps = 6500,
            isLive = false,
            notes = "Stream HLS adaptativo público para validação de restream e player.",
            isFavorite = true,
        ),
        RestreamChannel(
            name = "Tears of Steel VOD",
            code = "RST-TOS2",
            streamUrl = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
            category = "VOD",
            sourceHost = "demo.unified-streaming.com",
            status = StreamStatus.ONLINE.name,
            resolution = "1280x534",
            bandwidthKbps = 2200,
            isLive = false,
            notes = "Stream de demonstração aberto (Creative Commons).",
        ),
        RestreamChannel(
            name = "Apple fMP4 Master",
            code = "RST-APL3",
            streamUrl = "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
            category = "Testes",
            sourceHost = "devstreaming-cdn.apple.com",
            status = StreamStatus.UNKNOWN.name,
            resolution = "1920x1080",
            bandwidthKbps = 6000,
            isLive = false,
            notes = "Playlist master oficial HLS com múltiplas faixas e legendas.",
        ),
    )
}
