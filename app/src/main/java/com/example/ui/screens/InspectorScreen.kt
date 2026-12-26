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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Http
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.HlsManifestReport
import com.example.data.PublicTestCatalog
import com.example.data.StreamUtils
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.FormatTag
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryStatCard
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun InspectorScreen(
    url: String,
    isLoading: Boolean,
    report: HlsManifestReport?,
    onUrlChange: (String) -> Unit,
    onInspect: (String) -> Unit,
    onPlayStream: (title: String, streamUrl: String, isLive: Boolean) -> Unit,
    onSaveStream: (streamUrl: String, title: String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Inspetor HLS",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Analise manifestos #EXTM3U, variantes, codecs e status de criptografia",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = onUrlChange,
                        label = { Text("URL do manifesto .m3u8") },
                        placeholder = { Text("https://exemplo.com/master.m3u8") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        textStyle = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onInspect(url) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inspector_url_input"),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PublicTestCatalog.bookmarks.filter { it.isDirectStream }.forEach { bm ->
                            FilterChip(
                                selected = url == bm.url,
                                onClick = { onInspect(bm.url) },
                                label = { Text(bm.title) },
                            )
                        }
                    }

                    Button(
                        onClick = { onInspect(url) },
                        enabled = !isLoading && url.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("inspector_analyze_button"),
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Analisando manifesto...")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Analisar Manifesto M3U8")
                        }
                    }
                }
            }

            if (report == null && !isLoading) {
                item {
                    EmptyRadarState(
                        title = "Pronto para diagnosticar",
                        subtitle = "Cole um link .m3u8 ou selecione um stream público acima para inspecionar resolução, bitrate, faixas e latência.",
                    )
                }
            }

            if (report != null) {
                if (report.errorMessage != null) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = report.errorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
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
                            label = "Status HTTP",
                            value = if (report.httpCode > 0) "${report.httpCode}" else "ERR",
                            accent = if (report.httpCode in 200..299) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            icon = Icons.Outlined.Http,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "Latência",
                            value = "${report.latencyMs}ms",
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Filled.Speed,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                item {
                    val modeLabel = when {
                        report.isMasterPlaylist -> "Master"
                        report.isLive -> "LIVE"
                        report.isValidHls -> "VOD"
                        else -> "N/A"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatCard(
                            label = "Tipo HLS",
                            value = modeLabel,
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Outlined.Layers,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "Criptografia",
                            value = if (report.isEncrypted) report.encryptionMethod.ifEmpty { "SIM" } else "Aberto",
                            accent = if (report.isEncrypted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                            icon = if (report.isEncrypted) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (report.isEncrypted) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                                Text(
                                    text = "Este manifesto declara #EXT-X-KEY (${report.encryptionMethod}). Exibição apenas informativa — o app não remove nem contorna proteção DRM.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                    }
                }

                if (report.isValidHls) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    onPlayStream(
                                        StreamUtils.extractHost(report.sourceUrl).ifEmpty { "Stream HLS" },
                                        report.sourceUrl,
                                        report.isLive,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Reproduzir")
                            }
                            OutlinedButton(
                                onClick = {
                                    onSaveStream(
                                        report.sourceUrl,
                                        StreamUtils.extractHost(report.sourceUrl).ifEmpty { "Canal HLS" },
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Salvar Código")
                            }
                        }
                    }
                }

                if (!report.isMasterPlaylist && report.segmentCount > 0) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text("Segmentos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${report.segmentCount}", style = MaterialTheme.typography.titleMedium)
                                }
                                Column {
                                    Text("Target Duration", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${report.targetDurationSec.ifEmpty { "—" }}s", style = MaterialTheme.typography.titleMedium)
                                }
                                Column {
                                    Text("Duração total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(StreamUtils.formatDuration(report.totalDurationSec), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }

                if (report.variants.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Variantes Adaptativas (${report.variants.size})")
                    }
                    items(report.variants) { variant ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = variant.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        FormatTag(
                                            text = StreamUtils.formatBandwidth(variant.bandwidthBps),
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (variant.codecs.isNotEmpty()) {
                                        Text(
                                            text = variant.codecs,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Row {
                                    IconButton(onClick = {
                                        onPlayStream(variant.label, variant.url, report.isLive)
                                    }) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = stringResource(R.string.cd_play_stream),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    IconButton(onClick = {
                                        copyToClipboard(context, "Variante M3U8", variant.url)
                                        onShowMessage("URL da variante copiada")
                                    }) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = stringResource(R.string.cd_copy_url),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (report.mediaTracks.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Faixas de Áudio / Legendas (${report.mediaTracks.size})")
                    }
                    items(report.mediaTracks) { track ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${track.name} ${if (track.language.isNotEmpty()) "(${track.language})" else ""}",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = track.type + if (track.isDefault) " • Padrão" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (report.rawManifest.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Manifesto Bruto",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            IconButton(onClick = {
                                copyToClipboard(context, "Manifesto M3U8", report.rawManifest)
                                onShowMessage("Manifesto copiado")
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.cd_copy_url),
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = report.rawManifest.take(4000),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .padding(14.dp)
                                    .horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
