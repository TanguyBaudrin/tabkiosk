package com.tanguy.tabkiosk.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.tanguy.tabkiosk.R
import com.tanguy.tabkiosk.admin.KioskDeviceAdmin
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.ProfileManager
import com.tanguy.tabkiosk.core.Profiles
import com.tanguy.tabkiosk.core.Shortcuts
import com.tanguy.tabkiosk.core.Sys
import com.tanguy.tabkiosk.core.UiHolder
import com.tanguy.tabkiosk.core.UrlPolicy
import com.tanguy.tabkiosk.core.Voice
import com.tanguy.tabkiosk.core.VoiceModel
import com.tanguy.tabkiosk.net.MqttTls
import com.tanguy.tabkiosk.service.KioskService

class SettingsActivity : Activity() {

    private lateinit var config: ConfigStore

    private lateinit var tvStatus: TextView
    private lateinit var etDeviceId: EditText
    private lateinit var etStartUrl: EditText
    private lateinit var swHttp: Switch
    private lateinit var etHttpPort: EditText
    private lateinit var etHttpToken: EditText
    private lateinit var btnGenToken: Button
    private lateinit var swMqtt: Switch
    private lateinit var etMqttUri: EditText
    private lateinit var etMqttUser: EditText
    private lateinit var etMqttPass: EditText
    private lateinit var etMqttBase: EditText
    private lateinit var swBoot: Switch
    private lateinit var swKeepAwake: Switch
    private lateinit var swKiosk: Switch
    private lateinit var swAllowJs: Switch
    private lateinit var seekBrightness: SeekBar
    private lateinit var etShortcutUrls: List<EditText>
    private lateinit var etShortcutLabels: List<EditText>
    private lateinit var etPin: EditText

