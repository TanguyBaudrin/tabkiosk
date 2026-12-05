package com.tanguy.tabkiosk.core

import android.content.Context
import org.json.JSONObject
import java.util.UUID

/**
 * Single source of truth for the persisted configuration.
 * All values live in a private SharedPreferences file named "kiosk".
 */
class ConfigStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ensureDefaults() {
        // v0.4.0: the unused pre-0.4 default wake word gives way to « hey jarvis ».
        if (prefs.getString(KEY_WAKE_WORD, null) == "ok tablette") prefs.edit().remove(KEY_WAKE_WORD).apply()
        if (RETIRED_KEYS.any { prefs.contains(it) }) {
            val editor = prefs.edit()
            RETIRED_KEYS.forEach { editor.remove(it) }
            editor.apply()
        }
        if (!prefs.contains(KEY_TOKEN)) {
            prefs.edit()
                .putString(KEY_TOKEN, randomToken())
                .putString(KEY_PIN, "1234")
                .apply()
        } else if (prefs.getString(KEY_TOKEN, "").isNullOrBlank()) {
            // BUG-001: an empty token must never stay configured.
            prefs.edit().putString(KEY_TOKEN, randomToken()).apply()
        }
    }

    /** Always a valid MQTT topic level: regenerated if missing, empty or invalid (BUG-014). */
    var deviceId: String
        get() = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { isValidDeviceId(it) }
            ?: randomDeviceId().also {
                prefs.edit().putString(KEY_DEVICE_ID, it).apply()
            }
        set(value) {
            val trimmed = value.trim()
            require(isValidDeviceId(trimmed)) { "invalid device id" }
            prefs.edit().putString(KEY_DEVICE_ID, trimmed).apply()
        }

    var startUrl: String
        get() = prefs.getString(KEY_START_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_START_URL, value.trim()).apply()

    var httpEnabled: Boolean
        get() = prefs.getBoolean(KEY_HTTP_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_HTTP_ENABLED, value).apply()

    /** Out-of-range stored values fall back to the default (BUG-008). */
    var httpPort: Int
        get() = prefs.getInt(KEY_HTTP_PORT, DEFAULT_HTTP_PORT).takeIf { isValidPort(it) }
            ?: DEFAULT_HTTP_PORT
        set(value) {
            require(isValidPort(value)) { "invalid port" }
            prefs.edit().putInt(KEY_HTTP_PORT, value).apply()
        }

    var httpToken: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TOKEN, value.trim()).apply()

    var mqttEnabled: Boolean
        get() = prefs.getBoolean(KEY_MQTT_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_MQTT_ENABLED, value).apply()

    var mqttUri: String
        get() = prefs.getString(KEY_MQTT_URI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MQTT_URI, value.trim()).apply()

    var mqttUser: String
        get() = prefs.getString(KEY_MQTT_USER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MQTT_USER, value.trim()).apply()

    var mqttPass: String
        get() = prefs.getString(KEY_MQTT_PASS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MQTT_PASS, value).apply()

    /** Empty means "derive from deviceId". */
    var mqttBase: String
        get() = prefs.getString(KEY_MQTT_BASE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MQTT_BASE, value.trim()).apply()

    val baseTopic: String
        get() = mqttBase.takeIf { it.isNotBlank() && isValidBaseTopic(it) } ?: "tabkiosk/$deviceId"

    var launchOnBoot: Boolean
        get() = prefs.getBoolean(KEY_LAUNCH_ON_BOOT, true)
        set(value) = prefs.edit().putBoolean(KEY_LAUNCH_ON_BOOT, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_AWAKE, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_AWAKE, value).apply()

    var kioskLock: Boolean
        get() = prefs.getBoolean(KEY_KIOSK_LOCK, false)
        set(value) = prefs.edit().putBoolean(KEY_KIOSK_LOCK, value).apply()

    var allowJs: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_JS, false)
        set(value) = prefs.edit().putBoolean(KEY_ALLOW_JS, value).apply()

    var brightness: Int
        get() = prefs.getInt(KEY_BRIGHTNESS, 200).coerceIn(1, 255)
        set(value) = prefs.edit().putInt(KEY_BRIGHTNESS, value.coerceIn(1, 255)).apply()

    // ------------------------------------------------------------- FEAT-031

    /** URL of shortcut [index] (1..[Shortcuts.COUNT]), empty = button hidden. */
    fun shortcutUrl(index: Int): String = prefs.getString(shortcutUrlKey(index), "") ?: ""

    /** Optional label shown under the icon, empty = icon only. */
    fun shortcutLabel(index: Int): String = prefs.getString(shortcutLabelKey(index), "") ?: ""

    fun setShortcut(index: Int, url: String, label: String) {
        prefs.edit()
            .putString(shortcutUrlKey(index), url.trim())
            .putString(shortcutLabelKey(index), label.trim())
            .apply()
    }

    /** Configured slots only, in order. */
    val shortcuts: List<Shortcut>
        get() = (1..Shortcuts.COUNT).mapNotNull { i ->
            shortcutUrl(i).takeIf { it.isNotBlank() }?.let { Shortcut(i, it, shortcutLabel(i)) }
        }

    // ------------------------------------------------------------- FEAT-034

    /** Name of user profile [index] (1..[Profiles.COUNT]), empty = slot unused. */
    fun profileName(index: Int): String =
        if (index == 0) Profiles.DEFAULT_NAME else prefs.getString(profileNameKey(index), "") ?: ""

    /** Stored PIN hash of profile [index] (`salt:sha256`), empty = no PIN. */
    fun profilePinHash(index: Int): String =
        if (index == 0) "" else prefs.getString(profilePinKey(index), "") ?: ""

    fun setProfile(index: Int, name: String, pinHash: String) {
        require(index in 1..Profiles.COUNT) { "invalid profile index" }
        prefs.edit()
            .putString(profileNameKey(index), name.trim())
            .putString(profilePinKey(index), if (name.isBlank()) "" else pinHash)
            .commit()
    }

    /** "Commun" (index 0) followed by the configured slots, in order. */
    val profiles: List<Profile>
        get() = listOf(Profile(0, Profiles.DEFAULT_NAME, false)) + (1..Profiles.COUNT).mapNotNull { i ->
            profileName(i).takeIf { it.isNotBlank() }?.let { Profile(i, it, profilePinHash(i).isNotEmpty()) }
        }

    /** Active profile; falls back to 0 if the slot is no longer configured. Not exported. */
    var activeProfile: Int
        get() {
            val i = prefs.getInt(KEY_ACTIVE_PROFILE, 0)
            return if (i in 1..Profiles.COUNT && profileName(i).isNotBlank()) i else 0
        }
        set(value) {
            // commit(): the process is killed right after a switch.
            prefs.edit().putInt(KEY_ACTIVE_PROFILE, value.coerceIn(0, Profiles.COUNT)).commit()
        }

    var pin: String
        get() = prefs.getString(KEY_PIN, "1234") ?: "1234"
        set(value) = prefs.edit().putString(KEY_PIN, value.trim()).apply()

    // ------------------------------------------------------------- v0.3.0

    /** FEAT-014: one host pattern per line (`example.com`, `*.example.com`, `host:8123`). Empty = all. */
    var urlWhitelist: List<String>
        get() = (prefs.getString(KEY_URL_WHITELIST, "") ?: "")
            .lineSequence().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toList()
        set(value) = prefs.edit()
            .putString(KEY_URL_WHITELIST, value.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"))
            .apply()

    /** FEAT-005 */
    var blockUninstall: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_UNINSTALL, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_UNINSTALL, value).apply()

    /** FEAT-007: `HH:MM`, empty = no schedule. The range may cross midnight. */
    var sleepStart: String
        get() = prefs.getString(KEY_SLEEP_START, "") ?: ""
        set(value) {
            require(isValidTime(value.trim())) { "invalid time" }
            prefs.edit().putString(KEY_SLEEP_START, value.trim()).apply()
        }

    var sleepEnd: String
        get() = prefs.getString(KEY_SLEEP_END, "") ?: ""
        set(value) {
            require(isValidTime(value.trim())) { "invalid time" }
            prefs.edit().putString(KEY_SLEEP_END, value.trim()).apply()
        }

    /** FEAT-007: minutes without touch before the screen sleeps, 0 = off. */
    var idleSleepMin: Int
        get() = prefs.getInt(KEY_IDLE_SLEEP, 0).coerceIn(0, MAX_IDLE_MIN)
        set(value) = prefs.edit().putInt(KEY_IDLE_SLEEP, value.coerceIn(0, MAX_IDLE_MIN)).apply()

    /** FEAT-016 */
    var haDiscovery: Boolean
        get() = prefs.getBoolean(KEY_HA_DISCOVERY, false)
        set(value) = prefs.edit().putBoolean(KEY_HA_DISCOVERY, value).apply()

    var haPrefix: String
        get() = (prefs.getString(KEY_HA_PREFIX, DEFAULT_HA_PREFIX) ?: DEFAULT_HA_PREFIX)
            .takeIf { it.isNotBlank() && isValidBaseTopic(it) } ?: DEFAULT_HA_PREFIX
        set(value) {
            val trimmed = value.trim().ifEmpty { DEFAULT_HA_PREFIX }
            require(isValidBaseTopic(trimmed)) { "invalid prefix" }
            prefs.edit().putString(KEY_HA_PREFIX, trimmed).apply()
        }

    /** FEAT-018: PEM. CA alone = private broker; cert + key = client authentication. */
    var mqttCaPem: String
        get() = prefs.getString(KEY_MQTT_CA, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MQTT_CA, value.trim()).apply()

    var mqttClientCertPem: String
        get() = prefs.getString(KEY_MQTT_CLIENT_CERT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MQTT_CLIENT_CERT, value.trim()).apply()

    var mqttClientKeyPem: String
        get() = prefs.getString(KEY_MQTT_CLIENT_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MQTT_CLIENT_KEY, value.trim()).apply()

    /** FEAT-017: authenticated requests per minute and per IP, 0 = no limit. */
    var httpRateLimit: Int
        get() = prefs.getInt(KEY_HTTP_RATE_LIMIT, DEFAULT_RATE_LIMIT).coerceIn(0, 10_000)
        set(value) = prefs.edit().putInt(KEY_HTTP_RATE_LIMIT, value.coerceIn(0, 10_000)).apply()

    /** Internal, not exported: discovery configs were published and must be removed if disabled. */
    var haPublished: Boolean
        get() = prefs.getBoolean(KEY_HA_PUBLISHED, false)
        set(value) = prefs.edit().putBoolean(KEY_HA_PUBLISHED, value).apply()

    // ------------------------------------------------------- FEAT-003 export

    /**
     * Every setting as JSON, keyed by its preference key. Secrets (`http_token`,
     * `mqtt_pass`, `pin`, `mqtt_client_key`, `profile_N_pin`) are only included when [includeSecrets].
     */
    fun exportJson(includeSecrets: Boolean, withDefaults: Boolean = false): JSONObject {
        val out = JSONObject().put("_schema", EXPORT_SCHEMA)
        // FEAT-036: the admin page shows every setting, including the ones never changed.
        if (withDefaults) {
            for ((key, value) in DEFAULTS) {
                if (!includeSecrets && key in SECRETS) continue
                out.put(key, value)
            }
        }
        for ((key, value) in prefs.all) {
            if (key !in EXPORTABLE) continue
            if (!includeSecrets && key in SECRETS) continue
            out.put(key, value)
        }
        return out
    }

    /**
     * Validates every known key first, then writes them all at once: an invalid file
     * changes nothing. Unknown keys are reported and ignored. Returns the applied keys.
     */
    fun importJson(json: JSONObject): List<String> {
        val edits = LinkedHashMap<String, Any>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.startsWith("_")) continue
            // FEAT-032: keys of the removed playlist, still present in older exports.
            if (key in RETIRED_KEYS) continue
            val type = EXPORTABLE[key] ?: throw IllegalArgumentException("unknown key: $key")
            val raw = json.get(key)
            val value: Any = when (type) {
                Boolean::class -> raw as? Boolean ?: throw IllegalArgumentException("$key: boolean expected")
                Int::class -> (raw as? Number)?.toInt() ?: throw IllegalArgumentException("$key: integer expected")
                else -> raw as? String ?: throw IllegalArgumentException("$key: string expected")
            }
            val valid = when (key) {
                KEY_DEVICE_ID -> isValidDeviceId(value as String)
                KEY_HTTP_PORT -> isValidPort(value as Int)
                KEY_TOKEN, KEY_PIN -> (value as String).isNotBlank()
                KEY_MQTT_BASE -> isValidBaseTopic(value as String)
                KEY_HA_PREFIX -> (value as String).isNotBlank() && isValidBaseTopic(value)
                KEY_SLEEP_START, KEY_SLEEP_END -> isValidTime(value as String)
                KEY_BRIGHTNESS -> (value as Int) in 1..255
                in SHORTCUT_URL_KEYS -> (value as String).isBlank() || UrlPolicy.schemeAllowed(value.trim())
                in SHORTCUT_LABEL_KEYS -> (value as String).trim().length <= MAX_SHORTCUT_LABEL
                in PROFILE_NAME_KEYS -> (value as String).trim().let {
                    it.length <= Profiles.MAX_NAME && !it.equals(Profiles.DEFAULT_NAME, ignoreCase = true)
                }
                in PROFILE_PIN_KEYS -> Profiles.isValidPinHash((value as String).trim())
                KEY_WAKE_WORD -> VoiceGrammar.validateWake(value as String) == null
                KEY_VOICE_GRAMMAR -> VoiceGrammar.parse(value as String).errors.isEmpty()
                KEY_VOICE_CONFIDENCE -> (value as Int) in 0..100
                KEY_VOICE_MODEL_URL -> (value as String).isBlank() || VoiceModel.isValidUrl(value)
                KEY_VOICE_MODEL_SHA -> (value as String).isBlank() || VoiceModel.isValidSha256(value)
                else -> true
            }
            if (!valid) throw IllegalArgumentException("$key: invalid value")
            edits[key] = value
        }
        val editor = prefs.edit()
        for ((key, value) in edits) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                else -> editor.putString(key, (value as String).trim())
            }
        }
        editor.apply()
        return edits.keys.toList()
    }

    var voiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_ENABLED, value).apply()

    /** v0.4.0: normalised (lower case, single spaces). */
    var wakeWord: String
        get() = VoiceGrammar.normalize(prefs.getString(KEY_WAKE_WORD, null) ?: VoiceGrammar.DEFAULT_WAKE)
            .ifEmpty { VoiceGrammar.DEFAULT_WAKE }
        set(value) = prefs.edit().putString(KEY_WAKE_WORD, VoiceGrammar.normalize(value)).apply()

    /** FEAT-029: closed grammar, see [VoiceGrammar]. */
    var voiceGrammar: String
        get() = prefs.getString(KEY_VOICE_GRAMMAR, null) ?: VoiceGrammar.DEFAULT_GRAMMAR
        set(value) = prefs.edit().putString(KEY_VOICE_GRAMMAR, value.trim()).apply()

    /** FEAT-029: lowest word confidence accepted, in %. */
    var voiceConfidence: Int
        get() = prefs.getInt(KEY_VOICE_CONFIDENCE, DEFAULT_VOICE_CONFIDENCE).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_VOICE_CONFIDENCE, value.coerceIn(0, 100)).apply()

    /** FEAT-030: spoken answer after a phrase. */
    var voiceReply: Boolean
        get() = prefs.getBoolean(KEY_VOICE_REPLY, false)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_REPLY, value).apply()

    /** FEAT-037: built-in timer phrases added to the grammar ([TimerGrammar]). */
    var voiceTimers: Boolean
        get() = prefs.getBoolean(KEY_VOICE_TIMERS, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_TIMERS, value).apply()

    var voiceModelUrl: String
        get() = (prefs.getString(KEY_VOICE_MODEL_URL, null) ?: VoiceModel.DEFAULT_URL).ifBlank { VoiceModel.DEFAULT_URL }
        set(value) = prefs.edit().putString(KEY_VOICE_MODEL_URL, value.trim()).apply()

    var voiceModelSha256: String
        get() = (prefs.getString(KEY_VOICE_MODEL_SHA, null) ?: VoiceModel.DEFAULT_SHA256).trim().lowercase()
            .ifBlank { VoiceModel.DEFAULT_SHA256 }
        set(value) = prefs.edit().putString(KEY_VOICE_MODEL_SHA, value.trim().lowercase()).apply()

    companion object {
        private const val PREFS = "kiosk"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_START_URL = "start_url"
        private const val KEY_HTTP_ENABLED = "http_enabled"
        private const val KEY_HTTP_PORT = "http_port"
        private const val KEY_TOKEN = "http_token"
        private const val KEY_MQTT_ENABLED = "mqtt_enabled"
        private const val KEY_MQTT_URI = "mqtt_uri"
        private const val KEY_MQTT_USER = "mqtt_user"
        private const val KEY_MQTT_PASS = "mqtt_pass"
        private const val KEY_MQTT_BASE = "mqtt_base"
        private const val KEY_LAUNCH_ON_BOOT = "launch_on_boot"
        private const val KEY_KEEP_AWAKE = "keep_awake"
        private const val KEY_KIOSK_LOCK = "kiosk_lock"
        private const val KEY_ALLOW_JS = "allow_js"
        private const val KEY_BRIGHTNESS = "brightness"
        private const val KEY_PIN = "pin"
        private const val KEY_VOICE_ENABLED = "voice_enabled"
        private const val KEY_WAKE_WORD = "wake_word"
        private const val KEY_URL_WHITELIST = "url_whitelist"
        private const val KEY_BLOCK_UNINSTALL = "block_uninstall"
        private const val KEY_SLEEP_START = "sleep_start"
        private const val KEY_SLEEP_END = "sleep_end"
        private const val KEY_IDLE_SLEEP = "idle_sleep_min"
        private const val KEY_HA_DISCOVERY = "ha_discovery"
        private const val KEY_HA_PREFIX = "ha_prefix"
        private const val KEY_MQTT_CA = "mqtt_ca"
        private const val KEY_MQTT_CLIENT_CERT = "mqtt_client_cert"
        private const val KEY_MQTT_CLIENT_KEY = "mqtt_client_key"
        private const val KEY_HTTP_RATE_LIMIT = "http_rate_limit"
        private const val KEY_HA_PUBLISHED = "ha_published"
        private const val KEY_ACTIVE_PROFILE = "active_profile"
        private const val KEY_VOICE_GRAMMAR = "voice_grammar"
        private const val KEY_VOICE_CONFIDENCE = "voice_confidence"
        private const val KEY_VOICE_REPLY = "voice_reply"
        private const val KEY_VOICE_TIMERS = "voice_timers"
        private const val KEY_VOICE_MODEL_URL = "voice_model_url"
        private const val KEY_VOICE_MODEL_SHA = "voice_model_sha256"
        const val DEFAULT_VOICE_CONFIDENCE = 70

        const val EXPORT_SCHEMA = 1
        const val DEFAULT_HA_PREFIX = "homeassistant"
        const val DEFAULT_RATE_LIMIT = 60
        const val MAX_IDLE_MIN = 24 * 60

        /** Exportable keys and their types (FEAT-003). */
        private val EXPORTABLE: Map<String, kotlin.reflect.KClass<*>> = mapOf(
            KEY_DEVICE_ID to String::class, KEY_START_URL to String::class,
            KEY_HTTP_ENABLED to Boolean::class, KEY_HTTP_PORT to Int::class, KEY_TOKEN to String::class,
            KEY_MQTT_ENABLED to Boolean::class, KEY_MQTT_URI to String::class,
            KEY_MQTT_USER to String::class, KEY_MQTT_PASS to String::class, KEY_MQTT_BASE to String::class,
            KEY_LAUNCH_ON_BOOT to Boolean::class, KEY_KEEP_AWAKE to Boolean::class,
            KEY_KIOSK_LOCK to Boolean::class, KEY_ALLOW_JS to Boolean::class,
            KEY_BRIGHTNESS to Int::class,
            KEY_PIN to String::class, KEY_VOICE_ENABLED to Boolean::class, KEY_WAKE_WORD to String::class,
            KEY_URL_WHITELIST to String::class, KEY_BLOCK_UNINSTALL to Boolean::class,
            KEY_SLEEP_START to String::class, KEY_SLEEP_END to String::class, KEY_IDLE_SLEEP to Int::class,
            KEY_HA_DISCOVERY to Boolean::class,
            KEY_HA_PREFIX to String::class, KEY_MQTT_CA to String::class,
            KEY_MQTT_CLIENT_CERT to String::class, KEY_MQTT_CLIENT_KEY to String::class,
            KEY_HTTP_RATE_LIMIT to Int::class,
            KEY_VOICE_GRAMMAR to String::class, KEY_VOICE_CONFIDENCE to Int::class,
            KEY_VOICE_REPLY to Boolean::class, KEY_VOICE_MODEL_URL to String::class,
            KEY_VOICE_MODEL_SHA to String::class, KEY_VOICE_TIMERS to Boolean::class,
        ) + (1..Shortcuts.COUNT).flatMap {
            listOf(shortcutUrlKey(it) to String::class, shortcutLabelKey(it) to String::class)
        } + (1..Profiles.COUNT).flatMap {
            listOf(profileNameKey(it) to String::class, profilePinKey(it) to String::class)
        }

        /**
         * FEAT-036: value used by the getters when a key was never written. Keys generated at
         * first start (`device_id`, `http_token`) are always stored, hence absent here.
         */
        private val DEFAULTS: Map<String, Any> = mapOf(
            KEY_START_URL to "", KEY_HTTP_ENABLED to true, KEY_HTTP_PORT to DEFAULT_HTTP_PORT,
            KEY_MQTT_ENABLED to false, KEY_MQTT_URI to "", KEY_MQTT_USER to "", KEY_MQTT_PASS to "",
            KEY_MQTT_BASE to "", KEY_LAUNCH_ON_BOOT to true, KEY_KEEP_AWAKE to true,
            KEY_KIOSK_LOCK to false, KEY_ALLOW_JS to false, KEY_BRIGHTNESS to 200, KEY_PIN to "1234",
            KEY_VOICE_ENABLED to false, KEY_WAKE_WORD to VoiceGrammar.DEFAULT_WAKE,
            KEY_URL_WHITELIST to "", KEY_BLOCK_UNINSTALL to false, KEY_SLEEP_START to "",
            KEY_SLEEP_END to "", KEY_IDLE_SLEEP to 0, KEY_HA_DISCOVERY to false,
            KEY_HA_PREFIX to DEFAULT_HA_PREFIX, KEY_MQTT_CA to "", KEY_MQTT_CLIENT_CERT to "",
            KEY_MQTT_CLIENT_KEY to "", KEY_HTTP_RATE_LIMIT to DEFAULT_RATE_LIMIT,
            KEY_VOICE_GRAMMAR to VoiceGrammar.DEFAULT_GRAMMAR, KEY_VOICE_CONFIDENCE to DEFAULT_VOICE_CONFIDENCE,
            KEY_VOICE_REPLY to false, KEY_VOICE_MODEL_URL to VoiceModel.DEFAULT_URL,
            KEY_VOICE_MODEL_SHA to VoiceModel.DEFAULT_SHA256, KEY_VOICE_TIMERS to true,
        ) + (1..Shortcuts.COUNT).flatMap { listOf(shortcutUrlKey(it) to "", shortcutLabelKey(it) to "") } +
            (1..Profiles.COUNT).flatMap { listOf(profileNameKey(it) to "", profilePinKey(it) to "") }

        /** FEAT-032: settings of the removed playlist. Purged at start-up, ignored on import. */
        private val RETIRED_KEYS = setOf("playlist", "playlist_dwell", "playlist_autostart")

        const val MAX_SHORTCUT_LABEL = Shortcuts.MAX_LABEL

        fun shortcutUrlKey(index: Int): String = "shortcut_${index}_url"
        fun shortcutLabelKey(index: Int): String = "shortcut_${index}_label"

        private val SHORTCUT_URL_KEYS = (1..Shortcuts.COUNT).map { shortcutUrlKey(it) }.toSet()
        private val SHORTCUT_LABEL_KEYS = (1..Shortcuts.COUNT).map { shortcutLabelKey(it) }.toSet()

        fun profileNameKey(index: Int): String = "profile_${index}_name"
        fun profilePinKey(index: Int): String = "profile_${index}_pin"

        private val PROFILE_NAME_KEYS = (1..Profiles.COUNT).map { profileNameKey(it) }.toSet()
        private val PROFILE_PIN_KEYS = (1..Profiles.COUNT).map { profilePinKey(it) }.toSet()

        /** FEAT-034: profile PIN hashes are secrets too. */
        private val SECRETS = setOf(KEY_TOKEN, KEY_MQTT_PASS, KEY_PIN, KEY_MQTT_CLIENT_KEY) + PROFILE_PIN_KEYS

        private val TIME_RE = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

        /** Empty (disabled) or `HH:MM` 24 h. */
        fun isValidTime(value: String): Boolean = value.isEmpty() || TIME_RE.matches(value)

        /** `HH:MM` ⇒ minutes since midnight, or null. */
        fun minutesOf(value: String): Int? =
            if (value.isNotEmpty() && TIME_RE.matches(value)) {
                value.substring(0, 2).toInt() * 60 + value.substring(3, 5).toInt()
            } else {
                null
            }

        const val DEFAULT_HTTP_PORT = 8080
        const val MIN_HTTP_PORT = 1024
        const val MAX_HTTP_PORT = 65535

        private val DEVICE_ID_RE = Regex("^[A-Za-z0-9._-]{1,32}$")

        fun randomToken(): String =
            UUID.randomUUID().toString().replace("-", "").take(16)

        fun randomDeviceId(): String = "tab-" + UUID.randomUUID().toString().take(6)

        fun isValidPort(port: Int): Boolean = port in MIN_HTTP_PORT..MAX_HTTP_PORT

        /** Letters, digits, `.`, `-` and `_`, 1 to 32 characters: safe as a topic level and client ID. */
        fun isValidDeviceId(id: String): Boolean = DEVICE_ID_RE.matches(id)

        /** Empty (derived) or a publishable topic: no wildcard, no empty level, no leading/trailing `/`. */
        fun isValidBaseTopic(topic: String): Boolean {
            if (topic.isEmpty()) return true
            if (topic.length > 128 || topic.contains('+') || topic.contains('#')) return false
            return topic.split('/').none { it.isEmpty() }
        }
    }
}
