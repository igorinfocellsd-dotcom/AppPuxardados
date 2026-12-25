package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.CapturedStream
import com.example.data.CatalogAccessFilter
import com.example.data.PublicDirectorySource
import com.example.data.PublicTestCatalog
import com.example.data.ScanMode
import com.example.data.ScanProgress
import com.example.data.ScannedStreamItem
import com.example.data.StreamUtils
import com.example.data.TvCatalogStats
import com.example.ui.BrowserSessionStream
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.FormatTag
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
private const val DESKTOP_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptureScreen(
    subTab: Int,
    browserUrl: String,
    desktopUa: Boolean,
    isScanningPage: Boolean,
    sessionCaptured: List<BrowserSessionStream>,
    capturedHistory: List<CapturedStream>,
    scanMode: ScanMode,
    scanQuery: String,
    selectedDirectory: PublicDirectorySource,
    selectedCatalogCountry: String,
    selectedCatalogCategory: String,
    catalogAccessFilter: CatalogAccessFilter,
    catalogStats: TvCatalogStats?,
    verifyOnline: Boolean,
    scanProgress: ScanProgress,
    scanResults: List<ScannedStreamItem>,
    onSubTabChange: (Int) -> Unit,
    onBrowserUrlChange: (String) -> Unit,
    onToggleDesktopUa: () -> Unit,
    onScanPage: (String) -> Unit,
    onStreamIntercepted: (url: String, pageTitle: String, pageUrl: String) -> Unit,
    onPlayStream: (title: String, url: String) -> Unit,
    onInspectUrl: (String) -> Unit,
    onSaveToCodes: (url: String, title: String) -> Unit,
    onClearSession: () -> Unit,
    onDeleteCaptured: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onScanModeChange: (ScanMode) -> Unit,
    onScanQueryChange: (String) -> Unit,
    onSelectScanDirectory: (PublicDirectorySource) -> Unit,
    onSelectCatalogCountry: (String) -> Unit,
    onSelectCatalogCategory: (String) -> Unit,
    onSelectCatalogAccessFilter: (CatalogAccessFilter) -> Unit,
    onVerifyOnlineChange: (Boolean) -> Unit,
    onStartGlobalScan: (Boolean) -> Unit,
    onStopGlobalScan: () -> Unit,
    onProbeScannedStream: (ScannedStreamItem) -> Unit,
    onSaveScannedItem: (ScannedStreamItem) -> Unit,
    onSaveAllScannedResults: () -> Unit,
    onCreateSourceFromScan: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var addressInput by remember(browserUrl) { mutableStateOf(browserUrl) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var pageTitle by remember { mutableStateOf("") }
    var showCapturedSheet by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val navigateTo: (String) -> Unit = { raw ->
        val normalized = StreamUtils.normalizeUrl(raw)
        if (normalized.isNotEmpty()) {
            addressInput = normalized
            onBrowserUrlChange(normalized)
            if (StreamUtils.isStreamUrl(normalized)) {
                onStreamIntercepted(normalized, "URL Direta", normalized)
                onShowMessage("Link de stream capturado!")
            }
            webViewRef?.loadUrl(normalized)
        }
    }

    LaunchedEffect(desktopUa) {
        webViewRef?.let { wv ->
            wv.settings.userAgentString = if (desktopUa) DESKTOP_UA else MOBILE_UA
            wv.reload()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(
                selected = subTab == 0,
                onClick = { onSubTabChange(0) },
                text = { Text("Navegador") },
                modifier = Modifier.testTag("capture_tab_browser"),
            )
            Tab(
                selected = subTab == 1,
                onClick = { onSubTabChange(1) },
                text = { Text("Varredura") },
                modifier = Modifier.testTag("capture_tab_global_scan"),
            )
            Tab(
                selected = subTab == 2,
                onClick = { onSubTabChange(2) },
                text = { Text("Histórico (${capturedHistory.size})") },
                modifier = Modifier.testTag("capture_tab_history"),
            )
        }

        if (subTab == 0) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = addressInput,
                            onValueChange = { addressInput = it },
                            placeholder = { Text("Cole uma URL ou pesquise...") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            textStyle = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = { navigateTo(addressInput) },
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("capture_url_input"),
                        )
                        Surface(
                            onClick = { onScanPage(addressInput) },
                            enabled = !isScanningPage && addressInput.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.testTag("capture_scan_button"),
                        ) {
                            Box(
                                modifier = Modifier.size(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isScanningPage) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.DocumentScanner,
                                        contentDescription = stringResource(R.string.cd_scan_url),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { webViewRef?.goBack() }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(onClick = { webViewRef?.goForward() }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = stringResource(R.string.cd_forward),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(onClick = { webViewRef?.reload() }) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.cd_reload),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(onClick = onToggleDesktopUa) {
                                Icon(
                                    imageVector = if (desktopUa) Icons.Filled.DesktopWindows else Icons.Filled.Smartphone,
                                    contentDescription = stringResource(R.string.cd_desktop_mode),
                                    tint = if (desktopUa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Surface(
                            onClick = { showCapturedSheet = true },
                            color = if (sessionCaptured.isNotEmpty()) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = BorderStroke(
                                1.dp,
                                if (sessionCaptured.isNotEmpty()) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("capture_detected_pill"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Radar,
                                    contentDescription = stringResource(R.string.cd_captured_badge),
                                    tint = if (sessionCaptured.isNotEmpty()) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "${sessionCaptured.size} M3U8",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sessionCaptured.isNotEmpty()) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PublicTestCatalog.bookmarks.forEach { bm ->
                            FilterChip(
                                selected = addressInput == bm.url,
                                onClick = {
                                    if (bm.isDirectStream) {
                                        onStreamIntercepted(bm.url, bm.title, bm.url)
                                        onShowMessage("Stream de teste capturado: ${bm.title}")
                                        showCapturedSheet = true
                                    } else {
                                        navigateTo(bm.url)
                                    }
                                },
                                label = { Text(bm.title, maxLines = 1) },
                            )
                        }
                    }
                }
            }

            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.userAgentString = if (desktopUa) DESKTOP_UA else MOBILE_UA
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    pageTitle = title.orEmpty()
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrEmpty()) {
                                        addressInput = url
                                        onBrowserUrlChange(url)
                                    }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString().orEmpty()
                                    val accept = request?.requestHeaders?.get("Accept")
                                    if (reqUrl.startsWith("http", true) &&
                                        StreamUtils.isStreamUrl(reqUrl, accept)
                                    ) {
                                        view?.post {
                                            onStreamIntercepted(
                                                reqUrl,
                                                pageTitle.ifEmpty { StreamUtils.extractHost(addressInput) },
                                                addressInput,
                                            )
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }
                            loadUrl(browserUrl)
                            webViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else if (subTab == 1) {
            GlobalScanPanel(
                scanMode = scanMode,
                scanQuery = scanQuery,
                selectedDirectory = selectedDirectory,
                selectedCountry = selectedCatalogCountry,
                selectedCategory = selectedCatalogCategory,
                accessFilter = catalogAccessFilter,
                catalogStats = catalogStats,
                verifyOnline = verifyOnline,
                scanProgress = scanProgress,
                scanResults = scanResults,
                onScanModeChange = onScanModeChange,
                onQueryChange = onScanQueryChange,
                onDirectorySelect = onSelectScanDirectory,
                onCountrySelect = onSelectCatalogCountry,
                onCategorySelect = onSelectCatalogCategory,
                onAccessFilterSelect = onSelectCatalogAccessFilter,
                onVerifyOnlineChange = onVerifyOnlineChange,
                onStartScan = onStartGlobalScan,
                onStopScan = onStopGlobalScan,
                onProbeSingle = onProbeScannedStream,
                onPlayStream = onPlayStream,
                onInspectUrl = onInspectUrl,
                onOpenWebsite = { websiteUrl ->
                    onSubTabChange(0)
                    navigateTo(websiteUrl)
                },
                onSaveStream = onSaveScannedItem,
                onSaveAllResults = onSaveAllScannedResults,
                onCreateSourceFromScan = onCreateSourceFromScan,
                onShowMessage = onShowMessage,
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp),
                ) {
                    if (capturedHistory.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Streams detectados recentemente",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onClearHistory) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteSweep,
                                    contentDescription = stringResource(R.string.cd_clear_history),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("Limpar")
                            }
                        }
                    }

                    if (capturedHistory.isEmpty()) {
                        EmptyRadarState(
                            title = stringResource(R.string.empty_captures_title),
                            subtitle = stringResource(R.string.empty_captures_subtitle),
                            actionLabel = "Abrir Navegador",
                            onAction = { onSubTabChange(0) },
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(capturedHistory, key = { it.id }) { item ->
                                CapturedStreamItemCard(
                                    url = item.url,
                                    format = item.format,
                                    subtitle = "${item.pageTitle} • ${item.sourceMethod} • ${formatTime(item.detectedAt)}",
                                    onPlay = { onPlayStream(item.pageTitle, item.url) },
                                    onInspect = { onInspectUrl(item.url) },
                                    onCopy = {
                                        copyToClipboard(context, "URL M3U8", item.url)
                                        onShowMessage("URL M3U8 copiada")
                                    },
                                    onSave = { onSaveToCodes(item.url, item.pageTitle) },
                                    onDelete = { onDeleteCaptured(item.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCapturedSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCapturedSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Links Capturados (${sessionCaptured.size})",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (sessionCaptured.isNotEmpty()) {
                        TextButton(onClick = onClearSession) {
                            Text("Limpar sessão")
                        }
                    }
                }

                if (sessionCaptured.isEmpty()) {
                    Text(
                        text = "Nenhum link .m3u8 interceptado nesta sessão ainda. Dê play em algum vídeo público na página ou toque no ícone de scanner para extrair URLs diretas do HTML.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.height(340.dp),
                    ) {
                        items(sessionCaptured, key = { it.url }) { stream ->
                            CapturedStreamItemCard(
                                url = stream.url,
                                format = stream.format,
                                subtitle = stream.pageTitle,
                                onPlay = {
                                    showCapturedSheet = false
                                    onPlayStream(stream.pageTitle, stream.url)
                                },
                                onInspect = {
                                    showCapturedSheet = false
                                    onInspectUrl(stream.url)
                                },
                                onCopy = {
                                    copyToClipboard(context, "URL M3U8", stream.url)
                                    onShowMessage("URL copiada")
                                },
                                onSave = {
                                    showCapturedSheet = false
                                    onSaveToCodes(stream.url, stream.pageTitle)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapturedStreamItemCard(
    url: String,
    format: String,
    subtitle: String,
    onPlay: () -> Unit,
    onInspect: () -> Unit,
    onCopy: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FormatTag(
                    text = format,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = url,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        onClick = onPlay,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_stream),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Testar",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                    IconButton(onClick = onSave) {
                        Icon(
                            imageVector = Icons.Filled.BookmarkAdd,
                            contentDescription = "Salvar no Restream",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = onInspect) {
                        Icon(
                            imageVector = Icons.Filled.Radar,
                            contentDescription = stringResource(R.string.cd_inspect_stream),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_url),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    if (onDelete != null) {
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.cd_delete),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String {
    return runCatching {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
    }.getOrDefault("")
}
