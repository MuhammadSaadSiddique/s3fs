package com.s3fs.android.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.s3fs.android.MainActivity
import com.s3fs.android.R
import com.s3fs.android.S3fsApplication
import com.s3fs.android.data.model.TransferStatus
import com.s3fs.android.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TransferForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "s3fs_transfers"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.s3fs.android.action.START_TRANSFER_SERVICE"
        const val ACTION_PAUSE_ALL = "com.s3fs.android.action.PAUSE_ALL"

        fun start(context: Context) {
            val intent = Intent(context, TransferForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TransferForegroundService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var monitorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        acquireWakeLock()
        val initial = buildNotification(
            title = "S3FS Transfer Engine Active",
            text = "Preparing parallel S3 transfers...",
            progressPercent = null
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as S3fsApplication
        if (intent?.action == ACTION_PAUSE_ALL) {
            app.transferEngine.pauseAll()
            stopSelf()
            return START_NOT_STICKY
        }

        if (monitorJob == null) {
            monitorJob = scope.launch {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                app.transferEngine.transfers.collectLatest { list ->
                    val active = list.filter { it.status.isActive }
                    if (active.isEmpty()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collectLatest
                    }
                    val running = active.filter { it.status == TransferStatus.RUNNING }
                    val waiting = active.count { it.status == TransferStatus.WAITING_NETWORK }
                    val totalSpeed = running.sumOf { it.realtimeSpeedBps }
                    val totalBytes = active.sumOf { it.totalBytes }
                    val doneBytes = active.sumOf { it.bytesTransferred }
                    val pct = if (totalBytes > 0L) ((doneBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else null

                    val title = when {
                        waiting == active.size -> "S3FS: Waiting for network (${active.size} queued)"
                        running.size == 1 -> "S3FS: ${running.first().fileName}"
                        else -> "S3FS: ${active.size} active transfers"
                    }
                    val netLabel = active.firstOrNull()?.networkProfile?.label ?: ""
                    val text = if (waiting == active.size) {
                        "Will auto-resume when connectivity returns"
                    } else {
                        "${Formatters.formatSpeed(totalSpeed)} • $netLabel • ${Formatters.formatBytes(doneBytes)} / ${Formatters.formatBytes(totalBytes)}"
                    }
                    nm.notify(NOTIFICATION_ID, buildNotification(title, text, pct))
                }
            }
        }
        return START_STICKY
    }

    private fun buildNotification(title: String, text: String, progressPercent: Int?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TransferForegroundService::class.java).apply { action = ACTION_PAUSE_ALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Pause All", pauseIntent)

        if (progressPercent != null) {
            builder.setProgress(100, progressPercent, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "S3FS::TransferWakeLock").apply {
                setReferenceCounted(false)
                acquire(60 * 60 * 1000L) // max 1h guard
            }
        }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        super.onDestroy()
    }
}
