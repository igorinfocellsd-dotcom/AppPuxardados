package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.CaptureQualityFilter
import com.example.data.CloudSource
import com.example.data.CloudSourceRepository
import com.example.data.ExtractedVaultItem
import com.example.data.M3uImportTester
import com.example.data.M3uPlusExtractor
import com.example.data.M3uPlusSummary
import com.example.data.SavedVaultPlaylist
import com.example.data.VaultContentType
import com.example.data.VaultManager
import com.example.service.AutoCaptureService
import com.example.service.M3u8HttpLinkServer
import com.example.ui.components.CyberChipBadge
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.FormatTag
import com.example.ui.components.HudCard
import com.example.ui.components.LiveBeaconDot
import com.example.ui.components.VaultExternalUrlCard
import com.example.ui.components.VaultLockGate
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun VaultScreen(
    cloudSources: List<CloudSource>,
    onBack: () -> Unit,
    onPlayStream: (title: String, url: String, category: String) -> Unit,
    onInspectUrl: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    var isUnlocked by remember { mutableStateOf(false) }

    if (!isUnlocked) {
        VaultLockGate(
            onBack = onBack,
            onUnlocked = { isUnlocked = true },
            modifier = modifier,
        )
        return
    }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cloudRepo = remember(context.applicationContext) { CloudSourceRepository(context.applicationContext) }

    var savedLists by remember { mutableStateOf(VaultManager.loadSavedPlaylists(context)) }
    var urlInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var typeFilter by remember { mutableIntStateOf(0) } // 0=Todos, 1=Live, 2=Movie, 3=Series, 4=Online
    var selectedCategory by remember { mutableStateOf("Todas") }

    var isExtracting by remember { mutableStateOf(false) }
    var isProbing by remember { mutableStateOf(false) }
    var probeDone by remember { mutableIntStateOf(0) }
    var probeTotal by remember { mutableIntStateOf(0) }
    var probeOnline by remember { mutableIntStateOf(0) }
    var probeTargetName by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var extractedItems by remember { mutableStateOf<List<ExtractedVaultItem>>(emptyList()) }
    var summary by remember { mutableStateOf<M3uPlusSummary?>(null) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var showSync24hPicker by remember { mutableStateOf(false) }
    var showExternalUrlCard by remember { mutableStateOf(true) }
    var isUploading by remember { mutableStateOf(false) }

    val filteredItems = remember(extractedItems, search, typeFilter, selectedCategory) {
        val q = search.trim().lowercase()
        extractedItems.filter { item ->
            when (typeFilter) {
                1 -> item.contentType == VaultContentType.LIVE
                2 -> item.contentType == VaultContentType.MOVIE
                3 -> item.contentType == VaultContentType.SERIES
                4 -> item.isOnline == true
                else -> true
            }
        }.filter { item ->
            selectedCategory == "Todas" || item.category == selectedCategory
        }.filter { item ->
            if (q.isEmpty()) true
            else item.name.lowercase().contains(q) ||
                item.category.lowercase().contains(q) ||
                item.host.lowercase().contains(q) ||
                item.resolvedIp.contains(q)
        }
    }

    val saveM3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val m3u = M3uPlusExtractor.buildFilteredM3u8(filteredItems, labelInput.ifBlank { "Cofre M3U+" })
                context.contentResolver.openOutputStream(uri)?.use { it.write(m3u.toByteArray(Charsets.UTF_8)) }
                    ?: error("Falha ao abrir arquivo.")
            }.onSuccess {
                onShowMessage("Lista .m3u8 (${filteredItems.size} links) salva!")
            }.onFailure { err ->
                onShowMessage("Erro: ${err.localizedMessage ?: "falha"}")
            }
        }
    }

    fun startExtraction(targetUrl: String, customLabel: String = labelInput) {
        val clean = targetUrl.trim()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) {
            errorMsg = "Informe uma URL HTTP ou HTTPS válida."
            return
        }
        isExtracting = true
        errorMsg = null
        scope.launch {
            M3uPlusExtractor.fetchAndExtract(clean)
                .onSuccess { (items, sum) ->
                    extractedItems = items
                    summary = sum
                    selectedCategory = "Todas"
                    typeFilter = 0
                    savedLists = VaultManager.savePlaylist(context, customLabel, clean, items.size)
                    onShowMessage("${items.size} link(s) direto(s) extraído(s)!")
                }
                .onFailure { err ->
                    errorMsg = err.localizedMessage ?: "Falha ao abrir a lista M3U_Plus."
                }
            isExtracting = false
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("vault_back_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                        }
                        Column {
                            Text(
                                text = "Cofre M3U+",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                LiveBeaconDot(color = MaterialTheme.colorScheme.secondary, size = 6.dp)
                                Text(
                                    text = "ÁREA RESTRITA • DESBLOQUEADA",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { isUnlocked = false },
                        modifier = Modifier.testTag("vault_relock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Bloquear cofre",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            item {
                HudCard(accent = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it; errorMsg = null },
                            label = { Text("URL da lista M3U / M3U_Plus") },
                            placeholder = { Text("https://servidor.com/get.php?username=...&type=m3u_plus") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_url_input"),
                        )
                        OutlinedTextField(
                            value = labelInput,
                            onValueChange = { labelInput = it.take(48) },
                            label = { Text("Apelido opcional para salvar") },
                            placeholder = { Text("Ex.: Minha Lista Principal") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text.orEmpty().trim()
                                    if (clip.isNotBlank()) {
                                        urlInput = clip
                                        errorMsg = null
                                    } else {
                                        onShowMessage("Área de transferência vazia.")
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Colar")
                            }
                            Button(
                                onClick = { startExtraction(urlInput) },
                                enabled = !isExtracting && !isProbing && urlInput.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("vault_extract_button"),
                            ) {
                                if (isExtracting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Extraindo...")
                                } else {
                                    Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Extrair Todos os Links", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (errorMsg != null) {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            if (savedLists.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Listas salvas no Cofre",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            savedLists.forEach { saved ->
                                SavedPlaylistChip(
                                    item = saved,
                                    onLoad = {
                                        urlInput = saved.url
                                        labelInput = saved.label
                                        startExtraction(saved.url, saved.label)
                                    },
                                    onDelete = {
                                        savedLists = VaultManager.deletePlaylist(context, saved.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            val sum = summary
            if (sum != null) {
                item {
                    HudCard(accent = MaterialTheme.colorScheme.secondary, showBrackets = false, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CyberChipBadge(text = "${sum.totalCount} LINKS", accent = MaterialTheme.colorScheme.primary)
                                CyberChipBadge(text = "${sum.liveCount} AO VIVO", accent = MaterialTheme.colorScheme.secondary)
                                CyberChipBadge(text = "${sum.movieCount} FILMES", accent = MaterialTheme.colorScheme.tertiary)
                                CyberChipBadge(text = "${sum.seriesCount} SÉRIES", accent = MaterialTheme.colorScheme.tertiary)
                                CyberChipBadge(text = "${sum.uniqueHostCount} HOSTS", accent = MaterialTheme.colorScheme.primary)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                sum.formatCounts.forEach { (fmt, count) ->
                                    FormatTag(text = "$fmt: $count")
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        if (isProbing || filteredItems.isEmpty()) return@Button
                                        isProbing = true
                                        val targetBatch = filteredItems.take(120)
                                        probeDone = 0
                                        probeTotal = targetBatch.size
                                        probeOnline = 0
                                        scope.launch {
                                            val updatedMap = M3uPlusExtractor.probeBatch(targetBatch, maxProbe = 120) { d, t, name, ok ->
                                                probeDone = d
                                                probeTotal = t
                                                probeTargetName = name
                                                probeOnline = ok
                                            }
                                            extractedItems = extractedItems.map { updatedMap[it.id] ?: it }
                                            isProbing = false
                                            onShowMessage("Análise concluída: $probeOnline/${targetBatch.size} online!")
                                        }
                                    },
                                    enabled = !isProbing && filteredItems.isNotEmpty(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp).testTag("vault_probe_ips_button"),
                                ) {
                                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("IPs & Teste")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val links = M3uPlusExtractor.buildDirectLinksText(filteredItems)
                                        copyToClipboard(context, "Links Diretos M3U+", links)
                                        onShowMessage("${filteredItems.size} link(s) copiado(s)!")
                                    },
                                    enabled = filteredItems.isNotEmpty(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp).testTag("vault_copy_all_links_button"),
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Copiar (${filteredItems.size})")
                                }
                                OutlinedButton(
                                    onClick = { saveM3uLauncher.launch("cofre_m3u_plus.m3u8") },
                                    enabled = filteredItems.isNotEmpty(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(".M3U8")
                                }
                                OutlinedButton(
                                    onClick = { showExternalUrlCard = !showExternalUrlCard },
                                    enabled = filteredItems.isNotEmpty(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp).testTag("vault_generate_external_url_button"),
                                ) {
                                    Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("URL Externa")
                                }
                                OutlinedButton(
                                    onClick = { showSync24hPicker = true },
                                    enabled = cloudSources.isNotEmpty(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp).testTag("vault_start_24h_sync_button"),
                                ) {
                                    Icon(Icons.Filled.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("24h Online")
                                }
                                OutlinedButton(
                                    onClick = { showSourcePicker = true },
                                    enabled = filteredItems.isNotEmpty() && cloudSources.isNotEmpty(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp).testTag("vault_send_to_cloud_button"),
                                ) {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Enviar Nuvem")
                                }
                            }
                            if (isProbing) {
                                val pct = if (probeTotal > 0) probeDone.toFloat() / probeTotal.toFloat() else 0f
                                LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = "Testando $probeDone/$probeTotal • $probeOnline online • $probeTargetName",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (showExternalUrlCard && filteredItems.isNotEmpty()) {
                    item {
                        VaultExternalUrlCard(
                            items = filteredItems,
                            playlistTitle = labelInput.ifBlank { "Cofre M3U+" },
                            onShowMessage = onShowMessage,
                        )
                    }
                }

                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Buscar canal, categoria, host ou IP...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            0 to "Todos (${extractedItems.size})",
                            1 to "Ao Vivo (${sum.liveCount})",
                            2 to "Filmes (${sum.movieCount})",
                            3 to "Séries (${sum.seriesCount})",
                            4 to "Online (${extractedItems.count { it.isOnline == true }})",
                        ).forEach { (idx, label) ->
                            FilterChip(
                                selected = typeFilter == idx,
                                onClick = { typeFilter = idx },
                                label = { Text(label) },
                            )
                        }
                    }
                    if (sum.categoryCounts.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = selectedCategory == "Todas",
                                onClick = { selectedCategory = "Todas" },
                                label = { Text("Todas cat.") },
                            )
                            sum.categoryCounts.take(20).forEach { (cat, cnt) ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text("$cat ($cnt)") },
                                )
                            }
                        }
                    }
                }

                items(filteredItems.take(300), key = { it.id }) { item ->
                    VaultExtractedCard(
                        item = item,
                        onPlay = { onPlayStream(item.name, item.playbackUrl(), item.category) },
                        onInspect = { onInspectUrl(item.playbackUrl()) },
                        onCopyUrl = {
                            copyToClipboard(context, item.name, item.playbackUrl())
                            onShowMessage("Link direto copiado!")
                        },
                        onCopyIp = {
                            copyToClipboard(context, "IP ${item.name}", item.resolvedIp)
                            onShowMessage("IP ${item.resolvedIp} copiado!")
                        },
                    )
                }
            } else if (!isExtracting) {
                item {
                    EmptyRadarState(
                        title = "Cofre pronto para extração",
                        subtitle = "Cole a URL da sua lista M3U ou M3U_Plus acima para extrair todos os links diretos de reprodução, classificar por categoria e analisar IPs.",
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showSourcePicker) {
        AlertDialog(
            onDismissRequest = { if (!isUploading) showSourcePicker = false },
            title = { Text("Enviar para Fonte na Nuvem") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Escolha a fonte para receber até 400 links filtrados (${filteredItems.size} disponíveis):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    cloudSources.forEach { src ->
                        Surface(
                            onClick = {
                                if (isUploading) return@Surface
                                isUploading = true
                                val payload = filteredItems.take(400).map { it.toScannedStreamItem() }
                                scope.launch {
                                    cloudRepo.addVerifiedChannelsToSourceById(src.id, payload)
                                        .onSuccess { (added, updatedChannels) ->
                                            val snap = cloudRepo.getSourceSnapshot(src.id) ?: src
                                            if (updatedChannels.isNotEmpty()) {
                                                M3u8HttpLinkServer.updatePlaylist(context, snap, updatedChannels)
                                            }
                                            onShowMessage("$added link(s) enviado(s) para ${src.code}!")
                                            showSourcePicker = false
                                        }
                                        .onFailure { err ->
                                            onShowMessage("Erro: ${err.localizedMessage ?: "falha"}")
                                        }
                                    isUploading = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(src.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${src.code} • ${src.channelCount} canais", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFontFamily)
                                }
                                if (isUploading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSourcePicker = false }, enabled = !isUploading) { Text("Fechar") }
            },
        )
    }

    if (showSync24hPicker) {
        AlertDialog(
            onDismissRequest = { showSync24hPicker = false },
            title = { Text("Ativar Sincronização 24h") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Escolha a fonte que receberá automaticamente apenas os canais online das suas listas Plus salvas (e removerá links offline):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    cloudSources.forEach { src ->
                        Surface(
                            onClick = {
                                AutoCaptureService.start(
                                    context = context,
                                    sourceId = src.id,
                                    sourceName = src.name,
                                    sourceCode = src.code,
                                    country = src.country.ifBlank { "BR" },
                                    category = src.category.ifBlank { "all" },
                                    qualityFilter = CaptureQualityFilter.ALL_ONLINE,
                                    intervalMinutes = 15,
                                    syncPlusLists = true,
                                    includePublicCatalog = true,
                                    autoPruneOffline = true,
                                )
                                onShowMessage("Sincronização 24h ativada em ${src.code}!")
                                showSync24hPicker = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(src.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${src.code} • ${src.channelCount} canais", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFontFamily)
                                }
                                Icon(Icons.Filled.Autorenew, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSync24hPicker = false }) { Text("Fechar") }
            },
        )
    }
}

@Composable
private fun SavedPlaylistChip(
    item: SavedVaultPlaylist,
    onLoad: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onLoad,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(item.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("${item.channelCount} links", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remover lista salva", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun VaultExtractedCard(
    item: ExtractedVaultItem,
    onPlay: () -> Unit,
    onInspect: () -> Unit,
    onCopyUrl: () -> Unit,
    onCopyIp: () -> Unit,
) {
    val accent = when (item.isOnline) {
        true -> if (item.isEncrypted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.primary
    }
    HudCard(accent = accent, showBrackets = false, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.logoUrl.isNotBlank() && !item.logoUrl.endsWith(".svg", true)) {
                        AsyncImage(
                            model = item.logoUrl,
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(4.dp),
                        )
                    } else {
                        Icon(Icons.Filled.LiveTv, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FormatTag(text = item.contentType.label, containerColor = accent.copy(alpha = 0.16f), contentColor = accent)
                        FormatTag(text = item.format)
                        FormatTag(text = item.category)
                        if (item.quality.isNotBlank()) FormatTag(text = item.quality)
                        if (item.latencyMs > 0L) FormatTag(text = "${item.latencyMs}ms")
                    }
                }
            }

            if (item.resolvedIp.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "IP: ${item.resolvedIp} • ${item.host}${if (item.wasRedirected) " [redir]" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCopyIp) { Text("Copiar IP") }
                }
            }

            Text(
                text = M3uImportTester.maskCredentials(item.playbackUrl()),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onPlay,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Reproduzir", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                        Text("Play", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onInspect) {
                        Icon(Icons.Filled.Radar, contentDescription = "Inspecionar", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = onCopyUrl) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar link direto", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
    }
}
