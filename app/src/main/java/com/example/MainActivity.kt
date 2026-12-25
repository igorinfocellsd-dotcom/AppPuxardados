package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AppTab
import com.example.data.RestreamChannel
import com.example.ui.MainViewModel
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText
import com.example.ui.screens.CaptureScreen
import com.example.ui.screens.CodesScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExportPlaylistDialog
import com.example.ui.screens.ImportM3uDialog
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.RestreamChannelDialog
import com.example.ui.screens.RestreamSourceScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StreamPulseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()

            StreamPulseTheme(darkTheme = darkTheme) {
                StreamPulseApp(viewModel = viewModel)
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
)

private val navDestinations = listOf(
    NavDestination(AppTab.DASHBOARD, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    NavDestination(AppTab.CAPTURE, Icons.Filled.Public, Icons.Outlined.Public, "nav_capture"),
    NavDestination(AppTab.SOURCE, Icons.Filled.Hub, Icons.Outlined.Hub, "nav_source"),
    NavDestination(AppTab.CODES, Icons.Filled.Code, Icons.Outlined.Code, "nav_codes"),
    NavDestination(AppTab.INSPECTOR, Icons.Filled.Radar, Icons.Outlined.Radar, "nav_inspector"),
)

@Composable
private fun StreamPulseApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val capturedHistory by viewModel.capturedHistory.collectAsStateWithLifecycle()
    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()
    val desktopUa by viewModel.desktopUa.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    var showChannelDialog by remember { mutableStateOf(false) }
    var editingChannel by remember { mutableStateOf<RestreamChannel?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(uiState.pendingSaveUrl) {
        if (uiState.pendingSaveUrl != null) {
            editingChannel = null
            showChannelDialog = true
        }
    }

    val activePlayer = uiState.playerTarget
    if (activePlayer != null) {
        PlayerScreen(
            target = activePlayer,
            onClose = viewModel::closePlayer,
            onInspect = { viewModel.inspectUrl(it, switchToTab = true) },
            onSaveToCodes = { url, title -> viewModel.requestSaveDialog(url, title) },
            onShowMessage = viewModel::showMessage,
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = uiState.activeTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.tab.label,
                                    )
                                },
                                label = { Text(dest.tab.label) },
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = uiState.activeTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.tab.label,
                                    )
                                },
                                label = { Text(dest.tab.label) },
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (uiState.activeTab) {
                        AppTab.DASHBOARD -> DashboardScreen(
                            channels = channels,
                            capturedHistory = capturedHistory,
                            checkingIds = uiState.checkingChannelIds,
                            isCheckingAll = uiState.isCheckingAll,
                            darkTheme = darkTheme,
                            onToggleTheme = viewModel::toggleTheme,
                            onNavigateCapture = {
                                viewModel.selectCaptureSubTab(0)
                                viewModel.selectTab(AppTab.CAPTURE)
                            },
                            onNavigateGlobalScan = viewModel::openGlobalScan,
                            onNavigateCodes = { viewModel.selectTab(AppTab.CODES) },
                            onOpenNewCode = {
                                editingChannel = null
                                viewModel.clearPendingSave()
                                showChannelDialog = true
                            },
                            onOpenImportM3u = { showImportDialog = true },
                            onCheckAll = viewModel::checkAllChannels,
                            onPlayChannel = { ch ->
                                viewModel.openPlayer(ch.name, ch.streamUrl, ch.code, ch.category, ch.isLive)
                            },
                            onInspectUrl = { url -> viewModel.inspectUrl(url, switchToTab = true) },
                            onCheckChannel = viewModel::checkChannelStatus,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onOpenBookmark = { bm ->
                                if (bm.isDirectStream) {
                                    viewModel.openPlayer(bm.title, bm.url)
                                } else {
                                    viewModel.openInBrowser(bm.url)
                                }
                            },
                            onShowMessage = viewModel::showMessage,
                        )

                        AppTab.CAPTURE -> CaptureScreen(
                            subTab = uiState.captureSubTab,
                            browserUrl = uiState.browserUrl,
                            desktopUa = desktopUa,
                            isScanningPage = uiState.isScanningPage,
                            sessionCaptured = uiState.sessionCaptured,
                            capturedHistory = capturedHistory,
                            scanMode = uiState.scanMode,
                            scanQuery = uiState.scanQuery,
                            selectedDirectory = uiState.selectedDirectory,
                            selectedCatalogCountry = uiState.selectedCatalogCountry,
                            selectedCatalogCategory = uiState.selectedCatalogCategory,
                            catalogAccessFilter = uiState.catalogAccessFilter,
                            catalogStats = uiState.catalogStats,
                            verifyOnline = uiState.verifyOnline,
                            scanProgress = uiState.scanProgress,
                            scanResults = uiState.scanResults,
                            onSubTabChange = viewModel::selectCaptureSubTab,
                            onBrowserUrlChange = viewModel::updateBrowserUrl,
                            onToggleDesktopUa = viewModel::toggleDesktopUa,
                            onScanPage = viewModel::scanPageForStreams,
                            onStreamIntercepted = viewModel::onWebStreamIntercepted,
                            onPlayStream = { title, url -> viewModel.openPlayer(title, url) },
                            onInspectUrl = { url -> viewModel.inspectUrl(url, switchToTab = true) },
                            onSaveToCodes = { url, title -> viewModel.requestSaveDialog(url, title) },
                            onClearSession = viewModel::clearSessionCaptured,
                            onDeleteCaptured = viewModel::deleteCaptured,
                            onClearHistory = viewModel::clearAllCapturedHistory,
                            onScanModeChange = viewModel::updateScanMode,
                            onScanQueryChange = viewModel::updateScanQuery,
                            onSelectScanDirectory = viewModel::selectScanDirectory,
                            onSelectCatalogCountry = viewModel::selectCatalogCountry,
                            onSelectCatalogCategory = viewModel::selectCatalogCategory,
                            onSelectCatalogAccessFilter = viewModel::selectCatalogAccessFilter,
                            onVerifyOnlineChange = viewModel::updateVerifyOnline,
                            onStartGlobalScan = viewModel::startGlobalScan,
                            onStopGlobalScan = viewModel::stopGlobalScan,
                            onProbeScannedStream = viewModel::probeScannedStream,
                            onSaveScannedItem = viewModel::saveScannedItem,
                            onSaveAllScannedResults = viewModel::saveAllScannedResults,
                            onCreateSourceFromScan = viewModel::createSourceFromCurrentScan,
                            onShowMessage = viewModel::showMessage,
                        )

                        AppTab.SOURCE -> RestreamSourceScreen(
                            serverState = serverState,
                            channels = channels,
                            selectedCountry = uiState.selectedCatalogCountry,
                            catalogStats = uiState.catalogStats,
                            isBuildingSource = uiState.isBuildingSource,
                            buildStatusText = uiState.sourceBuildStatus,
                            onToggleServer = viewModel::toggleRestreamServer,
                            onSelectPort = viewModel::selectServerPort,
                            onRefreshIp = viewModel::refreshServerIp,
                            onCountrySelect = viewModel::selectCatalogCountry,
                            onBuildSourceFromCatalog = viewModel::buildRestreamSourceFromCatalog,
                            onExportAllCatalogMetadata = viewModel::exportFullCatalogMetadata,
                            onPlayChannel = { ch ->
                                viewModel.openPlayer(ch.name, ch.streamUrl, ch.code, ch.category, ch.isLive)
                            },
                            onShowMessage = viewModel::showMessage,
                        )

                        AppTab.CODES -> CodesScreen(
                            channels = channels,
                            searchQuery = uiState.searchQuery,
                            selectedCategory = uiState.selectedCategory,
                            checkingIds = uiState.checkingChannelIds,
                            isCheckingAll = uiState.isCheckingAll,
                            onSearchChange = viewModel::updateSearch,
                            onCategorySelect = viewModel::selectCategory,
                            onPlayChannel = { ch ->
                                viewModel.openPlayer(ch.name, ch.streamUrl, ch.code, ch.category, ch.isLive)
                            },
                            onInspectUrl = { url -> viewModel.inspectUrl(url, switchToTab = true) },
                            onCheckChannel = viewModel::checkChannelStatus,
                            onCheckAll = viewModel::checkAllChannels,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onEditChannel = { ch ->
                                editingChannel = ch
                                viewModel.clearPendingSave()
                                showChannelDialog = true
                            },
                            onDeleteChannel = viewModel::deleteChannel,
                            onOpenAddDialog = {
                                editingChannel = null
                                viewModel.clearPendingSave()
                                showChannelDialog = true
                            },
                            onOpenImportDialog = { showImportDialog = true },
                            onOpenExportDialog = { showExportDialog = true },
                            onShowMessage = viewModel::showMessage,
                        )

                        AppTab.INSPECTOR -> InspectorScreen(
                            url = uiState.inspectorUrl,
                            isLoading = uiState.inspectorLoading,
                            report = uiState.inspectorReport,
                            onUrlChange = viewModel::updateInspectorUrl,
                            onInspect = { viewModel.inspectUrl(it, switchToTab = false) },
                            onPlayStream = { title, url, isLive ->
                                viewModel.openPlayer(title, url, isLive = isLive)
                            },
                            onSaveStream = { url, title -> viewModel.requestSaveDialog(url, title) },
                            onShowMessage = viewModel::showMessage,
                        )
                    }
                }
            }
        }
    }

    if (showChannelDialog) {
        RestreamChannelDialog(
            initialChannel = editingChannel,
            prefillUrl = uiState.pendingSaveUrl.orEmpty(),
            prefillName = uiState.pendingSaveTitle.orEmpty(),
            onDismiss = {
                showChannelDialog = false
                editingChannel = null
                viewModel.clearPendingSave()
            },
            onSave = { id, name, code, url, category, notes, fav ->
                viewModel.saveChannel(id, name, code, url, category, notes, fav)
            },
        )
    }

    if (showImportDialog) {
        ImportM3uDialog(
            onDismiss = { showImportDialog = false },
            onImportText = { viewModel.importM3uText(it) },
            onImportUrl = { viewModel.importM3uFromUrl(it) },
        )
    }

    if (showExportDialog) {
        ExportPlaylistDialog(
            m3uText = viewModel.buildM3uExportText(),
            jsonText = viewModel.buildJsonExportText(),
            onDismiss = { showExportDialog = false },
            onShowMessage = viewModel::showMessage,
        )
    }

    val metadataExport = uiState.catalogMetadataExport
    if (metadataExport != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCatalogMetadataExport,
            title = { Text("Catálogo Completo (Abertos + Fechados)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                    ) {
                        Text(
                            text = metadataExport.take(12000),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            modifier = Modifier
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, "Catálogo TV JSON", metadataExport)
                                viewModel.showMessage("JSON completo copiado")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Copiar")
                        }
                        Button(
                            onClick = {
                                shareText(context, "Catálogo TV StreamPulse JSON", metadataExport)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Enviar")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissCatalogMetadataExport) {
                    Text("Fechar")
                }
            },
        )
    }
}
