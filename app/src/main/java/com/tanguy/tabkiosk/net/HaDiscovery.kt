package com.tanguy.tabkiosk.net

import android.os.Build
import com.tanguy.tabkiosk.BuildConfig
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.Profile
import com.tanguy.tabkiosk.core.Shortcut
import com.tanguy.tabkiosk.core.Shortcuts
import org.json.JSONArray
import org.json.JSONObject

/**
 * FEAT-016: Home Assistant MQTT discovery.
 *
 * One retained config per entity on `<prefix>/<component>/tabkiosk_<id>/<object>/config`.
 * Every entity reads the retained `<base>/state` and sends commands to `<base>/cmd`, so it goes
 * through CommandRouter like any other command. Availability comes from `state` (LWT `offline`).
 */
class HaDiscovery(
    private val prefix: String,
    private val base: String,
    private val deviceId: String,
    private val shortcuts: List<Shortcut> = emptyList(),
    private val profiles: List<Profile> = emptyList(),
) {

    private companion object {
        /** FEAT-032: entities of removed features, still retained on brokers. */
        val RETIRED = listOf("switch" to "playlist")
    }

    private val node = "tabkiosk_" + deviceId.replace(Regex("[^A-Za-z0-9_-]"), "_")

    /**
     * (topic, payload) pairs; an empty payload removes the entity. Retired entities and
     * unconfigured shortcut slots are always sent empty, so HA drops them (FEAT-031/032).
     */
    fun configs(remove: Boolean = false): List<Pair<String, String>> {
        val active = entities().map { (component, objectId, config) ->
            topic(component, objectId) to if (remove) "" else config.toString()
        }
        val used = shortcuts.map { it.index }.toSet()
        val cleared = RETIRED.map { (component, objectId) -> topic(component, objectId) to "" } +
            (1..Shortcuts.COUNT).filter { it !in used }.map { topic("button", "shortcut_$it") to "" } +
            (if (profiles.size < 2) listOf(topic("select", "profile") to "") else emptyList())
        return active + cleared
    }

    private fun topic(component: String, objectId: String) = "$prefix/$component/$node/$objectId/config"

    private fun entities(): List<Triple<String, String, JSONObject>> = listOf(
        Triple("sensor", "battery", entity("battery", "Batterie")
            .put("device_class", "battery").put("unit_of_measurement", "%")
            .put("state_class", "measurement").put("entity_category", "diagnostic")
            .put("value_template", "{{ value_json.battery }}")),
        Triple("binary_sensor", "charging", entity("charging", "En charge")
            .put("device_class", "battery_charging").put("entity_category", "diagnostic")
            .put("value_template", "{{ 'ON' if value_json.charging else 'OFF' }}")),
        Triple("switch", "screen", entity("screen", "Écran")
            .put("icon", "mdi:tablet")
            .put("value_template", "{{ value_json.screen }}")
            .put("state_on", "on").put("state_off", "off")
            .put("command_topic", "$base/cmd")
            .put("payload_on", """{"cmd":"screenOn"}""")
            .put("payload_off", """{"cmd":"screenOff"}""")),
        Triple("number", "brightness", entity("brightness", "Luminosité")
            .put("icon", "mdi:brightness-6").put("min", 1).put("max", 255).put("step", 1)
            .put("value_template", "{{ value_json.brightness }}")
            .put("command_topic", "$base/cmd")
            .put("command_template", """{"cmd":"brightness","value":{{ value | int }}}""")),
        Triple("number", "volume", entity("volume", "Volume")
            .put("icon", "mdi:volume-high").put("min", 0).put("max", 100).put("step", 1)
            .put("unit_of_measurement", "%")
            .put("value_template", "{{ value_json.volume }}")
            .put("command_topic", "$base/cmd")
            .put("command_template", """{"cmd":"volume","value":{{ value | int }}}""")),
        Triple("text", "url", entity("url", "URL affichée")
            .put("icon", "mdi:web").put("max", 255)
            .put("value_template", "{{ value_json.url[:255] }}")
            .put("command_topic", "$base/cmd")
            .put("command_template", """{"cmd":"showUrl","url":{{ value | tojson }}}""")),
        Triple("button", "reload", command("reload", "Recharger", "mdi:refresh", """{"cmd":"reload"}""")),
        Triple("button", "home", command("home", "Accueil", "mdi:home", """{"cmd":"home"}""")),
        // v0.4.0: microphone on/off (privacy) and last phrase understood.
        Triple("switch", "voice", entity("voice", "Écoute vocale")
            .put("icon", "mdi:microphone")
            .put("value_template", "{{ 'ON' if value_json.voice is defined and value_json.voice.enabled else 'OFF' }}")
            .put("state_on", "ON").put("state_off", "OFF")
            .put("command_topic", "$base/cmd")
            .put("payload_on", """{"cmd":"voice","enabled":true}""")
            .put("payload_off", """{"cmd":"voice","enabled":false}""")),
        Triple("sensor", "voice_text", entity("voice_text", "Dernière phrase")
            .put("icon", "mdi:account-voice")
            .put("value_template", "{{ value_json.voice.lastText if value_json.voice is defined else '' }}")),
        Triple("sensor", "app_uptime", entity("app_uptime", "Uptime app")
            .put("device_class", "duration").put("unit_of_measurement", "s")
            .put("entity_category", "diagnostic")
            .put("value_template", "{{ value_json.appUptime }}")),
    ) + shortcuts.map {
        Triple(
            "button", "shortcut_${it.index}",
            command(
                "shortcut_${it.index}", it.label.ifBlank { "Raccourci ${it.index}" }, "mdi:link",
                """{"cmd":"shortcut","index":${it.index}}""",
            ),
        )
    } +
        // FEAT-033: the 5 slots are editable from HA (settings category), empty slots included.
        (1..Shortcuts.COUNT).flatMap { i -> shortcutSettings(i) } +
        profileSelect()

    /** FEAT-034: active profile, switched by name. Only published once a user profile exists. */
    private fun profileSelect(): List<Triple<String, String, JSONObject>> {
        if (profiles.size < 2) return emptyList()
        return listOf(
            Triple("select", "profile", entity("profile", "Profil")
                .put("icon", "mdi:account-switch")
                .put("options", JSONArray().apply { profiles.forEach { put(it.name) } })
                .put("value_template", "{{ value_json.profile.name }}")
                .put("command_topic", "$base/cmd")
                .put("command_template", """{"cmd":"profile","name":{{ value | tojson }}}""")),
        )
    }

    private fun shortcutSettings(i: Int): List<Triple<String, String, JSONObject>> {
        val pick = "{% set s = value_json.shortcuts | selectattr('index', 'eq', $i) | list %}"
        return listOf(
            Triple("text", "shortcut_${i}_url", entity("shortcut_${i}_url", "Raccourci $i : URL")
                .put("icon", "mdi:link-edit").put("entity_category", "config")
                .put("min", 0).put("max", 255)
                .put("value_template", "$pick{{ s[0].url[:255] if s else '' }}")
                .put("command_topic", "$base/cmd")
                .put("command_template", """{"cmd":"setShortcut","index":$i,"url":{{ value | tojson }}}""")),
            Triple("text", "shortcut_${i}_label", entity("shortcut_${i}_label", "Raccourci $i : libellé")
                .put("icon", "mdi:label-outline").put("entity_category", "config")
                .put("min", 0).put("max", ConfigStore.MAX_SHORTCUT_LABEL)
                .put("value_template", "$pick{{ s[0].label if s else '' }}")
                .put("command_topic", "$base/cmd")
                .put("command_template", """{"cmd":"setShortcut","index":$i,"label":{{ value | tojson }}}""")),
        )
    }

    private fun command(objectId: String, name: String, icon: String, payload: String): JSONObject =
        JSONObject()
            .put("name", name)
            .put("unique_id", "${node}_$objectId")
            .put("icon", icon)
            .put("command_topic", "$base/cmd")
            .put("payload_press", payload)
            .put("availability", availability())
            .put("device", device())

    private fun entity(objectId: String, name: String): JSONObject =
        JSONObject()
            .put("name", name)
            .put("unique_id", "${node}_$objectId")
            .put("state_topic", "$base/state")
            .put("availability", availability())
            .put("device", device())

    private fun availability(): JSONArray = JSONArray().put(
        JSONObject()
            .put("topic", "$base/state")
            .put("value_template", "{{ value_json.state }}")
            .put("payload_available", "online")
            .put("payload_not_available", "offline"),
    )

    private fun device(): JSONObject = JSONObject()
        .put("identifiers", JSONArray().put(node))
        .put("name", "TabKiosk $deviceId")
        .put("manufacturer", "TabKiosk")
        .put("model", Build.MODEL ?: "Android")
        .put("sw_version", BuildConfig.VERSION_NAME)
}
