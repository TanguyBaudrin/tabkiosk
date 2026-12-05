package com.tanguy.tabkiosk.core

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.tanguy.tabkiosk.admin.KioskDeviceAdmin
import com.tanguy.tabkiosk.service.KioskService
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Local voice control (v0.4.0, FEAT-025 to FEAT-030), Vosk only:
 *
 * 1. a first recogniser listens for the wake word (« hey jarvis »), alone or followed by a
 *    grammar phrase in the same breath;
 * 2. after a lone wake word, a second recogniser listens [WINDOW_MS] for a grammar phrase.
 *
 * Audio is read from the microphone and fed to Vosk in memory only: never written, never
 * sent (FR-VOI-01, FR-VOI-07). Results are handed to the main thread, which runs the
 * phrase's command through [CommandRouter] (FR-VOI-05) and publishes a `voice` event
 * (FR-VOI-04). [sync] is idempotent and must be called on the main thread.
 */
object Voice {

    private const val SAMPLE_RATE = 16_000
    private const val WINDOW_MS = 6_000L
    private const val RETRY_MS = 5 * 60_000L
    /** `Recognizer.EndpointerMode.SHORT` (an inner class in vosk-android, hence the literal). */
    private const val ENDPOINTER_SHORT = 1

    /** `off`, `no_permission`, `downloading`, `unpacking`, `loading`, `listening`, `active`, `error`. */
    @Volatile var status: String = "off"
        private set
    @Volatile var error: String = ""
        private set
    @Volatile var lastText: String = ""
        private set
    @Volatile var missingWords: Set<String> = emptySet()
        private set

    /** True while the microphone is open: drives the indicator (FR-VOI-03). */
    val micOpen: Boolean get() = status == "listening" || status == "active"

    private val main = Handler(Looper.getMainLooper())
    private var session: Session? = null
    private var worker: Thread? = null
    private var applied: String? = null
    private var failedAt = 0L

    private class Settings(
        val wake: String,
        val phrases: List<VoiceGrammar.Phrase>,
        /** Phrases written by the user, the only ones reported in `missingWords`. */
        val userPhrases: List<VoiceGrammar.Phrase>,
        val threshold: Double,
        val url: String,
        val sha256: String,
    )

    private class Session { @Volatile var running = true }

    /** Starts, restarts or stops listening to match the configuration. Main thread. */
    fun sync(context: Context) {
        val app = context.applicationContext
        val config = ConfigStore(app)
        if (!config.voiceEnabled) {
            stop()
            applied = null
            setStatus("off", "")
            return
        }
        if (!hasPermission(app)) grantAsOwner(app)
        if (!hasPermission(app)) {
            stop()
            applied = null
            setStatus("no_permission", "RECORD_AUDIO not granted")
            return
        }
        val fingerprint = listOf(
            config.wakeWord, config.voiceGrammar, config.voiceConfidence,
            config.voiceModelUrl, config.voiceModelSha256, config.voiceTimers,
        ).joinToString("\u0000")
        val alive = worker?.isAlive == true
        if (fingerprint == applied && alive) return
        if (fingerprint == applied && status == "error" && SystemClock.elapsedRealtime() - failedAt < RETRY_MS) return
        applied = fingerprint
        val parsed = VoiceGrammar.parse(config.voiceGrammar)
        if (parsed.errors.isNotEmpty()) KioskLog.w("voice", "grammaire : ${parsed.errors.first()}")
        start(
            app,
            Settings(
                config.wakeWord,
                // FEAT-037: built-in timer phrases, after the user's.
                if (config.voiceTimers) VoiceGrammar.merge(parsed.phrases, TimerGrammar.phrases()) else parsed.phrases,
                parsed.phrases,
                config.voiceConfidence / 100.0,
                config.voiceModelUrl, config.voiceModelSha256,
            ),
        )
    }

    /** Closes the microphone within one read (~100 ms). Main thread. */
    fun stop() {
        session?.running = false
        session = null
        worker = null
    }

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Device owner: grants the microphone without a dialog. No-op otherwise. */
    private fun grantAsOwner(context: Context) {
        if (!KioskDeviceAdmin.isDeviceOwner(context)) return
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        runCatching {
            dpm.setPermissionGrantState(
                KioskDeviceAdmin.component(context), context.packageName,
                Manifest.permission.RECORD_AUDIO, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED,
            )
        }.onFailure { KioskLog.e("voice", "autorisation micro refusée : ${it.message}") }
    }

