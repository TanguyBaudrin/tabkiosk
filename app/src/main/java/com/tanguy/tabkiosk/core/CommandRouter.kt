package com.tanguy.tabkiosk.core

import android.content.Context
import android.content.Intent
import com.tanguy.tabkiosk.service.KioskService
import com.tanguy.tabkiosk.ui.KioskActivity
import org.json.JSONObject

/**
 * Maps a JSON command (from MQTT, HTTP or the JS bridge) to an action on the kiosk.
 * Every entry point funnels through here so all transports behave identically.
 * Must be called on the main thread.
 *
 * [execute] also returns the HTTP status that matches the outcome: `200` on success,
 * `400` when validation fails (no side effect), `500` on an unexpected exception.
 */
object CommandRouter {

    data class Outcome(val status: Int, val body: JSONObject)

    /** Validation failure: answered with 400 in HTTP and an `error` event in MQTT. */
    class InvalidCommand(message: String) : Exception(message)

    fun dispatch(context: Context, json: JSONObject): JSONObject = execute(context, json).body

    fun execute(context: Context, json: JSONObject): Outcome {
        val command = json.optString("cmd").trim()
        return try {
            if (command.isEmpty()) throw InvalidCommand("missing cmd")
            val body = run(context, command, json)
            KioskLog.i("cmd", command)
            Outcome(200, body)
        } catch (e: InvalidCommand) {
            KioskLog.w("cmd", "${command.ifEmpty { "?" }} refusée : ${e.message}")
            Outcome(400, error(e.message))
        } catch (e: Exception) {
            val message = e.message ?: e.javaClass.simpleName
            KioskLog.e("cmd", "${command.ifEmpty { "?" }} en échec : $message")
            KioskRuntime.lastError = "cmd $command: $message"
            Outcome(500, error(message))
        }
    }

