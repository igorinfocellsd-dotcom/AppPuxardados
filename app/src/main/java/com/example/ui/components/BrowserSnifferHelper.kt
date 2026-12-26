package com.example.ui.components

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CloudSource
import com.example.data.CloudSourceRepository
import com.example.data.ScannedStreamItem
import com.example.data.StreamUtils
import com.example.service.M3u8HttpLinkServer
import com.example.ui.BrowserSessionStream
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

data class BrowserPageMeta(
    val title: String = "",
    val logoUrl: String = "",
    val description: String = "",
    val pageUrl: String = "",
)

/**
 * Lightweight read-only JS bridge that captures direct stream URLs AND general
 * page metadata (title, logo/og:image, description) automatically on page load.
 */
class StreamPulseJsBridge(
    private val onDetected: (String) -> Unit,
    private val onPageMeta: (BrowserPageMeta) -> Unit = {},
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun reportStream(url: String?) {
        val cleaned = url?.trim()?.replace("\\/", "/").orEmpty()
        if (cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true)
        ) {
            mainHandler.post { onDetected(cleaned) }
        }
    }

    @JavascriptInterface
    fun reportPageMeta(title: String?, logoUrl: String?, description: String?, pageUrl: String?) {
        val meta = BrowserPageMeta(
            title = title?.trim().orEmpty().take(120),
            logoUrl = logoUrl?.trim().orEmpty().take(500),
            description = description?.trim().orEmpty().take(240),
            pageUrl = pageUrl?.trim().orEmpty().take(600),
        )
        mainHandler.post { onPageMeta(meta) }
    }
}

