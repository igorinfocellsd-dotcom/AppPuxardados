package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.ChannelCategoryCatalog
import com.example.data.CloudChannelStatus
import com.example.data.CloudSource
import com.example.data.CloudSourceChannel
import com.example.data.CloudSourceUtils
import com.example.data.M3uImportTester
import com.example.ui.components.AutoCaptureControlCard
import com.example.ui.components.CyberChipBadge
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.ExternalPublishCard
import com.example.ui.components.FormatTag
import com.example.ui.components.HudCard
import com.example.ui.components.LiveBeaconDot
import com.example.ui.components.M3u8ExternalPlayerCard
import com.example.ui.components.RestreamCodeBadge
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun CloudSourceDetailView(
    source: CloudSource,
    channels: List<CloudSourceChannel>,
    isLoadingChannels: Boolean,
    checkingChannelIds: Set<String>,
    onBack: () -> Unit,
    onToggleStatus: () -> Unit,
    onRename: (newName: String, newDesc: String) -> Unit,
    onDeleteSource: () -> Unit,
    onPlayChannel: (CloudSourceChannel) -> Unit,
    onInspectUrl: (String) -> Unit,
    onProbeChannel: (CloudSourceChannel) -> Unit,
    onOpenWebsite: (String) -> Unit,
    onDeleteChannel: (CloudSourceChannel) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0 = All, 1 = Open, 2 = Catalog
    var selectedCategory by remember { mutableStateOf("Todas") }
    var groupByCategory by remember { mutableStateOf(true) }
    var collapsedCategories by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showImportM3uDialog by remember { mutableStateOf(false) }
    var exportPreviewTitle by remember { mutableStateOf<String?>(null) }
    var exportPreviewBody by remember { mutableStateOf("") }

    val allCategoryGroups = remember(channels) {
        ChannelCategoryCatalog.groupAndSort(channels)
    }

    val filtered = remember(channels, search, filterMode, selectedCategory) {
        val q = search.trim().lowercase()
        channels.filter { ch ->
            when (filterMode) {
                1 -> ch.hasStream
                2 -> !ch.hasStream
                else -> true
            }
        }.filter { ch ->
            selectedCategory == "Todas" || ChannelCategoryCatalog.normalize(ch.category) == selectedCategory
        }.filter { ch ->
            if (q.isEmpty()) true
            else {
                ch.name.lowercase().contains(q) ||
                    ch.code.lowercase().contains(q) ||
                    ChannelCategoryCatalog.normalize(ch.category).lowercase().contains(q) ||
                    ch.network.lowercase().contains(q)
            }
        }
    }

    val groupedFiltered = remember(filtered) {
        ChannelCategoryCatalog.groupAndSort(filtered)
    }

    val active = source.activeState()
    val statusColor = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary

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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("source_detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar às fontes",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = source.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LiveBeaconDot(color = statusColor, size = 6.dp, active = active)
                            Text(
                                text = "${source.code} • ${allCategoryGroups.size} categorias",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = statusColor,
                            )
                        }
                    }
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Editar nome", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Excluir fonte", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            item {
                HudCard(accent = statusColor, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (source.description.isNotBlank()) {
                            Text(
                                text = source.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CyberChipBadge(
                                text = "PAÍS: ${source.country.ifBlank { "ALL" }}",
                                accent = MaterialTheme.colorScheme.primary,
                            )
                            CyberChipBadge(
                                text = "${channels.count { it.hasStream }} ABERTOS",
                                accent = MaterialTheme.colorScheme.secondary,
                            )
                            CyberChipBadge(
                                text = "${channels.count { !it.hasStream }} CATÁLOGO",
                                accent = MaterialTheme.colorScheme.tertiary,
                            )
                            CyberChipBadge(
                                text = "${allCategoryGroups.size} CAT.",
                                accent = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onToggleStatus,
                                colors = if (active) {
                                    ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                } else {
                                    ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary,
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("source_detail_toggle_status"),
                            ) {
                                Icon(
                                    imageVector = if (active) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(if (active) "Pausar" else "Ativar")
                            }
                            OutlinedButton(
                                onClick = {
                                    val m3u = CloudSourceUtils.buildSourceM3uExport(source, channels)
                                    exportPreviewTitle = "M3U8 por Categorias — ${source.code}"
                                    exportPreviewBody = m3u
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("source_export_m3u_button"),
                            ) {
                                Icon(Icons.Outlined.PlaylistPlay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("M3U8")
                            }
                            OutlinedButton(
                                onClick = {
                                    val json = CloudSourceUtils.buildSourceJsonExport(source, channels)
                                    exportPreviewTitle = "JSON por Categorias — ${source.code}"
                                    exportPreviewBody = json
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("source_export_json_button"),
                            ) {
                                Icon(Icons.Outlined.DataObject, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("JSON")
                            }
                        }

                        Button(
                            onClick = { showImportM3uDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("source_import_m3u_ip_button"),
                        ) {
                            Icon(Icons.Filled.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = "Importar Link / Lista M3U8 (IP + Teste)",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            item {
                AutoCaptureControlCard(
                    source = source,
                    onShowMessage = onShowMessage,
                )
            }

            item {
                M3u8ExternalPlayerCard(
                    source = source,
                    channels = channels,
                    onShowMessage = onShowMessage,
                )
            }

            item {
                ExternalPublishCard(
                    source = source,
                    channels = channels,
                    onShowMessage = onShowMessage,
                )
            }

            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Filtrar canal, código, categoria ou rede...") },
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = groupByCategory,
                        onClick = { groupByCategory = !groupByCategory },
                        leadingIcon = { Icon(Icons.Filled.Category, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (groupByCategory) "Agrupado" else "Agrupar") },
                        modifier = Modifier.testTag("toggle_group_by_category"),
                    )
                    FilterChip(
                        selected = filterMode == 0,
                        onClick = { filterMode = 0 },
                        label = { Text("Todos (${channels.size})") },
                    )
                    FilterChip(
                        selected = filterMode == 1,
                        onClick = { filterMode = 1 },
                        label = { Text("Com Stream (${channels.count { it.hasStream }})") },
                    )
                    FilterChip(
                        selected = filterMode == 2,
                        onClick = { filterMode = 2 },
                        label = { Text("Catálogo (${channels.count { !it.hasStream }})") },
                    )
                }
            }

            if (allCategoryGroups.size > 1) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Categorias da Fonte",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = selectedCategory == "Todas",
                                onClick = { selectedCategory = "Todas" },
                                label = { Text("Todas (${channels.size})") },
                            )
                            allCategoryGroups.forEach { (catName, catItems) ->
                                FilterChip(
                                    selected = selectedCategory == catName,
                                    onClick = { selectedCategory = catName },
                                    label = { Text("$catName (${catItems.size})") },
                                    modifier = Modifier.testTag("source_cat_chip_$catName"),
                                )
                            }
                        }
                    }
                }
            }

            if (isLoadingChannels && channels.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else if (filtered.isEmpty()) {
                item {
                    EmptyRadarState(
                        title = "Nenhum canal neste filtro",
                        subtitle = "Tente mudar a categoria ou busca acima.",
                    )
                }
            } else if (groupByCategory) {
                groupedFiltered.forEach { (categoryName, catItems) ->
                    val isCollapsed = categoryName in collapsedCategories
                    val openCount = catItems.count { it.hasStream }
                    val metaCount = catItems.size - openCount

                    item(key = "cat_header_$categoryName") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    collapsedCategories = if (isCollapsed) {
                                        collapsedCategories - categoryName
                                    } else {
                                        collapsedCategories + categoryName
                                    }
                                }
                                .testTag("category_header_$categoryName"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Category,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = categoryName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CyberChipBadge(
                                        text = if (metaCount > 0) "$openCount abertos • $metaCount cat." else "${catItems.size}",
                                        accent = MaterialTheme.colorScheme.secondary,
                                    )
                                    Icon(
                                        imageVector = if (isCollapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                                        contentDescription = if (isCollapsed) "Expandir categoria" else "Recolher categoria",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (!isCollapsed) {
                        items(catItems, key = { it.id }) { ch ->
                            CloudChannelRowCard(
                                channel = ch,
                                normalizedCategory = categoryName,
                                isChecking = ch.id in checkingChannelIds,
                                onPlay = { onPlayChannel(ch) },
                                onInspect = { onInspectUrl(ch.streamUrl) },
                                onProbe = { onProbeChannel(ch) },
                                onOpenWebsite = { onOpenWebsite(ch.website) },
                                onCopy = {
                                    val text = if (ch.hasStream) ch.streamUrl else "${ch.name} [${ch.tvgId}] ${ch.website}"
                                    copyToClipboard(context, ch.name, text)
                                    onShowMessage(if (ch.hasStream) "URL copiada" else "Metadados copiados")
                                },
                                onDelete = { onDeleteChannel(ch) },
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { ch ->
                    CloudChannelRowCard(
                        channel = ch,
                        normalizedCategory = ChannelCategoryCatalog.normalize(ch.category),
                        isChecking = ch.id in checkingChannelIds,
                        onPlay = { onPlayChannel(ch) },
                        onInspect = { onInspectUrl(ch.streamUrl) },
                        onProbe = { onProbeChannel(ch) },
                        onOpenWebsite = { onOpenWebsite(ch.website) },
                        onCopy = {
                            val text = if (ch.hasStream) ch.streamUrl else "${ch.name} [${ch.tvgId}] ${ch.website}"
                            copyToClipboard(context, ch.name, text)
                            onShowMessage(if (ch.hasStream) "URL copiada" else "Metadados copiados")
                        },
                        onDelete = { onDeleteChannel(ch) },
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(source.name) }
        var newDesc by remember { mutableStateOf(source.description) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Editar Fonte") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(80) },
                        label = { Text("Nome") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newDesc,
                        onValueChange = { newDesc = it.take(300) },
                        label = { Text("Descrição") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRename(newName.trim(), newDesc.trim())
                        showRenameDialog = false
                    },
                    enabled = newName.isNotBlank(),
                ) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancelar") }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Excluir Fonte na Nuvem?") },
            text = { Text("A fonte \"${source.name}\" (${source.code}) e todos os seus canais salvos serão removidos da nuvem.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteSource()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Excluir") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar") }
            },
        )
    }

    if (exportPreviewTitle != null) {
        AlertDialog(
            onDismissRequest = { exportPreviewTitle = null },
            title = { Text(exportPreviewTitle.orEmpty()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp),
                    ) {
                        Text(
                            text = exportPreviewBody.take(10000),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, exportPreviewTitle.orEmpty(), exportPreviewBody)
                                onShowMessage("Conteúdo copiado")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Copiar")
                        }
                        Button(
                            onClick = { shareText(context, exportPreviewTitle.orEmpty(), exportPreviewBody) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Enviar")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { exportPreviewTitle = null }) { Text("Fechar") }
            },
        )
    }

    if (showImportM3uDialog) {
        ImportM3uToSourceDialog(
            source = source,
            onDismiss = { showImportM3uDialog = false },
            onImported = { added ->
                onShowMessage(
                    if (added > 0) "$added canal(is) testado(s) e enviado(s) para ${source.code}!"
                    else "Todos os canais selecionados já estavam na fonte ${source.code}."
                )
            },
            onShowMessage = onShowMessage,
        )
    }
}

@Composable
private fun CloudChannelRowCard(
    channel: CloudSourceChannel,
    normalizedCategory: String,
    isChecking: Boolean,
    onPlay: () -> Unit,
    onInspect: () -> Unit,
    onProbe: () -> Unit,
    onOpenWebsite: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = when (channel.statusEnum()) {
        CloudChannelStatus.ONLINE -> MaterialTheme.colorScheme.secondary
        CloudChannelStatus.OFFLINE, CloudChannelStatus.ERROR -> MaterialTheme.colorScheme.error
        CloudChannelStatus.ENCRYPTED, CloudChannelStatus.CATALOG -> MaterialTheme.colorScheme.tertiary
        CloudChannelStatus.UNKNOWN -> MaterialTheme.colorScheme.primary
    }

    HudCard(accent = accent, showBrackets = false, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (channel.logoUrl.isNotEmpty() && !channel.logoUrl.endsWith(".svg", true)) {
                        AsyncImage(
                            model = channel.logoUrl,
                            contentDescription = channel.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.LiveTv,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        RestreamCodeBadge(code = channel.code)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        FormatTag(
                            text = if (channel.hasStream) channel.quality.ifEmpty { "STREAM" } else "CATÁLOGO",
                            containerColor = accent.copy(alpha = 0.16f),
                            contentColor = accent,
                        )
                        FormatTag(text = normalizedCategory)
                        if (channel.country.isNotBlank()) FormatTag(text = channel.country)
                        if (channel.latencyMs > 0L) FormatTag(text = "${channel.latencyMs}ms")
                    }
                }
            }

            if (channel.network.startsWith("IP ")) {
                Text(
                    text = channel.network,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = if (channel.hasStream) {
                    M3uImportTester.maskCredentials(channel.streamUrl)
                } else {
                    channel.website.ifEmpty { "Rede: ${channel.network.ifEmpty { "Metadados oficiais" }}" }
                },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = if (channel.hasStream) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (channel.hasStream) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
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
                                    contentDescription = "Reproduzir",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Play",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                        IconButton(onClick = onProbe, enabled = !isChecking) {
                            if (isChecking) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.NetworkCheck,
                                    contentDescription = "Testar sinal",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        IconButton(onClick = onInspect) {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = "Inspecionar",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                } else {
                    if (channel.website.isNotBlank()) {
                        OutlinedButton(onClick = onOpenWebsite, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                            Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Site Oficial")
                        }
                    } else {
                        Text(
                            text = "Metadados de catálogo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copiar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Remover canal",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
