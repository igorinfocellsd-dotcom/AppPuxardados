package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RestreamChannel
import com.example.data.StreamCategories
import com.example.data.StreamUtils
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.RestreamChannelCard
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun CodesScreen(
    channels: List<RestreamChannel>,
    searchQuery: String,
    selectedCategory: String,
    checkingIds: Set<Long>,
    isCheckingAll: Boolean,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onPlayChannel: (RestreamChannel) -> Unit,
    onInspectUrl: (String) -> Unit,
    onCheckChannel: (RestreamChannel) -> Unit,
    onCheckAll: () -> Unit,
    onToggleFavorite: (RestreamChannel) -> Unit,
    onEditChannel: (RestreamChannel) -> Unit,
    onDeleteChannel: (RestreamChannel) -> Unit,
    onOpenAddDialog: () -> Unit,
    onOpenImportDialog: () -> Unit,
    onOpenExportDialog: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val filtered = remember(channels, searchQuery, selectedCategory) {
        channels.filter { ch ->
            val matchCategory = selectedCategory == "Todos" ||
                ch.category.equals(selectedCategory, ignoreCase = true)
            val q = searchQuery.trim().lowercase()
            val matchQuery = q.isEmpty() ||
                ch.name.lowercase().contains(q) ||
                ch.code.lowercase().contains(q) ||
                ch.streamUrl.lowercase().contains(q) ||
                ch.sourceHost.lowercase().contains(q)
            matchCategory && matchQuery
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenAddDialog,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("fab_add_code"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.cd_add_channel),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1040.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Códigos Restream",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "${filtered.size} de ${channels.size} canal(is)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenImportDialog,
                            modifier = Modifier.testTag("codes_import_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlaylistAdd,
                                contentDescription = stringResource(R.string.action_import_m3u),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onOpenExportDialog,
                            modifier = Modifier.testTag("codes_export_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileDownload,
                                contentDescription = stringResource(R.string.cd_export_m3u),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onCheckAll,
                            enabled = !isCheckingAll && channels.isNotEmpty(),
                            modifier = Modifier.testTag("codes_check_all_button"),
                        ) {
                            if (isCheckingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.NetworkCheck,
                                    contentDescription = stringResource(R.string.action_check_all),
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Buscar por nome, código RST ou domínio...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("codes_search_input"),
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StreamCategories.ALL.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { onCategorySelect(category) },
                            label = { Text(category) },
                            modifier = Modifier.testTag("filter_chip_${category.lowercase()}"),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (filtered.isEmpty()) {
                    EmptyRadarState(
                        title = stringResource(R.string.empty_codes_title),
                        subtitle = stringResource(R.string.empty_codes_subtitle),
                        actionLabel = "Novo Código",
                        onAction = onOpenAddDialog,
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(filtered, key = { it.id }) { channel ->
                            RestreamChannelCard(
                                channel = channel,
                                isChecking = checkingIds.contains(channel.id),
                                onPlay = { onPlayChannel(channel) },
                                onInspect = { onInspectUrl(channel.streamUrl) },
                                onCheck = { onCheckChannel(channel) },
                                onCopyCode = {
                                    copyToClipboard(context, "Código Restream", channel.code)
                                    onShowMessage("Código ${channel.code} copiado")
                                },
                                onCopyUrl = {
                                    copyToClipboard(context, "URL M3U8", channel.streamUrl)
                                    onShowMessage("URL M3U8 copiada")
                                },
                                onShare = {
                                    shareText(
                                        context,
                                        "Restream ${channel.code}",
                                        "${channel.name} [${channel.code}]\n${channel.streamUrl}",
                                    )
                                },
                                onToggleFavorite = { onToggleFavorite(channel) },
                                onEdit = { onEditChannel(channel) },
                                onDelete = { onDeleteChannel(channel) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RestreamChannelDialog(
    initialChannel: RestreamChannel?,
    prefillUrl: String = "",
    prefillName: String = "",
    onDismiss: () -> Unit,
    onSave: (id: Long, name: String, code: String, url: String, category: String, notes: String, fav: Boolean) -> Unit,
) {
    var name by remember(initialChannel, prefillName) {
        mutableStateOf(initialChannel?.name ?: prefillName)
    }
    var code by remember(initialChannel) {
        mutableStateOf(initialChannel?.code ?: StreamUtils.generateRestreamCode())
    }
    var url by remember(initialChannel, prefillUrl) {
        mutableStateOf(initialChannel?.streamUrl ?: prefillUrl)
    }
    var category by remember(initialChannel) {
        mutableStateOf(initialChannel?.category ?: "Geral")
    }
    var notes by remember(initialChannel) {
        mutableStateOf(initialChannel?.notes.orEmpty())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialChannel == null) "Novo Código Restream" else "Editar ${initialChannel.code}")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do canal") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_channel_name"),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase() },
                    label = { Text("Código Restream") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { code = StreamUtils.generateRestreamCode() }) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Gerar novo código",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_channel_code"),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL .m3u8 / .m3u") },
                    placeholder = { Text("https://servidor.com/live/stream.m3u8") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_channel_url"),
                )
                Text(
                    text = "Categoria",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StreamCategories.EDITABLE.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) },
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Observações (opcional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initialChannel?.id ?: 0L,
                        name,
                        code,
                        url,
                        category,
                        notes,
                        initialChannel?.isFavorite ?: false,
                    )
                    onDismiss()
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("dialog_save_channel"),
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

@Composable
fun ImportM3uDialog(
    onDismiss: () -> Unit,
    onImportText: (String) -> Unit,
    onImportUrl: (String) -> Unit,
) {
    var mode by remember { mutableIntStateOf(0) }
    var textContent by remember { mutableStateOf("") }
    var remoteUrl by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar Lista M3U") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TabRow(selectedTabIndex = mode) {
                    Tab(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        text = { Text("Colar M3U") },
                    )
                    Tab(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        text = { Text("Via URL") },
                    )
                }
                if (mode == 0) {
                    OutlinedTextField(
                        value = textContent,
                        onValueChange = { textContent = it },
                        label = { Text("Conteúdo #EXTM3U ou links") },
                        placeholder = { Text("#EXTM3U\n#EXTINF:-1,Meu Canal\nhttps://.../index.m3u8") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_m3u_textarea"),
                    )
                } else {
                    OutlinedTextField(
                        value = remoteUrl,
                        onValueChange = { remoteUrl = it },
                        label = { Text("URL pública .m3u / .m3u8") },
                        placeholder = { Text("https://exemplo.com/playlist.m3u") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_m3u_url"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (mode == 0) onImportText(textContent) else onImportUrl(remoteUrl)
                    onDismiss()
                },
                enabled = if (mode == 0) textContent.isNotBlank() else remoteUrl.isNotBlank(),
                modifier = Modifier.testTag("import_m3u_confirm"),
            ) {
                Text("Importar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

@Composable
fun ExportPlaylistDialog(
    m3uText: String,
    jsonText: String,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var formatTab by remember { mutableIntStateOf(0) }
    val activePayload = if (formatTab == 0) m3uText else jsonText

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar Códigos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TabRow(selectedTabIndex = formatTab) {
                    Tab(
                        selected = formatTab == 0,
                        onClick = { formatTab = 0 },
                        text = { Text("M3U8") },
                    )
                    Tab(
                        selected = formatTab == 1,
                        onClick = { formatTab = 1 },
                        text = { Text("JSON") },
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                ) {
                    Text(
                        text = activePayload.ifEmpty { "# Nenhum código cadastrado" },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurface,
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
                            copyToClipboard(context, "Lista StreamPulse", activePayload)
                            onShowMessage("Lista copiada para a área de transferência")
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Copiar")
                    }
                    Button(
                        onClick = {
                            val title = if (formatTab == 0) "Playlist StreamPulse M3U" else "Configuração StreamPulse JSON"
                            shareText(context, title, activePayload)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Enviar")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        },
    )
}
