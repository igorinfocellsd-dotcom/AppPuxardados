package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.CloudSource
import com.example.data.CloudSourceRepository
import com.example.data.M3uImportTester
import com.example.data.TestedM3uChannel
import com.example.service.M3u8HttpLinkServer
import com.example.ui.components.CyberChipBadge
import com.example.ui.components.FormatTag
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun ImportM3uToSourceDialog(
    source: CloudSource,
    onDismiss: () -> Unit,
    onImported: (addedCount: Int) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cloudRepo = remember(context.applicationContext) { CloudSourceRepository(context.applicationContext) }

    var inputMode by remember { mutableIntStateOf(0) } // 0 = URL (M3U_Plus), 1 = Paste Text
    var playlistUrl by remember { mutableStateOf("") }
    var rawText by remember { mutableStateOf("") }
    var onlyLiveChannels by remember { mutableStateOf(true) }
    var onlyOnline by remember { mutableStateOf(true) }
    var skipEncrypted by remember { mutableStateOf(true) }
    var maxToTest by remember { mutableIntStateOf(100) }
    var resultsFilter by remember { mutableIntStateOf(0) } // 0 = All, 1 = Online

    var isDownloading by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }
    var totalFoundInList by remember { mutableIntStateOf(0) }
    var testedDone by remember { mutableIntStateOf(0) }
    var testedTotal by remember { mutableIntStateOf(0) }
    var onlineFound by remember { mutableIntStateOf(0) }
    var currentChannelName by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var results by remember { mutableStateOf<List<TestedM3uChannel>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val parsedTextCount = remember(rawText, onlyLiveChannels) {
        if (rawText.isBlank()) 0 else M3uImportTester.countChannelsInList(rawText, onlyLiveChannels)
    }

    val visibleResults = remember(results, resultsFilter, skipEncrypted) {
        when (resultsFilter) {
            1 -> results.filter { it.isOnline && (!skipEncrypted || !it.isEncrypted) }
            else -> results
        }
    }

    val busy = isDownloading || isTesting || isUploading

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.95f)
            .padding(vertical = 12.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Dns,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        text = "Importar Lista (URL ou M3U8)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Destino: ${source.name} (${source.code})",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (results.isEmpty() && !isTesting && !isDownloading) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = inputMode == 0,
                            onClick = { inputMode = 0; errorMsg = null },
                            leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Por Link (URL)") },
                            modifier = Modifier.weight(1f).testTag("import_mode_url_chip"),
                        )
                        FilterChip(
                            selected = inputMode == 1,
                            onClick = { inputMode = 1; errorMsg = null },
                            leadingIcon = { Icon(Icons.Filled.TextSnippet, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Colar Texto") },
                            modifier = Modifier.weight(1f).testTag("import_mode_text_chip"),
                        )
                    }

                    if (inputMode == 0) {
                        OutlinedTextField(
                            value = playlistUrl,
                            onValueChange = { playlistUrl = it; errorMsg = null },
                            label = { Text("Link M3U / M3U_Plus / Xtream") },
                            placeholder = { Text("https://servidor.com/get.php?username=...&type=m3u_plus&output=mpegts") },
                            singleLine = false,
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_m3u_url_input"),
                        )
                    } else {
                        OutlinedTextField(
                            value = rawText,
                            onValueChange = { rawText = it; errorMsg = null },
                            label = { Text("Cole sua lista #EXTM3U ou links .m3u8/.ts") },
                            placeholder = { Text("#EXTM3U\n#EXTINF:-1 tvg-logo=\"...\" group-title=\"Notícias\",Canal\nhttps://servidor.com/live.m3u8") },
                            minLines = 4,
                            maxLines = 7,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_m3u_ip_input"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clip = clipboardManager.getText()?.text.orEmpty().trim()
                                if (clip.isBlank()) {
                                    onShowMessage("Área de transferência vazia.")
                                } else if (inputMode == 0) {
                                    playlistUrl = clip
                                    errorMsg = null
                                } else {
                                    rawText = clip
                                    errorMsg = null
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("import_m3u_paste_button"),
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Colar")
                        }
                        if (inputMode == 1 && parsedTextCount > 0) {
                            CyberChipBadge(
                                text = "$parsedTextCount CANAIS",
                                accent = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = onlyLiveChannels,
                            onClick = { onlyLiveChannels = !onlyLiveChannels },
                            label = { Text("Só ao vivo") },
                            modifier = Modifier.testTag("import_m3u_only_live_chip"),
                        )
                        FilterChip(
                            selected = onlyOnline,
                            onClick = { onlyOnline = !onlyOnline },
                            label = { Text("Só online") },
                            modifier = Modifier.testTag("import_m3u_only_online_chip"),
                        )
                        FilterChip(
                            selected = skipEncrypted,
                            onClick = { skipEncrypted = !skipEncrypted },
                            label = { Text("Pular DRM") },
                            modifier = Modifier.testTag("import_m3u_skip_drm_chip"),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Limite:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        listOf(50, 100, 200, 400).forEach { limit ->
                            FilterChip(
                                selected = maxToTest == limit,
                                onClick = { maxToTest = limit },
                                label = { Text("$limit") },
                                modifier = Modifier.testTag("import_m3u_limit_$limit"),
                            )
                        }
                    }

                    Text(
                        text = "Baixa a lista, filtra canais ao vivo, puxa nome, categoria e logo, resolve o IP real de cada servidor (inclusive após redirecionamento) e testa antes de enviar para a nuvem.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (isDownloading) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Baixando lista M3U / M3U_Plus...",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = M3uImportTester.maskCredentials(playlistUrl),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (isTesting) {
                    val progress = if (testedTotal > 0) testedDone.toFloat() / testedTotal.toFloat() else 0f
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Testando IPs ($testedDone/$testedTotal)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "$onlineFound online",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            if (totalFoundInList > testedTotal) {
                                Text(
                                    text = "Mostrando lote de $testedTotal de $totalFoundInList canais encontrados.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = currentChannelName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (results.isNotEmpty() && !isTesting && !isDownloading) {
                    val onlineTotal = results.count { it.isOnline && (!skipEncrypted || !it.isEncrypted) }
                    val offlineTotal = results.size - onlineTotal
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = resultsFilter == 0,
                                onClick = { resultsFilter = 0 },
                                label = { Text("Todos (${results.size})") },
                            )
                            FilterChip(
                                selected = resultsFilter == 1,
                                onClick = { resultsFilter = 1 },
                                label = { Text("OK ($onlineTotal)") },
                            )
                        }
                        TextButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == onlineTotal && onlineTotal > 0) {
                                    emptySet()
                                } else {
                                    results.filter { it.isOnline && (!skipEncrypted || !it.isEncrypted) }
                                        .map { it.entry.id }
                                        .toSet()
                                }
                            },
                        ) {
                            Text(if (selectedIds.isNotEmpty()) "Limpar" else "Marcar OK")
                        }
                    }
                    if (totalFoundInList > results.size) {
                        Text(
                            text = "Lista total: $totalFoundInList canais • Testados: ${results.size} ($onlineTotal OK, $offlineTotal OFF)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 330.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(visibleResults, key = { it.entry.id }) { item ->
                            val accent = when {
                                item.isOnline && item.isEncrypted -> MaterialTheme.colorScheme.tertiary
                                item.isOnline -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.error
                            }
                            val checked = item.entry.id in selectedIds
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            selectedIds = if (isChecked) {
                                                selectedIds + item.entry.id
                                            } else {
                                                selectedIds - item.entry.id
                                            }
                                        },
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (item.entry.logoUrl.isNotBlank() && !item.entry.logoUrl.endsWith(".svg", true)) {
                                            AsyncImage(
                                                model = item.entry.logoUrl,
                                                contentDescription = item.entry.name,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize().padding(3.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.LiveTv,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = item.entry.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            FormatTag(
                                                text = when {
                                                    item.isOnline && item.isEncrypted -> "DRM"
                                                    item.isOnline -> "ONLINE"
                                                    else -> "OFFLINE"
                                                },
                                                containerColor = accent.copy(alpha = 0.16f),
                                                contentColor = accent,
                                            )
                                            FormatTag(text = item.entry.category)
                                            val q = item.quality.ifBlank { item.entry.qualityHint }
                                            if (q.isNotBlank() && q != "AUTO") FormatTag(text = q)
                                            if (item.httpCode > 0) FormatTag(text = "HTTP ${item.httpCode}")
                                            if (item.latencyMs > 0) FormatTag(text = "${item.latencyMs}ms")
                                        }
                                        Text(
                                            text = buildString {
                                                append("IP: ")
                                                append(item.resolvedIp.ifBlank { "não resolvido" })
                                                if (item.host.isNotBlank()) append(" • ${item.host}")
                                                if (item.wasRedirected) append(" [redir]")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!item.error.isNullOrBlank()) {
                                            Text(
                                                text = item.error,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (item.resolvedIp.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                copyToClipboard(context, "IP ${item.entry.name}", item.resolvedIp)
                                                onShowMessage("IP ${item.resolvedIp} copiado!")
                                            },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = "Copiar IP",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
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
        },
        confirmButton = {
            if (results.isEmpty()) {
                Button(
                    onClick = {
                        errorMsg = null
                        scope.launch {
                            val listText = if (inputMode == 0) {
                                val targetUrl = playlistUrl.trim()
                                if (!targetUrl.startsWith("http://", true) && !targetUrl.startsWith("https://", true)) {
                                    errorMsg = "Cole um link HTTP ou HTTPS válido."
                                    return@launch
                                }
                                isDownloading = true
                                val dl = M3uImportTester.fetchPlaylistFromUrl(targetUrl)
                                isDownloading = false
                                val downloaded = dl.getOrElse { err ->
                                    errorMsg = err.localizedMessage ?: "Falha ao baixar a lista."
                                    return@launch
                                }
                                downloaded
                            } else {
                                rawText
                            }

                            totalFoundInList = M3uImportTester.countChannelsInList(listText, onlyLiveChannels)
                            val parsed = M3uImportTester.parsePastedList(
                                rawText = listText,
                                onlyLiveChannels = onlyLiveChannels,
                                maxEntries = maxToTest,
                            )
                            if (parsed.isEmpty()) {
                                errorMsg = "Nenhum canal ao vivo encontrado nessa lista."
                                return@launch
                            }

                            isTesting = true
                            testedDone = 0
                            testedTotal = parsed.size
                            onlineFound = 0
                            val tested = M3uImportTester.resolveAndTestAll(parsed) { done, total, name, online ->
                                testedDone = done
                                testedTotal = total
                                currentChannelName = name
                                onlineFound = online
                            }
                            results = tested
                            selectedIds = tested.filter { ch ->
                                (!onlyOnline || ch.isOnline) && (!skipEncrypted || !ch.isEncrypted)
                            }.map { it.entry.id }.toSet()
                            isTesting = false
                        }
                    },
                    enabled = !busy && ((inputMode == 0 && playlistUrl.isNotBlank()) || (inputMode == 1 && parsedTextCount > 0)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("import_m3u_start_test_button"),
                ) {
                    Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(if (inputMode == 0) "Baixar e Testar" else "Extrair IP e Testar")
                }
            } else {
                Button(
                    onClick = {
                        val toSend = results.filter { it.entry.id in selectedIds }.map { it.toScannedStreamItem() }
                        if (toSend.isEmpty()) {
                            errorMsg = "Selecione pelo menos 1 canal para enviar."
                            return@Button
                        }
                        isUploading = true
                        errorMsg = null
                        scope.launch {
                            val res = cloudRepo.addVerifiedChannelsToSourceById(source.id, toSend)
                            isUploading = false
                            res.onSuccess { (added, updatedChannels) ->
                                val snap = cloudRepo.getSourceSnapshot(source.id) ?: source
                                if (updatedChannels.isNotEmpty()) {
                                    M3u8HttpLinkServer.updatePlaylist(context, snap, updatedChannels)
                                }
                                onImported(added)
                                onDismiss()
                            }.onFailure { err ->
                                errorMsg = err.localizedMessage ?: "Falha ao enviar canais para a nuvem."
                            }
                        }
                    },
                    enabled = !busy && selectedIds.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("import_m3u_send_to_source_button"),
                ) {
                    if (isUploading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondary,
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Enviando...")
                    } else {
                        Icon(
                            imageVector = if (selectedIds.isNotEmpty()) Icons.Filled.CloudUpload else Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Enviar ${selectedIds.size} para ${source.code}")
                    }
                }
            }
        },
        dismissButton = {
            if (results.isNotEmpty() && !busy) {
                TextButton(onClick = {
                    results = emptyList()
                    selectedIds = emptySet()
                    errorMsg = null
                }) { Text("Nova Lista") }
            }
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Fechar") }
        },
    )
}
