package com.tanguy.tabkiosk.core

/**
 * FEAT-037: the timers and their transitions, without Android. Times are milliseconds of a
 * monotonic clock given by the caller (`SystemClock.elapsedRealtime()` at runtime), so the
 * logic is tested on the JVM. Not thread-safe: [Timers] uses it on the main thread only.
 *
 * States: `running` → (end reached) `ringing` → removed when stopped or after [RING_MS];
 * `running` ⇄ `paused`; any state → removed by `stop`.
 */
class TimerBook {

    enum class State(val wire: String) { RUNNING("running"), PAUSED("paused"), RINGING("ringing") }

    /**
     * [endsAt] is meaningful while running, [remainingMs] while paused, [ringSince] while
     * ringing.
     */
    data class Timer(
        val id: Int,
        val label: String,
        val seconds: Int,
        val state: State,
        val endsAt: Long = 0,
        val remainingMs: Long = 0,
        val ringSince: Long = 0,
    ) {
        fun remaining(now: Long): Long = when (state) {
            State.RUNNING -> (endsAt - now).coerceAtLeast(0)
            State.PAUSED -> remainingMs
            State.RINGING -> 0
        }
    }

    /** Validation failure: no change was made. */
    class Refused(message: String) : Exception(message)

    private val timers = ArrayList<Timer>()
    private var nextId = 1

    val all: List<Timer> get() = timers.toList()

    fun isEmpty(): Boolean = timers.isEmpty()

    fun start(seconds: Int, label: String?, now: Long): Timer {
        if (seconds !in 1..MAX_SECONDS) throw Refused("seconds must be 1-$MAX_SECONDS")
        val name = label?.trim().orEmpty().ifEmpty { TimerGrammar.label(seconds) }
        if (name.length > MAX_LABEL) throw Refused("label longer than $MAX_LABEL")
        if (timers.size >= MAX_TIMERS) throw Refused("too many timers (max $MAX_TIMERS)")
        val timer = Timer(nextId++, name, seconds, State.RUNNING, endsAt = now + seconds * 1000L)
        timers += timer
        return timer
    }

    /** Pauses [id], or every running timer. Idempotent for a timer already paused. */
    fun pause(id: Int?, now: Long): List<Timer> = change(id, State.RUNNING, "no running timer") {
        if (it.state != State.RUNNING) it else it.copy(state = State.PAUSED, remainingMs = it.remaining(now))
    }

    /** Resumes [id], or every paused timer. Idempotent for a timer already running. */
    fun resume(id: Int?, now: Long): List<Timer> = change(id, State.PAUSED, "no paused timer") {
        if (it.state != State.PAUSED) it else it.copy(state = State.RUNNING, endsAt = now + it.remainingMs)
    }

    /**
     * Removes [id]. Without id: the ringing timers if any (« stop » silences the alarm and
     * keeps the others), else every timer. Returns the removed timers.
     */
    fun stop(id: Int?): List<Timer> {
        val targets = when {
            id != null -> listOf(find(id))
            timers.any { it.state == State.RINGING } -> timers.filter { it.state == State.RINGING }
            timers.isEmpty() -> throw Refused("no timer")
            else -> timers.toList()
        }
        timers.removeAll(targets.toSet())
        return targets
    }

    /** Running timers whose end is reached start ringing; returns them. */
    fun due(now: Long): List<Timer> {
        val done = ArrayList<Timer>()
        for (i in timers.indices) {
            val t = timers[i]
            if (t.state == State.RUNNING && t.endsAt <= now) {
                timers[i] = t.copy(state = State.RINGING, ringSince = now)
                done += timers[i]
            }
        }
        return done
    }

    /** Ringing timers nobody stopped within [RING_MS] are removed; returns them. */
    fun expire(now: Long): List<Timer> {
        val old = timers.filter { it.state == State.RINGING && now - it.ringSince >= RING_MS }
        timers.removeAll(old.toSet())
        return old
    }

    fun isRinging(): Boolean = timers.any { it.state == State.RINGING }

    /** Next instant at which [due] or [expire] has something to do, null if none. */
    fun nextDeadline(): Long? = timers.mapNotNull {
        when (it.state) {
            State.RUNNING -> it.endsAt
            State.RINGING -> it.ringSince + RING_MS
            State.PAUSED -> null
        }
    }.minOrNull()

    /** Restores a timer saved before a process restart, keeping its id. */
    fun restore(timer: Timer) {
        if (timers.size >= MAX_TIMERS || timers.any { it.id == timer.id }) return
        timers += timer
        nextId = maxOf(nextId, timer.id + 1)
    }

    private fun find(id: Int): Timer = timers.firstOrNull { it.id == id } ?: throw Refused("timer $id not found")

    private fun change(id: Int?, from: State, none: String, transform: (Timer) -> Timer): List<Timer> {
        val targets = if (id != null) listOf(find(id)) else timers.filter { it.state == from }
        if (targets.isEmpty()) throw Refused(none)
        val ids = targets.map { it.id }.toSet()
        for (i in timers.indices) if (timers[i].id in ids) timers[i] = transform(timers[i])
        return timers.filter { it.id in ids }
    }

    companion object {
        const val MAX_TIMERS = 5
        const val MAX_SECONDS = 24 * 3600
        const val MAX_LABEL = 32
        /** An unattended alarm rings for 2 minutes, then the timer is removed. */
        const val RING_MS = 2 * 60_000L
    }
}
