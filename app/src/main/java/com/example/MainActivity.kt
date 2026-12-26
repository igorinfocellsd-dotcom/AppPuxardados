package com.example

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AppDatabase
import com.example.data.AppTab
import com.example.data.CloudSourceRepository
import com.example.data.InternetScannerService
import com.example.data.RestreamChannel
import com.example.data.StreamRepository
import com.example.service.AutoCaptureController
import com.example.service.AutoCaptureService
import com.example.service.M3u8HttpLinkServer
import com.example.service.M3u8LinkService
import com.example.ui.MainViewModel
import com.example.ui.components.AuthScreen
import com.example.ui.components.CyberHudBackdrop
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText
import com.example.ui.components.signOutAccount
import com.example.ui.screens.CaptureScreen
import com.example.ui.screens.CodesScreen
import com.example.ui.screens.CreateCloudSourceDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExportPlaylistDialog
import com.example.ui.screens.ImportM3uDialog
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.RestreamChannelDialog
import com.example.ui.screens.RestreamSourceScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StreamPulseTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AutoCaptureController.loadSavedConfig(applicationContext)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            var firebaseInitError by remember {
                mutableStateOf<String?>(
                    try {
                        if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
                            FirebaseApp.initializeApp(context.applicationContext)
                        }
                        if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
                            "Firebase não configurado neste APK. Adicione app/google-services.json (ou o secret GOOGLE_SERVICES_JSON no GitHub Actions) e gere o APK novamente."
                        } else {
                            // Verify Auth instance can initialize cleanly
                            Firebase.auth
                            null
                        }
                    } catch (e: Throwable) {
                        e.localizedMessage ?: e::class.java.simpleName
                    }
                )
            }
            var currentUser by remember {
                mutableStateOf<FirebaseUser?>(
                    if (firebaseInitError == null) {
                        runCatching { Firebase.auth.currentUser }.getOrNull()
                    } else null
                )
            }
            var signInLoading by remember { mutableStateOf(false) }
            var signInError by remember { mutableStateOf<String?>(null) }

            DisposableEffect(firebaseInitError) {
                if (firebaseInitError != null) {
                    onDispose { }
                } else {
                    val auth = runCatching { Firebase.auth }.getOrNull()
                    val listener = FirebaseAuth.AuthStateListener { a ->
                        currentUser = a.currentUser
                    }
                    auth?.addAuthStateListener(listener)
                    onDispose { auth?.removeAuthStateListener(listener) }
                }
            }

            StreamPulseTheme(darkTheme = true) {
                val initErr = firebaseInitError
                val user = currentUser
                when {
                    initErr != null -> {
                        CyberHudBackdrop {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            text = "Erro ao iniciar nuvem",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                        Text(
                                            text = initErr,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Button(
                                            onClick = {
                                                firebaseInitError = try {
                                                    if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
                                                        FirebaseApp.initializeApp(context.applicationContext)
                                                    }
                                                    Firebase.auth
                                                    null
                                                } catch (e: Throwable) {
                                                    e.localizedMessage ?: e::class.java.simpleName
                                                }
                                            },
                                        ) {
                                            Text("Tentar novamente")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    user == null -> {
                        AuthScreen(
                            isLoading = signInLoading,
                            errorMessage = signInError,
                            onStartAuth = {
                                signInLoading = true
                                signInError = null
                            },
                            onAuthResult = { result ->
                                signInLoading = false
                                result.onSuccess { signedIn ->
                                    currentUser = signedIn
                                    signInError = null
                                }.onFailure { err ->
                                    signInError = err.localizedMessage ?: "Falha na autenticação."
                                }
                            },
                            onValidationError = { msg -> signInError = msg },
                        )
                    }

                    else -> {
                        val scope = rememberCoroutineScope()
                        key(user.uid) {
                            val appContext = context.applicationContext
                            val repository = remember(appContext) {
                                StreamRepository(
                                    context = appContext,
                                    dao = AppDatabase.getInstance(appContext).streamDao(),
                                )
                            }
                            val cloudRepository = remember(appContext) { CloudSourceRepository(appContext) }
                            val scanner = remember { InternetScannerService() }
                            val viewModel: MainViewModel = viewModel(
                                key = user.uid,
                                factory = MainViewModel.factory(repository, cloudRepository, scanner),
                            )
                            val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()

                            StreamPulseTheme(darkTheme = darkTheme) {
                                StreamPulseApp(
                                    viewModel = viewModel,
                                    userEmail = user.email.orEmpty(),
                                    onSignOut = {
                                        scope.launch {
                                            AutoCaptureService.stop(appContext)
                                            M3u8LinkService.stop(appContext)
                                            M3u8HttpLinkServer.stopServer(clearPlaylists = true)
                                            signOutAccount()
                                            currentUser = null
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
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
private fun StreamPulseApp(
    viewModel: MainViewModel,
    userEmail: String,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val capturedHistory by viewModel.capturedHistory.collectAsStateWithLifecycle()
    val cloudSources by viewModel.cloudSources.collectAsStateWithLifecycle()
    val selectedSourceChannels by viewModel.selectedSourceChannels.collectAsStateWithLifecycle()
    val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()
    val desktopUa by viewModel.desktopUa.collectAsStateWithLifecycle()

    val selectedSource = remember(cloudSources, uiState.selectedSourceId) {
        cloudSources.find { it.id == uiState.selectedSourceId }
    }

    val snackbarHostState = remember { SnackbarHostState() }

    var showChannelDialog by remember { mutableStateOf(false) }
    var editingChannel by remember { mutableStateOf<RestreamChannel?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var isBrowserFullscreen by remember { mutableStateOf(false) }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(uiState.activeTab, uiState.captureSubTab) {
        if ((uiState.activeTab != AppTab.CAPTURE || uiState.captureSubTab != 0) && isBrowserFullscreen) {
            isBrowserFullscreen = false
        }
    }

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

    // Unified app-level Back handler (registered BEFORE child screens so PlayerScreen,
    // VaultScreen, CloudSourceDetailView, and CaptureScreen WebView history take priority).
    BackHandler {
        val handled = viewModel.navigateBack()
        if (!handled) {
            val now = System.currentTimeMillis()
            if (now - lastBackPressTime < 2000L) {
                (context as? Activity)?.finish()
            } else {
                lastBackPressTime = now
                Toast.makeText(
                    context,
                    "Pressione voltar novamente para sair",
                    Toast.LENGTH_SHORT,
                ).show()
            }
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

    if (uiState.isVaultOpen) {
        CyberHudBackdrop {
            VaultScreen(
                cloudSources = cloudSources,
                onBack = { viewModel.navigateBack() },
                onPlayStream = { title, url, category ->
                    viewModel.openPlayer(title, url, category = category, isLive = false)
                },
                onInspectUrl = { url ->
                    viewModel.inspectUrl(url, switchToTab = true)
                },
                onShowMessage = viewModel::showMessage,
            )
        }
        return
    }

    CyberHudBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val hideChrome = isBrowserFullscreen &&
                uiState.activeTab == AppTab.CAPTURE &&
                uiState.captureSubTab == 0

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail && !hideChrome) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                        ) {
                            NavigationBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = Color.Transparent,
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
                                        label = {
                                            Text(
                                                text = dest.tab.label,
                                                maxLines = 1,
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        ),
                                        modifier = Modifier.testTag(dest.tag),
                                    )
                                }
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
                    if (useRail && !hideChrome) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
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
                                    label = { Text(dest.tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag(dest.tag),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val showInAppBackBar = !hideChrome &&
                            uiState.canNavigateBack &&
                            uiState.activeTab != AppTab.DASHBOARD &&
                            !(uiState.activeTab == AppTab.SOURCE && selectedSource != null) &&
                            uiState.previousScreenLabel.isNotBlank()

                        AnimatedVisibility(
                            visible = showInAppBackBar,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        onClick = { viewModel.navigateBack() },
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .padding(vertical = 4.dp)
                                            .testTag("in_app_back_button"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                contentDescription = "Voltar para ${uiState.previousScreenLabel}",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "Voltar para ${uiState.previousScreenLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (uiState.activeTab) {
                            AppTab.DASHBOARD -> DashboardScreen(
                                channels = channels,
                                capturedHistory = capturedHistory,
                                cloudSourceCount = cloudSources.size,
                                checkingIds = uiState.checkingChannelIds,
                                isCheckingAll = uiState.isCheckingAll,
                                darkTheme = darkTheme,
                                onToggleTheme = viewModel::toggleTheme,
                                onNavigateCapture = {
                                    viewModel.selectCaptureSubTab(0)
                                    viewModel.selectTab(AppTab.CAPTURE)
                                },
                                onNavigateGlobalScan = viewModel::openGlobalScan,
                                onNavigateSource = { viewModel.selectTab(AppTab.SOURCE) },
                                onNavigateCodes = { viewModel.selectTab(AppTab.CODES) },
                                onOpenNewCode = {
                                    editingChannel = null
                                    viewModel.clearPendingSave()
                                    showChannelDialog = true
                                },
                                onOpenImportM3u = { showImportDialog = true },
                                onOpenVault = { viewModel.openVault() },
                                onCheckAll = viewModel::checkAllChannels,
                                onPlayChannel = { ch ->
                                    viewModel.openPlayer(ch.name, ch.streamUrl, ch.code, ch.category, ch.isLive)
                                },
                                onInspectUrl = { url -> viewModel.inspectUrl(url, switchToTab = true) },
                                onCheckChannel = viewModel::checkChannelStatus,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onOpenBookmark = { bm ->
                                    if (bm.isDirectStream) viewModel.openPlayer(bm.title, bm.url)
                                    else viewModel.openInBrowser(bm.url)
                                },
                                onShowMessage = viewModel::showMessage,
                            )

                            AppTab.CAPTURE -> CaptureScreen(
                                subTab = uiState.captureSubTab,
                                browserUrl = uiState.browserUrl,
                                desktopUa = desktopUa,
                                isScanningPage = uiState.isScanningPage,
                                isBrowserFullscreen = isBrowserFullscreen,
                                cloudSources = cloudSources,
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
                                onBrowserFullscreenChange = { isBrowserFullscreen = it },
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
                                onCreateSourceFromScan = { viewModel.openCreateSourceDialog(useCurrentScanDefault = true) },
                                onShowMessage = viewModel::showMessage,
                            )

                            AppTab.SOURCE -> RestreamSourceScreen(
                                userEmail = userEmail,
                                sources = cloudSources,
                                selectedSource = selectedSource,
                                selectedSourceChannels = selectedSourceChannels,
                                isLoadingSources = uiState.isLoadingSources,
                                isLoadingChannels = uiState.isLoadingSourceChannels,
                                isBuildingSource = uiState.isBuildingSource,
                                buildStatusText = uiState.sourceBuildStatus,
                                checkingCloudChannelIds = uiState.checkingCloudChannelIds,
                                selectedCountry = uiState.selectedCatalogCountry,
                                onOpenCreateSourceDialog = { viewModel.openCreateSourceDialog(useCurrentScanDefault = false) },
                                onSelectSource = viewModel::selectCloudSource,
                                onToggleSourceStatus = viewModel::toggleCloudSourceStatus,
                                onRenameSource = viewModel::renameCloudSource,
                                onDeleteSource = viewModel::deleteCloudSource,
                                onPlayChannel = { ch ->
                                    viewModel.openPlayer(ch.name, ch.streamUrl, ch.code, ch.category, false)
                                },
                                onInspectUrl = { url -> viewModel.inspectUrl(url, switchToTab = true) },
                                onProbeChannel = viewModel::probeCloudChannel,
                                onOpenWebsite = { url -> viewModel.openInBrowser(url) },
                                onDeleteChannel = viewModel::deleteCloudChannel,
                                onExportAllCatalogMetadata = viewModel::exportFullCatalogMetadata,
                                onOpenVault = { viewModel.openVault() },
                                onSignOut = onSignOut,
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
        }
    }

    if (uiState.showCreateSourceDialog) {
        CreateCloudSourceDialog(
            initialCountry = uiState.selectedCatalogCountry,
            initialCategory = uiState.selectedCatalogCategory,
            hasCurrentScanResults = uiState.scanResults.isNotEmpty(),
            defaultUseCurrentScan = uiState.defaultUseCurrentScanForDialog,
            currentScanCount = uiState.scanResults.size,
            isBuilding = uiState.isBuildingSource,
            statusText = uiState.sourceBuildStatus,
            onDismiss = viewModel::dismissCreateSourceDialog,
            onCreate = viewModel::createSeparateCloudSource,
        )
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
                        ) { Text("Copiar") }
                        Button(
                            onClick = { shareText(context, "Catálogo TV StreamPulse JSON", metadataExport) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Enviar") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissCatalogMetadataExport) { Text("Fechar") }
            },
        )
    }
}
