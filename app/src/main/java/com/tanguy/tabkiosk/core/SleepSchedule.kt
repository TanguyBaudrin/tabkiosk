package com.tanguy.tabkiosk.core

import android.content.Context
import android.os.SystemClock
import java.util.Calendar

/**
 * FEAT-007: programmable sleep, evaluated by KioskService every 30 s on the main thread.
 *
 * - Time range (`sleep_start`–`sleep_end`, may cross midnight): the screen is turned off when
 *   the range starts (or when the service starts inside it) and back on when it ends. Only
 *   transitions act, so a manual `screenOn` during the night is respected until the next start.
 * - Idle (`idle_sleep_min`): outside the range, the screen is turned off after N minutes
 *   without touch or wake command; once per idle period.
 */
object SleepSchedule {

    private var lastInRange: Boolean? = null
    private var idleSlept = false

    /** Pure: is [now] (minutes since midnight) inside [start, end)? start == end ⇒ never. */
    fun inRange(now: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> now in start until end
        else -> now >= start || now < end
    }

    fun evaluate(context: Context) {
        val config = ConfigStore(context)
        val start = ConfigStore.minutesOf(config.sleepStart)
        val end = ConfigStore.minutesOf(config.sleepEnd)
        val inRange = if (start != null && end != null) {
            val cal = Calendar.getInstance()
            inRange(cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE), start, end)
        } else {
            false
        }

        val previous = lastInRange
        lastInRange = inRange
        // First evaluation (service start, e.g. reboot at night) counts as entering the range.
        if (previous != inRange && (previous != null || inRange)) {
            if (inRange) {
                KioskLog.i("sleep", "début de plage ${config.sleepStart} : écran éteint")
                ScreenControl.off(context)
            } else {
                KioskLog.i("sleep", "fin de plage ${config.sleepEnd} : écran rallumé")
                ScreenControl.on(context)
            }
            return
        }

        val idleMin = config.idleSleepMin
        if (idleMin <= 0 || inRange || idleSlept) return
        if (!ScreenControl.isInteractive(context)) return
        val idleMs = SystemClock.elapsedRealtime() - KioskRuntime.lastInteraction
        if (idleMs >= idleMin * 60_000L) {
            idleSlept = true
            KioskLog.i("sleep", "inactif depuis $idleMin min : écran éteint")
            ScreenControl.off(context)
        }
    }

    /** Touch, wake command or screen turned on: restart the idle period. */
    fun onInteraction() {
        KioskRuntime.lastInteraction = SystemClock.elapsedRealtime()
        idleSlept = false
    }
}
