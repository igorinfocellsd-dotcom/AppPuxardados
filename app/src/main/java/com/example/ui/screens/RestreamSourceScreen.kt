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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.data.RestreamChannel
import com.example.data.RestreamServerState
import com.example.data.TvCatalogFilters
import com.example.data.TvCatalogStats
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.FormatTag
import com.example.ui.components.RestreamCodeBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryStatCard
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun RestreamSourceScreen(
    serverState: RestreamServerState,
    channels: List<RestreamChannel>,
    selectedCountry: String,
    catalogStats: TvCatalogStats?,
    isBuildingSource: Boolean,
    buildStatusText: String,
    onToggleServer: () -> Unit,
    onSelectPort: (Int) -> Unit,
    onRefreshIp: () -> Unit,
    onCountrySelect: (String) -> Unit,
    onBuildSourceFromCatalog: (countryCode: String) -> Unit,
    onExportAllCatalogMetadata: (countryCode: String) -> Unit,
    onPlayChannel: (RestreamChannel) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val ports = listOf(8080, 8888, 9090)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Fonte de Restream",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Gere uma fonte M3U8/JSON com todos os canais abertos e sirva na rede local",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (serverState.isRunning) {
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (serverState.isRunning) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            }
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Dns,
                                        contentDescription = null,
                                        tint = if (serverState.isRunning) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Servidor HTTP Local",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (serverState.isRunning) {
                                                        MaterialTheme.colorScheme.secondary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                ),
                                        )
                                        Text(
                                            text = if (serverState.isRunning) "ATIVO EM ${serverState.baseUrl}" else "PARADO • ${serverState.localIp}:${serverState.port}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = if (serverState.isRunning) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = onRefreshIp) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Atualizar IP local",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Porta:",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ports.forEach { port ->
                                FilterChip(
                                    selected = serverState.port == port,
                                    onClick = { onSelectPort(port) },
                                    enabled = !serverState.isRunning,
                                    label = { Text("$port") },
                                    modifier = Modifier.testTag("source_port_$port"),
                                )
                            }
                        }

                        if (!serverState.lastError.isNullOrEmpty()) {
                            Text(
                                text = serverState.lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        Button(
                            onClick = onToggleServer,
                            colors = if (serverState.isRunning) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                )
                            } else {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("source_toggle_server_button"),
                        ) {
                            Icon(
                                imageVector = if (serverState.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(if (serverState.isRunning) "Parar Servidor de Fonte" else "Iniciar Servidor de Fonte")
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryStatCard(
                        label = "Canais na Fonte",
                        value = "${channels.size}",
                        accent = MaterialTheme.colorScheme.primary,
                        icon = Icons.Filled.LiveTv,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatCard(
                        label = "Requisições",
                        value = "${serverState.requestsServed}",
                        accent = MaterialTheme.colorScheme.secondary,
                        icon = Icons.Outlined.Hub,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Endpoints da Fonte (VLC / TiviMate / Kodi)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        EndpointRow(
                            label = "Playlist M3U8 Direta",
                            url = serverState.playlistUrl,
                            onCopy = {
                                copyToClipboard(context, "Playlist M3U8", serverState.playlistUrl)
                                onShowMessage("URL da playlist copiada")
                            },
                            onShare = {
                                shareText(context, "Fonte Restream M3U8", serverState.playlistUrl)
                            },
                        )
                        EndpointRow(
                            label = "Playlist via Códigos (/r/RST)",
                            url = serverState.proxyPlaylistUrl,
                            onCopy = {
                                copyToClipboard(context, "Playlist por Códigos", serverState.proxyPlaylistUrl)
                                onShowMessage("URL por códigos copiada")
                            },
                            onShare = {
                                shareText(context, "Fonte Restream Códigos", serverState.proxyPlaylistUrl)
                            },
                        )
                        EndpointRow(
                            label = "API JSON dos Canais",
                            url = serverState.jsonUrl,
                            onCopy = {
                                copyToClipboard(context, "API JSON", serverState.jsonUrl)
                                onShowMessage("URL JSON copiada")
                            },
                            onShare = {
                                shareText(context, "API JSON StreamPulse", serverState.jsonUrl)
                            },
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Gerar Fonte do Catálogo Global",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Puxa dados de todos os canais (abertos e fechados) e cria a fonte restream com todos os streams públicos disponíveis do escopo escolhido.",
                            style = MaterialTheme.typography.bodySmall,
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
                                    modifier = Modifier.testTag("source_country_${country.code.lowercase()}"),
                                )
                            }
                        }

                        if (catalogStats != null) {
                            Text(
                                text = "Catálogo carregado: ${catalogStats.globalTotalChannels} canais globais • filtro atual: ${catalogStats.openStreamCount} abertos / ${catalogStats.catalogOnlyCount} fechados (metadados)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        if (buildStatusText.isNotEmpty()) {
                            Text(
                                text = buildStatusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }

                        Button(
                            onClick = { onBuildSourceFromCatalog(selectedCountry) },
                            enabled = !isBuildingSource,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("build_restream_source_button"),
                        ) {
                            if (isBuildingSource) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Gerando fonte...")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Criar Fonte com Todos Disponíveis")
                            }
                        }

                        OutlinedButton(
                            onClick = { onExportAllCatalogMetadata(selectedCountry) },
                            enabled = !isBuildingSource,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("export_full_catalog_metadata_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DataObject,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Exportar Metadados (Abertos + Fechados)")
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Canais na Fonte (${channels.size})")
            }

            if (channels.isEmpty()) {
                item {
                    EmptyRadarState(
                        title = "Fonte vazia",
                        subtitle = "Toque em \"Criar Fonte com Todos Disponíveis\" acima para preencher automaticamente com os canais abertos.",
                    )
                }
            } else {
                items(channels.take(100), key = { it.id }) { ch ->
                    val redirectUrl = "${serverState.baseUrl}/r/${ch.code.uppercase()}"
                    val hits = serverState.hitCountsByCode[ch.code.uppercase()] ?: 0
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (ch.logoUrl.isNotEmpty() && !ch.logoUrl.endsWith(".svg", true)) {
                                    AsyncImage(
                                        model = ch.logoUrl,
                                        contentDescription = ch.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(4.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.LiveTv,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = ch.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    RestreamCodeBadge(code = ch.code)
                                    if (hits > 0) {
                                        FormatTag(
                                            text = "$hits hits",
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                                Text(
                                    text = redirectUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onPlayChannel(ch) }) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Reproduzir",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            IconButton(onClick = {
                                copyToClipboard(context, "Código ${ch.code}", redirectUrl)
                                onShowMessage("Endpoint ${ch.code} copiado")
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copiar endpoint",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun EndpointRow(
    label: String,
    url: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copiar",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onShare) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = "Compartilhar",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
