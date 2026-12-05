package com.tanguy.tabkiosk.core

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Single TextToSpeech engine, created on first use and released by [shutdown] (BUG-015).
 * Text received while the engine initialises is kept in [pending]; only the last one is
 * spoken, and every new message flushes the previous one. All state lives on the main thread.
 */
object Speaker {

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun speak(context: Context, text: String) {
        if (text.isBlank()) return
        val appContext = context.applicationContext
        runOnMain {
            val engine = tts
            if (engine == null) {
                pending = text
                create(appContext)
            } else if (ready) {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
            } else {
                pending = text
            }
        }
    }

    fun shutdown() {
        runOnMain {
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            tts = null
            ready = false
            pending = null
        }
    }

    private fun create(context: Context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            main.post {
                if (tts !== engine) return@post // replaced or shut down meanwhile
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    runCatching { engine?.language = Locale.FRENCH }
                    pending?.let { engine?.speak(it, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID) }
                    pending = null
                } else {
                    KioskLog.w("tts", "moteur indisponible (status $status)")
                    KioskRuntime.lastError = "tts: init failed"
                    runCatching { engine?.shutdown() }
                    tts = null
                    ready = false
                    pending = null
                }
            }
        }
        tts = engine
        ready = false
    }

    fun beep() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 600)
            main.postDelayed({ tone.release() }, 900)
        } catch (_: Exception) {
            // Audio may be busy.
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private const val UTTERANCE_ID = "tabkiosk"
}
