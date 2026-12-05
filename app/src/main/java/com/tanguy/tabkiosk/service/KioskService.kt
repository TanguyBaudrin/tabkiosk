package com.tanguy.tabkiosk.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.tanguy.tabkiosk.R
import com.tanguy.tabkiosk.boot.Watchdog
import com.tanguy.tabkiosk.core.AppContext
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.KioskRuntime
import com.tanguy.tabkiosk.core.SleepSchedule
import com.tanguy.tabkiosk.core.Speaker
import com.tanguy.tabkiosk.core.State
import com.tanguy.tabkiosk.core.Voice
import com.tanguy.tabkiosk.net.HttpApiServer
import com.tanguy.tabkiosk.net.MqttManager
import fi.iki.elonen.NanoHTTPD

/**
 * Long-running foreground service hosting the local HTTP API and the MQTT client.
 * The WebView itself lives in KioskActivity; commands are routed through
 * CommandRouter/UiHolder.
 */
class KioskService : Service() {

    private lateinit var config: ConfigStore
    private var http: HttpApiServer? = null
    private var mqtt: MqttManager? = null

    /**
     * BUG-017: with the screen off the CPU suspends and Wi-Fi powers down; Paho's keep-alive
     * then stops, the broker publishes the LWT `offline` and HA shows the tablet unavailable
     * (commands and the voice wake word are lost too). A wall display is on mains power: keep
     * the CPU and Wi-Fi awake for as long as the service runs. The screen still turns off.
     */
    private var cpuLock: android.os.PowerManager.WakeLock? = null
    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null

    /** Transport configuration currently applied; see [ensureTransports] (BUG-004). */
    private var appliedFingerprint: String? = null

    /** BUG-007: publish as soon as the screen turns on or off, not only at the heartbeat. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val on = intent?.action == Intent.ACTION_SCREEN_ON
            KioskLog.i("screen", if (on) "allumé" else "éteint")
            if (on) SleepSchedule.onInteraction()
            publish()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val heartbeat = object : Runnable {
        override fun run() {
            publish()
            runCatching { SleepSchedule.evaluate(this@KioskService) }
                .onFailure { KioskLog.e("sleep", it.message ?: "erreur") }
            // v0.4.0: retries a failed start (model download, microphone) every 5 min.
            Voice.sync(this@KioskService)
            handler.postDelayed(this, HEARTBEAT_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppContext.init(this)
        config = ConfigStore(this)
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        KioskLog.i("service", "démarré")
        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
        )
        Watchdog.schedule(this)
        acquireLocks()
        ensureTransports()
        Voice.sync(this)
        handler.post(heartbeat)
    }

    /**
     * Called for every start(): idempotent. Transports are only restarted when their
     * configuration changed or the HTTP server is no longer alive (BUG-004).
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (::config.isInitialized) {
            ensureTransports()
            Voice.sync(this)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        Watchdog.schedule(this)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenReceiver) }
        stopTransports()
        Voice.stop()
        Speaker.shutdown()
        releaseLocks()
        KioskLog.w("service", "arrêté")
        if (instance === this) instance = null
        super.onDestroy()
    }

    @Suppress("WakelockTimeout")
    private fun acquireLocks() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            cpuLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "tabkiosk:service")
                .apply { setReferenceCounted(false); acquire() }
        }.onFailure { KioskLog.e("service", "wake lock CPU refusé : ${it.message}") }
        runCatching {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            @Suppress("DEPRECATION")
            wifiLock = wifi.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tabkiosk:service")
                .apply { setReferenceCounted(false); acquire() }
        }.onFailure { KioskLog.e("service", "verrou Wi-Fi refusé : ${it.message}") }
        KioskLog.i("service", "CPU et Wi-Fi maintenus éveillés (écran éteint compris)")
    }

    private fun releaseLocks() {
        runCatching { if (cpuLock?.isHeld == true) cpuLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        cpuLock = null
        wifiLock = null
    }

    private fun fingerprint(): String = listOf(
        config.httpEnabled, config.httpPort,
        config.mqttEnabled, config.mqttUri, config.mqttUser, config.mqttPass,
        config.baseTopic, config.deviceId,
        config.haDiscovery, config.haPrefix,
        config.mqttCaPem, config.mqttClientCertPem, config.mqttClientKeyPem,
    ).joinToString("\u0000")

    private fun ensureTransports() {
        val wanted = fingerprint()
        val httpDead = config.httpEnabled && http?.isAlive != true
        if (wanted == appliedFingerprint && !httpDead) return
        appliedFingerprint = wanted
        applyConfig()
    }

    private fun applyConfig() {
        stopTransports()
        if (config.httpEnabled) {
            http = HttpApiServer(this, config).also { server ->
                try {
                    server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                    KioskLog.i("http", "écoute sur le port ${config.httpPort}")
                } catch (e: Exception) {
                    http = null
                    KioskLog.e("http", "démarrage impossible : ${e.message}")
                    KioskRuntime.lastError = "http: ${e.message}"
                }
            }
        }
        if (config.mqttEnabled && config.mqttUri.isNotBlank()) {
            mqtt = MqttManager(this, config).also { it.start() }
        }
    }

    private fun stopTransports() {
        http?.stop()
        http = null
        mqtt?.stop() // non-blocking (BUG-010)
        mqtt = null
    }

    fun publish() {
        mqtt?.publishState(State.snapshot(this).toString())
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TabKiosk",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                setShowBadge(false)
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("TabKiosk")
            .setContentText("Kiosque actif")
            .setSmallIcon(R.drawable.ic_stat_kiosk)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "tabkiosk"
        private const val NOTIFICATION_ID = 1
        private const val HEARTBEAT_MS = 30_000L

        @Volatile
        var instance: KioskService? = null
            private set

        fun start(context: Context) {
            val intent = Intent(context, KioskService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // The watchdog will try again.
                KioskLog.w("service", "démarrage refusé : ${e.javaClass.simpleName}")
            }
        }


        /**
         * FEAT-033/034: shortcuts or profiles changed (settings, `setShortcut`, `setProfile`,
         * `deleteProfile`): refresh HA discovery on the live session, no reconnect.
         */
        fun discoveryChanged() {
            instance?.mqtt?.republishDiscovery()
        }

        fun publishNow() {
            instance?.publish()
        }

        /** Non-retained event on `<base>/event`, from any thread. */
        fun event(type: String, payload: org.json.JSONObject) {
            instance?.mqtt?.publishEvent(type, payload)
        }
    }
}
