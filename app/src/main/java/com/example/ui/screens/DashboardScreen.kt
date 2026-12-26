package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CapturedStream
import com.example.data.PublicTestCatalog
import com.example.data.QuickBookmark
import com.example.data.RestreamChannel
import com.example.data.StreamStatus
import com.example.service.AutoCaptureController
import com.example.service.M3u8HttpLinkServer
import com.example.ui.components.CyberChipBadge
import com.example.ui.components.EmptyRadarState
import com.example.ui.components.FormatTag
import com.example.ui.components.HudCard
import com.example.ui.components.LiveBeaconDot
import com.example.ui.components.QuickActionTile
import com.example.ui.components.RestreamChannelCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryStatCard
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText

@Composable
fun DashboardScreen(
    channels: List<RestreamChannel>,
    capturedHistory: List<CapturedStream>,
    cloudSourceCount: Int,
    checkingIds: Set<Long>,
    isCheckingAll: Boolean,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onNavigateCapture: () -> Unit,
    onNavigateGlobalScan: () -> Unit,
    onNavigateSource: () -> Unit,
    onNavigateCodes: () -> Unit,
    onOpenNewCode: () -> Unit,
    onOpenImportM3u: () -> Unit,
    onOpenVault: () -> Unit,
    onCheckAll: () -> Unit,
    onPlayChannel: (RestreamChannel) -> Unit,
    onInspectUrl: (String) -> Unit,
    onCheckChannel: (RestreamChannel) -> Unit,
    onToggleFavorite: (RestreamChannel) -> Unit,
    onOpenBookmark: (QuickBookmark) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val autoCaptureState by AutoCaptureController.state.collectAsStateWithLifecycle()
    val m3u8ServerState by M3u8HttpLinkServer.state.collectAsStateWithLifecycle()
    val onlineCount = channels.count { it.statusEnum() == StreamStatus.ONLINE }
    val avgLatency = channels.filter { it.latencyMs > 0L }
        .takeIf { it.isNotEmpty() }
        ?.map { it.latencyMs }
        ?.average()
        ?.toLong()

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_studio_banner)
    } else null

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWide = maxWidth >= 600.dp
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(horizontal = if (isWide) 24.dp else 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.hero_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.hero_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenVault,
                            modifier = Modifier.testTag("dashboard_open_vault_icon"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Abrir Cofre M3U+",
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("toggle_theme_button"),
                        ) {
                            Icon(
                                imageVector = if (darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = stringResource(R.string.cd_toggle_theme),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .clip(RoundedCornerShape(24.dp)),
                ) {
                    AsyncImage(
                        model = R.drawable.img_studio_banner,
                        contentDescription = stringResource(R.string.cd_hero_banner),
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.74f),
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.28f),
                                    )
                                )
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LiveBeaconDot(color = MaterialTheme.colorScheme.secondary, size = 6.dp)
                                    Text(
                                        text = "NUVEM • $cloudSourceCount FONTE(S)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                            if (autoCaptureState.isRunning) {
                                CyberChipBadge(text = "24H ON", accent = MaterialTheme.colorScheme.primary)
                            }
                            if (m3u8ServerState.isRunning) {
                                CyberChipBadge(text = "M3U8 ON", accent = MaterialTheme.colorScheme.tertiary)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Capture, teste e transmita\nfontes globais na nuvem",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(
                                    onClick = onNavigateCapture,
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("hero_capture_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Public,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Text(
                                            text = "Capturar",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                                Surface(
                                    onClick = onNavigateGlobalScan,
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)),
                                    modifier = Modifier.testTag("hero_global_scan_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.TravelExplore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Text(
                                            text = "Radar Mundial",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatCard(
                            label = "Códigos",
                            value = "${channels.size}",
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Filled.LiveTv,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "Online",
                            value = "$onlineCount",
                            accent = MaterialTheme.colorScheme.secondary,
                            icon = Icons.Filled.NetworkCheck,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "Capturados",
                            value = "${capturedHistory.size}",
                            accent = MaterialTheme.colorScheme.tertiary,
                            icon = Icons.Outlined.CloudDownload,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "Latência",
                            value = if (avgLatency != null) "${avgLatency}ms" else "—",
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Filled.Speed,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatCard(
                            label = "Códigos",
                            value = "${channels.size}",
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Filled.LiveTv,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "Online",
                            value = "$onlineCount",
                            accent = MaterialTheme.colorScheme.secondary,
                            icon = Icons.Filled.NetworkCheck,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            item {
                HudCard(
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = onNavigateSource,
                    modifier = Modifier.fillMaxWidth().testTag("dashboard_cloud_sources_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Fontes Ativas na Nuvem",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Crie e gerencie fontes separadas sincronizadas no Firestore",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "$cloudSourceCount",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                HudCard(
                    accent = MaterialTheme.colorScheme.tertiary,
                    onClick = onOpenVault,
                    modifier = Modifier.fillMaxWidth().testTag("dashboard_vault_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cofre M3U+ • Área Restrita",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Cole sua lista M3U Plus para extrair links diretos, IPs e enviar para fontes",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        CyberChipBadge(
                            text = "PIN",
                            accent = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                if (!isWide) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryStatCard(
                            label = "Capturados",
                            value = "${capturedHistory.size}",
                            accent = MaterialTheme.colorScheme.tertiary,
                            icon = Icons.Outlined.CloudDownload,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryStatCard(
                            label = "Latência",
                            value = if (avgLatency != null) "${avgLatency}ms" else "—",
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Filled.Speed,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            item {
                SectionHeader(title = "Ações Rápidas")
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        QuickActionTile(
                            title = stringResource(R.string.action_capture),
                            subtitle = "Sniffer no navegador",
                            icon = Icons.Filled.Public,
                            accent = MaterialTheme.colorScheme.primary,
                            onClick = onNavigateCapture,
                            testTag = "qa_capture_web",
                            modifier = Modifier.weight(1f),
                        )
                        QuickActionTile(
                            title = stringResource(R.string.action_new_code),
                            subtitle = "Gerar RST-XXXX",
                            icon = Icons.Filled.AddCircleOutline,
                            accent = MaterialTheme.colorScheme.secondary,
                            onClick = onOpenNewCode,
                            testTag = "qa_new_code",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        QuickActionTile(
                            title = stringResource(R.string.action_import_m3u),
                            subtitle = "Colar texto ou URL",
                            icon = Icons.Outlined.PlaylistAdd,
                            accent = MaterialTheme.colorScheme.tertiary,
                            onClick = onOpenImportM3u,
                            testTag = "qa_import_m3u",
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            onClick = onCheckAll,
                            enabled = !isCheckingAll && channels.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qa_check_all"),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            tonalElevation = 2.dp,
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isCheckingAll) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.NetworkCheck,
                                            contentDescription = stringResource(R.string.action_check_all),
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (isCheckingAll) "Verificando..." else stringResource(R.string.action_check_all),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "Ping HTTP & HLS",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Fontes Públicas de Teste")
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(PublicTestCatalog.bookmarks) { bookmark ->
                        Surface(
                            onClick = { onOpenBookmark(bookmark) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .width(220.dp)
                                .testTag("bookmark_card_${bookmark.title.lowercase().replace(" ", "_")}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    FormatTag(
                                        text = if (bookmark.isDirectStream) "M3U8 DIRETO" else "PÁGINA WEB",
                                        containerColor = if (bookmark.isDirectStream) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        },
                                        contentColor = if (bookmark.isDirectStream) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.tertiary
                                        },
                                    )
                                    Icon(
                                        imageVector = if (bookmark.isDirectStream) Icons.Filled.PlayArrow else Icons.Filled.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Text(
                                    text = bookmark.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = bookmark.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Códigos Recentes",
                    actionLabel = "Ver todos",
                    onAction = onNavigateCodes,
                )
            }

            if (channels.isEmpty()) {
                item {
                    EmptyRadarState(
                        title = stringResource(R.string.empty_codes_title),
                        subtitle = stringResource(R.string.empty_codes_subtitle),
                        actionLabel = "Adicionar Código",
                        onAction = onOpenNewCode,
                    )
                }
            } else {
                items(channels.take(5), key = { it.id }) { channel ->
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
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}