    fun snapshot(context: Context): JSONObject = JSONObject()
        .put("enabled", ConfigStore(context).voiceEnabled)
        .put("status", status)
        .put("error", error)
        .put("lastText", lastText)
        .put("missingWords", JSONArray(missingWords.toList()))

    // ------------------------------------------------------------ worker

    private fun start(context: Context, settings: Settings) {
        val previous = worker
        val current = Session()
        session = current
        worker = Thread({
            // One model writer and one microphone user at a time: wait for the previous session.
            runCatching { previous?.join() }
            run(context, settings, current)
        }, "tabkiosk-voice").apply {
            isDaemon = true
            start()
        }
    }

    private fun run(context: Context, s: Settings, session: Session) {
        try {
            if (!VoiceModel.isInstalled(context, s.sha256)) {
                VoiceModel.install(context, s.url, s.sha256, { !session.running }) { step ->
                    post(session) { setStatus(step, "") }
                }
            }
            if (!session.running) return
            val missing = VoiceModel.missingWords(context, VoiceGrammar.words(s.wake, s.phrases))
            // Built-in phrases whose words the model lacks are dropped silently.
            missingWords = missing.intersect(VoiceGrammar.words(s.wake, s.userPhrases))
            val wakeMissing = VoiceGrammar.normalize(s.wake).split(' ').filter { it in missing }
            if (wakeMissing.isNotEmpty()) throw IllegalStateException("wake word not in model: ${wakeMissing.joinToString(" ")}")
            if (missingWords.isNotEmpty()) KioskLog.w("voice", "mots absents du modèle, phrases ignorées : ${missingWords.joinToString(", ")}")
            val phrases = s.phrases.filter { p -> p.text.split(' ').none { it in missing } }
            post(session) { setStatus("loading", "") }
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            Model(VoiceModel.modelDir(context).absolutePath).use { model ->
                Recognizer(model, SAMPLE_RATE.toFloat(), VoiceGrammar.wakeGrammar(s.wake, phrases)).use { wakeRec ->
                    Recognizer(model, SAMPLE_RATE.toFloat(), VoiceGrammar.commandGrammar(phrases)).use { cmdRec ->
                        wakeRec.setWords(true)
                        cmdRec.setWords(true)
                        // Short end-of-speech detection: the default waits ~1.4 s after « hey jarvis ».
                        runCatching { wakeRec.setEndpointerMode(ENDPOINTER_SHORT) }
                        runCatching { cmdRec.setEndpointerMode(ENDPOINTER_SHORT) }
                        listen(context, s, phrases, session, wakeRec, cmdRec)
                    }
                }
            }
            post(session) { setStatus("off", "") }
        } catch (_: InterruptedException) {
            // stopped
        } catch (t: Throwable) {
            // UnsatisfiedLinkError included: no native library for this ABI.
            val message = t.message ?: t.javaClass.simpleName
            KioskLog.e("voice", "arrêt : $message")
            main.post {
                if (this.session !== session) return@post
                failedAt = SystemClock.elapsedRealtime()
                setStatus("error", message)
            }
        }
    }

