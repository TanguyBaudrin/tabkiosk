package com.tanguy.tabkiosk.core

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.tanguy.tabkiosk.service.KioskService
import org.json.JSONArray
import org.json.JSONObject

/**
 * FEAT-037: timers shown over the kiosk ([com.tanguy.tabkiosk.ui.TimerOverlay]), driven by
 * the `timer` command (voice, HTTP, MQTT, overlay buttons, all through [CommandRouter]).
 *
 * Main thread only, except [list] and [snapshot]: any thread (they read [published]).
 *
 * The end of a timer is scheduled twice: a [Handler] for the screen-on case, and an exact
 * `AlarmManager` alarm that wakes the CPU when the screen is off. While a timer rings: the
 * screen is woken, a beep every [BEEP_EVERY_MS], under a partial wake lock. Timers are saved
 * in their own preference file (`timers`, never exported) with wall-clock times, and survive
 * a process restart (profile switch, crash) or a reboot.
 */
object Timers {

    private const val PREFS = "timers"
    private const val KEY_LIST = "list"
    private const val BEEP_EVERY_MS = 2_000L
    /** Same length as the voice command window: the beeps stop while a command is awaited. */
    private const val HUSH_MS = 6_000L
    private const val SPEECH_MS = 4_000L
    private const val ALARM_REQUEST = 43

    private val book = TimerBook()
    /** Immutable copy for other threads (HTTP, MQTT state), replaced after every change. */
    @Volatile private var published: List<TimerBook.Timer> = emptyList()
    private val main = Handler(Looper.getMainLooper())
    private var loaded = false
    private var hushUntil = 0L
    private var wakeLock: PowerManager.WakeLock? = null

    private val tick = Runnable { AppContext.get()?.let { evaluate(it) } }
    private val ring = object : Runnable {
        override fun run() {
            if (!book.isRinging()) return
            if (SystemClock.elapsedRealtime() >= hushUntil) Speaker.beep()
            main.postDelayed(this, BEEP_EVERY_MS)
        }
    }

    fun list(): List<TimerBook.Timer> = published