const val STREAM_SNIFFER_JS: String = """
(function() {
  var rxAbs = /https?:\/\/[^\s"'<>\\()]+?(?:\.m3u8|\.mpd|\.m3u)(?:\?[^\s"'<>\\()]*)?/gi;
  var rxHint = /(\.m3u8(\?|$|&)|\.mpd(\?|$|&)|\.m3u(\?|$|&)|format=m3u8|output=hls|output=mpegts|type=m3u_plus)/i;
  var seen = window.__spSeen || (window.__spSeen = Object.create(null));

  function emit(u) {
    try {
      if (!u || typeof u !== 'string') return;
      var norm = u.replace(/\\\//g, '/').trim();
      var abs = new URL(norm, window.location.href).href;
      if (!abs.startsWith('http') || seen[abs]) return;
      if (rxHint.test(abs)) {
        seen[abs] = 1;
        if (window.StreamPulseBridge && window.StreamPulseBridge.reportStream) {
          window.StreamPulseBridge.reportStream(abs);
        }
      }
    } catch(e) {}
  }

  function emitMeta() {
    try {
      if (!(window.StreamPulseBridge && window.StreamPulseBridge.reportPageMeta)) return;
      var ogTitle = document.querySelector('meta[property="og:title"]');
      var ogImg = document.querySelector('meta[property="og:image"]');
      var twImg = document.querySelector('meta[name="twitter:image"]');
      var iconLink = document.querySelector('link[rel*="icon"]');
      var desc = document.querySelector('meta[name="description"], meta[property="og:description"]');
      var title = (ogTitle && ogTitle.content) || document.title || '';
      var rawLogo = (ogImg && ogImg.content) || (twImg && twImg.content) || (iconLink && iconLink.href) || '';
      var logo = '';
      if (rawLogo) {
        try { logo = new URL(rawLogo, window.location.href).href; } catch(e) { logo = rawLogo; }
      }
      var description = (desc && desc.content) || '';
      window.StreamPulseBridge.reportPageMeta(title, logo, description, window.location.href);
    } catch(e) {}
  }

  function scanText(txt) {
    if (!txt || txt.length > 800000) return;
    try {
      var clean = txt.replace(/\\\//g, '/');
      var matches = clean.match(rxAbs);
      if (matches) {
        for (var i = 0; i < matches.length; i++) emit(matches[i]);
      }
    } catch(e) {}
  }

  function scanDomAndPerf() {
    try {
      emitMeta();
      if (window.performance && performance.getEntriesByType) {
        var entries = performance.getEntriesByType('resource');
        for (var i = 0; i < entries.length; i++) emit(entries[i].name);
      }
      var media = document.querySelectorAll('video, source, audio, iframe, a[href]');
      for (var j = 0; j < media.length; j++) {
        var el = media[j];
        emit(el.currentSrc);
        emit(el.src);
        if (el.getAttribute) {
          emit(el.getAttribute('href'));
          emit(el.getAttribute('data-src'));
          emit(el.getAttribute('data-stream'));
          emit(el.getAttribute('data-hls'));
          emit(el.getAttribute('data-url'));
        }
      }
      var scripts = document.querySelectorAll('script:not([src])');
      for (var k = 0; k < scripts.length; k++) {
        scanText(scripts[k].textContent);
      }
    } catch(e) {}
  }

  if (!window.__spSnifferInstalled) {
    window.__spSnifferInstalled = true;
    if (window.fetch) {
      var origFetch = window.fetch;
      window.fetch = function(input) {
        try {
          emit(typeof input === 'string' ? input : (input && input.url));
        } catch(e) {}
        return origFetch.apply(this, arguments);
      };
    }
    if (window.XMLHttpRequest && XMLHttpRequest.prototype.open) {
      var origOpen = XMLHttpRequest.prototype.open;
      XMLHttpRequest.prototype.open = function(method, url) {
        try { emit(url); } catch(e) {}
        return origOpen.apply(this, arguments);
      };
    }
    setInterval(scanDomAndPerf, 2000);
  }
  scanDomAndPerf();
})();
"""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CapturedDirectLinksSheet(
    sessionCaptured: List<BrowserSessionStream>,
    pageMeta: BrowserPageMeta,
    cloudSources: List<CloudSource>,
    onDismiss: () -> Unit,
    onClearSession: () -> Unit,
    onPlayStream: (title: String, url: String) -> Unit,
    onInspectUrl: (String) -> Unit,
    onSaveToCodes: (url: String, title: String) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloudRepo = remember(context.applicationContext) { CloudSourceRepository(context.applicationContext) }
    var showCloudPicker by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LiveBeaconDot(
                        color = if (sessionCaptured.isNotEmpty()) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        size = 8.dp,
                        active = sessionCaptured.isNotEmpty(),
                    )
                    Text(
                        text = "Capturador M3U8 (${sessionCaptured.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (sessionCaptured.isNotEmpty()) {
                    TextButton(onClick = onClearSession) {
                        Text("Limpar")
                    }
                }
            }

            // Automatic extracted page metadata card
            if (pageMeta.title.isNotBlank() || pageMeta.logoUrl.isNotBlank() || pageMeta.description.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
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
                            if (pageMeta.logoUrl.isNotBlank() && !pageMeta.logoUrl.endsWith(".svg", true)) {
                                AsyncImage(
                                    model = pageMeta.logoUrl,
                                    contentDescription = pageMeta.title,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(4.dp),
                                )
                            } else {
                                Icon(Icons.Filled.LiveTv, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = pageMeta.title.ifBlank { StreamUtils.extractHost(pageMeta.pageUrl) },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (pageMeta.description.isNotBlank()) {
                                Text(
                                    text = pageMeta.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else if (pageMeta.pageUrl.isNotBlank()) {
                                Text(
                                    text = StreamUtils.extractHost(pageMeta.pageUrl),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (sessionCaptured.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val all = sessionCaptured.joinToString("\n") { it.url }
                            copyToClipboard(context, "Links Diretos M3U8", all)
                            onShowMessage("${sessionCaptured.size} link(s) direto(s) copiado(s)!")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("browser_copy_all_captured"),
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Copiar todos")
                    }
                    OutlinedButton(
                        onClick = { showCloudPicker = true },
                        enabled = cloudSources.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("browser_send_all_to_cloud"),
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Enviar Fonte")
                    }
                }
            }

            if (sessionCaptured.isEmpty()) {
                Text(
                    text = "O navegador já varre automaticamente título, logo, scripts, fetch/XHR, <video> e HTML assim que a página carrega. Se o site esperar um clique para iniciar o vídeo, dê play na página.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.height(340.dp),
                ) {
                    items(sessionCaptured, key = { it.url }) { stream ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FormatTag(
                                        text = stream.format,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = stream.pageTitle.ifBlank { StreamUtils.extractHost(stream.url) },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Text(
                                    text = stream.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        onClick = {
                                            onDismiss()
                                            onPlayStream(stream.pageTitle, stream.url)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = {
                                            onDismiss()
                                            onSaveToCodes(stream.url, stream.pageTitle)
                                        }) {
                                            Icon(Icons.Filled.BookmarkAdd, contentDescription = "Salvar código", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                                        }
                                        IconButton(onClick = {
                                            onDismiss()
                                            onInspectUrl(stream.url)
                                        }) {
                                            Icon(Icons.Filled.Radar, contentDescription = "Inspecionar", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                        }
                                        IconButton(onClick = {
                                            copyToClipboard(context, "Link M3U8 Direto", stream.url)
                                            onShowMessage("Link direto copiado!")
                                        }) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar link direto", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCloudPicker) {
        AlertDialog(
            onDismissRequest = { if (!isUploading) showCloudPicker = false },
            title = { Text("Enviar Links para Fonte") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Escolha a fonte que receberá os ${sessionCaptured.size} link(s) direto(s) capturados (com título e logo do site):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    cloudSources.forEach { src ->
                        Surface(
                            onClick = {
                                if (isUploading) return@Surface
                                isUploading = true
                                val payload = sessionCaptured.map { s ->
                                    ScannedStreamItem(
                                        url = s.url,
                                        name = s.pageTitle.ifBlank { pageMeta.title }.ifBlank { StreamUtils.extractHost(s.url) }.take(80),
                                        category = "Capturados",
                                        sourceLabel = "Navegador",
                                        sourcePageUrl = pageMeta.pageUrl.ifBlank { s.pageUrl },
                                        format = s.format,
                                        logoUrl = pageMeta.logoUrl,
                                        website = pageMeta.pageUrl,
                                        isOnline = true,
                                        hasPublicStream = true,
                                    )
                                }
                                scope.launch {
                                    cloudRepo.addVerifiedChannelsToSourceById(src.id, payload)
                                        .onSuccess { (added, updated) ->
                                            val snap = cloudRepo.getSourceSnapshot(src.id) ?: src
                                            if (updated.isNotEmpty()) {
                                                M3u8HttpLinkServer.updatePlaylist(context, snap, updated)
                                            }
                                            onShowMessage("$added link(s) enviado(s) para ${src.code}!")
                                            showCloudPicker = false
                                        }
                                        .onFailure { err ->
                                            onShowMessage("Erro: ${err.localizedMessage ?: "falha"}")
                                        }
                                    isUploading = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(src.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${src.code} • ${src.channelCount} canais", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFontFamily)
                                }
                                if (isUploading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCloudPicker = false }, enabled = !isUploading) { Text("Fechar") }
            },
        )
    }
}
