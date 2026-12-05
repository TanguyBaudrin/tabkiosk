package com.tanguy.tabkiosk.core

import android.content.Context
import android.os.Process
import android.os.SystemClock
import com.tanguy.tabkiosk.BuildConfig
import org.json.JSONArray
import org.json.JSONObject

object State {

    fun snapshot(context: Context): JSONObject {
        val config = ConfigStore(context)
        val battery = Sys.battery(context)
        val ip = Sys.ipAddress()
        return JSONObject().apply {
            put("state", "online")
            put("deviceId", config.deviceId)
            put("url", KioskRuntime.currentUrl ?: "")
            put("screen", if (ScreenControl.isInteractive(context)) "on" else "off")
            put("brightness", KioskRuntime.brightness)
            // FEAT-031: configured shortcut buttons (FEAT-032 removed `playlist`).
            put("shortcuts", JSONArray().apply {
                for (s in config.shortcuts) {
                    put(JSONObject().put("index", s.index).put("label", s.label).put("url", s.url))
                }
            })
            // FEAT-034: active profile and the list (never the PIN hash).
            val profiles = config.profiles
            val active = config.activeProfile
            put("profile", JSONObject().put("index", active)
                .put("name", profiles.firstOrNull { it.index == active }?.name ?: Profiles.DEFAULT_NAME))
            put("profiles", JSONArray().apply {
                for (p in profiles) put(JSONObject().put("index", p.index).put("name", p.name).put("pin", p.hasPin))
            })
            put("kioskLock", Sys.isLockTaskActive(context))
            put("volume", runCatching { Volume.get(context) }.getOrDefault(-1))
            put("muted", runCatching { Volume.isMuted(context) }.getOrDefault(false))
            put("update", KioskRuntime.updateStatus)
            put("voice", Voice.snapshot(context))
            // FEAT-037
            put("timers", Timers.snapshot())
            put("battery", battery.level)
            put("charging", battery.charging)
            put("ip", ip)
            put("httpPort", config.httpPort)
            put("httpEnabled", config.httpEnabled)
            put("http", if (config.httpEnabled && ip.isNotBlank()) "http://$ip:${config.httpPort}" else "")
            put("mqtt", config.mqttEnabled && config.mqttUri.isNotBlank())
            put("mqttTopic", config.baseTopic)
            put("webview", Sys.webViewVersion())
            put("version", BuildConfig.VERSION_NAME)
            put("lastError", KioskRuntime.lastError ?: "")
            // BUG-006: `uptime` is the device uptime, `appUptime` the app process uptime.
            val now = SystemClock.elapsedRealtime()
            put("uptime", now / 1000)
            put("appUptime", (now - Process.getStartElapsedRealtime()).coerceAtLeast(0) / 1000)
        }
    }
}
