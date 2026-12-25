package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CloudSource
import com.example.data.CloudSourceChannel
import com.example.data.CloudSourceUtils
import com.example.data.M3u8LinkExporter
import com.example.service.M3u8HttpLinkServer
import com.example.service.M3u8LinkService
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun M3u8ExternalPlayerCard(
    source: CloudSource,
    channels: List<CloudSourceChannel>,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val serverState by M3u8HttpLinkServer.state.collectAsStateWithLifecycle()

    val openChannelsCount = remember(channels) {
        channels.count { it.hasStream && it.streamUrl.isNotBlank() }
    }

    LaunchedEffect(source.id, source.code, source.name, channels) {
        M3u8HttpLinkServer.updatePlaylist(context, source, channels)
    }

    val token = serverState.tokensBySourceId[source.id]
        ?: remember(source.id) { M3u8HttpLinkServer.getOrCreateToken(context, source.id) }

    val localUrl = M3u8HttpLinkServer.buildLocalUrl(source.code, token, serverState.port)
    val lanUrl = M3u8HttpLinkServer.buildLanUrl(source.code, token, serverState.port, serverState.lanIp)

    val startLinkService: () -> Unit = {
        M3u8HttpLinkServer.updatePlaylist(context, source, channels, explicitToken = token)
        M3u8LinkService.start(context)
        val preview = lanUrl.ifBlank { localUrl }
        onShowMessage("Link .m3u8 ativo: $preview")
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        startLinkService()
        if (!granted) {
            onShowMessage("Notificação negada — o link continuará ativo enquanto o app estiver aberto.")
        }
    }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val m3u = CloudSourceUtils.buildSourceM3uExport(source, channels)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(m3u.toByteArray(Charsets.UTF_8))
                } ?: error("Não foi possível gravar o arquivo.")
            }.onSuccess {
                onShowMessage("Arquivo ${M3u8LinkExporter.getPlaylistFileName(source)} salvo!")
            }.onFailure { err ->
                onShowMessage("Erro ao salvar .m3u8: ${err.localizedMessage ?: "falha"}")
            }
        }
    }

    val accent = if (serverState.isRunning) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }

    HudCard(accent = accent, modifier = modifier.fillMaxWidth()) {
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    LiveBeaconDot(color = accent, size = 8.dp, active = serverState.isRunning)
                    Column {
                        Text(
                            text = "Link M3U8 para Apps Externos",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (serverState.isRunning) {
                                "$openChannelsCount canais • ${serverState.requestCount} acesso(s)"
                            } else {
                                "Gera URL .m3u8 para VLC, TiviMate, IPTV Smarters e Kodi"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                CyberChipBadge(
                    text = if (serverState.isRunning) "ONLINE" else "OFFLINE",
                    accent = accent,
                )
            }

            if (serverState.lastError != null) {
                Text(
                    text = "Erro: ${serverState.lastError}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // Copyable HTTP .m3u8 links
            LinkAddressRow(
                label = "Neste aparelho (local)",
                url = localUrl,
                isActive = serverState.isRunning,
                copyTag = "m3u8_copy_local_url_button",
                onCopy = {
                    copyToClipboard(context, "Link M3U8 Local", localUrl)
                    onShowMessage("Link local .m3u8 copiado!")
                },
                onOpen = {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(localUrl), "audio/x-mpegurl")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(Intent.createChooser(intent, "Abrir link .m3u8"))
                    }.onFailure {
                        onShowMessage("Nenhum player externo encontrado. Copie o link acima.")
                    }
                },
            )

            if (lanUrl.isNotBlank()) {
                LinkAddressRow(
                    label = "Wi-Fi / TV Box / Outros aparelhos",
                    url = lanUrl,
                    isActive = serverState.isRunning,
                    copyTag = "m3u8_copy_lan_url_button",
                    onCopy = {
                        copyToClipboard(context, "Link M3U8 Wi-Fi", lanUrl)
                        onShowMessage("Link Wi-Fi .m3u8 copiado!")
                    },
                    onShare = {
                        shareText(context, "Link M3U8 — ${source.name}", lanUrl)
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        if (serverState.isRunning) {
                            M3u8LinkService.stop(context)
                            onShowMessage("Link .m3u8 desativado.")
                        } else {
                            if (openChannelsCount == 0) {
                                onShowMessage("Esta fonte ainda não possui canais abertos para servir.")
                                return@Button
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                startLinkService()
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = if (serverState.isRunning) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("m3u8_toggle_link_server_button"),
                ) {
                    Icon(
                        imageVector = if (serverState.isRunning) Icons.Filled.StopCircle else Icons.Filled.Link,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = if (serverState.isRunning) "Desativar Link M3U8" else "Gerar e Ativar Link M3U8",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = {
                        M3u8HttpLinkServer.regenerateToken(context, source, channels)
                        onShowMessage("Novo link .m3u8 gerado! O link anterior foi invalidado.")
                    },
                    modifier = Modifier.testTag("m3u8_regenerate_token_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Gerar novo token de link",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Text(
                text = "O link funciona neste aparelho e na mesma rede Wi-Fi enquanto estiver ativo. Para uso fora do Wi-Fi ou offline, salve ou envie o arquivo .m3u8 abaixo.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        M3u8LinkExporter.openInExternalPlayer(context, source, channels)
                            .onFailure { err ->
                                onShowMessage(err.localizedMessage ?: "Nenhum player externo encontrado.")
                            }
                    },
                    enabled = openChannelsCount > 0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("m3u8_open_external_player_button"),
                ) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Abrir", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        saveDocumentLauncher.launch(M3u8LinkExporter.getPlaylistFileName(source))
                    },
                    enabled = openChannelsCount > 0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("m3u8_save_file_button"),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Salvar", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        M3u8LinkExporter.shareM3u8File(context, source, channels)
                            .onFailure { err -> onShowMessage(err.localizedMessage ?: "Falha ao enviar .m3u8") }
                    },
                    enabled = openChannelsCount > 0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("m3u8_share_file_button"),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Enviar", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LinkAddressRow(
    label: String,
    url: String,
    isActive: Boolean,
    copyTag: String,
    onCopy: () -> Unit,
    onOpen: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onOpen != null && isActive) {
                    IconButton(onClick = onOpen) {
                        Icon(
                            imageVector = Icons.Filled.OpenInNew,
                            contentDescription = "Abrir link no player",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (onShare != null) {
                    IconButton(onClick = onShare) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Compartilhar link",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag(copyTag),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copiar link M3U8",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
