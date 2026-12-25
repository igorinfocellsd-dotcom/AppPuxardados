package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.streamPrefs by preferencesDataStore(name = "streampulse_prefs")

class StreamRepository(
    private val context: Context,
    private val dao: StreamDao,
    private val inspector: HlsInspectorService = HlsInspectorService(),
) {
    private val keyDarkTheme = booleanPreferencesKey("dark_theme")
    private val keyDesktopUa = booleanPreferencesKey("desktop_ua")

    val channelsFlow: Flow<List<RestreamChannel>> = dao.observeChannels()
    val capturedFlow: Flow<List<CapturedStream>> = dao.observeCapturedStreams()

    val darkThemeFlow: Flow<Boolean> = context.streamPrefs.data.map { prefs ->
        prefs[keyDarkTheme] ?: true
    }

    val desktopUaFlow: Flow<Boolean> = context.streamPrefs.data.map { prefs ->
        prefs[keyDesktopUa] ?: false
    }

    suspend fun ensureSeedData() {
        if (dao.countChannels() == 0) {
            dao.insertChannels(PublicTestCatalog.seedChannels)
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.streamPrefs.edit { it[keyDarkTheme] = enabled }
    }

    suspend fun setDesktopUa(enabled: Boolean) {
        context.streamPrefs.edit { it[keyDesktopUa] = enabled }
    }

    suspend fun saveChannel(channel: RestreamChannel): Long = dao.insertChannel(channel)

    suspend fun saveChannels(channels: List<RestreamChannel>) = dao.insertChannels(channels)

    suspend fun updateChannel(channel: RestreamChannel) = dao.updateChannel(channel)

    suspend fun deleteChannel(id: Long) = dao.deleteChannelById(id)

    suspend fun recordCapturedStream(
        url: String,
        pageTitle: String,
        pageUrl: String,
        sourceMethod: String = "WebView",
    ): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        if (dao.countCapturedByUrl(clean) > 0) return false
        dao.insertCaptured(
            CapturedStream(
                url = clean,
                pageTitle = pageTitle.ifEmpty { StreamUtils.extractHost(pageUrl).ifEmpty { "Página Web" } },
                pageUrl = pageUrl,
                format = StreamUtils.detectStreamFormat(clean),
                sourceMethod = sourceMethod,
            )
        )
        return true
    }

    suspend fun deleteCaptured(id: Long) = dao.deleteCapturedById(id)

    suspend fun clearCapturedHistory() = dao.clearCaptured()

    suspend fun inspectManifest(url: String): HlsManifestReport = inspector.inspectManifest(url)

    suspend fun scanPageForStreams(pageUrl: String): Result<List<String>> =
        inspector.scanPageForStreams(pageUrl)

    suspend fun fetchRawText(url: String): Result<String> = inspector.fetchRawText(url)
}
