package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object M3u8LinkExporter {
    private const val PLAYLIST_DIR = "playlists"
    private const val AUTHORITY_SUFFIX = ".fileprovider"

    private fun safeFileName(source: CloudSource): String {
        val code = source.code.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "fonte" }
        return "${code}.m3u8"
    }

    fun writePlaylistFile(
        context: Context,
        source: CloudSource,
        channels: List<CloudSourceChannel>,
    ): File {
        val dir = File(context.applicationContext.filesDir, PLAYLIST_DIR)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, safeFileName(source))
        val m3u = CloudSourceUtils.buildSourceM3uExport(source, channels)
        file.writeText(m3u, Charsets.UTF_8)
        return file
    }

    fun getOrCreateUri(
        context: Context,
        source: CloudSource,
        channels: List<CloudSourceChannel>,
    ): Uri {
        val appContext = context.applicationContext
        val file = writePlaylistFile(appContext, source, channels)
        val authority = "${appContext.packageName}$AUTHORITY_SUFFIX"
        return FileProvider.getUriForFile(appContext, authority, file)
    }

    fun getPlaylistFileName(source: CloudSource): String = safeFileName(source)

    fun openInExternalPlayer(
        context: Context,
        source: CloudSource,
        channels: List<CloudSourceChannel>,
    ): Result<Uri> = runCatching {
        val openCount = channels.count { it.hasStream && it.streamUrl.isNotBlank() }
        require(openCount > 0) { "Esta fonte ainda não possui canais com stream aberto para gerar o M3U8." }
        val uri = getOrCreateUri(context, source, channels)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "audio/x-mpegurl")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Abrir ${source.code}.m3u8 no player externo").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        uri
    }

    fun shareM3u8File(
        context: Context,
        source: CloudSource,
        channels: List<CloudSourceChannel>,
    ): Result<Uri> = runCatching {
        val openCount = channels.count { it.hasStream && it.streamUrl.isNotBlank() }
        require(openCount > 0) { "Esta fonte ainda não possui canais com stream aberto para compartilhar." }
        val uri = getOrCreateUri(context, source, channels)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/x-mpegurl"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Playlist M3U8 — ${source.name} (${source.code})")
            putExtra(
                Intent.EXTRA_TEXT,
                "Fonte StreamPulse ${source.code} (${openCount} canais abertos organizados por categoria).",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Compartilhar ${source.code}.m3u8").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        uri
    }
}
