package com.tanguy.tabkiosk.net

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.tanguy.tabkiosk.core.CommandRouter
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.KioskRuntime
import com.tanguy.tabkiosk.core.State
import com.tanguy.tabkiosk.service.KioskService
import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Paho async client. [start] and [stop] never block the caller (BUG-010): connection setup
 * and teardown run on a single shared lifecycle thread, so a stop followed by a start of a
 * new manager is always executed in order (old session closed before the new one connects).
 */
class MqttManager(
    context: Context,
    private val config: ConfigStore,
) {

    private val ctx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val base = config.baseTopic
    private val deviceId = config.deviceId
    private val haDiscovery = config.haDiscovery
    private val haPrefix = config.haPrefix

    @Volatile
    private var client: MqttAsyncClient? = null

    @Volatile
    private var connected = false

    @Volatile
    private var stopped = false

    fun start() {
        val uri = config.mqttUri.trim()
        if (uri.isBlank()) return
        val user = config.mqttUser
        val pass = config.mqttPass
        val ca = config.mqttCaPem
        val cert = config.mqttClientCertPem
        val key = config.mqttClientKeyPem
        lifecycle.execute { connect(uri, user, pass, ca, cert, key) }
    }

    private fun connect(uri: String, user: String, pass: String, ca: String, cert: String, key: String) {
        if (stopped) return
        try {
            val mqtt = MqttAsyncClient(uri, "tabkiosk-$deviceId", MemoryPersistence())
            mqtt.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    if (stopped) return
                    connected = true
                    KioskLog.i("mqtt", if (reconnect) "reconnecté" else "connecté")
                    runCatching { mqtt.subscribe("$base/cmd", 1) }
                    publishDiscovery(mqtt)
                    publishState(State.snapshot(ctx).toString())
                }

                override fun connectionLost(cause: Throwable?) {
                    connected = false
                    if (stopped) return
                    val reason = cause?.message ?: "connection lost"
                    KioskLog.w("mqtt", "connexion perdue : $reason")
                    KioskRuntime.lastError = "mqtt: $reason"
                }

                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    if (stopped) return
                    val payload = String(message?.payload ?: return, Charsets.UTF_8)
                    mainHandler.post { handleCommand(payload) }
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
            })

            val options = MqttConnectOptions().apply {
                isAutomaticReconnect = true
                isCleanSession = true
                keepAliveInterval = 30
                connectionTimeout = 10
                if (user.isNotBlank()) userName = user
                if (pass.isNotBlank()) password = pass.toCharArray()
                if (uri.startsWith("ssl://")) {
                    // FEAT-018: private CA and/or client certificate.
                    MqttTls.socketFactory(ca, cert, key)?.let {
                        socketFactory = it
                        KioskLog.i("mqtt", "TLS personnalisé (CA${if (cert.isNotBlank()) " + certificat client" else ""})")
                    }
                } else if (ca.isNotBlank() || cert.isNotBlank()) {
                    KioskLog.w("mqtt", "CA/certificat ignorés : l'URI n'est pas ssl://")
                }
                setWill(
                    "$base/state",
                    JSONObject().put("state", "offline").put("deviceId", deviceId)
                        .toString().toByteArray(),
                    1,
                    true,
                )
            }

            client = mqtt
            mqtt.connect(options, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) = Unit
                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    val reason = exception?.message ?: "connect failed"
                    KioskLog.w("mqtt", "connexion refusée : $reason")
                    KioskRuntime.lastError = "mqtt: $reason"
                }
            })
        } catch (e: Exception) {
            KioskLog.e("mqtt", "démarrage impossible : ${e.message}")
            KioskRuntime.lastError = "mqtt: ${e.message}"
        }
    }

    /** FEAT-016: publish (or remove, if disabled after a previous publication) the HA entities. */
    private fun publishDiscovery(mqtt: MqttAsyncClient) {
        val config = ConfigStore(ctx)
        if (!haDiscovery && !config.haPublished) return
        val discovery = HaDiscovery(haPrefix, base, deviceId, config.shortcuts, config.profiles)
        var sent = 0
        for ((topic, payload) in discovery.configs(remove = !haDiscovery)) {
            val ok = runCatching {
                mqtt.publish(topic, MqttMessage(payload.toByteArray()).apply {
                    qos = 1
                    isRetained = true
                })
            }.isSuccess
            if (ok) sent++
        }
        config.haPublished = haDiscovery
        KioskLog.i("mqtt", if (haDiscovery) "découverte HA publiée ($sent entités)" else "découverte HA retirée")
    }

    /** Main thread. A broken payload produces an `error` event, never a disconnection. */
    private fun handleCommand(payload: String) {
        if (stopped) return
        val json = try {
            JSONObject(payload)
        } catch (e: JSONException) {
            KioskLog.w("mqtt", "payload invalide")
            publishEvent("error", JSONObject().put("ok", false).put("error", "invalid json"))
            return
        }
        val outcome = CommandRouter.execute(ctx, json)
        publishEvent(if (outcome.body.optBoolean("ok")) "ack" else "error", outcome.body)
        KioskService.publishNow()
    }

    fun publishState(payload: String) {
        if (!connected) return
        val mqtt = client ?: return
        runCatching {
            mqtt.publish("$base/state", MqttMessage(payload.toByteArray()).apply {
                qos = 1
                isRetained = true
            })
        }
    }

    fun publishEvent(type: String, payload: JSONObject) {
        if (!connected) return
        val mqtt = client ?: return
        val body = JSONObject(payload.toString())
            .put("event", type)
            .put("ts", System.currentTimeMillis() / 1000)
        runCatching {
            mqtt.publish("$base/event", MqttMessage(body.toString().toByteArray()).apply {
                qos = 1
                isRetained = false
            })
        }
    }

    /** FEAT-033: republishes the HA entities (shortcut buttons) on the live session. Non-blocking. */
    fun republishDiscovery() {
        if (!haDiscovery || stopped) return
        lifecycle.execute {
            val mqtt = client
            if (connected && !stopped && mqtt != null) publishDiscovery(mqtt)
        }
    }

    /** Non-blocking: the graceful disconnect runs on the lifecycle thread. */
    fun stop() {
        stopped = true
        connected = false
        lifecycle.execute {
            val mqtt = client
            client = null
            if (mqtt != null) {
                runCatching {
                    if (mqtt.isConnected) {
                        // A graceful disconnect does not fire the LWT: publish it ourselves.
                        val offline = JSONObject().put("state", "offline").put("deviceId", deviceId)
                        mqtt.publish(
                            "$base/state",
                            MqttMessage(offline.toString().toByteArray()).apply {
                                qos = 1
                                isRetained = true
                            },
                        ).waitForCompletion(1000)
                        mqtt.disconnect(0)?.waitForCompletion(1000)
                    }
                }
                runCatching { mqtt.close() }
                KioskLog.i("mqtt", "arrêté")
            }
        }
    }

    companion object {
        private val lifecycle = Executors.newSingleThreadExecutor { r ->
            Thread(r, "tabkiosk-mqtt-lifecycle").apply { isDaemon = true }
        }
    }
}
