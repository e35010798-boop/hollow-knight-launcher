package dev.silksong.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Keeps the :launcher process alive while a Steam sign-in is waiting on the
 * user. Android may otherwise reclaim a backgrounded app while the user
 * switches to the Steam app for a Guard code, killing the in-flight
 * JavaSteam session and dropping the value they were about to type.
 *
 * The login Activity lives in the ":launcher" process, so this service is
 * declared there as well: a foreground service in the default process would
 * not protect the process doing the sign-in. It is a foreground service only
 * for the duration of an active attempt and posts a low-importance ongoing
 * notification, as Android requires.
 */
class LoginKeepAliveService : Service() {

    companion object {
        private const val CHANNEL_ID = "steam_login_keepalive"
        private const val NOTIFICATION_ID = 0x5101

        fun start(context: Context) {
            val intent = Intent(context, LoginKeepAliveService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LoginKeepAliveService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.login_keepalive_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )

        val openLogin = PendingIntent.getActivity(
            this,
            0,
            Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(getString(R.string.login_keepalive_title))
            .setContentText(getString(R.string.login_keepalive_text))
            .setContentIntent(openLogin)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY
}
