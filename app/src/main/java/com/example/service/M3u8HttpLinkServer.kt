package com.example.service

import android.content.Context
import com.example.data.CloudSource
import com.example.data.CloudSourceChannel
import com.example.data.CloudSourceUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class M3u8PlaylistEntry(
    val sourceId: String,
    val code: String,
    val name: String,
    val token: String,
    val m3uContent: String,
    val openCount: Int,
    val updatedAt: Long,
)

data class M3u8ServerState(
    val isRunning: Boolean = false,
    val port: Int = 8787,
    val lanIp: String = "",
    val requestCount: Long = 0L,
    val lastRequestAt: Long = 0L,
    val lastError: String? = null,
    val activeSourceIds: Set<String> = emptySet(),
    val tokensBySourceId: Map<String, String> = emptyMap(),
)

object M3u8HttpLinkServer {
    private const val DEFAULT_PORT = 8787
    private const val PREFS_NAME = "streampulse_m3u8_links"
    private const val TOKEN_PREFIX = "token_"
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()
    private val validPathRegex = Regex("""^/([A-Za-z0-9_-]{3,40})-([A-Za-z0-9]{6,16})\.m3u8(?:\?.*)?$""", RegexOption.IGNORE_CASE)

    private val lock = Any()
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null

    private val playlistsByKey = ConcurrentHashMap<String, M3u8PlaylistEntry>()
    private val playlistsBySourceId = ConcurrentHashMap<String, M3u8PlaylistEntry>()

    private val _state = MutableStateFlow(M3u8ServerState())
    val state: StateFlow<M3u8ServerState> = _state.asStateFlow()