    private fun listen(
        context: Context,
        s: Settings,
        phrases: List<VoiceGrammar.Phrase>,
        session: Session,
        wakeRec: Recognizer,
        cmdRec: Recognizer,
    ) {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, SAMPLE_RATE * 2 * 2), // 2 s of slack if decoding lags
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("microphone unavailable")
        }
        val buffer = ShortArray(SAMPLE_RATE / 10) // 100 ms
        var windowUntil = 0L
        try {
            record.startRecording()
            KioskLog.i("voice", "écoute du mot-clé « ${VoiceGrammar.normalize(s.wake)} »")
            post(session) { setStatus("listening", "") }

            fun endWindow() {
                windowUntil = 0L
                cmdRec.reset()
                post(session) { setStatus("listening", "") }
            }

            fun handle(json: String, afterWake: Boolean) {
                val result = JSONObject(json)
                val text = result.optString("text")
                val words = result.optJSONArray("result")
                val confidences = (0 until (words?.length() ?: 0)).map { words!!.getJSONObject(it).optDouble("conf", 1.0) }
                val confidence = confidences.minOrNull() ?: 1.0
                when (val d = VoiceGrammar.decide(text, s.wake, phrases, afterWake, confidences, s.threshold)) {
                    // In the window, noise does not close it: only a phrase or the timeout does.
                    VoiceGrammar.Decision.Nothing -> Unit
                    VoiceGrammar.Decision.Wake -> {
                        windowUntil = SystemClock.elapsedRealtime() + WINDOW_MS
                        wakeRec.reset()
                        cmdRec.reset()
                        post(session) { onWake(context) }
                    }
                    is VoiceGrammar.Decision.Command -> {
                        wakeRec.reset()
                        post(session) { onCommand(context, d.phrase, text, confidence) }
                        endWindow()
                    }
                    is VoiceGrammar.Decision.Rejected -> {
                        wakeRec.reset()
                        post(session) { onRejected(context, d.text, confidence) }
                        endWindow()
                    }
                }
            }

            while (session.running) {
                val n = record.read(buffer, 0, buffer.size)
                if (n < 0) throw IllegalStateException("microphone read error $n")
                if (n == 0) continue
                val inWindow = windowUntil != 0L
                if (inWindow) {
                    if (cmdRec.acceptWaveForm(buffer, n)) {
                        handle(cmdRec.result, true)
                    } else if (SystemClock.elapsedRealtime() > windowUntil) {
                        handle(cmdRec.finalResult, true)
                        if (windowUntil != 0L) endWindow()
                    }
                } else if (wakeRec.acceptWaveForm(buffer, n)) {
                    // Final results only: partial ones can show « hey jarvis » during ordinary speech.
                    handle(wakeRec.result, false)
                }
            }
        } finally {
            runCatching { record.stop() }
            record.release()
            KioskLog.i("voice", "micro fermé")
        }
    }

    // ------------------------------------------------------- main thread

    private fun onWake(context: Context) {
        setStatus("active", "")
        Timers.onWake() // FEAT-037: no beep over the command
        if (ScreenControl.isInteractive(context)) SleepSchedule.onInteraction() else ScreenControl.on(context)
        event(JSONObject().put("type", "wake"))
    }

    private fun onCommand(context: Context, phrase: VoiceGrammar.Phrase, text: String, confidence: Double) {
        lastText = phrase.text
        SleepSchedule.onInteraction()
        KioskLog.i("voice", "« ${phrase.text} »")
        val payload = JSONObject().put("type", "command").put("text", phrase.text).put("conf", confidence)
        var ok = true
        if (phrase.command != null) {
            // Same path as HTTP/MQTT (FR-VOI-05): validation, whitelist, 400/500.
            val command = runCatching { JSONObject(phrase.command) }.getOrNull()
            val outcome = if (command != null) {
                CommandRouter.execute(context, command)
            } else {
                CommandRouter.Outcome(400, JSONObject().put("ok", false).put("error", "invalid command json"))
            }
            ok = outcome.status == 200
            payload.put("command", command ?: phrase.command).put("ok", ok)
            if (!ok) payload.put("error", outcome.body.optString("error"))
        }
        event(payload)
        if (ConfigStore(context).voiceReply) Speaker.speak(context, Replies.say(if (ok) phrase.reply ?: Replies.Reply(Replies.Kind.OK) else Replies.Reply(Replies.Kind.FAILED)))
        KioskService.publishNow()
    }

    private fun onRejected(context: Context, text: String, confidence: Double) {
        KioskLog.i("voice", "phrase refusée : « $text »")
        event(JSONObject().put("type", "rejected").put("text", text).put("conf", confidence))
        if (ConfigStore(context).voiceReply) Speaker.speak(context, Replies.say(Replies.Kind.NOT_UNDERSTOOD))
    }

    private fun event(payload: JSONObject) = KioskService.event("voice", payload)

    private fun setStatus(value: String, message: String) {
        val changed = value != status || message != error
        status = value
        error = message
        UiHolder.ui?.showVoiceIndicator(micOpen, value == "active")
        if (changed) KioskService.publishNow()
    }

    /** Runs [block] on the main thread unless [session] was stopped meanwhile. */
    private fun post(session: Session, block: () -> Unit) {
        main.post { if (this.session === session && session.running) block() }
    }
}
