package com.emmy.spendingtracker.pc

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.emmy.spendingtracker.MainActivity
import com.emmy.spendingtracker.R
import com.emmy.spendingtracker.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Keeps [LanServer] running while "Share with PC" is on, and retries Google Sheet sends. */
class PcShareService : Service() {

    companion object {
        private const val TAG = "PcShareService"
        private const val CHANNEL = "pc_share"
        private const val NOTIFICATION_ID = 7001
        private const val ACTION_STOP = "stop"
        private const val SHEET_RETRY_MS = 2 * 60_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, PcShareService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PcShareService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: LanServer? = null
    private var sheetLoop: Job? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs(this).pcShare = false
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            )
        } catch (e: Exception) {
            // e.g. restarted by the system while the app is in the background
            Log.w(TAG, "Couldn't start in the foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (server == null) {
            try {
                server = LanServer(applicationContext).also { it.start() }
            } catch (e: Exception) {
                Log.e(TAG, "Couldn't start the PC server", e)
                stopSelf()
                return START_NOT_STICKY
            }
            acquireLocks()
            sheetLoop = scope.launch {
                while (isActive) {
                    SheetSync.syncPending(applicationContext)
                    delay(SHEET_RETRY_MS)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        sheetLoop?.cancel()
        scope.cancel()
        runCatching { wifiLock?.release() }
        runCatching { multicastLock?.release() }
        super.onDestroy()
    }

    private fun acquireLocks() {
        val wifi = applicationContext.getSystemService(WifiManager::class.java) ?: return
        // Keeps Wi-Fi responsive with the screen off, and lets the PC's discovery broadcasts through.
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = runCatching { wifi.createWifiLock(mode, "SpendingTracker:pc").apply { setReferenceCounted(false); acquire() } }.getOrNull()
        multicastLock = runCatching { wifi.createMulticastLock("SpendingTracker:discovery").apply { setReferenceCounted(false); acquire() } }.getOrNull()
    }

    private fun notification(): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Share with PC", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PcShareService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val address = LanServer.localAddresses().firstOrNull()?.let { "$it • " } ?: ""
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Sharing records with your PC")
            .setContentText("${address}PIN ${Prefs(this).pcPin}")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
    }
}
