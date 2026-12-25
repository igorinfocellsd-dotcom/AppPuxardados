package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Radar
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
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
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
    val clipboardManager: ClipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cloudRepo = remember(context.applicationContext) { CloudSourceRepository(context.applicationContext) }

    var rawText by remember { mutableStateOf("") }
    var onlyOnline by remember { mutableStateOf(true) }
    var skipEncrypted by remember { mutableStateOf(true) }

    var isTesting by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }
    var testedDone by remember { mutableIntStateOf(0) }
    var testedTotal by remember { mutableIntStateOf(0) }
    var onlineFound by remember { mutableIntStateOf(0) }
    var currentChannelName by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var results by remember { mutableStateOf<List<TestedM3uChannel>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val parsedPreviewCount = remember(rawText) {
        if (rawText.isBlank()) 0 else M3uImportTester.parsePastedList(rawText).size
    }

    AlertDialog(
        onDismissRequest = { if (!isTesting && !isUploading) onDismiss() },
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
                        text = "Importar M3U8 (IP + Teste)",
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
                if (results.isEmpty() && !isTesting) {
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = {
                            rawText = it
                            errorMsg = null
                        },
                        label = { Text("Cole sua lista #EXTM3U ou links .m3u8") },
                        placeholder = { Text("#EXTM3U\n#EXTINF:-1 group-title=\"Notícias\",Canal Exemplo\nhttps://servidor.com/live.m3u8") },
                        minLines = 5,
                        maxLines = 8,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_m3u_ip_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clip = clipboardManager.getText()?.text.orEmpty()
                                if (clip.isNotBlank()) {
                                    rawText = clip
                                    errorMsg = null
                                } else {
                                    onShowMessage("Área de transferência vazia.")
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("import_m3u_paste_button"),
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Colar")
                        }
                        if (parsedPreviewCount > 0) {
                            CyberChipBadge(
                                text = "$parsedPreviewCount CANAIS DETECTADOS",
                                accent = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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

                    Text(
                        text = "O sistema resolve o IP real de cada servidor (DNS + redirecionamentos), testa o sinal HLS e mantém a URL original funcional para evitar bloqueios de CDN/SSL.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                                    text = "Resolvendo IPs e testando ($testedDone/$testedTotal)",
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

                if (results.isNotEmpty() && !isTesting) {
                    val onlineTotal = results.count { it.isOnline && (!skipEncrypted || !it.isEncrypted) }
                    val offlineTotal = results.size - onlineTotal
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CyberChipBadge(text = "$onlineTotal OK", accent = MaterialTheme.colorScheme.secondary)
                            CyberChipBadge(text = "$offlineTotal OFF", accent = MaterialTheme.colorScheme.error)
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

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(results, key = { it.entry.id }) { item ->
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
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                            if (item.quality.isNotBlank() && item.quality != "AUTO") {
                                                FormatTag(text = item.quality)
                                            }
                                            if (item.httpCode > 0) {
                                                FormatTag(text = "HTTP ${item.httpCode}")
                                            }
                                            if (item.latencyMs > 0) {
                                                FormatTag(text = "${item.latencyMs}ms")
                                            }
                                        }
                                        Text(
                                            text = buildString {
                                                append("IP: ")
                                                append(item.resolvedIp.ifBlank { "não resolvido" })
                                                if (item.host.isNotBlank()) append(" (${item.host})")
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
                        val parsed = M3uImportTester.parsePastedList(rawText)
                        if (parsed.isEmpty()) {
                            errorMsg = "Nenhum link http:// ou https:// encontrado no texto colado."
                            return@Button
                        }
                        isTesting = true
                        testedDone = 0
                        testedTotal = parsed.size
                        onlineFound = 0
                        errorMsg = null
                        scope.launch {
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
                    enabled = !isTesting && parsedPreviewCount > 0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("import_m3u_start_test_button"),
                ) {
                    Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Extrair IP e Testar")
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
                    enabled = !isUploading && selectedIds.isNotEmpty(),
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
            if (results.isNotEmpty() && !isTesting && !isUploading) {
                TextButton(onClick = {
                    results = emptyList()
                    selectedIds = emptySet()
                    errorMsg = null
                }) { Text("Nova Lista") }
            }
            TextButton(
                onClick = onDismiss,
                enabled = !isTesting && !isUploading,
            ) { Text("Fechar") }
        },
    )
}
