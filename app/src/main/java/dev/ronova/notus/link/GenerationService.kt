package dev.ronova.notus.link

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Keeps the app process alive (with a quiet notification) while an answer is being fetched from the PC, so
 * the answer still arrives when the screen is off or another app is in front. The work itself runs in MainViewModel.
 */
class GenerationService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra("text") ?: getString(R.string.working_notification)
        val n = Notifier.ongoing(this, text)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Notifier.ONGOING_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(Notifier.ONGOING_ID, n)
            }
        } catch (e: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        fun start(context: Context, text: String) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, GenerationService::class.java).putExtra("text", text))
            } catch (e: Exception) {
                // not allowed right now (app in background): generation still works while the process lives
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, GenerationService::class.java))
            } catch (e: Exception) {
                // already stopped
            }
        }
    }
}
