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
import com.example.data.CloudSourceRepository
import com.example.data.ExternalPlaylistPublisher
import com.example.data.InternetScannerService
import com.example.data.M3u8LinkExporter
import com.example.data.ScannedStreamItem
import com.example.data.StreamQualityUtils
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

class AutoCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    private val scanner = InternetScannerService()
    private lateinit var cloudRepo: CloudSourceRepository

    override fun onCreate() {
        super.onCreate()
        cloudRepo = CloudSourceRepository(applicationContext)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring("Captura 24h pausada pelo usuário.")
            return START_NOT_STICKY
        }

        val config = AutoCaptureController.loadSavedConfig(this)
        val sourceId = intent?.getStringExtra(EXTRA_SOURCE_ID) ?: config.targetSourceId
        val sourceName = intent?.getStringExtra(EXTRA_SOURCE_NAME) ?: config.targetSourceName
        val sourceCode = intent?.getStringExtra(EXTRA_SOURCE_CODE) ?: config.targetSourceCode
        val country = intent?.getStringExtra(EXTRA_COUNTRY) ?: config.country
        val category = intent?.getStringExtra(EXTRA_CATEGORY) ?: config.category
        val intervalMin = intent?.getIntExtra(EXTRA_INTERVAL_MIN, config.intervalMinutes) ?: config.intervalMinutes
        val quality = runCatching {
            CaptureQualityFilter.valueOf(intent?.getStringExtra(EXTRA_QUALITY) ?: config.qualityFilter.name)
        }.getOrDefault(config.qualityFilter)

        if (sourceId.isBlank()) {
            stopMonitoring("Selecione uma fonte na nuvem antes de ativar a captura 24h.")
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
        )

        AutoCaptureController.update {
            it.copy(
                isRunning = true,
                statusText = "Iniciando captura 24h em $sourceCode (${quality.label})...",
                lastError = null,
            )
        }

        startInForeground(
            title = "StreamPulse 24h • $sourceCode",
            text = "Monitorando canais abertos (${quality.label})...",
        )

        startLoop(
            sourceId = sourceId,
            sourceName = sourceName,
            sourceCode = sourceCode,
            country = country,
            category = category,
            qualityFilter = quality,
            intervalMinutes = intervalMin.coerceIn(5, 120),
        )

        return START_STICKY
    }

    override fun onTimeout(startId: Int) {
        // Android 15+ dataSync FGS time limit safety shutdown
        stopMonitoring("Ciclo pausado pelo limite de tempo do Android. Toque em Iniciar para retomar.")
    }

    override fun onDestroy() {
        loopJob?.cancel()
        serviceScope.cancel()
        AutoCaptureController.update {
            if (it.isRunning) it.copy(isRunning = false, statusText = "Monitoramento parado.") else it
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
                    it.copy(statusText = "Próxima varredura em ${intervalMinutes} min • +${current.totalAdded} adicionados")
                }
                updateNotification(
                    title = "StreamPulse 24h • $sourceCode",
                    text = "Ativo • +${current.totalAdded} canais válidos • Próx. em ${intervalMinutes} min",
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
    ) {
        val currentState = AutoCaptureController.state.value
        val forceRefresh = currentState.cyclesCompleted % 4 == 0 || !scanner.hasCachedCatalog()

        AutoCaptureController.update {
            it.copy(
                statusText = if (forceRefresh) "Atualizando catálogo aberto..." else "Selecionando lote de canais abertos...",
                lastError = null,
            )
        }
        updateNotification(
            title = "StreamPulse 24h • $sourceCode",
            text = "Verificando canais abertos (${qualityFilter.label})...",
        )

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

        // Only open/public streams — never closed/pay-TV feeds
        val openCandidates = scanner.getAllAvailableOpenFromCatalog(
            countryCode = country,
            categoryId = category,
            keyword = "",
        ).filter { it.hasPublicStream && it.url.startsWith("http", ignoreCase = true) }

        if (openCandidates.isEmpty()) {
            AutoCaptureController.update {
                it.copy(
                    cyclesCompleted = it.cyclesCompleted + 1,
                    lastCheckedCount = 0,
                    lastCycleAt = System.currentTimeMillis(),
                    statusText = "Nenhum stream aberto encontrado para este filtro.",
                )
            }
            return
        }

        val existingUrls = cloudRepo.getSourceChannelsSnapshot(sourceId)
            .filter { it.hasStream && it.streamUrl.isNotBlank() }
            .map { it.streamUrl }
            .toSet()

        val freshPool = openCandidates.filter { it.url !in existingUrls }
        val pool = freshPool.ifEmpty { openCandidates }
        val batchSize = 40
        val startOffset = AutoCaptureController.getAndAdvanceOffset(this, batchSize, pool.size)
        val batch = buildList(minOf(batchSize, pool.size)) {
            for (i in 0 until minOf(batchSize, pool.size)) {
                add(pool[(startOffset + i) % pool.size])
            }
        }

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

        var addedCount = 0
        var lastUri = currentState.lastM3u8Uri
        if (verified.isNotEmpty()) {
            val result = cloudRepo.addVerifiedChannelsToSourceById(sourceId, verified)
            result.onSuccess { (added, updatedChannels) ->
                addedCount = added
                val sourceSnap = cloudRepo.getSourceSnapshot(sourceId)
                if (sourceSnap != null && updatedChannels.isNotEmpty()) {
                    M3u8HttpLinkServer.updatePlaylist(applicationContext, sourceSnap, updatedChannels)
                    runCatching {
                        ExternalPlaylistPublisher.publishIfConfigured(applicationContext, sourceSnap, updatedChannels)
                    }
                    lastUri = runCatching {
                        M3u8LinkExporter.getOrCreateUri(applicationContext, sourceSnap, updatedChannels).toString()
                    }.getOrDefault(lastUri)
                }
            }.onFailure { err ->
                AutoCaptureController.update {
                    it.copy(lastError = err.localizedMessage ?: "Falha ao enviar para a nuvem.")
                }
            }
        }

        AutoCaptureController.update {
            it.copy(
                cyclesCompleted = it.cyclesCompleted + 1,
                lastCheckedCount = batch.size,
                totalAdded = it.totalAdded + addedCount,
                lastCycleAt = System.currentTimeMillis(),
                lastM3u8Uri = lastUri,
                statusText = "Ciclo #${it.cyclesCompleted + 1}: ${verified.size} válido(s), +$addedCount novo(s) em $sourceName",
            )
        }
    }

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
                "Captura 24h StreamPulse",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Monitora streams públicos abertos em alta qualidade e atualiza sua fonte na nuvem."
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

        fun start(
            context: Context,
            sourceId: String,
            sourceName: String,
            sourceCode: String,
            country: String,
            category: String,
            qualityFilter: CaptureQualityFilter,
            intervalMinutes: Int,
        ) {
            val intent = Intent(context, AutoCaptureService::class.java).apply {
                putExtra(EXTRA_SOURCE_ID, sourceId)
                putExtra(EXTRA_SOURCE_NAME, sourceName)
                putExtra(EXTRA_SOURCE_CODE, sourceCode)
                putExtra(EXTRA_COUNTRY, country)
                putExtra(EXTRA_CATEGORY, category)
                putExtra(EXTRA_QUALITY, qualityFilter.name)
                putExtra(EXTRA_INTERVAL_MIN, intervalMinutes)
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