    /** FEAT-034: one row per profile slot (name, PIN, "no PIN"). */
    private class ProfileRow(val name: EditText, val pin: EditText, val noPin: android.widget.CheckBox)
    private val profileRows = ArrayList<ProfileRow>()
    private lateinit var swHaDiscovery: Switch
    private lateinit var etHaPrefix: EditText
    private lateinit var etMqttCa: EditText
    private lateinit var etMqttCert: EditText
    private lateinit var etMqttKey: EditText
    private lateinit var etSleepStart: EditText
    private lateinit var etSleepEnd: EditText
    private lateinit var etIdleSleep: EditText
    private lateinit var etUrlWhitelist: EditText
    private lateinit var etRateLimit: EditText
    private lateinit var swBlockUninstall: Switch
    private lateinit var swVoice: Switch
    private lateinit var tvVoiceStatus: TextView
    private lateinit var etWakeWord: EditText
    private lateinit var etVoiceGrammar: EditText
    private lateinit var etVoiceConfidence: EditText
    private lateinit var swVoiceReply: Switch
    private lateinit var swVoiceTimers: Switch
    private lateinit var etVoiceModelUrl: EditText
    private lateinit var etVoiceModelSha: EditText
    private lateinit var btnSave: Button
    private lateinit var btnReload: Button
    private lateinit var btnStatus: Button
    private lateinit var btnAdmin: Button
    private lateinit var btnOwner: Button
    private lateinit var btnClose: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = ConfigStore(this)
        setContentView(R.layout.activity_settings)
        bind()
        load()
        wire()
        updateStatus()
    }

    private fun bind() {
        tvStatus = findViewById(R.id.tvStatus)
        etDeviceId = findViewById(R.id.etDeviceId)
        etStartUrl = findViewById(R.id.etStartUrl)
        swHttp = findViewById(R.id.swHttp)
        etHttpPort = findViewById(R.id.etHttpPort)
        etHttpToken = findViewById(R.id.etHttpToken)
        btnGenToken = findViewById(R.id.btnGenToken)
        swMqtt = findViewById(R.id.swMqtt)
        etMqttUri = findViewById(R.id.etMqttUri)
        etMqttUser = findViewById(R.id.etMqttUser)
        etMqttPass = findViewById(R.id.etMqttPass)
        etMqttBase = findViewById(R.id.etMqttBase)
        swBoot = findViewById(R.id.swBoot)
        swKeepAwake = findViewById(R.id.swKeepAwake)
        swKiosk = findViewById(R.id.swKiosk)
        swAllowJs = findViewById(R.id.swAllowJs)
        seekBrightness = findViewById(R.id.seekBrightness)
        etShortcutUrls = listOf(
            R.id.etShortcut1Url, R.id.etShortcut2Url, R.id.etShortcut3Url,
            R.id.etShortcut4Url, R.id.etShortcut5Url,
        ).map { findViewById<EditText>(it) }
        etShortcutLabels = listOf(
            R.id.etShortcut1Label, R.id.etShortcut2Label, R.id.etShortcut3Label,
            R.id.etShortcut4Label, R.id.etShortcut5Label,
        ).map { findViewById<EditText>(it) }
        etPin = findViewById(R.id.etPin)
        buildProfileRows(findViewById(R.id.profilesContainer))
        swHaDiscovery = findViewById(R.id.swHaDiscovery)
        etHaPrefix = findViewById(R.id.etHaPrefix)
        etMqttCa = findViewById(R.id.etMqttCa)
        etMqttCert = findViewById(R.id.etMqttCert)
        etMqttKey = findViewById(R.id.etMqttKey)
        etSleepStart = findViewById(R.id.etSleepStart)
        etSleepEnd = findViewById(R.id.etSleepEnd)
        etIdleSleep = findViewById(R.id.etIdleSleep)
        etUrlWhitelist = findViewById(R.id.etUrlWhitelist)
        etRateLimit = findViewById(R.id.etRateLimit)
        swBlockUninstall = findViewById(R.id.swBlockUninstall)
        swVoice = findViewById(R.id.swVoice)
        tvVoiceStatus = findViewById(R.id.tvVoiceStatus)
        etWakeWord = findViewById(R.id.etWakeWord)
        etVoiceGrammar = findViewById(R.id.etVoiceGrammar)
        etVoiceConfidence = findViewById(R.id.etVoiceConfidence)
        swVoiceReply = findViewById(R.id.swVoiceReply)
        swVoiceTimers = findViewById(R.id.swVoiceTimers)
        etVoiceModelUrl = findViewById(R.id.etVoiceModelUrl)
        etVoiceModelSha = findViewById(R.id.etVoiceModelSha)
        btnSave = findViewById(R.id.btnSave)
        btnReload = findViewById(R.id.btnReload)
        btnStatus = findViewById(R.id.btnStatus)
        btnAdmin = findViewById(R.id.btnAdmin)
        btnOwner = findViewById(R.id.btnOwner)
        btnClose = findViewById(R.id.btnClose)
    }

    private fun load() {
        etDeviceId.setText(config.deviceId)
        etStartUrl.setText(config.startUrl)
        swHttp.isChecked = config.httpEnabled
        etHttpPort.setText(config.httpPort.toString())
        etHttpToken.setText(config.httpToken)
        swMqtt.isChecked = config.mqttEnabled
        etMqttUri.setText(config.mqttUri)
        etMqttUser.setText(config.mqttUser)
        etMqttPass.setText(config.mqttPass)
        etMqttBase.setText(config.mqttBase)
        swBoot.isChecked = config.launchOnBoot
        swKeepAwake.isChecked = config.keepScreenOn
        swKiosk.isChecked = config.kioskLock
        swAllowJs.isChecked = config.allowJs
        seekBrightness.progress = config.brightness
        for (i in 0 until Shortcuts.COUNT) {
            etShortcutUrls[i].setText(config.shortcutUrl(i + 1))
            etShortcutLabels[i].setText(config.shortcutLabel(i + 1))
        }
        for (i in 0 until Profiles.COUNT) {
            val row = profileRows[i]
            row.name.setText(config.profileName(i + 1))
            row.pin.setText("")
            val hasPin = config.profilePinHash(i + 1).isNotEmpty()
            row.pin.hint = getString(if (hasPin) R.string.settings_profile_pin_keep else R.string.settings_profile_pin_hint)
            row.noPin.isChecked = config.profileName(i + 1).isNotBlank() && !hasPin
        }
        etPin.setText(config.pin)
        swHaDiscovery.isChecked = config.haDiscovery
        etHaPrefix.setText(config.haPrefix)
        etMqttCa.setText(config.mqttCaPem)
        etMqttCert.setText(config.mqttClientCertPem)
        etMqttKey.setText(config.mqttClientKeyPem)
        etSleepStart.setText(config.sleepStart)
        etSleepEnd.setText(config.sleepEnd)
        etIdleSleep.setText(config.idleSleepMin.toString())
        etUrlWhitelist.setText(config.urlWhitelist.joinToString("\n"))
        etRateLimit.setText(config.httpRateLimit.toString())
        swBlockUninstall.isChecked = config.blockUninstall
        swVoice.isChecked = config.voiceEnabled
        etWakeWord.setText(config.wakeWord)
        etVoiceGrammar.setText(config.voiceGrammar)
        etVoiceConfidence.setText(config.voiceConfidence.toString())
        swVoiceReply.isChecked = config.voiceReply
        swVoiceTimers.isChecked = config.voiceTimers
        etVoiceModelUrl.setText(config.voiceModelUrl)
        etVoiceModelSha.setText(config.voiceModelSha256)
        tvVoiceStatus.text = buildString {
            append("État : ").append(Voice.status)
            if (Voice.error.isNotBlank()) append(" — ").append(Voice.error)
            if (Voice.missingWords.isNotEmpty()) {
                append("\nMots inconnus du modèle (phrases ignorées) : ").append(Voice.missingWords.joinToString(", "))
            }
        }
    }

    private fun wire() {
        btnGenToken.setOnClickListener {
            etHttpToken.setText(ConfigStore.randomToken())
        }
        btnSave.setOnClickListener { save() }
        btnReload.setOnClickListener {
            UiHolder.ui?.reload()
            Toast.makeText(this, "Page rechargée", Toast.LENGTH_SHORT).show()
        }
        btnStatus.setOnClickListener {
            startActivity(
                Intent(this, KioskActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(
                        KioskActivity.EXTRA_URL,
                        "file:///android_asset/local/status.html",
                    ),
            )
            finish()
        }
        btnAdmin.setOnClickListener { requestDeviceAdmin() }
        btnOwner.setOnClickListener { showDeviceOwnerHelp() }
        btnClose.setOnClickListener { finish() }
    }

    /**
     * Validates first, then writes. An invalid field is flagged and nothing is saved,
     * so the previous values stay active (BUG-008, BUG-014).
     */
    private fun buildProfileRows(container: android.widget.LinearLayout) {
        for (i in 1..Profiles.COUNT) {
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val name = EditText(this).apply {
                hint = "$i. ${getString(R.string.settings_profile_name_hint)}"
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
                filters = arrayOf(android.text.InputFilter.LengthFilter(Profiles.MAX_NAME))
                setSingleLine()
            }
            val pin = EditText(this).apply {
                hint = getString(R.string.settings_profile_pin_hint)
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                filters = arrayOf(android.text.InputFilter.LengthFilter(4))
                setSingleLine()
            }
            val noPin = android.widget.CheckBox(this).apply { setText(R.string.settings_profile_no_pin) }
            val wrap = android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            row.addView(name, android.widget.LinearLayout.LayoutParams(0, wrap, 2f))
            row.addView(pin, android.widget.LinearLayout.LayoutParams(0, wrap, 1.2f))
            row.addView(noPin, android.widget.LinearLayout.LayoutParams(wrap, wrap))
            container.addView(row)
            profileRows.add(ProfileRow(name, pin, noPin))
        }
    }

    /**
     * FEAT-034: deleting a profile erases its cookies, so it is confirmed first; the
     * rest of [save] runs again with [confirmed].
     */
    private fun save(confirmed: Boolean = false) {
        val deleted = (1..Profiles.COUNT).filter {
            config.profileName(it).isNotBlank() && profileRows[it - 1].name.text.toString().isBlank()
        }
        if (deleted.isNotEmpty() && !confirmed) {
            AlertDialog.Builder(this)
                .setTitle(R.string.settings_profile_delete_title)
                .setMessage(getString(R.string.settings_profile_delete_msg, deleted.joinToString(", ") { config.profileName(it) }))
                .setPositiveButton(R.string.settings_profile_delete_ok) { _, _ -> save(confirmed = true) }
                .setNegativeButton(R.string.pin_cancel, null)
                .show()
            return
        }
        val deviceId = etDeviceId.text.toString().trim()
        val port = etHttpPort.text.toString().trim().toIntOrNull()
        val base = etMqttBase.text.toString().trim()
        val haPrefix = etHaPrefix.text.toString().trim().ifEmpty { ConfigStore.DEFAULT_HA_PREFIX }
        val sleepStart = etSleepStart.text.toString().trim()
        val sleepEnd = etSleepEnd.text.toString().trim()
        val idle = etIdleSleep.text.toString().trim().ifEmpty { "0" }.toIntOrNull()
        val rate = etRateLimit.text.toString().trim().ifEmpty { "0" }.toIntOrNull()
        val whitelist = etUrlWhitelist.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
        val wake = etWakeWord.text.toString().trim().ifEmpty { com.tanguy.tabkiosk.core.VoiceGrammar.DEFAULT_WAKE }
        val grammar = etVoiceGrammar.text.toString()
        val grammarErrors = com.tanguy.tabkiosk.core.VoiceGrammar.parse(grammar).errors
        val confidence = etVoiceConfidence.text.toString().trim()
            .ifEmpty { ConfigStore.DEFAULT_VOICE_CONFIDENCE.toString() }.toIntOrNull()
        val modelUrl = etVoiceModelUrl.text.toString().trim().ifEmpty { VoiceModel.DEFAULT_URL }
        val modelSha = etVoiceModelSha.text.toString().trim().lowercase().ifEmpty { VoiceModel.DEFAULT_SHA256 }
        val ca = etMqttCa.text.toString().trim()
        val cert = etMqttCert.text.toString().trim()
        val key = etMqttKey.text.toString().trim()
        when {
            !ConfigStore.isValidDeviceId(deviceId) -> return reject(etDeviceId, R.string.settings_device_id_invalid)
            port == null || !ConfigStore.isValidPort(port) -> return reject(etHttpPort, R.string.settings_port_invalid)
            !ConfigStore.isValidBaseTopic(base) -> return reject(etMqttBase, R.string.settings_base_invalid)
            !ConfigStore.isValidBaseTopic(haPrefix) -> return reject(etHaPrefix, R.string.settings_base_invalid)
            !ConfigStore.isValidTime(sleepStart) -> return reject(etSleepStart, R.string.settings_time_invalid)
            !ConfigStore.isValidTime(sleepEnd) -> return reject(etSleepEnd, R.string.settings_time_invalid)
            sleepStart.isEmpty() != sleepEnd.isEmpty() -> return reject(etSleepEnd, R.string.settings_time_pair)
            idle == null || idle !in 0..ConfigStore.MAX_IDLE_MIN -> return reject(etIdleSleep, R.string.settings_idle_invalid)
            rate == null || rate !in 0..10_000 -> return reject(etRateLimit, R.string.settings_rate_invalid)
            whitelist.any { !UrlPolicy.isValidPattern(it) } -> return reject(etUrlWhitelist, R.string.settings_whitelist_invalid)
            com.tanguy.tabkiosk.core.VoiceGrammar.validateWake(wake) != null ->
                return reject(etWakeWord, R.string.settings_voice_wake_invalid)
            grammarErrors.isNotEmpty() -> {
                etVoiceGrammar.error = getString(R.string.settings_voice_grammar_invalid, grammarErrors.first())
                etVoiceGrammar.requestFocus()
                Toast.makeText(this, etVoiceGrammar.error, Toast.LENGTH_LONG).show()
                return
            }
            confidence == null || confidence !in 0..100 -> return reject(etVoiceConfidence, R.string.settings_voice_confidence_invalid)
            !VoiceModel.isValidUrl(modelUrl) -> return reject(etVoiceModelUrl, R.string.settings_voice_url_invalid)
            !VoiceModel.isValidSha256(modelSha) -> return reject(etVoiceModelSha, R.string.settings_voice_sha_invalid)
        }
        // FEAT-031: a shortcut obeys the scheme rule and the whitelist being saved.
        val shortcutUrls = etShortcutUrls.map { it.text.toString().trim() }
        val shortcutLabels = etShortcutLabels.map { it.text.toString().trim() }
        for (i in 0 until Shortcuts.COUNT) {
            if (Shortcuts.validate(shortcutUrls[i], "", whitelist) != null) {
                return reject(etShortcutUrls[i], R.string.settings_shortcut_invalid)
            }
            if (Shortcuts.validate("", shortcutLabels[i], whitelist) != null) {
                return reject(etShortcutLabels[i], R.string.settings_shortcut_label_invalid)
            }
        }
        // FEAT-034: same rules as `setProfile`, checked against the names being saved.
        val profileNames = profileRows.map { it.name.text.toString().trim() }
        val profilePins = profileRows.map { it.pin.text.toString().trim().ifEmpty { null } }
        for (i in 0 until Profiles.COUNT) {
            val others = profileNames.filterIndexed { j, n -> j != i && n.isNotBlank() }
            if (Profiles.validateName(profileNames[i], others) != null) {
                return reject(profileRows[i].name, R.string.settings_profile_invalid)
            }
            val pin = profilePins[i]
            if (profileNames[i].isNotBlank() && !profileRows[i].noPin.isChecked && pin != null && !Profiles.isValidPin(pin)) {
                return reject(profileRows[i].pin, R.string.settings_profile_pin_invalid)
            }
        }
        // FEAT-018: refuse PEM that cannot be loaded, rather than failing later at connection time.
        val tlsError = runCatching { MqttTls.socketFactory(ca, cert, key) }.exceptionOrNull()
        if (tlsError != null) {
            val field = if (ca.isNotEmpty() && runCatching { MqttTls.parseCertificates(ca) }.isFailure) etMqttCa else etMqttKey
            field.error = getString(R.string.settings_tls_invalid, tlsError.message ?: "")
            field.requestFocus()
            Toast.makeText(this, field.error, Toast.LENGTH_LONG).show()
            return
        }

        // BUG-001: never store an empty token, regenerate one instead.
        var token = etHttpToken.text.toString().trim()
        if (token.isEmpty()) {
            token = ConfigStore.randomToken()
            Toast.makeText(this, R.string.settings_token_regenerated, Toast.LENGTH_LONG).show()
        }

        config.deviceId = deviceId
        config.startUrl = etStartUrl.text.toString()
        config.httpEnabled = swHttp.isChecked
        config.httpPort = port!!
        config.httpToken = token
        config.mqttEnabled = swMqtt.isChecked
        config.mqttUri = etMqttUri.text.toString()
        config.mqttUser = etMqttUser.text.toString()
        config.mqttPass = etMqttPass.text.toString()
        config.mqttBase = base
        config.haDiscovery = swHaDiscovery.isChecked
        config.haPrefix = haPrefix
        config.mqttCaPem = ca
        config.mqttClientCertPem = cert
        config.mqttClientKeyPem = key
        config.sleepStart = sleepStart
        config.sleepEnd = sleepEnd
        config.idleSleepMin = idle!!
        config.urlWhitelist = whitelist
        config.httpRateLimit = rate!!
        config.blockUninstall = swBlockUninstall.isChecked
        config.voiceEnabled = swVoice.isChecked
        config.wakeWord = wake
        config.voiceGrammar = grammar
        config.voiceConfidence = confidence!!
        config.voiceReply = swVoiceReply.isChecked
        config.voiceTimers = swVoiceTimers.isChecked
        config.voiceModelUrl = modelUrl
        config.voiceModelSha256 = modelSha
        config.launchOnBoot = swBoot.isChecked
        config.keepScreenOn = swKeepAwake.isChecked
        config.kioskLock = swKiosk.isChecked
        config.allowJs = swAllowJs.isChecked
        config.brightness = seekBrightness.progress.coerceAtLeast(1)
        for (i in 0 until Shortcuts.COUNT) config.setShortcut(i + 1, shortcutUrls[i], shortcutLabels[i])
        config.pin = etPin.text.toString().ifBlank { "1234" }
        // FEAT-034: only touched slots; deleting the active profile restarts the app.
        for (i in 1..Profiles.COUNT) {
            val name = profileNames[i - 1]
            val row = profileRows[i - 1]
            val clearPin = row.noPin.isChecked
            val pin = if (clearPin) null else profilePins[i - 1]
            val unchanged = name == config.profileName(i) && pin == null &&
                clearPin == (config.profilePinHash(i).isEmpty() && name.isNotBlank())
            val empty = name.isBlank() && config.profileName(i).isBlank()
            if (!unchanged && !empty) ProfileManager.save(this, i, name, pin, clearPin)
        }

        KioskDeviceAdmin.applyPolicies(this)
        UiHolder.ui?.applyBrightness(config.brightness)
        // Idempotent: transports restart only if their settings changed (BUG-004).
        KioskService.start(this)
        // FEAT-033: HA entities follow the shortcuts without reconnecting MQTT.
        KioskService.discoveryChanged()
        KioskLog.i("settings", "configuration enregistrée")
        Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun reject(field: EditText, message: Int) {
        field.error = getString(message)
        field.requestFocus()
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun updateStatus() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val owner = dpm.isDeviceOwnerApp(packageName)
        val admin = dpm.isAdminActive(KioskDeviceAdmin.component(this))
        val ip = Sys.ipAddress()
        tvStatus.text = buildString {
            append("Device owner : ").append(if (owner) "oui" else "non")
            append("   •   Admin : ").append(if (admin) "oui" else "non")
            append("\nWebView : ").append(Sys.webViewVersion())
            append("\nIP : ").append(ip.ifBlank { "—" })
            append("\nHTTP : ")
            append(if (config.httpEnabled && ip.isNotBlank()) "http://$ip:${config.httpPort}" else "désactivé")
            append("\nMQTT : ").append(config.baseTopic)
            if (config.haDiscovery) append("   •   HA : ").append(config.haPrefix)
            append("\nDésinstallation bloquée : ")
                .append(if (KioskDeviceAdmin.isUninstallBlocked(this@SettingsActivity)) "oui" else "non")
        }
    }

    private fun requestDeviceAdmin() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        if (dpm.isAdminActive(KioskDeviceAdmin.component(this))) {
            Toast.makeText(this, "Administrateur déjà actif", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, KioskDeviceAdmin.component(this@SettingsActivity))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Autorise TabKiosk à éteindre l'écran et à verrouiller la tablette.",
            )
        }
        startActivity(intent)
    }

    private fun showDeviceOwnerHelp() {
        val message = """
            À exécuter une seule fois, sur une tablette réinitialisée
            et SANS compte Google configuré :

            adb shell dpm set-device-owner \
              com.tanguy.tabkiosk/.admin.KioskDeviceAdmin

            Si la commande échoue, vérifier qu'aucun compte
            n'est présent : adb shell dumpsys account
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("Passer en device owner")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }
}
