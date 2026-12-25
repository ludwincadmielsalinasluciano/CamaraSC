package com.camarasc.phone.app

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
import com.camarasc.phone.R
import com.camarasc.phone.adapters.AwakeLocks
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Mantiene la cámara transmitiendo aunque se apague la pantalla o se abra otra app. */
class CameraService : Service() {
    private lateinit var locks: AwakeLocks
    private val scope = MainScope()
    private val controller get() = (application as CamaraApplication).controller

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locks = AwakeLocks(this)
        scope.launch {
            controller.state.first { it.stopped }
            stopSelf()
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            controller.stop()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uses = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(NOTIFICATION_ID, notification(), uses)
        } else {
            startForeground(NOTIFICATION_ID, notification())
        }
        locks.acquire()
        controller.start()
        return START_NOT_STICKY
    }

    /** Quitar la app de "recientes" es una forma clara de decir "ya terminé". */
    override fun onTaskRemoved(rootIntent: Intent?) = controller.stop()

    override fun onDestroy() {
        scope.cancel()
        locks.release()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val channel = NotificationChannel(CHANNEL, "Cámara en uso", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val screen = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(this, 0, screen, PendingIntent.FLAG_IMMUTABLE)
        val stopRequest = Intent(this, CameraService::class.java).setAction(ACTION_STOP)
        val stop = PendingIntent.getService(this, 1, stopRequest, PendingIntent.FLAG_IMMUTABLE)
        return Notification
            .Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_camera)
            .setContentTitle("CamaraSC está usando la cámara")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Detener", stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "camara"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.camarasc.DETENER"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, CameraService::class.java))
        }
    }
}