    /** Restores saved timers once per process. Called from `KioskApp.onCreate`. */
    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val app = context.applicationContext
        val raw = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null) ?: return
        val now = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val state = TimerBook.State.values().firstOrNull { it.wire == o.optString("state") } ?: continue
                book.restore(
                    TimerBook.Timer(
                        id = o.getInt("id"), label = o.getString("label"), seconds = o.getInt("seconds"),
                        state = state,
                        endsAt = now + (o.optLong("endsAtWall") - wall),
                        remainingMs = o.optLong("remainingMs"),
                        ringSince = now + (o.optLong("ringSinceWall") - wall),
                    ),
                )
            }
        }.onFailure { KioskLog.w("timer", "minuteurs enregistrés illisibles : ${it.message}") }
        if (!book.isEmpty()) KioskLog.i("timer", "${book.all.size} minuteur(s) restauré(s)")
        evaluate(app)
    }

    fun start(context: Context, seconds: Int, label: String?): TimerBook.Timer {
        val timer = book.start(seconds, label, SystemClock.elapsedRealtime())
        KioskLog.i("timer", "minuteur ${timer.id} lancé (${timer.label})")
        changed(context, "started", listOf(timer))
        return timer
    }

    fun pause(context: Context, id: Int?): List<TimerBook.Timer> =
        book.pause(id, SystemClock.elapsedRealtime()).also { changed(context, "paused", it) }

    fun resume(context: Context, id: Int?): List<TimerBook.Timer> =
        book.resume(id, SystemClock.elapsedRealtime()).also { changed(context, "resumed", it) }

    fun stop(context: Context, id: Int?): List<TimerBook.Timer> =
        book.stop(id).also { changed(context, "stopped", it) }

    /** Voice wake word heard: silence the beeps for the command window (« stop » must be heard). */
    fun onWake() {
        if (book.isRinging()) hushUntil = SystemClock.elapsedRealtime() + HUSH_MS
    }

    fun snapshot(): JSONArray {
        val now = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        return JSONArray().apply {
            for (t in published) {
                put(
                    JSONObject().put("id", t.id).put("label", t.label).put("seconds", t.seconds)
                        .put("state", t.state.wire)
                        .put("remaining", (t.remaining(now) + 999) / 1000)
                        // Epoch seconds, for a Home Assistant `timestamp` sensor; 0 unless running.
                        .put("endsAt", if (t.state == TimerBook.State.RUNNING) (wall + t.endsAt - now) / 1000 else 0),
                )
            }
        }
    }

    // ------------------------------------------------------------------ internals

    /** Moves due timers to `ringing` and removes forgotten alarms. Idempotent. */
    fun evaluate(context: Context) {
        val now = SystemClock.elapsedRealtime()
        val finished = book.due(now)
        val expired = book.expire(now)
        if (finished.isNotEmpty()) {
            onFinished(context, finished)
            changed(context, "finished", finished)
        }
        if (expired.isNotEmpty()) {
            KioskLog.i("timer", "sonnerie sans réponse, minuteur retiré")
            changed(context, "expired", expired)
        }
        if (finished.isEmpty() && expired.isEmpty()) schedule(context.applicationContext)
    }

    private fun onFinished(context: Context, finished: List<TimerBook.Timer>) {
        for (t in finished) KioskLog.i("timer", "minuteur ${t.id} terminé (${t.label})")
        if (ScreenControl.isInteractive(context)) SleepSchedule.onInteraction() else ScreenControl.on(context)
        val t = finished.first()
        val auto = t.label == TimerGrammar.label(t.seconds)
        Speaker.speak(
            context,
            if (auto) Replies.say(Replies.Kind.TIMER_DONE, TimerGrammar.speech(t.seconds)) else Replies.say(Replies.Kind.TIMER_DONE_NAMED, t.label),
        )
        hushUntil = SystemClock.elapsedRealtime() + SPEECH_MS // let the sentence be heard
    }

    private fun changed(context: Context, type: String, timers: List<TimerBook.Timer>) {
        val app = context.applicationContext
        save(app)
        schedule(app)
        UiHolder.ui?.refreshTimers()
        for (t in timers) {
            KioskService.event(
                "timer",
                JSONObject().put("type", type).put("id", t.id).put("label", t.label).put("seconds", t.seconds),
            )
        }
        KioskService.publishNow()
    }

    /** Next deadline on the main looper and as an exact wake-up alarm; ring loop and wake lock. */
    private fun schedule(context: Context) {
        published = book.all
        main.removeCallbacks(tick)
        val next = book.nextDeadline()
        val pending = alarmIntent(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (next == null) {
            am.cancel(pending)
        } else {
            val delay = (next - SystemClock.elapsedRealtime()).coerceAtLeast(0)
            main.postDelayed(tick, delay + 20)
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, next, pending) }
                .onFailure { KioskLog.w("timer", "alarme exacte refusée : ${it.message}") }
        }
        main.removeCallbacks(ring)
        if (book.isRinging()) {
            acquireWakeLock(context)
            main.post(ring)
        } else {
            releaseWakeLock()
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock(context: Context) {
        if (wakeLock?.isHeld == true) return
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tabkiosk:timer").apply {
            setReferenceCounted(false)
            acquire(TimerBook.RING_MS + 10_000)
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, ALARM_REQUEST, Intent(context, TimerAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** `commit()`: a profile switch kills the process right after the command. */
    private fun save(context: Context) {
        val now = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        val array = JSONArray()
        for (t in book.all) {
            array.put(
                JSONObject().put("id", t.id).put("label", t.label).put("seconds", t.seconds)
                    .put("state", t.state.wire).put("remainingMs", t.remainingMs)
                    .put("endsAtWall", wall + t.endsAt - now).put("ringSinceWall", wall + t.ringSince - now),
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LIST, array.toString()).commit()
    }
}

/** FEAT-037: exact alarm at the end of a timer, so it rings even when the CPU sleeps. */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Timers.init(context)
        Timers.evaluate(context)
    }
}
