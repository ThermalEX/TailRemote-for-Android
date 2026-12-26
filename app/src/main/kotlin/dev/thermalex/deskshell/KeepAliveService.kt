package dev.thermalex.deskshell

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/**
 * 切到后台后，系统十几秒内就会冻结普通 app，连接随之断开。这个前台服务只负责让 app 继续运行，
 * 多久后断开由 MainActivity 计时。不申请通知权限，所以通知可能只出现在系统的“正在运行的应用”里。
 */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.keep_alive), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_mono)
            .setContentTitle(getString(R.string.keep_alive))
            .setContentText(getString(R.string.keep_alive_text))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            startForeground(1, notification)
        } catch (e: IllegalStateException) {
            // 系统不允许时放弃保持；回来后会重新连接
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "keep_alive"

        /** 要在界面还可见时调用，进了后台系统就不让启动了。 */
        fun start(context: Context) {
            try {
                context.startService(Intent(context, KeepAliveService::class.java))
            } catch (e: IllegalStateException) {
                // 同上
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, KeepAliveService::class.java))
        }
    }
}
