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

class M3u8LinkService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopLinkServer()
            return START_NOT_STICKY
        }

        val portResult = M3u8HttpLinkServer.startServer()
        val port = portResult.getOrDefault(M3u8HttpLinkServer.state.value.port)
        val lanIp = M3u8HttpLinkServer.state.value.lanIp
        val subtitle = if (lanIp.isNotBlank()) {
            "Ativo em http://$lanIp:$port • pronto para players externos"
        } else {
            "Ativo em http://127.0.0.1:$port • pronto neste aparelho"
        }

        startInForeground("Link M3U8 Ativo • StreamPulse", subtitle)
        return START_STICKY
    }

    override fun onTimeout(startId: Int) {
        stopLinkServer()
    }

    override fun onDestroy() {
        M3u8HttpLinkServer.stopServer(clearPlaylists = false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopLinkServer() {
        M3u8HttpLinkServer.stopServer(clearPlaylists = false)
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

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, M3u8LinkService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            11,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, "Parar", stopPending)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Link M3U8 StreamPulse",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Mantém o link HTTP .m3u8 ativo para players externos (VLC, IPTV Smarters, TiviMate, Kodi)."
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "streampulse_m3u8_link"
        private const val NOTIFICATION_ID = 4202
        private const val ACTION_STOP = "com.example.action.STOP_M3U8_LINK"

        fun start(context: Context) {
            val intent = Intent(context, M3u8LinkService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, M3u8LinkService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
                .onFailure {
                    M3u8HttpLinkServer.stopServer(clearPlaylists = false)
                    context.stopService(Intent(context, M3u8LinkService::class.java))
                }
        }
    }
}
