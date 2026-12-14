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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.BubuSessionCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "BubuForegroundService"
private const val CHANNEL_ID = "bubu_voice_engine_channel"
private const val NOTIFICATION_ID = 4109

class BubuForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.example.bubu.ACTION_START"
        const val ACTION_STOP = "com.example.bubu.ACTION_STOP"
        const val ACTION_WAKE_NOW = "com.example.bubu.ACTION_WAKE_NOW"
        const val ACTION_UPDATE_STATUS = "com.example.bubu.ACTION_UPDATE_STATUS"
        const val ACTION_UPGRADE_PROJECTION = "com.example.bubu.ACTION_UPGRADE_PROJECTION"
        const val EXTRA_STATUS_TEXT = "extra_status_text"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, BubuForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BubuForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun updateStatus(context: Context, statusText: String) {
            if (!_isRunning.value) return
            val intent = Intent(context, BubuForegroundService::class.java).apply {
                action = ACTION_UPDATE_STATUS
                putExtra(EXTRA_STATUS_TEXT, statusText)
            }
            context.startService(intent)
        }

        fun upgradeForMediaProjection(context: Context) {
            val intent = Intent(context, BubuForegroundService::class.java).apply {
                action = ACTION_UPGRADE_PROJECTION
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private var currentStatus = "Silent wake-word standby active"

    override fun onCreate() {
        super.onCreate()
        createSilentNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                _isRunning.value = false
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_WAKE_NOW -> {
                ensureForeground(includeMediaProjection = false)
                BubuSessionCoordinator.getInstance(this).startManualConversationSession()
            }

            ACTION_UPDATE_STATUS -> {
                currentStatus = intent.getStringExtra(EXTRA_STATUS_TEXT) ?: currentStatus
                if (_isRunning.value) {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.notify(NOTIFICATION_ID, buildNotification(currentStatus))
                }
            }

            ACTION_UPGRADE_PROJECTION -> {
                ensureForeground(includeMediaProjection = true)
            }

            else -> {
                _isRunning.value = true
                ensureForeground(includeMediaProjection = false)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
    }

    private fun ensureForeground(includeMediaProjection: Boolean) {
        val notification = buildNotification(currentStatus)
        val fgsTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (includeMediaProjection) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            types
        } else 0

        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsTypes)
            _isRunning.value = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to promote BubuForegroundService to foreground", e)
            _isRunning.value = false
            stopSelf()
        }
    }

    private fun createSilentNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_description)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val wakeIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, BubuForegroundService::class.java).apply { action = ACTION_WAKE_NOW },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, BubuForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("BUBU Voice & Screen Agent")
            .setContentText(statusText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.notification_action_activate), wakeIntent)
            .addAction(0, getString(R.string.notification_action_stop), stopIntent)
            .build()
    }
}
