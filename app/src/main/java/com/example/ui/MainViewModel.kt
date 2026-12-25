package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AppTab
import com.example.data.CapturedStream
import com.example.data.CatalogAccessFilter
import com.example.data.HlsManifestReport
import com.example.data.InternetScannerService
import com.example.data.LocalRestreamServer
import com.example.data.OpenDirectorySources
import com.example.data.PlayerTarget
import com.example.data.PublicDirectorySource
import com.example.data.RestreamChannel
import com.example.data.RestreamServerState
import com.example.data.ScanMode
import com.example.data.ScanProgress
import com.example.data.ScannedStreamItem
import com.example.data.StreamRepository
import com.example.data.StreamStatus
import com.example.data.StreamUtils
import com.example.data.TvCatalogStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BrowserSessionStream(
    val url: String,
    val format: String,
    val pageTitle: String,
    val pageUrl: String,
    val timestamp: Long = System.currentTimeMillis(),
)

data class AppUiState(
    val activeTab: AppTab = AppTab.DASHBOARD,
    val playerTarget: PlayerTarget? = null,
    val searchQuery: String = "",
    val selectedCategory: String = "Todos",
    val checkingChannelIds: Set<Long> = emptySet(),
    val isCheckingAll: Boolean = false,
    val inspectorUrl: String = "",
    val inspectorLoading: Boolean = false,
    val inspectorReport: HlsManifestReport? = null,
    val browserUrl: String = "https://hlsjs.video-dev.org/demo/",
    val isScanningPage: Boolean = false,
    val sessionCaptured: List<BrowserSessionStream> = emptyList(),
    val snackbarMessage: String? = null,
    val pendingSaveUrl: String? = null,
    val pendingSaveTitle: String? = null,
    val captureSubTab: Int = 0,
    val scanMode: ScanMode = ScanMode.TV_CATALOG,
    val scanQuery: String = "",
    val selectedDirectory: PublicDirectorySource = OpenDirectorySources.sources.first(),
    val selectedCatalogCountry: String = "BR",
    val selectedCatalogCategory: String = "all",
    val catalogAccessFilter: CatalogAccessFilter = CatalogAccessFilter.ALL,
    val catalogStats: TvCatalogStats? = null,
    val verifyOnline: Boolean = false,
    val scanProgress: ScanProgress = ScanProgress(),
    val scanResults: List<ScannedStreamItem> = emptyList(),
    val isBuildingSource: Boolean = false,
    val sourceBuildStatus: String = "",
    val catalogMetadataExport: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StreamRepository(
        context = application,
        dao = AppDatabase.getInstance(application).streamDao(),
    )
    private val internetScanner = InternetScannerService()
    private val localServer = LocalRestreamServer()
    private var scanJob: Job? = null

    val serverState: StateFlow<RestreamServerState> = localServer.state

    val channels: StateFlow<List<RestreamChannel>> = repository.channelsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val capturedHistory: StateFlow<List<CapturedStream>> = repository.capturedFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val darkTheme: StateFlow<Boolean> = repository.darkThemeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val desktopUa: StateFlow<Boolean> = repository.desktopUaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeedData()
        }
        viewModelScope.launch {
            repository.channelsFlow.collect { list ->
                localServer.updateChannels(list)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        localServer.stop()
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleTheme() {
        viewModelScope.launch {
            repository.setDarkTheme(!darkTheme.value)
        }
    }

    fun toggleDesktopUa() {
        viewModelScope.launch {
            repository.setDesktopUa(!desktopUa.value)
            showMessage(if (!desktopUa.value) "Modo Desktop ativado" else "Modo Mobile ativado")
        }
    }

    fun updateSearch(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun openPlayer(
        title: String,
        url: String,
        code: String = "",
        category: String = "",
        isLive: Boolean = false,
    ) {
        _uiState.update {
            it.copy(
                playerTarget = PlayerTarget(
                    title = title.ifEmpty { "Stream HLS" },
                    url = url.trim(),
                    code = code,
                    category = category,
                    isLive = isLive,
                )
            )
        }
    }

    fun closePlayer() {
        _uiState.update { it.copy(playerTarget = null) }
    }

    fun requestSaveDialog(url: String, title: String = "") {
        _uiState.update { it.copy(pendingSaveUrl = url, pendingSaveTitle = title) }
    }

    fun clearPendingSave() {
        _uiState.update { it.copy(pendingSaveUrl = null, pendingSaveTitle = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun saveChannel(
        id: Long = 0L,
        name: String,
        code: String,
        streamUrl: String,
        category: String,
        notes: String,
        isFavorite: Boolean = false,
    ) {
        val cleanUrl = streamUrl.trim()
        val cleanName = name.trim().ifEmpty { StreamUtils.extractHost(cleanUrl).ifEmpty { "Novo Canal" } }
        val cleanCode = code.trim().uppercase().ifEmpty { StreamUtils.generateRestreamCode() }
        if (cleanUrl.isEmpty()) {
            showMessage("Informe a URL M3U8 do stream.")
            return
        }
        viewModelScope.launch {
            val existing = channels.value.find { it.id == id }
            val entity = if (existing != null) {
                existing.copy(
                    name = cleanName,
                    code = cleanCode,
                    streamUrl = cleanUrl,
                    category = category,
                    sourceHost = StreamUtils.extractHost(cleanUrl),
                    notes = notes.trim(),
                    isFavorite = isFavorite,
                )
            } else {
                RestreamChannel(
                    name = cleanName,
                    code = cleanCode,
                    streamUrl = cleanUrl,
                    category = category,
                    sourceHost = StreamUtils.extractHost(cleanUrl),
                    notes = notes.trim(),
                    isFavorite = isFavorite,
                )
            }
            repository.saveChannel(entity)
            showMessage(if (existing != null) "Código $cleanCode atualizado" else "Código $cleanCode salvo")
        }
    }

    fun toggleFavorite(channel: RestreamChannel) {
        viewModelScope.launch {
            repository.updateChannel(channel.copy(isFavorite = !channel.isFavorite))
        }
    }

    fun deleteChannel(channel: RestreamChannel) {
        viewModelScope.launch {
            repository.deleteChannel(channel.id)
            showMessage("Código ${channel.code} removido")
        }
    }

    fun checkChannelStatus(channel: RestreamChannel) {
        if (_uiState.value.checkingChannelIds.contains(channel.id)) return
        viewModelScope.launch {
            _uiState.update { it.copy(checkingChannelIds = it.checkingChannelIds + channel.id) }
            val report = repository.inspectManifest(channel.streamUrl)
            val newStatus = when {
                report.httpCode == 0 || report.httpCode >= 400 -> StreamStatus.OFFLINE
                report.isEncrypted -> StreamStatus.ENCRYPTED
                report.isValidHls -> StreamStatus.ONLINE
                else -> StreamStatus.ERROR
            }
            val topVariant = report.variants.firstOrNull()
            val updated = channel.copy(
                status = newStatus.name,
                resolution = topVariant?.resolution?.ifEmpty { channel.resolution } ?: channel.resolution,
                bandwidthKbps = if ((topVariant?.bandwidthBps ?: 0L) > 0) {
                    ((topVariant?.bandwidthBps ?: 0L) / 1000L).toInt()
                } else channel.bandwidthKbps,
                isLive = report.isLive,
                latencyMs = report.latencyMs,
                httpCode = report.httpCode,
                lastCheckedAt = System.currentTimeMillis(),
            )
            repository.updateChannel(updated)
            _uiState.update { it.copy(checkingChannelIds = it.checkingChannelIds - channel.id) }
            showMessage("${channel.code}: ${newStatus.label} (${report.latencyMs}ms)")
        }
    }

    fun checkAllChannels() {
        val list = channels.value
        if (list.isEmpty() || _uiState.value.isCheckingAll) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingAll = true) }
            var onlineCount = 0
            list.forEach { channel ->
                _uiState.update { it.copy(checkingChannelIds = it.checkingChannelIds + channel.id) }
                val report = repository.inspectManifest(channel.streamUrl)
                val newStatus = when {
                    report.httpCode == 0 || report.httpCode >= 400 -> StreamStatus.OFFLINE
                    report.isEncrypted -> StreamStatus.ENCRYPTED
                    report.isValidHls -> StreamStatus.ONLINE
                    else -> StreamStatus.ERROR
                }
                if (newStatus == StreamStatus.ONLINE || newStatus == StreamStatus.ENCRYPTED) {
                    onlineCount++
                }
                val topVariant = report.variants.firstOrNull()
                repository.updateChannel(
                    channel.copy(
                        status = newStatus.name,
                        resolution = topVariant?.resolution?.ifEmpty { channel.resolution } ?: channel.resolution,
                        bandwidthKbps = if ((topVariant?.bandwidthBps ?: 0L) > 0) {
                            ((topVariant?.bandwidthBps ?: 0L) / 1000L).toInt()
                        } else channel.bandwidthKbps,
                        isLive = report.isLive,
                        latencyMs = report.latencyMs,
                        httpCode = report.httpCode,
                        lastCheckedAt = System.currentTimeMillis(),
                    )
                )
                _uiState.update { it.copy(checkingChannelIds = it.checkingChannelIds - channel.id) }
            }
            _uiState.update { it.copy(isCheckingAll = false) }
            showMessage("Verificação concluída: $onlineCount/${list.size} acessíveis")
        }
    }

    fun importM3uText(rawText: String, baseUrl: String = "") {
        val parsed = StreamUtils.parseM3uPlaylistText(rawText, baseUrl)
        if (parsed.isEmpty()) {
            showMessage("Nenhum link válido encontrado no texto M3U.")
            return
        }
        viewModelScope.launch {
            repository.saveChannels(parsed)
            showMessage("${parsed.size} código(s) importado(s) com sucesso")
        }
    }

    fun importM3uFromUrl(url: String) {
        viewModelScope.launch {
            val result = repository.fetchRawText(url)
            result.onSuccess { text ->
                val parsed = StreamUtils.parseM3uPlaylistText(text, url)
                if (parsed.isEmpty()) {
                    if (StreamUtils.isStreamUrl(url)) {
                        saveChannel(
                            name = StreamUtils.extractHost(url).ifEmpty { "Canal HLS" },
                            code = StreamUtils.generateRestreamCode(),
                            streamUrl = url,
                            category = "Geral",
                            notes = "Importado via URL direta.",
                        )
                    } else {
                        showMessage("Nenhuma entrada de stream encontrada nessa URL.")
                    }
                } else {
                    repository.saveChannels(parsed)
                    showMessage("${parsed.size} canal(is) importado(s) da lista")
                }
            }.onFailure { err ->
                showMessage("Falha ao baixar lista: ${err.localizedMessage ?: "erro"}")
            }
        }
    }

    fun updateInspectorUrl(url: String) {
        _uiState.update { it.copy(inspectorUrl = url) }
    }

    fun inspectUrl(url: String, switchToTab: Boolean = false) {
        val clean = url.trim()
        if (clean.isEmpty()) {
            showMessage("Cole uma URL .m3u8 para inspecionar.")
            return
        }
        _uiState.update {
            it.copy(
                inspectorUrl = clean,
                inspectorLoading = true,
                activeTab = if (switchToTab) AppTab.INSPECTOR else it.activeTab,
            )
        }
        viewModelScope.launch {
            val report = repository.inspectManifest(clean)
            _uiState.update { it.copy(inspectorLoading = false, inspectorReport = report) }
        }
    }

    fun updateBrowserUrl(url: String) {
        _uiState.update { it.copy(browserUrl = url) }
    }

    fun openInBrowser(url: String) {
        _uiState.update {
            it.copy(
                browserUrl = StreamUtils.normalizeUrl(url),
                activeTab = AppTab.CAPTURE,
            )
        }
    }

    fun onWebStreamIntercepted(url: String, pageTitle: String, pageUrl: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        val current = _uiState.value.sessionCaptured
        if (current.none { it.url == clean }) {
            val entry = BrowserSessionStream(
                url = clean,
                format = StreamUtils.detectStreamFormat(clean),
                pageTitle = pageTitle.ifEmpty { StreamUtils.extractHost(pageUrl).ifEmpty { "Web" } },
                pageUrl = pageUrl,
            )
            _uiState.update { state ->
                state.copy(sessionCaptured = (listOf(entry) + state.sessionCaptured).take(50))
            }
            viewModelScope.launch {
                repository.recordCapturedStream(clean, pageTitle, pageUrl, "WebView")
            }
        }
    }

    fun clearSessionCaptured() {
        _uiState.update { it.copy(sessionCaptured = emptyList()) }
    }

    fun deleteCaptured(id: Long) {
        viewModelScope.launch {
            repository.deleteCaptured(id)
        }
    }

    fun clearAllCapturedHistory() {
        viewModelScope.launch {
            repository.clearCapturedHistory()
            _uiState.update { it.copy(sessionCaptured = emptyList()) }
            showMessage("Histórico de captura limpo")
        }
    }

    fun scanPageForStreams(rawUrl: String) {
        val target = StreamUtils.normalizeUrl(rawUrl)
        if (target.isEmpty()) return
        _uiState.update { it.copy(isScanningPage = true, browserUrl = target) }
        viewModelScope.launch {
            val result = repository.scanPageForStreams(target)
            _uiState.update { it.copy(isScanningPage = false) }
            result.onSuccess { links ->
                if (links.isEmpty()) {
                    showMessage("Nenhum link .m3u8 direto encontrado no HTML. Navegue pela página para captura em tempo real.")
                } else {
                    val host = StreamUtils.extractHost(target)
                    val newEntries = links.map { link ->
                        BrowserSessionStream(
                            url = link,
                            format = StreamUtils.detectStreamFormat(link),
                            pageTitle = "Scan: $host",
                            pageUrl = target,
                        )
                    }
                    _uiState.update { state ->
                        val existingUrls = state.sessionCaptured.map { it.url }.toSet()
                        val merged = newEntries.filter { it.url !in existingUrls } + state.sessionCaptured
                        state.copy(sessionCaptured = merged.take(80))
                    }
                    links.forEach { link ->
                        repository.recordCapturedStream(link, "Scan: $host", target, "Scanner HTML")
                    }
                    showMessage("${links.size} link(s) de stream detectado(s)!")
                }
            }.onFailure { err ->
                showMessage("Erro ao escanear: ${err.localizedMessage ?: "falha"}")
            }
        }
    }

    fun buildM3uExportText(): String = StreamUtils.buildM3uExport(channels.value)

    fun buildJsonExportText(): String = StreamUtils.buildJsonExport(channels.value)

    fun selectCaptureSubTab(index: Int) {
        _uiState.update { it.copy(captureSubTab = index) }
    }

    fun openGlobalScan() {
        _uiState.update {
            it.copy(
                activeTab = AppTab.CAPTURE,
                captureSubTab = 1,
            )
        }
    }

    fun updateScanMode(mode: ScanMode) {
        _uiState.update { it.copy(scanMode = mode) }
    }

    fun updateScanQuery(query: String) {
        _uiState.update { it.copy(scanQuery = query) }
        if (_uiState.value.scanMode == ScanMode.TV_CATALOG && internetScanner.hasCachedCatalog()) {
            applyCachedCatalogFilter()
        }
    }

    fun selectScanDirectory(source: PublicDirectorySource) {
        _uiState.update { it.copy(selectedDirectory = source) }
    }

    fun selectCatalogCountry(code: String) {
        _uiState.update { it.copy(selectedCatalogCountry = code) }
        applyCachedCatalogFilter()
    }

    fun selectCatalogCategory(categoryId: String) {
        _uiState.update { it.copy(selectedCatalogCategory = categoryId) }
        applyCachedCatalogFilter()
    }

    fun selectCatalogAccessFilter(filter: CatalogAccessFilter) {
        _uiState.update { it.copy(catalogAccessFilter = filter) }
        applyCachedCatalogFilter()
    }

    private fun applyCachedCatalogFilter() {
        val state = _uiState.value
        val result = internetScanner.filterCachedCatalog(
            countryCode = state.selectedCatalogCountry,
            categoryId = state.selectedCatalogCategory,
            accessFilter = state.catalogAccessFilter,
            keyword = state.scanQuery,
        ) ?: return
        val (items, stats) = result
        _uiState.update {
            it.copy(
                scanResults = items,
                catalogStats = stats,
                scanProgress = ScanProgress(
                    isRunning = false,
                    foundCount = items.size,
                    statusText = "Filtro aplicado: ${stats.totalMatched} canal(is) (${stats.openStreamCount} abertos, ${stats.catalogOnlyCount} catálogo/fechados).",
                ),
            )
        }
    }

    fun updateVerifyOnline(enabled: Boolean) {
        _uiState.update { it.copy(verifyOnline = enabled) }
    }

    fun startGlobalScan(forceRefresh: Boolean = false) {
        scanJob?.cancel()
        val state = _uiState.value
        _uiState.update {
            it.copy(
                scanResults = if (state.scanMode == ScanMode.TV_CATALOG && !forceRefresh && internetScanner.hasCachedCatalog()) {
                    it.scanResults
                } else emptyList(),
                scanProgress = ScanProgress(
                    isRunning = true,
                    statusText = "Preparando varredura...",
                ),
            )
        }

        scanJob = viewModelScope.launch {
            try {
                when (state.scanMode) {
                    ScanMode.TV_CATALOG -> {
                        val (items, stats) = internetScanner.loadTvCatalog(
                            forceRefresh = forceRefresh,
                            countryCode = state.selectedCatalogCountry,
                            categoryId = state.selectedCatalogCategory,
                            accessFilter = state.catalogAccessFilter,
                            keyword = state.scanQuery,
                            onProgress = { progress ->
                                _uiState.update { it.copy(scanProgress = progress) }
                            },
                        )
                        _uiState.update {
                            it.copy(
                                scanResults = items,
                                catalogStats = stats,
                            )
                        }
                    }

                    ScanMode.PUBLIC_DIRECTORY -> internetScanner.scanPublicDirectory(
                        source = state.selectedDirectory,
                        keyword = state.scanQuery,
                        maxResults = 40,
                        verifyOnline = state.verifyOnline,
                        onProgress = { progress ->
                            _uiState.update { it.copy(scanProgress = progress) }
                        },
                        onBatchFound = { items ->
                            _uiState.update { it.copy(scanResults = items) }
                        },
                    )

                    ScanMode.WEB_KEYWORD -> internetScanner.scanWebByKeyword(
                        keyword = state.scanQuery,
                        maxPages = 8,
                        verifyOnline = state.verifyOnline,
                        onProgress = { progress ->
                            _uiState.update { it.copy(scanProgress = progress) }
                        },
                        onBatchFound = { items ->
                            _uiState.update { it.copy(scanResults = items) }
                        },
                    )

                    ScanMode.SITE_CRAWL -> internetScanner.crawlSite(
                        startUrl = state.scanQuery,
                        maxPages = 8,
                        verifyOnline = state.verifyOnline,
                        onProgress = { progress ->
                            _uiState.update { it.copy(scanProgress = progress) }
                        },
                        onBatchFound = { items ->
                            _uiState.update { it.copy(scanResults = items) }
                        },
                    )
                }

                // Persist only entries with valid public stream URLs into capture history
                _uiState.value.scanResults.filter { it.hasPublicStream }.take(30).forEach { found ->
                    repository.recordCapturedStream(
                        url = found.url,
                        pageTitle = found.name,
                        pageUrl = found.sourcePageUrl,
                        sourceMethod = "Varredura Geral",
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(
                            isRunning = false,
                            statusText = "Varredura interrompida pelo usuário.",
                        ),
                    )
                }
            } catch (err: Exception) {
                val msg = err.localizedMessage ?: "Falha durante a varredura."
                _uiState.update {
                    it.copy(
                        scanProgress = ScanProgress(
                            isRunning = false,
                            statusText = "Erro: $msg",
                        ),
                    )
                }
                showMessage("Erro na varredura: $msg")
            }
        }
    }

    fun stopGlobalScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update {
            it.copy(
                scanProgress = it.scanProgress.copy(
                    isRunning = false,
                    statusText = "Varredura interrompida.",
                ),
            )
        }
    }

    fun probeScannedStream(item: ScannedStreamItem) {
        if (!item.hasPublicStream) return
        viewModelScope.launch {
            val updated = internetScanner.probeStream(item)
            _uiState.update { state ->
                state.copy(
                    scanResults = state.scanResults.map {
                        if (it.url == item.url && it.channelId == item.channelId) updated else it
                    },
                )
            }
            val label = if (updated.isOnline == true) "Online (${updated.latencyMs}ms)" else "Offline"
            showMessage("${item.name}: $label")
        }
    }

    fun saveScannedItem(item: ScannedStreamItem) {
        if (!item.hasPublicStream || item.url.isEmpty()) {
            showMessage("Este canal não possui stream público aberto cadastrado.")
            return
        }
        viewModelScope.launch {
            val code = StreamUtils.generateRestreamCode()
            repository.saveChannel(
                RestreamChannel(
                    name = item.name,
                    code = code,
                    streamUrl = item.url,
                    category = item.category.substringBefore(',').trim().ifEmpty { "Varredura" },
                    sourceHost = StreamUtils.extractHost(item.url),
                    status = when {
                        item.isOnline == true && item.isEncrypted -> StreamStatus.ENCRYPTED.name
                        item.isOnline == true -> StreamStatus.ONLINE.name
                        item.isOnline == false -> StreamStatus.OFFLINE.name
                        else -> StreamStatus.UNKNOWN.name
                    },
                    latencyMs = item.latencyMs,
                    httpCode = item.httpCode,
                    notes = "Capturado via Varredura Geral (${item.sourceLabel}).",
                    tvgId = item.channelId,
                    logoUrl = item.logoUrl,
                    country = item.country,
                )
            )
            showMessage("Salvo com código $code")
        }
    }

    fun saveAllScannedResults() {
        val list = _uiState.value.scanResults.filter { it.hasPublicStream && it.url.isNotEmpty() }
        if (list.isEmpty()) {
            showMessage("Nenhum canal com stream público aberto para salvar.")
            return
        }
        viewModelScope.launch {
            val existingUrls = channels.value.map { it.streamUrl }.toSet()
            val toInsert = list.filter { it.url !in existingUrls }.map { item ->
                RestreamChannel(
                    name = item.name,
                    code = StreamUtils.generateRestreamCode(),
                    streamUrl = item.url,
                    category = item.category.substringBefore(',').trim().ifEmpty { "Varredura" },
                    sourceHost = StreamUtils.extractHost(item.url),
                    status = when {
                        item.isOnline == true && item.isEncrypted -> StreamStatus.ENCRYPTED.name
                        item.isOnline == true -> StreamStatus.ONLINE.name
                        item.isOnline == false -> StreamStatus.OFFLINE.name
                        else -> StreamStatus.UNKNOWN.name
                    },
                    latencyMs = item.latencyMs,
                    httpCode = item.httpCode,
                    notes = "Capturado via Varredura Geral (${item.sourceLabel}).",
                    tvgId = item.channelId,
                    logoUrl = item.logoUrl,
                    country = item.country,
                )
            }
            if (toInsert.isEmpty()) {
                showMessage("Todos os streams abertos encontrados já estão salvos.")
            } else {
                repository.saveChannels(toInsert)
                showMessage("${toInsert.size} código(s) salvo(s) no Restream")
            }
        }
    }

    fun toggleRestreamServer() {
        if (localServer.state.value.isRunning) {
            localServer.stop()
            showMessage("Servidor de fonte parado")
        } else {
            localServer.start().onSuccess {
                showMessage("Fonte ativa em ${localServer.state.value.playlistUrl}")
            }.onFailure { err ->
                showMessage(err.localizedMessage ?: "Falha ao iniciar servidor")
            }
        }
    }

    fun selectServerPort(port: Int) {
        localServer.setPort(port)
    }

    fun refreshServerIp() {
        localServer.refreshIp()
        showMessage("IP local atualizado: ${localServer.state.value.localIp}")
    }

    fun createSourceFromCurrentScan() {
        val state = _uiState.value
        val sourceList = if (state.scanMode == ScanMode.TV_CATALOG && internetScanner.hasCachedCatalog()) {
            internetScanner.getAllAvailableOpenFromCatalog(
                countryCode = state.selectedCatalogCountry,
                categoryId = state.selectedCatalogCategory,
                keyword = state.scanQuery,
            )
        } else {
            state.scanResults.filter { it.hasPublicStream && it.url.isNotEmpty() }
        }
        if (sourceList.isEmpty()) {
            showMessage("Nenhum stream público aberto disponível para criar a fonte.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBuildingSource = true, sourceBuildStatus = "Criando fonte restream...") }
            val existingUrls = channels.value.map { it.streamUrl }.toSet()
            val toInsert = sourceList
                .distinctBy { it.url }
                .filter { it.url !in existingUrls }
                .take(1500)
                .map { item ->
                    RestreamChannel(
                        name = item.name,
                        code = StreamUtils.generateRestreamCode(),
                        streamUrl = item.url,
                        category = item.category.substringBefore(',').trim().ifEmpty { "TV" },
                        sourceHost = StreamUtils.extractHost(item.url),
                        status = when {
                            item.isOnline == true -> StreamStatus.ONLINE.name
                            item.isOnline == false -> StreamStatus.OFFLINE.name
                            else -> StreamStatus.UNKNOWN.name
                        },
                        latencyMs = item.latencyMs,
                        httpCode = item.httpCode,
                        notes = "Fonte Restream (${item.sourceLabel})",
                        tvgId = item.channelId,
                        logoUrl = item.logoUrl,
                        country = item.country,
                    )
                }
            if (toInsert.isNotEmpty()) {
                repository.saveChannels(toInsert)
            }
            if (!localServer.state.value.isRunning) {
                localServer.start()
            }
            _uiState.update {
                it.copy(
                    isBuildingSource = false,
                    sourceBuildStatus = "Fonte pronta com ${toInsert.size} novo(s) canal(is) adicionado(s).",
                    activeTab = AppTab.SOURCE,
                )
            }
            showMessage("Fonte Restream criada e ativa!")
        }
    }

    fun buildRestreamSourceFromCatalog(countryCode: String) {
        if (_uiState.value.isBuildingSource) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBuildingSource = true,
                    selectedCatalogCountry = countryCode,
                    sourceBuildStatus = "Carregando catálogo global (abertos + fechados)...",
                )
            }
            try {
                if (!internetScanner.hasCachedCatalog()) {
                    val (_, stats) = internetScanner.loadTvCatalog(
                        forceRefresh = false,
                        countryCode = countryCode,
                        categoryId = "all",
                        accessFilter = CatalogAccessFilter.ALL,
                        keyword = "",
                        onProgress = { progress ->
                            _uiState.update { it.copy(sourceBuildStatus = progress.statusText) }
                        },
                    )
                    _uiState.update { it.copy(catalogStats = stats) }
                }
                val openStreams = internetScanner.getAllAvailableOpenFromCatalog(
                    countryCode = countryCode,
                    categoryId = "all",
                    keyword = "",
                )
                val existingUrls = channels.value.map { it.streamUrl }.toSet()
                val toInsert = openStreams
                    .distinctBy { it.url }
                    .filter { it.url !in existingUrls }
                    .take(2000)
                    .map { item ->
                        RestreamChannel(
                            name = item.name,
                            code = StreamUtils.generateRestreamCode(),
                            streamUrl = item.url,
                            category = item.category.substringBefore(',').trim().ifEmpty { "TV" },
                            sourceHost = StreamUtils.extractHost(item.url),
                            status = StreamStatus.UNKNOWN.name,
                            notes = "Fonte Restream global (${item.country})",
                            tvgId = item.channelId,
                            logoUrl = item.logoUrl,
                            country = item.country,
                        )
                    }
                if (toInsert.isNotEmpty()) {
                    repository.saveChannels(toInsert)
                }
                if (!localServer.state.value.isRunning) {
                    localServer.start()
                }
                val summary = if (toInsert.isEmpty()) {
                    "Todos os ${openStreams.size} canais abertos de $countryCode já estão na fonte."
                } else {
                    "Fonte criada! +${toInsert.size} canais abertos ($countryCode) adicionados."
                }
                _uiState.update {
                    it.copy(
                        isBuildingSource = false,
                        sourceBuildStatus = summary,
                    )
                }
                showMessage(summary)
            } catch (err: Exception) {
                val msg = err.localizedMessage ?: "Erro ao gerar fonte"
                _uiState.update { it.copy(isBuildingSource = false, sourceBuildStatus = "Erro: $msg") }
                showMessage(msg)
            }
        }
    }

    fun exportFullCatalogMetadata(countryCode: String) {
        if (_uiState.value.isBuildingSource) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBuildingSource = true,
                    sourceBuildStatus = "Preparando exportação de metadados (abertos + fechados)...",
                )
            }
            try {
                if (!internetScanner.hasCachedCatalog()) {
                    val (_, stats) = internetScanner.loadTvCatalog(
                        forceRefresh = false,
                        countryCode = countryCode,
                        categoryId = "all",
                        accessFilter = CatalogAccessFilter.ALL,
                        keyword = "",
                        onProgress = { progress ->
                            _uiState.update { it.copy(sourceBuildStatus = progress.statusText) }
                        },
                    )
                    _uiState.update { it.copy(catalogStats = stats) }
                }
                val json = internetScanner.buildFullCatalogMetadataJson(
                    countryCode = countryCode,
                    categoryId = "all",
                    keyword = "",
                )
                _uiState.update {
                    it.copy(
                        isBuildingSource = false,
                        sourceBuildStatus = "Metadados prontos para copiar ou compartilhar.",
                        catalogMetadataExport = json,
                    )
                }
            } catch (err: Exception) {
                val msg = err.localizedMessage ?: "Falha ao exportar metadados"
                _uiState.update { it.copy(isBuildingSource = false, sourceBuildStatus = "Erro: $msg") }
                showMessage(msg)
            }
        }
    }

    fun dismissCatalogMetadataExport() {
        _uiState.update { it.copy(catalogMetadataExport = null) }
    }
}
