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
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExternalPlaylistPublisher
import com.example.data.ExternalPublishConfig
import com.example.data.ExternalPublishMode
import com.example.data.ExtractedVaultItem
import com.example.data.M3uPlusExtractor
import com.example.service.M3u8HttpLinkServer
import com.example.service.M3u8LinkService
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

private const val VAULT_PLAYLIST_ID = "vault_source"
private const val VAULT_PLAYLIST_CODE = "COFRE"
private const val VAULT_FILE_NAME = "cofre_m3u_plus.m3u8"

@Composable
fun VaultExternalUrlCard(
    items: List<ExtractedVaultItem>,
    playlistTitle: String,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val serverState by M3u8HttpLinkServer.state.collectAsStateWithLifecycle()

    val cleanTitle = playlistTitle.trim().ifBlank { "Cofre M3U+" }
    val m3uContent = remember(items, cleanTitle) {
        M3uPlusExtractor.buildFilteredM3u8(items, cleanTitle)
    }

    // Keep HTTP server entry synchronized when active or when items change
    LaunchedEffect(m3uContent, items.size, cleanTitle) {
        if (items.isNotEmpty() && serverState.isRunning) {
            M3u8HttpLinkServer.updateRawPlaylist(
                context = context,
                playlistId = VAULT_PLAYLIST_ID,
                code = VAULT_PLAYLIST_CODE,
                name = cleanTitle,
                m3uContent = m3uContent,
                openCount = items.size,
            )
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Local/Wi-Fi, 1 = Internet HTTPS (4G/5G)

    val token = serverState.tokensBySourceId[VAULT_PLAYLIST_ID]
        ?: remember { M3u8HttpLinkServer.getOrCreateToken(context, VAULT_PLAYLIST_ID) }
    val isVaultHosted = serverState.isRunning && serverState.activeSourceIds.contains(VAULT_PLAYLIST_ID)
    val localUrl = M3u8HttpLinkServer.buildLocalUrl(VAULT_PLAYLIST_CODE, token, serverState.port)
    val lanUrl = M3u8HttpLinkServer.buildLanUrl(VAULT_PLAYLIST_CODE, token, serverState.port, serverState.lanIp)

    val initialCfg = remember { ExternalPlaylistPublisher.loadConfig(context, VAULT_PLAYLIST_ID) }
    var publishMode by remember { mutableStateOf(initialCfg.mode) }
    var githubToken by remember { mutableStateOf(initialCfg.githubToken) }
    var customEndpointUrl by remember { mutableStateOf(initialCfg.customEndpointUrl) }
    var customBearerToken by remember { mutableStateOf(initialCfg.customBearerToken) }
    var publishedUrl by remember { mutableStateOf(initialCfg.publishedUrl) }
    var gistId by remember { mutableStateOf(initialCfg.gistId) }
    var showToken by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }
    var publishError by remember { mutableStateOf<String?>(null) }

    val startLocalServer: () -> Unit = {
        M3u8HttpLinkServer.updateRawPlaylist(
            context = context,
            playlistId = VAULT_PLAYLIST_ID,
            code = VAULT_PLAYLIST_CODE,
            name = cleanTitle,
            m3uContent = m3uContent,
            openCount = items.size,
            explicitToken = token,
        )
        M3u8LinkService.start(context)
        val preview = lanUrl.ifBlank { localUrl }
        onShowMessage("URL fonte ativa: $preview")
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        startLocalServer()
        if (!granted) {
            onShowMessage("Notificação negada — a URL continua ativa com o app aberto.")
        }
    }

    val isOnline = if (selectedTab == 0) isVaultHosted else publishedUrl.isNotBlank()
    val accent = if (isOnline) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary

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
                    if (isOnline) {
                        LiveBeaconDot(color = accent, size = 8.dp, active = true)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "URL Fonte Externa (.M3U8)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Gere um link pronto com ${items.size} canal(is) filtrado(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                CyberChipBadge(
                    text = if (isOnline) "ONLINE" else "PRONTO",
                    accent = accent,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Wi-Fi / Local") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vault_external_tab_local"),
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Internet 4G/5G") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vault_external_tab_https"),
                )
            }

            if (selectedTab == 0) {
                VaultLinkRow(
                    label = "Neste aparelho (VLC / TiviMate / IPTV Smarters)",
                    url = localUrl,
                    isActive = isVaultHosted,
                    copyTag = "vault_copy_local_url",
                    onCopy = {
                        copyToClipboard(context, "URL Fonte Local", localUrl)
                        onShowMessage("URL local copiada!")
                    },
                    onOpen = {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(localUrl), "audio/x-mpegurl")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(Intent.createChooser(intent, "Abrir URL .m3u8"))
                        }.onFailure {
                            onShowMessage("Nenhum player externo encontrado. Copie o link.")
                        }
                    },
                )

                if (lanUrl.isNotBlank()) {
                    VaultLinkRow(
                        label = "Mesma rede Wi-Fi (Smart TV / TV Box / PC)",
                        url = lanUrl,
                        isActive = isVaultHosted,
                        copyTag = "vault_copy_lan_url",
                        onCopy = {
                            copyToClipboard(context, "URL Fonte Wi-Fi", lanUrl)
                            onShowMessage("URL Wi-Fi copiada!")
                        },
                        onShare = {
                            shareText(context, "URL Fonte — $cleanTitle", lanUrl)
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
                            if (isVaultHosted) {
                                M3u8LinkService.stop(context)
                                onShowMessage("URL fonte local desativada.")
                            } else {
                                if (items.isEmpty()) {
                                    onShowMessage("Extraia uma lista primeiro.")
                                    return@Button
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    startLocalServer()
                                }
                            }
                        },
                        enabled = items.isNotEmpty() || isVaultHosted,
                        shape = RoundedCornerShape(12.dp),
                        colors = if (isVaultHosted) {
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
                            .testTag("vault_toggle_local_url_button"),
                    ) {
                        Icon(
                            imageVector = if (isVaultHosted) Icons.Filled.StopCircle else Icons.Filled.Link,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = if (isVaultHosted) "Parar URL Local" else "Gerar e Ativar URL Fonte",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    IconButton(
                        onClick = {
                            M3u8HttpLinkServer.regenerateRawToken(
                                context = context,
                                playlistId = VAULT_PLAYLIST_ID,
                                code = VAULT_PLAYLIST_CODE,
                                name = cleanTitle,
                                m3uContent = m3uContent,
                                openCount = items.size,
                            )
                            onShowMessage("Novo token gerado! A URL anterior foi invalidada.")
                        },
                        modifier = Modifier.testTag("vault_regenerate_url_token_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Gerar novo token",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExternalPublishMode.entries.forEach { m ->
                        FilterChip(
                            selected = publishMode == m,
                            onClick = { publishMode = m; publishError = null },
                            label = { Text(m.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (publishMode == ExternalPublishMode.GITHUB_GIST) {
                    OutlinedTextField(
                        value = githubToken,
                        onValueChange = { githubToken = it; publishError = null },
                        label = { Text("Token pessoal GitHub (escopo gist)") },
                        placeholder = { Text("ghp_... ou github_pat_...") },
                        singleLine = true,
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showToken) "Ocultar token" else "Mostrar token",
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_https_github_token"),
                    )
                    Text(
                        text = "Publica um Gist secreto (não listado) com URL HTTPS permanente que funciona em 4G/5G e em qualquer Smart TV, mesmo com o celular desligado.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    OutlinedTextField(
                        value = customEndpointUrl,
                        onValueChange = { customEndpointUrl = it; publishError = null },
                        label = { Text("URL HTTPS de upload (Cloudflare / Servidor)") },
                        placeholder = { Text("https://seu-worker.workers.dev/upload/") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_https_custom_url"),
                    )
                    OutlinedTextField(
                        value = customBearerToken,
                        onValueChange = { customBearerToken = it; publishError = null },
                        label = { Text("Token Bearer (opcional)") },
                        singleLine = true,
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showToken) "Ocultar token" else "Mostrar token",
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (publishedUrl.isNotBlank()) {
                    VaultLinkRow(
                        label = "URL fonte HTTPS externa (qualquer rede)",
                        url = publishedUrl,
                        isActive = true,
                        copyTag = "vault_copy_https_url",
                        onCopy = {
                            copyToClipboard(context, "URL Fonte HTTPS", publishedUrl)
                            onShowMessage("URL HTTPS externa copiada!")
                        },
                        onOpen = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(publishedUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(Intent.createChooser(intent, "Abrir URL HTTPS"))
                            }.onFailure { onShowMessage("Não foi possível abrir o link.") }
                        },
                        onShare = {
                            shareText(context, "URL Fonte HTTPS — $cleanTitle", publishedUrl)
                        },
                        onDelete = {
                            ExternalPlaylistPublisher.clearPublishedLink(context, VAULT_PLAYLIST_ID)
                            publishedUrl = ""
                            gistId = ""
                            onShowMessage("Vínculo HTTPS removido deste aparelho.")
                        },
                    )
                }

                if (publishError != null) {
                    Text(
                        text = publishError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Button(
                    onClick = {
                        if (items.isEmpty()) {
                            publishError = "Extraia ao menos 1 link antes de publicar."
                            return@Button
                        }
                        isPublishing = true
                        publishError = null
                        scope.launch {
                            val cfg = ExternalPublishConfig(
                                mode = publishMode,
                                githubToken = githubToken,
                                customEndpointUrl = customEndpointUrl,
                                customBearerToken = customBearerToken,
                                publishedUrl = publishedUrl,
                                gistId = gistId,
                            )
                            ExternalPlaylistPublisher.publishRaw(
                                context = context,
                                sourceId = VAULT_PLAYLIST_ID,
                                sourceCode = VAULT_PLAYLIST_CODE,
                                sourceName = cleanTitle,
                                fileName = VAULT_FILE_NAME,
                                m3uContent = m3uContent,
                                itemCount = items.size,
                                config = cfg,
                            ).onSuccess { url ->
                                val reloaded = ExternalPlaylistPublisher.loadConfig(context, VAULT_PLAYLIST_ID)
                                publishedUrl = url
                                gistId = reloaded.gistId
                                onShowMessage("URL fonte HTTPS publicada e pronta para qualquer rede!")
                            }.onFailure { err ->
                                publishError = err.localizedMessage ?: "Falha ao publicar URL HTTPS."
                            }
                            isPublishing = false
                        }
                    },
                    enabled = !isPublishing && items.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (publishedUrl.isNotBlank()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                        contentColor = if (publishedUrl.isNotBlank()) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onTertiary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("vault_publish_https_button"),
                ) {
                    if (isPublishing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondary,
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Publicando URL HTTPS...")
                    } else {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = if (publishedUrl.isNotBlank()) {
                                "Atualizar URL HTTPS (${items.size})"
                            } else {
                                "Publicar URL Fonte HTTPS"
                            },
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultLinkRow(
    label: String,
    url: String,
    isActive: Boolean,
    copyTag: String,
    onCopy: () -> Unit,
    onOpen: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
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
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onOpen != null && isActive) {
                    IconButton(onClick = onOpen) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = "Abrir URL", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (onShare != null) {
                    IconButton(onClick = onShare) {
                        Icon(Icons.Filled.Share, contentDescription = "Compartilhar URL", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = onCopy, modifier = Modifier.testTag(copyTag)) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar URL", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remover URL salva", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
