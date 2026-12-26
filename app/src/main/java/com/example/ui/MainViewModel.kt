package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AppTab
import com.example.data.CapturedStream
import com.example.data.CatalogAccessFilter
import com.example.data.CloudChannelStatus
import com.example.data.CloudSource
import com.example.data.CloudSourceChannel
import com.example.data.CloudSourceRepository
import com.example.data.HlsManifestReport
import com.example.data.InternetScannerService
import com.example.data.OpenDirectorySources
import com.example.data.PlayerTarget
import com.example.data.PublicDirectorySource
import com.example.data.RestreamChannel
import com.example.data.ScanMode
import com.example.data.ScanProgress
import com.example.data.ScannedStreamItem
import com.example.data.StreamRepository
import com.example.data.StreamStatus
import com.example.data.StreamUtils
import com.example.data.TvCatalogStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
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

data class NavEntry(
    val tab: AppTab,
    val captureSubTab: Int = 0,
    val selectedSourceId: String? = null,
    val isVaultOpen: Boolean = false,
)

data class AppUiState(
    val activeTab: AppTab = AppTab.DASHBOARD,
    val playerTarget: PlayerTarget? = null,
    val isVaultOpen: Boolean = false,
    val backStack: List<NavEntry> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: String = "Todos",
    val checkingChannelIds: Set<Long> = emptySet(),
    val checkingCloudChannelIds: Set<String> = emptySet(),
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
    val selectedSourceId: String? = null,
    val isLoadingSources: Boolean = true,
    val isLoadingSourceChannels: Boolean = false,
    val showCreateSourceDialog: Boolean = false,
    val defaultUseCurrentScanForDialog: Boolean = false,
) {
    fun currentNavEntry(): NavEntry = NavEntry(
        tab = activeTab,
        captureSubTab = captureSubTab,
        selectedSourceId = selectedSourceId,
        isVaultOpen = isVaultOpen,
    )

    val canNavigateBack: Boolean
        get() = backStack.isNotEmpty() ||
            isVaultOpen ||
            selectedSourceId != null ||
            (activeTab == AppTab.CAPTURE && captureSubTab != 0) ||
            activeTab != AppTab.DASHBOARD

    val previousScreenLabel: String
        get() {
            val prev = backStack.lastOrNull() ?: return when {
                activeTab == AppTab.CAPTURE && captureSubTab != 0 -> "Navegador"
                activeTab != AppTab.DASHBOARD -> "Início"
                else -> ""
            }
            return when {
                prev.isVaultOpen -> "Cofre M3U+"
                prev.tab == AppTab.SOURCE && prev.selectedSourceId != null -> "Detalhes da Fonte"
                prev.tab == AppTab.CAPTURE -> when (prev.captureSubTab) {
                    1 -> "Varredura"
                    2 -> "Histórico"
                    else -> "Navegador"
                }
                else -> prev.tab.label
            }
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repository: StreamRepository,
    private val cloudRepository: CloudSourceRepository,
    private val internetScanner: InternetScannerService,
) : ViewModel() {

    private var scanJob: Job? = null

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    val channels: StateFlow<List<RestreamChannel>> = repository.channelsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val capturedHistory: StateFlow<List<CapturedStream>> = repository.capturedFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val darkTheme: StateFlow<Boolean> = repository.darkThemeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val desktopUa: StateFlow<Boolean> = repository.desktopUaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val cloudSources: StateFlow<List<CloudSource>> = cloudRepository.observeSources()
        .onEach { _uiState.update { s -> s.copy(isLoadingSources = false) } }
        .catch { e ->
            if (e is CancellationException) throw e
            _uiState.update { s ->
                s.copy(
                    isLoadingSources = false,
                    snackbarMessage = "Erro ao sincronizar fontes na nuvem: ${e.localizedMessage ?: "falha"}",
                )
            }
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val selectedSourceIdFlow = MutableStateFlow<String?>(null)

    val selectedSourceChannels: StateFlow<List<CloudSourceChannel>> = selectedSourceIdFlow
        .flatMapLatest { sourceId ->
            if (sourceId.isNullOrBlank()) {
                _uiState.update { it.copy(isLoadingSourceChannels = false) }
                flowOf(emptyList())
            } else {
                _uiState.update { it.copy(isLoadingSourceChannels = true) }
                cloudRepository.observeSourceChannels(sourceId)
                    .onEach { _uiState.update { s -> s.copy(isLoadingSourceChannels = false) } }
                    .catch { e ->
                        if (e is CancellationException) throw e
                        _uiState.update { s ->
                            s.copy(
                                isLoadingSourceChannels = false,
                                snackbarMessage = "Erro ao carregar canais da fonte: ${e.localizedMessage ?: "falha"}",
                            )
                        }
                        emit(emptyList())
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            repository.ensureSeedData()
        }
    }

    private fun pushCurrentToBackStack(state: AppUiState): List<NavEntry> {
        val current = state.currentNavEntry()
        val stack = state.backStack
        return if (stack.lastOrNull() == current) stack else (stack + current).takeLast(30)
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { state ->
            if (state.activeTab == tab && !state.isVaultOpen) {
                state
            } else {
                state.copy(
                    backStack = pushCurrentToBackStack(state),
                    activeTab = tab,
                    isVaultOpen = false,
                )
            }
        }
    }

    fun openVault() {
        _uiState.update { state ->
            if (state.isVaultOpen) {
                state
            } else {
                state.copy(
                    backStack = pushCurrentToBackStack(state),
                    isVaultOpen = true,
                    playerTarget = null,
                )
            }
        }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        if (state.playerTarget != null) {
            _uiState.update { it.copy(playerTarget = null) }
            return true
        }
        val prev = state.backStack.lastOrNull()
        if (prev != null) {
            selectedSourceIdFlow.value = prev.selectedSourceId
            _uiState.update {
                it.copy(
                    backStack = it.backStack.dropLast(1),
                    activeTab = prev.tab,
                    captureSubTab = prev.captureSubTab,
                    selectedSourceId = prev.selectedSourceId,
                    isVaultOpen = prev.isVaultOpen,
                )
            }
            return true
        }
        return when {
            state.isVaultOpen -> {
                _uiState.update { it.copy(isVaultOpen = false) }
                true
            }
            state.selectedSourceId != null -> {
                selectedSourceIdFlow.value = null
                _uiState.update { it.copy(selectedSourceId = null) }
                true
            }
            state.activeTab == AppTab.CAPTURE && state.captureSubTab != 0 -> {
                _uiState.update { it.copy(captureSubTab = 0) }
                true
            }
            state.activeTab != AppTab.DASHBOARD -> {
                _uiState.update { it.copy(activeTab = AppTab.DASHBOARD) }
                true
            }
            else -> false
        }
    }

    fun toggleTheme() {
        viewModelScope.launch { repository.setDarkTheme(!darkTheme.value) }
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

    fun openPlayer(title: String, url: String, code: String = "", category: String = "", isLive: Boolean = false) {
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

    // ---- Cloud Sources Actions ----

    fun openCreateSourceDialog(useCurrentScanDefault: Boolean = false) {
        _uiState.update {
            it.copy(
                showCreateSourceDialog = true,
                defaultUseCurrentScanForDialog = useCurrentScanDefault && it.scanResults.isNotEmpty(),
                sourceBuildStatus = "",
            )
        }
    }

    fun dismissCreateSourceDialog() {
        if (!_uiState.value.isBuildingSource) {
            _uiState.update { it.copy(showCreateSourceDialog = false) }
        }
    }

    fun selectCloudSource(source: CloudSource?) {
        val id = source?.id
        if (id == null) {
            val top = _uiState.value.backStack.lastOrNull()
            if (_uiState.value.selectedSourceId != null && top != null && top.tab == AppTab.SOURCE && top.selectedSourceId == null) {
                navigateBack()
            } else {
                selectedSourceIdFlow.value = null
                _uiState.update { it.copy(selectedSourceId = null) }
            }
            return
        }
        selectedSourceIdFlow.value = id
        _uiState.update { state ->
            if (state.selectedSourceId == id) {
                state
            } else {
                state.copy(
                    backStack = pushCurrentToBackStack(state),
                    selectedSourceId = id,
                )
            }
        }
    }

    fun createSeparateCloudSource(
        name: String,
        country: String,
        category: String,
        description: String,
        includeClosedMeta: Boolean,
        useCurrentScan: Boolean,
        maxChannels: Int,
    ) {
        if (_uiState.value.isBuildingSource) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBuildingSource = true,
                    sourceBuildStatus = "Preparando canais para a nuvem...",
                )
            }
            try {
                val itemsToSave = if (useCurrentScan && _uiState.value.scanResults.isNotEmpty()) {
                    _uiState.value.scanResults
                } else {
                    if (!internetScanner.hasCachedCatalog()) {
                        val (_, stats) = internetScanner.loadTvCatalog(
                            forceRefresh = false,
                            countryCode = country,
                            categoryId = category,
                            accessFilter = if (includeClosedMeta) CatalogAccessFilter.ALL else CatalogAccessFilter.OPEN_WITH_STREAM,
                            keyword = "",
                            onProgress = { p -> _uiState.update { s -> s.copy(sourceBuildStatus = p.statusText) } },
                        )
                        _uiState.update { it.copy(catalogStats = stats) }
                    }
                    internetScanner.getAllFromCatalog(
                        countryCode = country,
                        categoryId = category,
                        includeClosedMeta = includeClosedMeta,
                        keyword = "",
                    )
                }

                val filtered = itemsToSave.filter { includeClosedMeta || (it.hasPublicStream && it.url.isNotBlank()) }
                if (filtered.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isBuildingSource = false,
                            sourceBuildStatus = "Nenhum canal disponível encontrado para este filtro.",
                        )
                    }
                    showMessage("Nenhum canal encontrado para criar a fonte.")
                    return@launch
                }

                val result = cloudRepository.createSourceWithChannels(
                    name = name,
                    country = country,
                    category = category,
                    description = description,
                    includeClosedMeta = includeClosedMeta,
                    items = filtered,
                    maxChannels = maxChannels,
                    onProgress = { text -> _uiState.update { it.copy(sourceBuildStatus = text) } },
                )

                result.onSuccess { created ->
                    selectedSourceIdFlow.value = created.id
                    _uiState.update {
                        it.copy(
                            backStack = pushCurrentToBackStack(it),
                            isBuildingSource = false,
                            showCreateSourceDialog = false,
                            sourceBuildStatus = "Fonte ${created.code} ativa na nuvem com ${created.channelCount} canais.",
                            activeTab = AppTab.SOURCE,
                            selectedSourceId = created.id,
                            isVaultOpen = false,
                        )
                    }
                    showMessage("Fonte \"${created.name}\" (${created.code}) criada na nuvem!")
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Falha ao salvar fonte na nuvem."
                    _uiState.update { it.copy(isBuildingSource = false, sourceBuildStatus = "Erro: $msg") }
                    showMessage(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                val msg = err.localizedMessage ?: "Erro ao gerar fonte na nuvem."
                _uiState.update { it.copy(isBuildingSource = false, sourceBuildStatus = "Erro: $msg") }
                showMessage(msg)
            }
        }
    }

    fun toggleCloudSourceStatus(source: CloudSource) {
        viewModelScope.launch {
            cloudRepository.toggleSourceStatus(source)
                .onSuccess { next ->
                    showMessage("${source.code}: ${next.label}")
                }
                .onFailure { err ->
                    showMessage("Erro ao atualizar status: ${err.localizedMessage ?: "falha"}")
                }
        }
    }

    fun renameCloudSource(source: CloudSource, newName: String, newDescription: String) {
        viewModelScope.launch {
            cloudRepository.renameSource(source, newName, newDescription)
                .onSuccess { showMessage("Fonte ${source.code} atualizada") }
                .onFailure { err -> showMessage("Erro: ${err.localizedMessage ?: "falha"}") }
        }
    }

    fun deleteCloudSource(source: CloudSource) {
        viewModelScope.launch {
            cloudRepository.deleteSource(source.id)
                .onSuccess {
                    if (_uiState.value.selectedSourceId == source.id) {
                        selectedSourceIdFlow.value = null
                        _uiState.update { it.copy(selectedSourceId = null) }
                    }
                    showMessage("Fonte ${source.code} removida da nuvem")
                }
                .onFailure { err -> showMessage("Erro ao excluir: ${err.localizedMessage ?: "falha"}") }
        }
    }

    fun deleteCloudChannel(source: CloudSource, channel: CloudSourceChannel) {
        viewModelScope.launch {
            cloudRepository.deleteChannel(source, channel)
                .onSuccess { showMessage("Canal ${channel.code} removido") }
                .onFailure { err -> showMessage("Erro: ${err.localizedMessage ?: "falha"}") }
        }
    }

    fun probeCloudChannel(source: CloudSource, channel: CloudSourceChannel) {
        if (!channel.hasStream || channel.id in _uiState.value.checkingCloudChannelIds) return
        viewModelScope.launch {
            _uiState.update { it.copy(checkingCloudChannelIds = it.checkingCloudChannelIds + channel.id) }
            val report = repository.inspectManifest(channel.streamUrl)
            val status = when {
                report.httpCode == 0 || report.httpCode >= 400 -> CloudChannelStatus.OFFLINE
                report.isEncrypted -> CloudChannelStatus.ENCRYPTED
                report.isValidHls -> CloudChannelStatus.ONLINE
                else -> CloudChannelStatus.ERROR
            }
            cloudRepository.updateChannelStatus(
                sourceId = source.id,
                channelId = channel.id,
                status = status,
                latencyMs = report.latencyMs,
                httpCode = report.httpCode,
            )
            _uiState.update { it.copy(checkingCloudChannelIds = it.checkingCloudChannelIds - channel.id) }
            showMessage("${channel.name}: ${status.label} (${report.latencyMs}ms)")
        }
    }

    // ---- Local Codes CRUD (Room) ----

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
        viewModelScope.launch { repository.updateChannel(channel.copy(isFavorite = !channel.isFavorite)) }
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
            repository.updateChannel(
                channel.copy(
                    status = newStatus.name,
                    resolution = topVariant?.resolution?.ifEmpty { channel.resolution } ?: channel.resolution,
                    bandwidthKbps = if ((topVariant?.bandwidthBps ?: 0L) > 0) ((topVariant?.bandwidthBps ?: 0L) / 1000L).toInt() else channel.bandwidthKbps,
                    isLive = report.isLive,
                    latencyMs = report.latencyMs,
                    httpCode = report.httpCode,
                    lastCheckedAt = System.currentTimeMillis(),
                )
            )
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
                if (newStatus == StreamStatus.ONLINE || newStatus == StreamStatus.ENCRYPTED) onlineCount++
                val topVariant = report.variants.firstOrNull()
                repository.updateChannel(
                    channel.copy(
                        status = newStatus.name,
                        resolution = topVariant?.resolution?.ifEmpty { channel.resolution } ?: channel.resolution,
                        bandwidthKbps = if ((topVariant?.bandwidthBps ?: 0L) > 0) ((topVariant?.bandwidthBps ?: 0L) / 1000L).toInt() else channel.bandwidthKbps,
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
            repository.fetchRawText(url).onSuccess { text ->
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
        _uiState.update { state ->
            val shouldPush = switchToTab && (state.activeTab != AppTab.INSPECTOR || state.isVaultOpen)
            state.copy(
                backStack = if (shouldPush) pushCurrentToBackStack(state) else state.backStack,
                inspectorUrl = clean,
                inspectorLoading = true,
                activeTab = if (switchToTab) AppTab.INSPECTOR else state.activeTab,
                isVaultOpen = if (switchToTab) false else state.isVaultOpen,
                playerTarget = if (switchToTab) null else state.playerTarget,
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
        _uiState.update { state ->
            val shouldPush = state.activeTab != AppTab.CAPTURE || state.captureSubTab != 0 || state.isVaultOpen
            state.copy(
                backStack = if (shouldPush) pushCurrentToBackStack(state) else state.backStack,
                browserUrl = StreamUtils.normalizeUrl(url),
                activeTab = AppTab.CAPTURE,
                captureSubTab = 0,
                isVaultOpen = false,
            )
        }
    }

    fun onWebStreamIntercepted(url: String, pageTitle: String, pageUrl: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.sessionCaptured.none { it.url == clean }) {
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
        viewModelScope.launch { repository.deleteCaptured(id) }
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
                        BrowserSessionStream(link, StreamUtils.detectStreamFormat(link), "Scan: $host", target)
                    }
                    _uiState.update { state ->
                        val existingUrls = state.sessionCaptured.map { it.url }.toSet()
                        state.copy(sessionCaptured = (newEntries.filter { it.url !in existingUrls } + state.sessionCaptured).take(80))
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
        _uiState.update { state ->
            if (state.captureSubTab == index) {
                state
            } else {
                state.copy(
                    backStack = if (state.activeTab == AppTab.CAPTURE) pushCurrentToBackStack(state) else state.backStack,
                    captureSubTab = index,
                )
            }
        }
    }

    fun openGlobalScan() {
        _uiState.update { state ->
            val shouldPush = state.activeTab != AppTab.CAPTURE || state.captureSubTab != 1 || state.isVaultOpen
            state.copy(
                backStack = if (shouldPush) pushCurrentToBackStack(state) else state.backStack,
                activeTab = AppTab.CAPTURE,
                captureSubTab = 1,
                isVaultOpen = false,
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
                scanResults = if (state.scanMode == ScanMode.TV_CATALOG && !forceRefresh && internetScanner.hasCachedCatalog()) it.scanResults else emptyList(),
                scanProgress = ScanProgress(isRunning = true, statusText = "Preparando varredura..."),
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
                            onProgress = { p -> _uiState.update { it.copy(scanProgress = p) } },
                        )
                        _uiState.update { it.copy(scanResults = items, catalogStats = stats) }
                    }

                    ScanMode.PUBLIC_DIRECTORY -> internetScanner.scanPublicDirectory(
                        source = state.selectedDirectory,
                        keyword = state.scanQuery,
                        maxResults = 40,
                        verifyOnline = state.verifyOnline,
                        onProgress = { p -> _uiState.update { it.copy(scanProgress = p) } },
                        onBatchFound = { items -> _uiState.update { it.copy(scanResults = items) } },
                    )

                    ScanMode.WEB_KEYWORD -> internetScanner.scanWebByKeyword(
                        keyword = state.scanQuery,
                        maxPages = 8,
                        verifyOnline = state.verifyOnline,
                        onProgress = { p -> _uiState.update { it.copy(scanProgress = p) } },
                        onBatchFound = { items -> _uiState.update { it.copy(scanResults = items) } },
                    )

                    ScanMode.SITE_CRAWL -> internetScanner.crawlSite(
                        startUrl = state.scanQuery,
                        maxPages = 8,
                        verifyOnline = state.verifyOnline,
                        onProgress = { p -> _uiState.update { it.copy(scanProgress = p) } },
                        onBatchFound = { items -> _uiState.update { it.copy(scanResults = items) } },
                    )
                }

                _uiState.value.scanResults.filter { it.hasPublicStream }.take(30).forEach { found ->
                    repository.recordCapturedStream(found.url, found.name, found.sourcePageUrl, "Varredura Geral")
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(scanProgress = it.scanProgress.copy(isRunning = false, statusText = "Varredura interrompida pelo usuário."))
                }
            } catch (err: Exception) {
                val msg = err.localizedMessage ?: "Falha durante a varredura."
                _uiState.update { it.copy(scanProgress = ScanProgress(isRunning = false, statusText = "Erro: $msg")) }
                showMessage("Erro na varredura: $msg")
            }
        }
    }

    fun stopGlobalScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update {
            it.copy(scanProgress = it.scanProgress.copy(isRunning = false, statusText = "Varredura interrompida."))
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
            showMessage("${item.name}: ${if (updated.isOnline == true) "Online (${updated.latencyMs}ms)" else "Offline"}")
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
                showMessage("${toInsert.size} código(s) salvo(s) nos Códigos")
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
                        onProgress = { p -> _uiState.update { s -> s.copy(sourceBuildStatus = p.statusText) } },
                    )
                    _uiState.update { it.copy(catalogStats = stats) }
                }
                val json = internetScanner.buildFullCatalogMetadataJson(countryCode, "all", "")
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

    companion object {
        fun factory(
            repository: StreamRepository,
            cloudRepository: CloudSourceRepository,
            internetScanner: InternetScannerService,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                MainViewModel(
                    repository = repository,
                    cloudRepository = cloudRepository,
                    internetScanner = internetScanner,
                )
            }
        }
    }
}