    private fun run(context: Context, command: String, json: JSONObject): JSONObject {
        val config = ConfigStore(context)
        return when (command) {
            "ping" -> ok().put("state", State.snapshot(context))
            "showUrl" -> {
                showUrl(context, json.optString("url"))
                ok()
            }
            "showPage" -> {
                val page = LocalPages.normalize(json.optString("page", "status"))
                    ?: throw InvalidCommand(
                        "unknown page (allowed: ${LocalPages.PAGES.sorted().joinToString(", ")})",
                    )
                // FEAT-011: native parameters (`title`, `msg` for alert, `reason` for offline).
                val params = LocalPages.PARAMS[page].orEmpty()
                    .filter { json.has(it) }
                    .associateWith { json.optString(it) }
                val ui = UiHolder.ui
                if (ui != null) ui.showLocal(page, params) else startKiosk(context, LocalPages.url(page, params))
                ok()
            }
            "home" -> {
                if (config.startUrl.isBlank()) {
                    val ui = UiHolder.ui
                    if (ui != null) ui.showLocal("status") else startKiosk(context, LocalPages.url("status"))
                } else {
                    showUrl(context, config.startUrl)
                }
                ok()
            }
            "reload" -> { UiHolder.ui?.reload(); ok() }
            "back" -> { UiHolder.ui?.goBack(); ok() }
            "forward" -> { UiHolder.ui?.goForward(); ok() }
            "screenOn", "wake" -> { ScreenControl.on(context); ok() }
            "screenOff", "sleep" -> { ScreenControl.off(context); ok() }
            "brightness" -> {
                val value = json.optInt("value", 180).coerceIn(1, 255)
                config.brightness = value
                KioskRuntime.brightness = value
                UiHolder.ui?.applyBrightness(value)
                ok()
            }
            "js" -> {
                if (!config.allowJs) throw InvalidCommand("js injection disabled in settings")
                UiHolder.ui?.evaluateJs(json.optString("code"))
                ok()
            }
            "shortcut" -> {
                // FEAT-031: same path as a tap on the left bar.
                val index = json.optInt("index", 0)
                if (index !in 1..Shortcuts.COUNT) throw InvalidCommand("index must be 1-${Shortcuts.COUNT}")
                val url = config.shortcutUrl(index)
                if (url.isBlank()) throw InvalidCommand("shortcut $index not set")
                showUrl(context, url)
                ok().put("index", index).put("url", url)
            }
            "setShortcut" -> {
                // FEAT-033: partial update; an absent key keeps its value, an empty url clears the slot.
                val index = json.optInt("index", 0)
                if (index !in 1..Shortcuts.COUNT) throw InvalidCommand("index must be 1-${Shortcuts.COUNT}")
                if (!json.has("url") && !json.has("label")) throw InvalidCommand("missing url or label")
                val url = if (json.has("url")) json.optString("url").trim() else config.shortcutUrl(index)
                val label = if (json.has("label")) json.optString("label").trim() else config.shortcutLabel(index)
                Shortcuts.validate(url, label, config.urlWhitelist)?.let { throw InvalidCommand(it) }
                config.setShortcut(index, url, label)
                UiHolder.ui?.refreshShortcuts()
                KioskService.discoveryChanged()
                ok().put("index", index).put("url", url).put("label", label)
            }
            "profile" -> {
                // FEAT-034: no PIN here, the API token / broker ACL is the authorisation.
                val profiles = config.profiles
                val index = when {
                    json.has("name") -> Profiles.indexOf(json.optString("name"), profiles)
                        ?: throw InvalidCommand("unknown profile")
                    json.has("index") -> json.optInt("index", -1)
                    else -> throw InvalidCommand("missing index or name")
                }
                val profile = profiles.firstOrNull { it.index == index }
                    ?: throw InvalidCommand("profile $index not set")
                val restarting = ProfileManager.switchTo(context, profile.index)
                ok().put("index", profile.index).put("name", profile.name).put("restarting", restarting)
            }
            "setProfile" -> {
                // FEAT-034: partial update; never echoes the PIN.
                val index = json.optInt("index", 0)
                if (index !in 1..Profiles.COUNT) throw InvalidCommand("index must be 1-${Profiles.COUNT}")
                if (!json.has("name") && !json.has("pin") && !json.has("clearPin")) {
                    throw InvalidCommand("missing name, pin or clearPin")
                }
                val name = if (json.has("name")) json.optString("name").trim() else config.profileName(index)
                if (name.isEmpty()) throw InvalidCommand("missing name (use deleteProfile)")
                val pin = if (json.has("pin")) json.optString("pin").trim() else null
                val clearPin = json.optBoolean("clearPin", false)
                ProfileManager.validate(config, index, name, pin)?.let { throw InvalidCommand(it) }
                ProfileManager.save(context, index, name, pin, clearPin)
                ok().put("index", index).put("name", name).put("pin", config.profilePinHash(index).isNotEmpty())
            }
            "deleteProfile" -> {
                val index = json.optInt("index", 0)
                if (index !in 1..Profiles.COUNT) throw InvalidCommand("index must be 1-${Profiles.COUNT}")
                if (config.profileName(index).isBlank()) throw InvalidCommand("profile $index not set")
                val restarting = ProfileManager.save(context, index, "", null, true)
                ok().put("index", index).put("restarting", restarting)
            }
            "speak" -> {
                val text = json.optString("text")
                if (text.isBlank()) throw InvalidCommand("missing text")
                Speaker.speak(context, text)
                ok()
            }
            "beep" -> { Speaker.beep(); ok() }
            "volume" -> {
                // FEAT-013
                if (!json.has("value")) throw InvalidCommand("missing value")
                val value = json.optInt("value", -1)
                if (value !in 0..100) throw InvalidCommand("value must be 0-100")
                val stream = Volume.stream(json.optString("stream"))
                ok().put("volume", Volume.set(context, stream, value))
            }
            "mute", "unmute" -> {
                val stream = Volume.stream(json.optString("stream"))
                Volume.setMuted(context, stream, command == "mute")
                ok().put("muted", Volume.isMuted(context, stream))
            }
            "reboot" -> {
                // FEAT-004: answer first, reboot 1 s later so HTTP/MQTT can deliver the reply.
                if (!com.tanguy.tabkiosk.admin.KioskDeviceAdmin.isDeviceOwner(context)) {
                    throw IllegalStateException("device owner required")
                }
                KioskLog.w("admin", "redémarrage demandé")
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    runCatching { com.tanguy.tabkiosk.admin.KioskDeviceAdmin.reboot(context) }
                        .onFailure { KioskLog.e("admin", "redémarrage refusé : ${it.message}") }
                }, 1000)
                ok()
            }
            "update" -> {
                // FEAT-015
                val url = json.optString("url")
                if (url.isBlank()) throw InvalidCommand("missing url")
                Updater.start(context, url, json.optString("sha256").ifBlank { null })
                ok().put("status", "downloading")
            }
            "voice" -> {
                // FEAT-029: on/off from HA or HTTP; off closes the microphone at once.
                if (!json.has("enabled")) throw InvalidCommand("missing enabled")
                val raw = json.get("enabled")
                val enabled = raw as? Boolean
                    ?: when (raw.toString().lowercase()) {
                        "true", "1", "on" -> true
                        "false", "0", "off" -> false
                        else -> throw InvalidCommand("enabled must be a boolean")
                    }
                config.voiceEnabled = enabled
                Voice.sync(context)
                KioskService.publishNow()
                ok().put("voice", Voice.snapshot(context))
            }
            "timer" -> timer(context, json)
            "openSettings" -> { UiHolder.ui?.openSettings(); ok() }
            "exitKiosk" -> {
                val pin = json.optString("pin")
                if (pin.isEmpty()) throw InvalidCommand("missing pin")
                if (pin != config.pin) {
                    KioskLog.w("kiosk", "sortie de kiosque refusée : PIN incorrect")
                    throw InvalidCommand("wrong pin")
                }
                val ui = UiHolder.ui ?: throw IllegalStateException("ui not available")
                ui.exitKiosk() // idempotent: false if lock task was not active
                ok().put("lockTask", Sys.isLockTaskActive(context))
            }
            "enterKiosk" -> {
                if (!config.kioskLock) throw InvalidCommand("kiosk_lock is disabled in settings")
                val ui = UiHolder.ui ?: throw IllegalStateException("ui not available")
                if (!ui.enterKiosk()) throw IllegalStateException("lock task not started (device owner?)")
                ok()
            }
            "restart" -> {
                val intent = Intent(context, KioskActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                context.startActivity(intent)
                ok()
            }
            else -> throw InvalidCommand("unknown command: $command")
        }
    }

    /**
     * FEAT-037: `action` = `start` (`seconds`, `label`?), `pause`, `resume`, `stop` (`id`?).
     * Without `id`, every timer concerned (see [TimerBook]).
     */
    private fun timer(context: Context, json: JSONObject): JSONObject {
        val action = json.optString("action").trim()
        val id = if (json.has("id")) {
            json.optInt("id", 0).takeIf { it > 0 } ?: throw InvalidCommand("id must be a positive integer")
        } else {
            null
        }
        val body = ok()
        try {
            when (action) {
                "start" -> {
                    if (!json.has("seconds")) throw InvalidCommand("missing seconds")
                    val seconds = json.optInt("seconds", 0)
                    val label = if (json.has("label")) json.optString("label") else null
                    body.put("id", Timers.start(context, seconds, label).id)
                }
                "pause" -> Timers.pause(context, id)
                "resume" -> Timers.resume(context, id)
                "stop" -> Timers.stop(context, id)
                "" -> throw InvalidCommand("missing action")
                else -> throw InvalidCommand("action must be start, pause, resume or stop")
            }
        } catch (e: TimerBook.Refused) {
            throw InvalidCommand(e.message ?: "refused")
        }
        return body.put("timers", Timers.snapshot())
    }

    /**
     * Validates then shows [url]. Throws [InvalidCommand] for a missing or refused URL
     * and lets an activity start failure propagate (500), never crashing the caller.
     */
    fun showUrl(context: Context, url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) throw InvalidCommand("missing url")
        if (!UrlPolicy.schemeAllowed(trimmed)) throw InvalidCommand("url scheme not allowed")
        if (!isAllowed(trimmed)) throw InvalidCommand("url not in whitelist")
        val ui = UiHolder.ui
        if (ui != null) {
            ui.showUrl(trimmed)
        } else {
            startKiosk(context, trimmed)
        }
        KioskRuntime.currentUrl = trimmed
        KioskService.publishNow()
    }

    /** Scheme + configurable whitelist (FEAT-014). See [UrlPolicy]. */
    fun isAllowed(url: String): Boolean = UrlPolicy.isAllowed(url)

    private fun startKiosk(context: Context, url: String) {
        val intent = Intent(context, KioskActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(KioskActivity.EXTRA_URL, url)
        }
        context.startActivity(intent)
    }

    private fun ok(): JSONObject = JSONObject().put("ok", true)

    private fun error(message: String?): JSONObject =
        JSONObject().put("ok", false).put("error", message ?: "error")
}
