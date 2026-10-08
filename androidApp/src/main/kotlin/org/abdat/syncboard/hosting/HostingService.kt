package org.abdat.syncboard.hosting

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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.abdat.syncboard.MainActivity
import org.abdat.syncboard.R
import org.abdat.syncboard.session.application.HostingKeepAlive
import org.abdat.syncboard.session.domain.SessionName

/**
 * Keeps the process of a hosting device alive with the screen off (hosting-keep-alive spec,
 * design D10): a `connectedDevice` foreground service with the participant count and an
 * "End session" action, plus a Wi-Fi lock. It does not own the server; the session does.
 */
class HostingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wifiLock: WifiManager.WifiLock? = null
    private var counting: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_END) {
            HostingState.onEnd?.invoke()
            return START_NOT_STICKY
        }
        val name = HostingState.sessionName
        val participants = HostingState.participants
        if (name == null || participants == null) {
            // Restarted without a session (the process was rebuilt): nothing to keep alive.
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(name, participants.value),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
        )
        acquireWifiLock()
        counting?.cancel()
        counting = scope.launch {
            participants.collect { count ->
                try {
                    NotificationManagerCompat.from(this@HostingService).notify(NOTIFICATION_ID, notification(name, count))
                } catch (_: SecurityException) {
                    // POST_NOTIFICATIONS denied: the service keeps running, the notification stays hidden.
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        wifiLock?.takeIf { it.isHeld }?.release()
        wifiLock = null
        super.onDestroy()
    }

    private fun notification(name: SessionName, participants: Int) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(getString(R.string.hosting_notification_title))
            .setContentText(resources.getQuantityString(R.plurals.hosting_notification_text, participants, name.value, participants))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .addAction(
                0, getString(R.string.hosting_notification_end),
                PendingIntent.getService(
                    this, 1, Intent(this, HostingService::class.java).setAction(ACTION_END), PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.hosting_channel_name), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock() {
        if (wifiLock != null) return
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = wifi.createWifiLock(mode, "syncboard-hosting").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    companion object {
        private const val CHANNEL_ID = "hosting"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_END = "org.abdat.syncboard.hosting.END"
    }
}

/**
 * What the running session hands the service. A service cannot receive lambdas through an
 * intent, so they wait here; cleared in [AndroidHostingKeepAlive.stop]. Holds no Activity.
 */
internal object HostingState {
    @Volatile var sessionName: SessionName? = null
    @Volatile var participants: StateFlow<Int>? = null
    @Volatile var onEnd: (() -> Unit)? = null
}

/** Starts and stops [HostingService]. `start` runs from the user's tap on "Start session", so the app is visible (Android 12+ rule). */
class AndroidHostingKeepAlive(context: Context) : HostingKeepAlive {
    private val appContext = context.applicationContext

    override fun start(sessionName: SessionName, participants: StateFlow<Int>, onEndRequested: () -> Unit) {
        HostingState.sessionName = sessionName
        HostingState.participants = participants
        HostingState.onEnd = onEndRequested
        try {
            androidx.core.content.ContextCompat.startForegroundService(appContext, Intent(appContext, HostingService::class.java))
        } catch (_: IllegalStateException) {
            // Not allowed from the background (ForegroundServiceStartNotAllowedException); hosting still runs while visible.
        } catch (_: SecurityException) {
        }
    }

    override fun stop() {
        HostingState.onEnd = null
        HostingState.participants = null
        HostingState.sessionName = null
        appContext.stopService(Intent(appContext, HostingService::class.java))
    }
}
