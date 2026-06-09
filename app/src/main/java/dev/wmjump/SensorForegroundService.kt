package dev.wmjump

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import java.util.concurrent.Executors

class SensorForegroundService : Service() {
    private val binder = LocalBinder()
    private val sessionDispatcher = Executors.newSingleThreadExecutor {
        Thread(it, "wmjump-session")
    }.asCoroutineDispatcher()
    private val serviceScope = CoroutineScope(SupervisorJob() + sessionDispatcher)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var foregroundShown = false
    private var startedForSession = false

    lateinit var controller: SensorSessionController
        private set

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        controller = SensorSessionController(
            context = this,
            scope = serviceScope,
            onForegroundModeChanged = ::updateForegroundMode,
        )
    }

    override fun onBind(intent: Intent?): IBinder {
        controller.currentForegroundMode()?.let(::updateForegroundMode)
        return binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startedForSession = true
        val mode = controller.currentForegroundMode()
        return if (mode == null) {
            updateForegroundMode(null)
            START_NOT_STICKY
        } else {
            showForeground(mode)
            START_STICKY
        }
    }

    override fun onDestroy() {
        controller.close()
        serviceScope.cancel()
        sessionDispatcher.close()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (controller.currentForegroundMode() == null) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun updateForegroundMode(mode: String?) {
        mainHandler.post {
            if (mode == null) {
                if (foregroundShown) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    foregroundShown = false
                }
                if (startedForSession) {
                    startedForSession = false
                    stopSelf()
                }
            } else {
                if (!startedForSession) {
                    startedForSession = true
                    ContextCompat.startForegroundService(
                        this,
                        Intent(this, SensorForegroundService::class.java).setAction(ACTION_SESSION),
                    )
                }
                showForeground(mode)
            }
        }
    }

    private fun showForeground(mode: String) {
        ensureNotificationChannel()
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("WM Jump работает в фоне")
            .setContentText(mode)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            },
        )
        foregroundShown = true
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Запись прыжков",
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    inner class LocalBinder : Binder() {
        val service: SensorForegroundService
            get() = this@SensorForegroundService
    }

    companion object {
        private const val CHANNEL_ID = "sensor_recording"
        private const val NOTIFICATION_ID = 101
        private const val ACTION_SESSION = "dev.wmjump.SENSOR_SESSION"
    }
}
