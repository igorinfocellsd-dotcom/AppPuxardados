package com.example.ui.screens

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
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CatalogAccessFilter
import com.example.data.OpenDirectorySources
import com.example.data.PublicDirectorySource
import com.example.data.ScanMode
import com.example.data.ScanProgress
import com.example.data.ScannedStreamItem
import com.example.data.TvCatalogFilters
import com.example.data.TvCatalogStats
import com.example.ui.components.CyberChipBadge
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.FormatTag
import com.example.ui.components.HudCard
import com.example.ui.components.LiveBeaconDot
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun GlobalScanPanel(
    scanMode: ScanMode,
    scanQuery: String,
    selectedDirectory: PublicDirectorySource,
    selectedCountry: String,
    selectedCategory: String,
    accessFilter: CatalogAccessFilter,
    catalogStats: TvCatalogStats?,
    verifyOnline: Boolean,
    scanProgress: ScanProgress,
    scanResults: List<ScannedStreamItem>,
    onScanModeChange: (ScanMode) -> Unit,
    onQueryChange: (String) -> Unit,
    onDirectorySelect: (PublicDirectorySource) -> Unit,
    onCountrySelect: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onAccessFilterSelect: (CatalogAccessFilter) -> Unit,
    onVerifyOnlineChange: (Boolean) -> Unit,
    onStartScan: (forceRefresh: Boolean) -> Unit,
    onStopScan: () -> Unit,
    onProbeSingle: (ScannedStreamItem) -> Unit,
    onPlayStream: (title: String, url: String) -> Unit,
    onInspectUrl: (String) -> Unit,
    onOpenWebsite: (String) -> Unit,
    onSaveStream: (ScannedStreamItem) -> Unit,
    onSaveAllResults: () -> Unit,
    onCreateSourceFromScan: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val saveableCount = scanResults.count { it.hasPublicStream }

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
                HudCard(
                    accent = if (scanProgress.isRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LiveBeaconDot(
                                color = if (scanProgress.isRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                size = 7.dp,
                                active = scanProgress.isRunning,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Radar Global de Canais",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = scanMode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (scanMode == ScanMode.TV_CATALOG && catalogStats != null && !scanProgress.isRunning) {
                                IconButton(
                                    onClick = { onStartScan(true) },
                                    modifier = Modifier.testTag("catalog_refresh_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Atualizar catálogo",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else {
                                CyberChipBadge(
                                    text = "${TvCatalogFilters.countries.size} REGIÕES",
                                    accent = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ScanMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = scanMode == mode,
                                    onClick = { onScanModeChange(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("scan_mode_${mode.name.lowercase()}"),
                                )
                            }
                        }

                        if (scanMode == ScanMode.TV_CATALOG) {
                            Text(
                                text = "País",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                TvCatalogFilters.countries.forEach { country ->
                                    FilterChip(
                                        selected = selectedCountry == country.code,
                                        onClick = { onCountrySelect(country.code) },
                                        label = { Text(country.label) },
                                        modifier = Modifier.testTag("catalog_country_${country.code.lowercase()}"),
                                    )
                                }
                            }

                            Text(
                                text = "Tipo de Canal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CatalogAccessFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = accessFilter == filter,
                                        onClick = { onAccessFilterSelect(filter) },
                                        label = { Text(filter.label) },
                                        modifier = Modifier.testTag("catalog_access_${filter.name.lowercase()}"),
                                    )
                                }
                            }

                            Text(
                                text = "Categoria",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                TvCatalogFilters.categories.forEach { (id, label) ->
                                    FilterChip(
                                        selected = selectedCategory == id,
                                        onClick = { onCategorySelect(id) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }

                        if (scanMode == ScanMode.PUBLIC_DIRECTORY) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OpenDirectorySources.sources.forEach { source ->
                                    FilterChip(
                                        selected = selectedDirectory.id == source.id,
                                        onClick = { onDirectorySelect(source) },
                                        label = { Text(source.label) },
                                        modifier = Modifier.testTag("scan_dir_${source.id}"),
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = scanQuery,
                            onValueChange = onQueryChange,
                            label = {
                                Text(
                                    when (scanMode) {
                                        ScanMode.TV_CATALOG -> "Buscar canal, rede ou ID (ex.: Globo, SBT, HBO, ESPN)"
                                        ScanMode.PUBLIC_DIRECTORY -> "Filtro opcional (ex.: cultura, news, tv)"
                                        ScanMode.WEB_KEYWORD -> "Palavra-chave (ex.: webcam ao vivo, radio)"
                                        ScanMode.SITE_CRAWL -> "URL inicial (ex.: https://test-streams.mux.dev/)"
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (scanMode) {
                                        ScanMode.TV_CATALOG -> Icons.Outlined.Tv
                                        ScanMode.SITE_CRAWL -> Icons.Outlined.Language
                                        else -> Icons.Filled.Public
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (!scanProgress.isRunning) onStartScan(false)
                            }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("global_scan_input"),
                        )

                        if (scanMode != ScanMode.TV_CATALOG) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Validar status HTTP ao varrer",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Mantém apenas streams que responderem online",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = verifyOnline,
                                    onCheckedChange = onVerifyOnlineChange,
                                    modifier = Modifier.testTag("scan_verify_switch"),
                                )
                            }
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Canais fechados/por assinatura exibem dados oficiais de catálogo (logo, rede, proprietário, categoria e site). Links .m3u8 são vinculados apenas para transmissões públicas abertas.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        if (scanProgress.isRunning) {
                            Button(
                                onClick = onStopScan,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("global_scan_stop_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Parar Varredura")
                            }
                        } else {
                            Button(
                                onClick = { onStartScan(false) },
                                enabled = scanMode == ScanMode.TV_CATALOG ||
                                    scanMode == ScanMode.PUBLIC_DIRECTORY ||
                                    scanQuery.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("global_scan_start_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Radar,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    if (scanMode == ScanMode.TV_CATALOG) {
                                        "Puxar Catálogo de Canais TV"
                                    } else {
                                        "Iniciar Varredura Geral"
                                    }
                                )
                            }
                        }

                        if (scanProgress.isRunning || scanProgress.statusText.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (scanProgress.isRunning) {
                                    if (scanProgress.totalPages > 0) {
                                        LinearProgressIndicator(
                                            progress = {
                                                (scanProgress.pagesChecked.toFloat() / scanProgress.totalPages.coerceAtLeast(1))
                                                    .coerceIn(0f, 1f)
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier.fillMaxWidth(),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Text(
                                    text = scanProgress.statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (scanProgress.isRunning) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (scanMode == ScanMode.TV_CATALOG && catalogStats != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiniStatBadge(
                            label = "Total filtrado",
                            value = "${catalogStats.totalMatched}",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        MiniStatBadge(
                            label = "Stream aberto",
                            value = "${catalogStats.openStreamCount}",
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        MiniStatBadge(
                            label = "Catálogo / Fech.",
                            value = "${catalogStats.catalogOnlyCount}",
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (scanResults.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Exibindo ${scanResults.size} canal(is)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (saveableCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onSaveAllResults,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("global_scan_save_all"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SaveAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Salvar ($saveableCount)", maxLines = 1)
                                }
                                Button(
                                    onClick = onCreateSourceFromScan,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("global_scan_create_source"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Radar,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Criar Fonte Nuvem", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                items(scanResults, key = { it.channelId.ifEmpty { it.url } + "_" + it.name }) { item ->
                    ScannedStreamCard(
                        item = item,
                        onPlay = { onPlayStream(item.name, item.url) },
                        onInspect = { onInspectUrl(item.url) },
                        onProbe = { onProbeSingle(item) },
                        onOpenWebsite = { onOpenWebsite(item.website) },
                        onSave = { onSaveStream(item) },
                        onCopy = {
                            val textToCopy = if (item.hasPublicStream) {
                                item.url
                            } else {
                                buildString {
                                    append(item.name)
                                    if (item.channelId.isNotEmpty()) append(" [${item.channelId}]")
                                    if (item.country.isNotEmpty()) append(" (${item.country})")
                                    if (item.network.isNotEmpty()) append(" • Rede: ${item.network}")
                                    if (item.website.isNotEmpty()) append("\n${item.website}")
                                }
                            }
                            copyToClipboard(context, item.name, textToCopy)
                            onShowMessage(if (item.hasPublicStream) "URL copiada" else "Dados do canal copiados")
                        },
                    )
                }
            } else if (!scanProgress.isRunning) {
                item {
                    EmptyRadarState(
                        title = "Pronto para varredura",
                        subtitle = "Toque em \"Puxar Catálogo de Canais TV\" para listar todos os canais (abertos e fechados) com logos, redes e streams públicos disponíveis.",
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun MiniStatBadge(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ScannedStreamCard(
    item: ScannedStreamItem,
    onPlay: () -> Unit,
    onInspect: () -> Unit,
    onProbe: () -> Unit,
    onOpenWebsite: () -> Unit,
    onSave: () -> Unit,
    onCopy: () -> Unit,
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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.logoUrl.isNotEmpty() && !item.logoUrl.endsWith(".svg", true)) {
                        AsyncImage(
                            model = item.logoUrl,
                            contentDescription = "Logo ${item.name}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.LiveTv,
                            contentDescription = null,
                            tint = if (item.hasPublicStream) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        FormatTag(
                            text = if (item.hasPublicStream) {
                                if (item.quality.isNotEmpty()) "${item.format} • ${item.quality}" else "ABERTO • ${item.format}"
                            } else {
                                "CATÁLOGO / FECHADO"
                            },
                            containerColor = if (item.hasPublicStream) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                            contentColor = if (item.hasPublicStream) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                        )
                        if (item.country.isNotEmpty()) {
                            FormatTag(text = item.country)
                        }
                        if (item.category.isNotEmpty()) {
                            FormatTag(text = item.category.substringBefore(',').trim())
                        }
                        if (item.isEncrypted) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Criptografado",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                if (item.isOnline != null) {
                    val online = item.isOnline
                    FormatTag(
                        text = if (online) "${item.latencyMs}ms" else "OFF",
                        containerColor = if (online) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        contentColor = if (online) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }

            val metaLine = buildList {
                if (item.channelId.isNotEmpty()) add("ID: ${item.channelId}")
                if (item.network.isNotEmpty()) add("Rede: ${item.network}")
                if (item.owners.isNotEmpty() && item.owners != item.network) add("Grupo: ${item.owners}")
                if (item.streamLabels.isNotEmpty()) add(item.streamLabels)
                if (item.closedDate.isNotEmpty()) add("Encerrado: ${item.closedDate}")
            }.joinToString("  •  ")

            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = if (item.hasPublicStream) {
                    item.url
                } else {
                    item.website.ifEmpty { "Canal catalogado sem stream público aberto cadastrado." }
                },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = if (item.hasPublicStream) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.hasPublicStream) {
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
                                    text = "Play",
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
                        IconButton(onClick = onProbe) {
                            Icon(
                                imageVector = Icons.Filled.NetworkCheck,
                                contentDescription = stringResource(R.string.cd_test_status),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onInspect) {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = stringResource(R.string.cd_inspect_stream),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_url),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.website.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onOpenWebsite,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Site Oficial")
                            }
                        } else {
                            Text(
                                text = "Somente metadados",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    }
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copiar dados do canal",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}