    fun getOrCreateToken(context: Context, sourceId: String): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "$TOKEN_PREFIX$sourceId"
        val existing = prefs.getString(key, null)
        if (!existing.isNullOrBlank() && existing.length >= 6) {
            updateTokenState(sourceId, existing)
            return existing
        }
        val created = generateToken()
        prefs.edit().putString(key, created).apply()
        updateTokenState(sourceId, created)
        return created
    }

    fun regenerateToken(context: Context, source: CloudSource, channels: List<CloudSourceChannel>): String {
        val m3u = CloudSourceUtils.buildSourceM3uExport(source, channels)
        val openCount = channels.count { it.hasStream && it.streamUrl.isNotBlank() }
        return regenerateRawToken(context, source.id, source.code, source.name, m3u, openCount)
    }

    fun regenerateRawToken(
        context: Context,
        playlistId: String,
        code: String,
        name: String,
        m3uContent: String,
        openCount: Int,
    ): String {
        val newToken = generateToken()
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("$TOKEN_PREFIX$playlistId", newToken)
            .apply()
        updateRawPlaylist(context, playlistId, code, name, m3uContent, openCount, explicitToken = newToken)
        return newToken
    }

    fun updatePlaylist(
        context: Context,
        source: CloudSource,
        channels: List<CloudSourceChannel>,
        explicitToken: String? = null,
    ) {
        val openCount = channels.count { it.hasStream && it.streamUrl.isNotBlank() }
        val m3u = CloudSourceUtils.buildSourceM3uExport(source, channels)
        updateRawPlaylist(context, source.id, source.code, source.name, m3u, openCount, explicitToken)
    }

    fun updateRawPlaylist(
        context: Context,
        playlistId: String,
        code: String,
        name: String,
        m3uContent: String,
        openCount: Int,
        explicitToken: String? = null,
    ): String {
        val token = explicitToken ?: getOrCreateToken(context, playlistId)
        val cleanCode = sanitizeCode(code)
        val entry = M3u8PlaylistEntry(
            sourceId = playlistId,
            code = cleanCode,
            name = name,
            token = token,
            m3uContent = m3uContent,
            openCount = openCount,
            updatedAt = System.currentTimeMillis(),
        )

        // Remove old token key for this source if regenerated
        playlistsBySourceId[playlistId]?.let { old ->
            val oldKey = "${old.code}-${old.token}".lowercase()
            playlistsByKey.remove(oldKey)
        }

        val newKey = "$cleanCode-$token".lowercase()
        playlistsBySourceId[playlistId] = entry
        playlistsByKey[newKey] = entry

        _state.update {
            it.copy(
                lanIp = detectLanIpv4().ifBlank { it.lanIp },
                activeSourceIds = playlistsBySourceId.keys.toSet(),
                tokensBySourceId = it.tokensBySourceId + (playlistId to token),
            )
        }
        return token
    }

    fun removePlaylist(sourceId: String) {
        playlistsBySourceId.remove(sourceId)?.let { old ->
            playlistsByKey.remove("${old.code}-${old.token}".lowercase())
        }
        _state.update { it.copy(activeSourceIds = playlistsBySourceId.keys.toSet()) }
    }

    fun buildLocalUrl(sourceCode: String, token: String, port: Int = _state.value.port): String {
        val cleanCode = sanitizeCode(sourceCode)
        return "http://127.0.0.1:$port/$cleanCode-$token.m3u8"
    }

    fun buildLanUrl(sourceCode: String, token: String, port: Int = _state.value.port, ip: String = _state.value.lanIp): String {
        val cleanCode = sanitizeCode(sourceCode)
        val resolvedIp = ip.ifBlank { detectLanIpv4() }
        return if (resolvedIp.isNotBlank()) "http://$resolvedIp:$port/$cleanCode-$token.m3u8" else ""
    }

    fun startServer(): Result<Int> = synchronized(lock) {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) {
            _state.update { it.copy(isRunning = true, lanIp = detectLanIpv4(), lastError = null) }
            return Result.success(existing.localPort)
        }

        return runCatching {
            val socket = try {
                ServerSocket(DEFAULT_PORT)
            } catch (_: Exception) {
                ServerSocket(0)
            }
            socket.reuseAddress = true
            val boundPort = socket.localPort
            val pool = Executors.newFixedThreadPool(8)
            serverSocket = socket
            workerPool = pool

            val thread = Thread({
                while (!socket.isClosed) {
                    try {
                        val client = socket.accept()
                        pool.execute { handleClient(client) }
                    } catch (_: SocketException) {
                        break
                    } catch (_: Exception) {
                        // Keep serving other connections
                    }
                }
            }, "StreamPulse-M3U8-HTTP").apply {
                isDaemon = true
                start()
            }
            acceptThread = thread

            _state.update {
                it.copy(
                    isRunning = true,
                    port = boundPort,
                    lanIp = detectLanIpv4(),
                    lastError = null,
                    activeSourceIds = playlistsBySourceId.keys.toSet(),
                )
            }
            boundPort
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isRunning = false,
                    lastError = err.localizedMessage ?: "Falha ao iniciar servidor de link M3U8.",
                )
            }
        }
    }

    fun stopServer(clearPlaylists: Boolean = false) = synchronized(lock) {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        workerPool?.shutdownNow()
        workerPool = null
        if (clearPlaylists) {
            playlistsByKey.clear()
            playlistsBySourceId.clear()
        }
        _state.update {
            it.copy(
                isRunning = false,
                activeSourceIds = if (clearPlaylists) emptySet() else it.activeSourceIds,
            )
        }
    }

    fun refreshLanIp() {
        _state.update { it.copy(lanIp = detectLanIpv4()) }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 5000
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                if (requestLine.length > 2048) {
                    writePlainResponse(client, 400, "Bad Request", "Request line too long.")
                    return
                }

                // Consume bounded headers
                var bytesRead = requestLine.length
                while (bytesRead < 8192) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    bytesRead += line.length
                }

                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    writePlainResponse(client, 400, "Bad Request", "Invalid HTTP request.")
                    return
                }
                val method = parts[0].uppercase()
                val rawPath = parts[1]

                if (method != "GET" && method != "HEAD") {
                    writePlainResponse(client, 405, "Method Not Allowed", "Use GET or HEAD.")
                    return
                }

                val match = validPathRegex.matchEntire(rawPath)
                if (match == null) {
                    writePlainResponse(client, 404, "Not Found", "Playlist nao encontrada.")
                    return
                }

                val lookupKey = "${match.groupValues[1]}-${match.groupValues[2]}".lowercase()
                val entry = playlistsByKey[lookupKey]
                if (entry == null) {
                    writePlainResponse(client, 404, "Not Found", "Link expirado ou fonte removida.")
                    return
                }

                val bodyBytes = entry.m3uContent.toByteArray(Charsets.UTF_8)
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/vnd.apple.mpegurl; charset=utf-8\r\n")
                    append("Content-Disposition: inline; filename=\"${entry.code}.m3u8\"\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
                    append("Content-Length: ${bodyBytes.size}\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)

                val out = client.getOutputStream()
                out.write(headers)
                if (method == "GET") {
                    out.write(bodyBytes)
                }
                out.flush()

                _state.update {
                    it.copy(
                        requestCount = it.requestCount + 1L,
                        lastRequestAt = System.currentTimeMillis(),
                    )
                }
            } catch (_: Exception) {
                // Ignore abruptly closed player probes
            }
        }
    }

    private fun writePlainResponse(socket: Socket, code: Int, reason: String, message: String) {
        val body = message.toByteArray(Charsets.UTF_8)
        val response = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        val out = socket.getOutputStream()
        out.write(response)
        out.write(body)
        out.flush()
    }

    private fun updateTokenState(sourceId: String, token: String) {
        _state.update {
            it.copy(tokensBySourceId = it.tokensBySourceId + (sourceId to token))
        }
    }

    private fun sanitizeCode(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "SRC" }.take(24)

    private fun generateToken(): String = buildString {
        repeat(8) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
    }

    fun detectLanIpv4(): String = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        val candidates = mutableListOf<String>()
        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
            for (addr in iface.inetAddresses.toList()) {
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val host = addr.hostAddress.orEmpty()
                    if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                        candidates.add(host)
                    }
                }
            }
        }
        candidates.firstOrNull().orEmpty()
    }.getOrDefault("")
}
