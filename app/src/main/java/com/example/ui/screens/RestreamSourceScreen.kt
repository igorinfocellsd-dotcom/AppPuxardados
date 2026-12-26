package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CloudSource
import com.example.data.CloudSourceChannel
import com.example.service.AutoCaptureController
import com.example.service.AutoCaptureService
import com.example.ui.components.CyberChipBadge
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.HudCard
import com.example.ui.components.LiveBeaconDot
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryStatCard
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun RestreamSourceScreen(
    userEmail: String,
    sources: List<CloudSource>,
    selectedSource: CloudSource?,
    selectedSourceChannels: List<CloudSourceChannel>,
    isLoadingSources: Boolean,
    isLoadingChannels: Boolean,
    isBuildingSource: Boolean,
    buildStatusText: String,
    checkingCloudChannelIds: Set<String>,
    selectedCountry: String,
    onOpenCreateSourceDialog: () -> Unit,
    onSelectSource: (CloudSource?) -> Unit,
    onToggleSourceStatus: (CloudSource) -> Unit,
    onRenameSource: (CloudSource, String, String) -> Unit,
    onDeleteSource: (CloudSource) -> Unit,
    onPlayChannel: (CloudSourceChannel) -> Unit,
    onInspectUrl: (String) -> Unit,
    onProbeChannel: (CloudSource, CloudSourceChannel) -> Unit,
    onOpenWebsite: (String) -> Unit,
    onDeleteChannel: (CloudSource, CloudSourceChannel) -> Unit,
    onExportAllCatalogMetadata: (String) -> Unit,
    onOpenVault: () -> Unit,
    onSignOut: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selectedSource != null) {
        CloudSourceDetailView(
            source = selectedSource,
            channels = selectedSourceChannels,
            isLoadingChannels = isLoadingChannels,
            checkingChannelIds = checkingCloudChannelIds,
            onBack = { onSelectSource(null) },
            onToggleStatus = { onToggleSourceStatus(selectedSource) },
            onRename = { n, d -> onRenameSource(selectedSource, n, d) },
            onDeleteSource = { onDeleteSource(selectedSource) },
            onPlayChannel = onPlayChannel,
            onInspectUrl = onInspectUrl,
            onProbeChannel = { ch -> onProbeChannel(selectedSource, ch) },
            onOpenWebsite = onOpenWebsite,
            onDeleteChannel = { ch -> onDeleteChannel(selectedSource, ch) },
            onShowMessage = onShowMessage,
            modifier = modifier,
        )
        return
    }

    val context = LocalContext.current
    val autoCaptureState by AutoCaptureController.state.collectAsStateWithLifecycle()
    val activeSourcesCount = sources.count { it.activeState() }
    val totalCloudChannels = sources.sumOf { it.channelCount }
    val totalOpenStreams = sources.sumOf { it.openStreamCount }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Fontes na Nuvem",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LiveBeaconDot(color = MaterialTheme.colorScheme.secondary, size = 6.dp)
                            Text(
                                text = "CLOUD FIRESTORE • ATIVO",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenVault,
                            modifier = Modifier.testTag("source_open_vault_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Abrir Cofre M3U+",
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        IconButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("source_sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sair da conta",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                HudCard(accent = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudDone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Fontes Separadas na Nuvem",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (userEmail.isNotBlank()) "Conta: $userEmail" else "Sincronizado com sua conta na nuvem",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (buildStatusText.isNotBlank()) {
                            Text(
                                text = buildStatusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }

                        Button(
                            onClick = onOpenCreateSourceDialog,
                            enabled = !isBuildingSource,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("open_create_cloud_source_button"),
                        ) {
                            if (isBuildingSource) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Enviando fonte para nuvem...")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AddCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = "Criar Nova Fonte Separada",
                                    fontWeight = FontWeight.Bold,
                                )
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
                            Text("Exportar Catálogo (Abertos + Fechados)")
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
                        label = "Fontes Ativas",
                        value = "$activeSourcesCount/${sources.size}",
                        accent = MaterialTheme.colorScheme.secondary,
                        icon = Icons.Filled.Hub,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryStatCard(
                        label = "Canais Nuvem",
                        value = "$totalCloudChannels",
                        accent = MaterialTheme.colorScheme.primary,
                        icon = Icons.Filled.LiveTv,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (autoCaptureState.isRunning) {
                item {
                    HudCard(
                        accent = MaterialTheme.colorScheme.secondary,
                        onClick = {
                            sources.find { it.id == autoCaptureState.targetSourceId }?.let { onSelectSource(it) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("active_autocapture_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                LiveBeaconDot(color = MaterialTheme.colorScheme.secondary, size = 8.dp, active = true)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Captura 24h ativa • ${autoCaptureState.targetSourceCode}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "+${autoCaptureState.totalAdded} novos • ${autoCaptureState.qualityFilter.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    AutoCaptureService.stop(context)
                                    onShowMessage("Captura 24h parada.")
                                },
                                modifier = Modifier.testTag("banner_stop_autocapture_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.StopCircle,
                                    contentDescription = "Parar captura 24h",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Minhas Fontes (${sources.size}) • $totalOpenStreams abertos")
            }

            if (isLoadingSources && sources.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else if (sources.isEmpty()) {
                item {
                    EmptyRadarState(
                        title = "Nenhuma fonte na nuvem",
                        subtitle = "Toque em \"Criar Nova Fonte Separada\" acima para gerar sua primeira fonte ativa sincronizada na nuvem.",
                        actionLabel = "Criar Fonte",
                        onAction = onOpenCreateSourceDialog,
                    )
                }
            } else {
                items(sources, key = { it.id }) { source ->
                    val active = source.activeState()
                    val accent = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary

                    HudCard(
                        accent = accent,
                        onClick = { onSelectSource(source) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cloud_source_card_${source.code}"),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LiveBeaconDot(color = accent, size = 7.dp, active = active)
                                    Text(
                                        text = source.code,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                    )
                                }
                                CyberChipBadge(
                                    text = if (active) "ATIVA" else "PAUSADA",
                                    accent = accent,
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = source.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (source.description.isNotBlank()) {
                                    Text(
                                        text = source.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = source.country.ifBlank { "ALL" },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = "${source.openStreamCount} abertos • ${source.catalogMetaCount} cat.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onToggleSourceStatus(source) }) {
                                        Icon(
                                            imageVector = if (active) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = if (active) "Pausar fonte" else "Ativar fonte",
                                            tint = accent,
                                        )
                                    }
                                    IconButton(onClick = { onDeleteSource(source) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Excluir fonte",
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
