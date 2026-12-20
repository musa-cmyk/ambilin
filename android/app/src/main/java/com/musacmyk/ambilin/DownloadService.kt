package com.musacmyk.ambilin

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
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Keeps downloads running in the background and shows their progress in the notification shade. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null
    private val notified = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_ALL) {
            DownloadQueue.cancelAll()
        }
        ensureChannels(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, PROGRESS_ID, progressNotification(DownloadQueue.tasks.value), type)
        DownloadQueue.init(this)
        if (watcher == null) watcher = scope.launch { watch() }
        return START_NOT_STICKY
    }

    private suspend fun watch() {
        // Tasks that were already finished before the service started don't get a notification.
        DownloadQueue.tasks.value.filter { !it.active }.forEach { notified += it.id }
        DownloadQueue.tasks.collectLatest { tasks ->
            val nm = NotificationManagerCompat.from(this)
            for (t in tasks) {
                if (t.active || t.id in notified) continue
                notified += t.id
                if (t.status == TaskStatus.DONE || t.status == TaskStatus.FAILED) {
                    runCatching { nm.notify(t.id.hashCode(), finishedNotification(t)) }
                }
            }
            if (tasks.none { it.active }) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                runCatching { nm.notify(PROGRESS_ID, progressNotification(tasks)) }
            }
        }
    }

    // Android 15 caps dataSync services at 6 h a day; stop cleanly if it ever comes to that.
    override fun onTimeout(startId: Int, fgsType: Int) {
        DownloadQueue.cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun progressNotification(tasks: List<DownloadTask>) = run {
        val active = tasks.filter { it.active }
        val current = active.firstOrNull { it.status == TaskStatus.RUNNING }
        val waiting = active.count { it.status == TaskStatus.QUEUED }
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = current?.title?.ifBlank { null } ?: "Menyiapkan unduhan"
        val text = buildString {
            append(current?.stage ?: "Menunggu giliran")
            current?.progress?.let { append(" ${it.toInt()}%") }
            if (waiting > 0) append(" · $waiting lagi di antrean")
        }
        NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openApp())
            .setProgress(100, current?.progress?.toInt() ?: 0, current?.progress == null)
            .addAction(0, "Batalkan semua", cancel)
            .build()
    }

    private fun finishedNotification(t: DownloadTask) = run {
        val ok = t.status == TaskStatus.DONE
        val r = t.result
        val tap = if (ok && r != null) {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(r.uri, r.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            PendingIntent.getActivity(this, t.id.hashCode(), view, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        } else openApp()
        NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(if (ok) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (ok) "Selesai: ${t.title}" else "Gagal: ${t.title}")
            .setContentText(if (ok) "${r?.name} · ketuk untuk membuka" else (t.error ?: "Unduhan gagal"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (ok) "${r?.name}\nTersimpan di Download/Ambilin" else (t.error ?: "Unduhan gagal")))
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
    }

    companion object {
        private const val PROGRESS_ID = 1001
        private const val CHANNEL_PROGRESS = "unduhan_berjalan"
        private const val CHANNEL_DONE = "unduhan_selesai"
        private const val ACTION_CANCEL_ALL = "com.musacmyk.ambilin.CANCEL_ALL"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, "Unduhan berjalan", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_DONE, "Unduhan selesai", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }
}
