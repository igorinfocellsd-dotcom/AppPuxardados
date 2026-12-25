package com.example.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class RestreamServerState(
    val isRunning: Boolean = false,
    val port: Int = 8888,
    val localIp: String = "127.0.0.1",
    val channelCount: Int = 0,
    val requestsServed: Int = 0,
    val startedAt: Long = 0L,
    val lastError: String? = null,
    val hitCountsByCode: Map<String, Int> = emptyMap(),
) {
    val baseUrl: String get() = "http://$localIp:$port"
    val playlistUrl: String get() = "$baseUrl/playlist.m3u8"
    val proxyPlaylistUrl: String get() = "$baseUrl/playlist-codes.m3u8"
    val jsonUrl: String get() = "$baseUrl/api/channels.json"
    val statusUrl: String get() = "$baseUrl/status"
}

/**
 * Lightweight embedded HTTP server running locally on the device's LAN to serve
 * the user's saved Restream Codes / public open HLS streams as a live M3U8/JSON source.
 */
class LocalRestreamServer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    private var channelsSnapshot: List<RestreamChannel> = emptyList()

    @Volatile
    private var channelsByCode: Map<String, RestreamChannel> = emptyMap()

    private val requestCounter = AtomicInteger(0)
    private val codeHits = ConcurrentHashMap<String, Int>()

    private val _state = MutableStateFlow(
        RestreamServerState(localIp = resolveLocalIpAddress())
    )
    val state: StateFlow<RestreamServerState> = _state.asStateFlow()

    fun updateChannels(channels: List<RestreamChannel>) {
        channelsSnapshot = channels
        channelsByCode = channels.associateBy { it.code.uppercase() }
        _state.update { it.copy(channelCount = channels.size) }
    }

    fun start(port: Int = _state.value.port): Result<Unit> {
        stop()
        val ip = resolveLocalIpAddress()
        return runCatching {
            val socket = ServerSocket(port)
            socket.reuseAddress = true
            serverSocket = socket
            requestCounter.set(0)
            _state.value = RestreamServerState(
                isRunning = true,
                port = port,
                localIp = ip,
                channelCount = channelsSnapshot.size,
                requestsServed = 0,
                startedAt = System.currentTimeMillis(),
                lastError = null,
                hitCountsByCode = codeHits.toMap(),
            )
            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch { handleClient(client) }
                    } catch (_: Exception) {
                        if (socket.isClosed) break
                    }
                }
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isRunning = false,
                    lastError = err.localizedMessage ?: "Não foi possível abrir a porta $port.",
                )
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        _state.update { it.copy(isRunning = false) }
    }

    fun setPort(port: Int) {
        if (!_state.value.isRunning) {
            _state.update { it.copy(port = port, lastError = null) }
        }
    }

    fun refreshIp() {
        _state.update { it.copy(localIp = resolveLocalIpAddress()) }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val path = parts.getOrNull(1)?.substringBefore('?') ?: "/"

            // Drain remaining request headers quickly
            var headerLine = reader.readLine()
            while (!headerLine.isNullOrEmpty()) {
                headerLine = reader.readLine()
            }

            val total = requestCounter.incrementAndGet()
            val out = OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)

            when {
                path == "/" || path == "/status" -> {
                    val sState = _state.value
                    val body = buildString {
                        appendLine("{")
                        appendLine("""  "service": "StreamPulse Restream Source",""")
                        appendLine("""  "status": "running",""")
                        appendLine("""  "channelCount": ${channelsSnapshot.size},""")
                        appendLine("""  "requestsServed": $total,""")
                        appendLine("""  "playlistUrl": "${sState.playlistUrl}",""")
                        appendLine("""  "proxyPlaylistUrl": "${sState.proxyPlaylistUrl}",""")
                        appendLine("""  "jsonUrl": "${sState.jsonUrl}"""")
                        append("}")
                    }
                    writeResponse(out, 200, "OK", "application/json; charset=utf-8", body)
                }

                path == "/playlist.m3u" || path == "/playlist.m3u8" -> {
                    val body = StreamUtils.buildM3uExport(channelsSnapshot)
                    writeResponse(out, 200, "OK", "application/vnd.apple.mpegurl; charset=utf-8", body)
                }

                path == "/playlist-codes.m3u" || path == "/playlist-codes.m3u8" -> {
                    val base = _state.value.baseUrl
                    val body = StreamUtils.buildM3uExportWithBase(channelsSnapshot, base)
                    writeResponse(out, 200, "OK", "application/vnd.apple.mpegurl; charset=utf-8", body)
                }

                path == "/api/channels.json" -> {
                    val body = StreamUtils.buildJsonExport(channelsSnapshot)
                    writeResponse(out, 200, "OK", "application/json; charset=utf-8", body)
                }

                path.startsWith("/r/", ignoreCase = true) -> {
                    val code = path.substringAfter("/r/").substringBefore('/').uppercase()
                    val channel = channelsByCode[code]
                    if (channel != null && channel.streamUrl.startsWith("http", true)) {
                        val updatedHit = (codeHits[code] ?: 0) + 1
                        codeHits[code] = updatedHit
                        val redirectHeaders = buildString {
                            append("HTTP/1.1 302 Found\r\n")
                            append("Location: ${channel.streamUrl}\r\n")
                            append("Access-Control-Allow-Origin: *\r\n")
                            append("Cache-Control: no-store\r\n")
                            append("Content-Length: 0\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        out.write(redirectHeaders)
                        out.flush()
                    } else {
                        writeResponse(
                            out,
                            404,
                            "Not Found",
                            "application/json; charset=utf-8",
                            """{"error":"Código restream não encontrado","code":"$code"}""",
                        )
                    }
                }

                else -> {
                    writeResponse(
                        out,
                        404,
                        "Not Found",
                        "application/json; charset=utf-8",
                        """{"error":"Endpoint não encontrado","endpoints":["/playlist.m3u8","/playlist-codes.m3u8","/api/channels.json","/status","/r/{CODE}"]}""",
                    )
                }
            }

            _state.update {
                it.copy(
                    requestsServed = total,
                    hitCountsByCode = codeHits.toMap(),
                )
            }
        }
    }

    private fun writeResponse(
        out: OutputStreamWriter,
        code: Int,
        status: String,
        contentType: String,
        body: String,
    ) {
        val bytesLen = body.toByteArray(Charsets.UTF_8).size
        out.write("HTTP/1.1 $code $status\r\n")
        out.write("Content-Type: $contentType\r\n")
        out.write("Access-Control-Allow-Origin: *\r\n")
        out.write("Cache-Control: no-cache\r\n")
        out.write("Content-Length: $bytesLen\r\n")
        out.write("Connection: close\r\n\r\n")
        out.write(body)
        out.flush()
    }

    companion object {
        fun resolveLocalIpAddress(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val nif = interfaces.nextElement()
                    if (!nif.isUp || nif.isLoopback) continue
                    val addrs = nif.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val host = addr.hostAddress
                            if (!host.isNullOrEmpty()) return host
                        }
                    }
                }
                "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }
    }
}
