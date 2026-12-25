package com.example.ui.components

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.runtime.getValue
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
import com.example.data.CloudSource
import com.example.data.CloudSourceChannel
import com.example.data.ExternalPlaylistPublisher
import com.example.data.ExternalPublishConfig
import com.example.data.ExternalPublishMode
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun ExternalPublishCard(
    source: CloudSource,
    channels: List<CloudSourceChannel>,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val initialCfg = remember(source.id) {
        ExternalPlaylistPublisher.loadConfig(context, source.id)
    }

    var mode by remember(source.id) { mutableStateOf(initialCfg.mode) }
    var githubToken by remember(source.id) { mutableStateOf(initialCfg.githubToken) }
    var customEndpointUrl by remember(source.id) { mutableStateOf(initialCfg.customEndpointUrl) }
    var customBearerToken by remember(source.id) { mutableStateOf(initialCfg.customBearerToken) }
    var publishedUrl by remember(source.id) { mutableStateOf(initialCfg.publishedUrl) }
    var gistId by remember(source.id) { mutableStateOf(initialCfg.gistId) }
    var showToken by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val openCount = remember(channels) {
        channels.count { it.hasStream && it.streamUrl.isNotBlank() }
    }
    val hasPublished = publishedUrl.isNotBlank()
    val accent = if (hasPublished) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary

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
                    if (hasPublished) {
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
                            text = "Link Externo HTTPS (4G / 5G)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Acesse em qualquer rede, mesmo com o celular desligado",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                CyberChipBadge(
                    text = if (hasPublished) "ONLINE" else "OFFLINE",
                    accent = accent,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExternalPublishMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { mode = m; errorMsg = null },
                        label = { Text(m.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("external_publish_mode_${m.name.lowercase()}"),
                    )
                }
            }

            if (mode == ExternalPublishMode.GITHUB_GIST) {
                OutlinedTextField(
                    value = githubToken,
                    onValueChange = { githubToken = it; errorMsg = null },
                    label = { Text("Token pessoal do GitHub (escopo gist)") },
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
                        .testTag("external_publish_github_token"),
                )
                Text(
                    text = "Cria/atualiza um Gist secreto (não listado) com link HTTPS raw permanente. O token fica salvo apenas neste aparelho.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                OutlinedTextField(
                    value = customEndpointUrl,
                    onValueChange = { customEndpointUrl = it; errorMsg = null },
                    label = { Text("URL HTTPS de upload (ex.: Cloudflare Worker)") },
                    placeholder = { Text("https://seu-worker.workers.dev/upload/") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("external_publish_custom_url"),
                )
                OutlinedTextField(
                    value = customBearerToken,
                    onValueChange = { customBearerToken = it; errorMsg = null },
                    label = { Text("Token Bearer (UPLOAD_TOKEN)") },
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
                        .testTag("external_publish_custom_token"),
                )
            }

            if (hasPublished) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Link HTTPS externo pronto:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = publishedUrl,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(publishedUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(Intent.createChooser(intent, "Abrir link HTTPS"))
                            }.onFailure { onShowMessage("Não foi possível abrir o link.") }
                        }) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = "Abrir link externo", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = {
                            shareText(context, "Playlist Externa — ${source.name}", publishedUrl)
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "Compartilhar link externo", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                copyToClipboard(context, "Link Externo HTTPS", publishedUrl)
                                onShowMessage("Link HTTPS externo copiado!")
                            },
                            modifier = Modifier.testTag("external_publish_copy_url"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar link externo", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = {
                            ExternalPlaylistPublisher.clearPublishedLink(context, source.id)
                            publishedUrl = ""
                            gistId = ""
                            onShowMessage("Vínculo externo removido deste aparelho.")
                        }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Limpar link salvo", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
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

            Button(
                onClick = {
                    if (openCount == 0) {
                        errorMsg = "Esta fonte ainda não possui canais abertos para publicar."
                        return@Button
                    }
                    isPublishing = true
                    errorMsg = null
                    scope.launch {
                        val cfg = ExternalPublishConfig(
                            mode = mode,
                            githubToken = githubToken,
                            customEndpointUrl = customEndpointUrl,
                            customBearerToken = customBearerToken,
                            publishedUrl = publishedUrl,
                            gistId = gistId,
                        )
                        ExternalPlaylistPublisher.publish(context, source, channels, cfg)
                            .onSuccess { url ->
                                val reloaded = ExternalPlaylistPublisher.loadConfig(context, source.id)
                                publishedUrl = url
                                gistId = reloaded.gistId
                                onShowMessage("Link externo HTTPS publicado e pronto para qualquer rede!")
                            }
                            .onFailure { err ->
                                errorMsg = err.localizedMessage ?: "Falha ao publicar link externo."
                            }
                        isPublishing = false
                    }
                },
                enabled = !isPublishing && openCount > 0,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hasPublished) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                    contentColor = if (hasPublished) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onTertiary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("external_publish_button"),
            ) {
                if (isPublishing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSecondary,
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Publicando na nuvem...")
                } else {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = if (hasPublished) "Atualizar Link Externo ($openCount canais)" else "Publicar Link Externo HTTPS",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
