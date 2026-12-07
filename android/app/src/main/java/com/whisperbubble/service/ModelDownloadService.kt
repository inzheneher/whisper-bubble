package com.whisperbubble.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.whisperbubble.MainActivity
import com.whisperbubble.R
import com.whisperbubble.WhisperBubbleApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ModelDownloadService : Service() {

    companion object {
        const val ACTION_DOWNLOAD = "com.whisperbubble.ACTION_DOWNLOAD_MODEL"
        const val ACTION_CANCEL = "com.whisperbubble.ACTION_CANCEL_DOWNLOAD"
        const val EXTRA_MODEL_ID = "model_id"
        private const val CHANNEL_ID = "whisper_bubble_downloads"
        private const val NOTIFICATION_ID = 1002

        fun startDownload(context: Context, modelId: String) {
            val intent = Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_DOWNLOAD
                putExtra(EXTRA_MODEL_ID, modelId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancelDownload(context: Context) {
            val intent = Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var progressJob: Job? = null

    private val app: WhisperBubbleApp
        get() = application as WhisperBubbleApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                app.modelDownloader.cancelDownload()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DOWNLOAD -> {
                val modelId = intent.getStringExtra(EXTRA_MODEL_ID)
                val model = modelId?.let { app.modelCatalog.findById(it) }
                if (model == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForeground(NOTIFICATION_ID, buildNotification(model.name, 0))
                observeProgress(model.name)

                app.modelDownloader.startDownload(model) {
                    if (app.modelCatalog.isDownloaded(model)) {
                        app.settingsRepository.update { it.copy(selectedModelId = model.id) }
                    }
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun observeProgress(modelName: String) {
        progressJob?.cancel()
        val nm = getSystemService(NotificationManager::class.java)
        progressJob = serviceScope.launch {
            var lastPct = -1
            app.modelDownloader.activeDownload.collect { progress ->
                if (progress == null) {
                    stopSelf()
                } else if (progress.error != null) {
                    stopSelf()
                } else {
                    val pct = (progress.fraction * 100).toInt()
                    if (pct != lastPct) {
                        lastPct = pct
                        nm.notify(NOTIFICATION_ID, buildNotification(modelName, pct))
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        progressJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_download_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(modelName: String, percent: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getService(
            this, 2,
            Intent(this, ModelDownloadService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_download_title, modelName))
            .setContentText("$percent%")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, percent, percent == 0)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.btn_cancel), cancelIntent)
            .setOngoing(true)
            .build()
    }
}
