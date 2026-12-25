package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.CaptureQualityFilter
import com.example.data.CatalogAccessFilter
import com.example.data.CloudSourceChannel
import com.example.data.CloudSourceRepository
import com.example.data.ExternalPlaylistPublisher
import com.example.data.ExtractedVaultItem
import com.example.data.InternetScannerService
import com.example.data.M3u8LinkExporter
import com.example.data.M3uPlusExtractor
import com.example.data.ScannedStreamItem
import com.example.data.StreamQualityUtils
import com.example.data.VaultContentType
import com.example.data.VaultManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

class AutoCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null
    private val offlineStrikeCounts = ConcurrentHashMap<String, Int>()

    private val scanner = InternetScannerService()
    private lateinit var cloudRepo: CloudSourceRepository

    override fun onCreate() {
        super.onCreate()
        cloudRepo = CloudSourceRepository(applicationContext)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring("Sincronização 24h pausada pelo usuário.")
            return START_NOT_STICKY
        }

        val config = AutoCaptureController.loadSavedConfig(this)
        val sourceId = intent?.getStringExtra(EXTRA_SOURCE_ID) ?: config.targetSourceId
        val sourceName = intent?.getStringExtra(EXTRA_SOURCE_NAME) ?: config.targetSourceName
        val sourceCode = intent?.getStringExtra(EXTRA_SOURCE_CODE) ?: config.targetSourceCode
        val country = intent?.getStringExtra(EXTRA_COUNTRY) ?: config.country
        val category = intent?.getStringExtra(EXTRA_CATEGORY) ?: config.category
        val intervalMin = intent?.getIntExtra(EXTRA_INTERVAL_MIN, config.intervalMinutes) ?: config.intervalMinutes
        val syncPlusLists = intent?.getBooleanExtra(EXTRA_SYNC_PLUS, config.syncPlusLists) ?: config.syncPlusLists
        val includePublic = intent?.getBooleanExtra(EXTRA_INCLUDE_PUBLIC, config.includePublicCatalog) ?: config.includePublicCatalog
        val autoPruneOffline = intent?.getBooleanExtra(EXTRA_PRUNE_OFFLINE, config.autoPruneOffline) ?: config.autoPruneOffline
        val quality = runCatching {
            CaptureQualityFilter.valueOf(intent?.getStringExtra(EXTRA_QUALITY) ?: config.qualityFilter.name)
        }.getOrDefault(config.qualityFilter)

        if (sourceId.isBlank()) {
            stopMonitoring("Selecione uma fonte na nuvem antes de ativar a sincronização 24h.")
            return START_NOT_STICKY
        }

        AutoCaptureController.saveConfig(
            context = this,
            sourceId = sourceId,
            sourceName = sourceName,
            sourceCode = sourceCode,
            country = country,
            category = category,
            qualityFilter = quality,
            intervalMinutes = intervalMin,
            syncPlusLists = syncPlusLists,
            includePublicCatalog = includePublic,
            autoPruneOffline = autoPruneOffline,
        )

        val savedPlusCount = VaultManager.loadSavedPlaylists(this).size
        AutoCaptureController.update {
            it.copy(
                isRunning = true,
                plusListCount = savedPlusCount,
                statusText = "Iniciando sincronização 24h em $sourceCode...",
                lastError = null,
            )
        }

        startInForeground(
            title = "StreamPulse 24h • $sourceCode",
            text = "Sincronizando apenas canais online (${quality.label})...",
        )

        startLoop(
            sourceId = sourceId,
            sourceName = sourceName,
            sourceCode = sourceCode,
            country = country,
            category = category,
            qualityFilter = quality,
            intervalMinutes = intervalMin.coerceIn(5, 120),
            syncPlusLists = syncPlusLists,
            includePublicCatalog = includePublic,
            autoPruneOffline = autoPruneOffline,
        )

        return START_STICKY
    }

    override fun onTimeout(startId: Int) {
        // Android 15+ dataSync FGS time limit safety shutdown
        stopMonitoring("Ciclo pausado pelo limite do Android. Toque em Iniciar para retomar.")
    }

    override fun onDestroy() {
        loopJob?.cancel()
        serviceScope.cancel()
        AutoCaptureController.update {
            if (it.isRunning) it.copy(isRunning = false, statusText = "Sincronização parada.") else it
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startLoop(
        sourceId: String,
        sourceName: String,
        sourceCode: String,
        country: String,
        category: String,
        qualityFilter: CaptureQualityFilter,
        intervalMinutes: Int,
        syncPlusLists: Boolean,
        includePublicCatalog: Boolean,
        autoPruneOffline: Boolean,
    ) {
        loopJob?.cancel()
        loopJob = serviceScope.launch {
            while (isActive) {
                try {
                    runSingleCycle(
                        sourceId = sourceId,
                        sourceName = sourceName,
                        sourceCode = sourceCode,
                        country = country,
                        category = category,
                        qualityFilter = qualityFilter,
                        syncPlusLists = syncPlusLists,
                        includePublicCatalog = includePublicCatalog,
                        autoPruneOffline = autoPruneOffline,
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val msg = e.localizedMessage ?: "Falha durante o ciclo"
                    AutoCaptureController.update {
                        it.copy(
                            lastError = msg,
                            statusText = "Erro no ciclo — nova tentativa em ${intervalMinutes} min.",
                        )
                    }
                    updateNotification(
                        title = "StreamPulse 24h • $sourceCode",
                        text = "Aguardando próxima tentativa ($intervalMinutes min)...",
                    )
                }

                val waitMs = intervalMinutes * 60_000L
                val current = AutoCaptureController.state.value
                AutoCaptureController.update {
                    it.copy(
                        statusText = "Próx. em ${intervalMinutes}m • +${current.totalAdded} online • -${current.totalPrunedOffline} offline",
                    )
                }
                updateNotification(
                    title = "StreamPulse 24h • $sourceCode",
                    text = "Ativo • +${current.totalAdded} online • -${current.totalPrunedOffline} removidos • Próx. ${intervalMinutes}m",
                )
                delay(waitMs)
            }
        }
    }

    private suspend fun runSingleCycle(
        sourceId: String,
        sourceName: String,
        sourceCode: String,
        country: String,
        category: String,
        qualityFilter: CaptureQualityFilter,
        syncPlusLists: Boolean,
        includePublicCatalog: Boolean,
        autoPruneOffline: Boolean,
    ) {
        val currentState = AutoCaptureController.state.value
        val existingChannels = cloudRepo.getSourceChannelsSnapshot(sourceId)
        val existingUrls = existingChannels
            .filter { it.hasStream && it.streamUrl.isNotBlank() }
            .map { it.streamUrl }
            .toMutableSet()

        var addedPlus = 0
        var addedPublic = 0
        var prunedCount = 0
        var checkedTotal = 0
        var sourceChanged = false
        var latestChannels = existingChannels

        // 1) Sync ONLINE channels from saved M3U_Plus lists in Cofre M3U+
        val savedPlusLists = if (syncPlusLists) VaultManager.loadSavedPlaylists(this) else emptyList()
        AutoCaptureController.update { it.copy(plusListCount = savedPlusLists.size, lastError = null) }

        if (syncPlusLists && savedPlusLists.isNotEmpty()) {
            AutoCaptureController.update {
                it.copy(statusText = "Lendo ${savedPlusLists.size} lista(s) Plus salva(s)...")
            }
            updateNotification(
                title = "StreamPulse 24h • $sourceCode",
                text = "Sincronizando listas Plus online...",
            )

            val plusCandidates = mutableListOf<ExtractedVaultItem>()
            for (saved in savedPlusLists.take(5)) {
                val extracted = M3uPlusExtractor.fetchAndExtract(saved.url).getOrNull()?.first.orEmpty()
                // Prioritize fresh channels not yet inside the source, live first
                val fresh = extracted
                    .filter { it.originalUrl.startsWith("http", ignoreCase = true) && it.originalUrl !in existingUrls }
                    .sortedBy { if (it.contentType == VaultContentType.LIVE) 0 else 1 }
                plusCandidates.addAll(fresh)
            }

            val dedupedPlus = plusCandidates.distinctBy { it.originalUrl }
            if (dedupedPlus.isNotEmpty()) {
                val batchSize = 80
                val startOffset = AutoCaptureController.getAndAdvancePlusOffset(this, batchSize, dedupedPlus.size)
                val batch = buildList(minOf(batchSize, dedupedPlus.size)) {
                    for (i in 0 until minOf(batchSize, dedupedPlus.size)) {
                        add(dedupedPlus[(startOffset + i) % dedupedPlus.size])
                    }
                }
                checkedTotal += batch.size
                AutoCaptureController.update {
                    it.copy(statusText = "Testando ${batch.size} canal(is) de lista Plus...")
                }

                val probedMap = M3uPlusExtractor.probeBatch(batch, maxProbe = batchSize) { done, total, _, online ->
                    AutoCaptureController.update {
                        it.copy(statusText = "Lista Plus: $done/$total testados • $online online")
                    }
                }
                val onlinePlus = probedMap.values
                    .filter { it.isOnline == true && !it.isEncrypted }
                    .map { it.toScannedStreamItem() }

                if (onlinePlus.isNotEmpty()) {
                    cloudRepo.addVerifiedChannelsToSourceById(sourceId, onlinePlus)
                        .onSuccess { (added, updated) ->
                            addedPlus = added
                            if (added > 0) {
                                sourceChanged = true
                                latestChannels = updated
                                onlinePlus.forEach { existingUrls.add(it.url) }
                            }
                        }
                        .onFailure { err ->
                            AutoCaptureController.update {
                                it.copy(lastError = err.localizedMessage ?: "Falha ao enviar canais Plus.")
                            }
                        }
                }
            }
        }

        // 2) Scan open public catalogs (if enabled)
        if (includePublicCatalog) {
            val forceRefresh = currentState.cyclesCompleted % 4 == 0 || !scanner.hasCachedCatalog()
            AutoCaptureController.update {
                it.copy(
                    statusText = if (forceRefresh) "Atualizando catálogo aberto..." else "Selecionando canais abertos...",
                )
            }
            if (forceRefresh) {
                scanner.loadTvCatalog(
                    forceRefresh = true,
                    countryCode = country,
                    categoryId = category,
                    accessFilter = CatalogAccessFilter.OPEN_WITH_STREAM,
                    keyword = "",
                    maxResults = 1500,
                    onProgress = {},
                )
            }

            val openCandidates = scanner.getAllAvailableOpenFromCatalog(
                countryCode = country,
                categoryId = category,
                keyword = "",
            ).filter { it.hasPublicStream && it.url.startsWith("http", ignoreCase = true) }

            if (openCandidates.isNotEmpty()) {
                val freshPool = openCandidates.filter { it.url !in existingUrls }
                val pool = freshPool.ifEmpty { openCandidates }
                val batchSize = 40
                val startOffset = AutoCaptureController.getAndAdvanceOffset(this, batchSize, pool.size)
                val batch = buildList(minOf(batchSize, pool.size)) {
                    for (i in 0 until minOf(batchSize, pool.size)) {
                        add(pool[(startOffset + i) % pool.size])
                    }
                }
                checkedTotal += batch.size
                AutoCaptureController.update {
                    it.copy(statusText = "Testando ${batch.size} stream(s) abertos (${qualityFilter.label})...")
                }

                val semaphore = Semaphore(4)
                val verified = coroutineScope {
                    batch.map { item ->
                        async {
                            semaphore.withPermit {
                                runCatching { scanner.probeStream(item) }.getOrNull()
                            }
                        }
                    }.awaitAll()
                        .filterNotNull()
                        .filter { probed -> isAcceptableOpenStream(probed, qualityFilter) }
                }

                if (verified.isNotEmpty()) {
                    cloudRepo.addVerifiedChannelsToSourceById(sourceId, verified)
                        .onSuccess { (added, updated) ->
                            addedPublic = added
                            if (added > 0) {
                                sourceChanged = true
                                latestChannels = updated
                            }
                        }
                        .onFailure { err ->
                            AutoCaptureController.update {
                                it.copy(lastError = err.localizedMessage ?: "Falha ao enviar para a nuvem.")
                            }
                        }
                }
            }
        }

        // 3) Audit existing channels & remove confirmed-offline entries (2-strike rule)
        if (autoPruneOffline && latestChannels.isNotEmpty()) {
            val streamChannels = latestChannels.filter { it.hasStream && it.streamUrl.startsWith("http", ignoreCase = true) }
            if (streamChannels.isNotEmpty()) {
                val auditSize = 30
                val startOffset = AutoCaptureController.getAndAdvanceAuditOffset(this, auditSize, streamChannels.size)
                val auditBatch = buildList(minOf(auditSize, streamChannels.size)) {
                    for (i in 0 until minOf(auditSize, streamChannels.size)) {
                        add(streamChannels[(startOffset + i) % streamChannels.size])
                    }
                }
                checkedTotal += auditBatch.size
                AutoCaptureController.update {
                    it.copy(statusText = "Auditando ${auditBatch.size} canais da fonte (online-only)...")
                }

                val auditItems = auditBatch.map { ch -> ch.toAuditVaultItem() }
                val probedAudit = M3uPlusExtractor.probeBatch(auditItems, maxProbe = auditSize) { _, _, _, _ -> }
                val toRemove = mutableSetOf<String>()

                auditBatch.forEach { ch ->
                    val probed = probedAudit[ch.id]
                    if (probed?.isOnline == true) {
                        offlineStrikeCounts.remove(ch.id)
                    } else if (probed?.isOnline == false) {
                        val strikes = (offlineStrikeCounts[ch.id] ?: 0) + 1
                        if (strikes >= 2) {
                            toRemove.add(ch.id)
                            offlineStrikeCounts.remove(ch.id)
                        } else {
                            offlineStrikeCounts[ch.id] = strikes
                        }
                    }
                }

                if (toRemove.isNotEmpty()) {
                    cloudRepo.removeOfflineChannelsById(sourceId, toRemove)
                        .onSuccess { (removed, updated) ->
                            prunedCount = removed
                            if (removed > 0) {
                                sourceChanged = true
                                latestChannels = updated
                            }
                        }
                }
            }
        }

        // 4) Sync local HTTP .m3u8 server, FileProvider file & external HTTPS URL (GitHub Gist / Cloudflare)
        var lastUri = currentState.lastM3u8Uri
        if (sourceChanged || currentState.cyclesCompleted == 0) {
            val sourceSnap = cloudRepo.getSourceSnapshot(sourceId)
            if (sourceSnap != null && latestChannels.isNotEmpty()) {
                M3u8HttpLinkServer.updatePlaylist(applicationContext, sourceSnap, latestChannels)
                runCatching {
                    ExternalPlaylistPublisher.publishIfConfigured(applicationContext, sourceSnap, latestChannels)
                }
                lastUri = runCatching {
                    M3u8LinkExporter.getOrCreateUri(applicationContext, sourceSnap, latestChannels).toString()
                }.getOrDefault(lastUri)
            }
        }

        val totalAddedThisCycle = addedPlus + addedPublic
        AutoCaptureController.update {
            it.copy(
                cyclesCompleted = it.cyclesCompleted + 1,
                lastCheckedCount = checkedTotal,
                totalAdded = it.totalAdded + totalAddedThisCycle,
                totalPlusAdded = it.totalPlusAdded + addedPlus,
                totalPrunedOffline = it.totalPrunedOffline + prunedCount,
                lastCycleAt = System.currentTimeMillis(),
                lastM3u8Uri = lastUri,
                statusText = "Ciclo #${it.cyclesCompleted + 1}: +$addedPlus Plus • +$addedPublic aberto • -$prunedCount offline ($sourceName)",
            )
        }
    }

    private fun CloudSourceChannel.toAuditVaultItem(): ExtractedVaultItem = ExtractedVaultItem(
        id = id,
        name = name,
        originalUrl = streamUrl,
        category = category,
        contentType = VaultContentType.LIVE,
        format = "STREAM",
        logoUrl = logoUrl,
        tvgId = tvgId,
        country = country,
        quality = quality,
        host = "",
    )

    private fun isAcceptableOpenStream(item: ScannedStreamItem, filter: CaptureQualityFilter): Boolean {
        if (item.isOnline != true) return false
        if (item.isEncrypted) return false
        if (!item.hasPublicStream || !item.url.startsWith("http", ignoreCase = true)) return false
        if (filter == CaptureQualityFilter.ALL_ONLINE) return true
        val height = StreamQualityUtils.extractBestHeight("", item.quality)
        return height >= filter.minHeight
    }

    private fun stopMonitoring(reason: String) {
        loopJob?.cancel()
        loopJob = null
        AutoCaptureController.update {
            it.copy(isRunning = false, statusText = reason)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startInForeground(title: String, text: String) {
        val notification = buildNotification(title, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, AutoCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, "Parar", stopPending)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sincronização 24h StreamPulse",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Sincroniza apenas canais online (listas Plus e catálogo aberto) e atualiza a URL fonte."
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "streampulse_auto_capture"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_STOP = "com.example.action.STOP_AUTO_CAPTURE"

        const val EXTRA_SOURCE_ID = "extra_source_id"
        const val EXTRA_SOURCE_NAME = "extra_source_name"
        const val EXTRA_SOURCE_CODE = "extra_source_code"
        const val EXTRA_COUNTRY = "extra_country"
        const val EXTRA_CATEGORY = "extra_category"
        const val EXTRA_QUALITY = "extra_quality"
        const val EXTRA_INTERVAL_MIN = "extra_interval_min"
        const val EXTRA_SYNC_PLUS = "extra_sync_plus"
        const val EXTRA_INCLUDE_PUBLIC = "extra_include_public"
        const val EXTRA_PRUNE_OFFLINE = "extra_prune_offline"

        fun start(
            context: Context,
            sourceId: String,
            sourceName: String,
            sourceCode: String,
            country: String,
            category: String,
            qualityFilter: CaptureQualityFilter,
            intervalMinutes: Int,
            syncPlusLists: Boolean = true,
            includePublicCatalog: Boolean = true,
            autoPruneOffline: Boolean = true,
        ) {
            val intent = Intent(context, AutoCaptureService::class.java).apply {
                putExtra(EXTRA_SOURCE_ID, sourceId)
                putExtra(EXTRA_SOURCE_NAME, sourceName)
                putExtra(EXTRA_SOURCE_CODE, sourceCode)
                putExtra(EXTRA_COUNTRY, country)
                putExtra(EXTRA_CATEGORY, category)
                putExtra(EXTRA_QUALITY, qualityFilter.name)
                putExtra(EXTRA_INTERVAL_MIN, intervalMinutes)
                putExtra(EXTRA_SYNC_PLUS, syncPlusLists)
                putExtra(EXTRA_INCLUDE_PUBLIC, includePublicCatalog)
                putExtra(EXTRA_PRUNE_OFFLINE, autoPruneOffline)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AutoCaptureService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
                .onFailure { context.stopService(Intent(context, AutoCaptureService::class.java)) }
        }
    }
}
