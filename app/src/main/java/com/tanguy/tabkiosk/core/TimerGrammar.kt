package com.tanguy.tabkiosk.core

/**
 * FEAT-037: built-in voice phrases for the timers, added to the closed grammar when
 * `voice_timers` is on. Pure logic, tested on the JVM.
 *
 * A Vosk grammar has no slot for a number, so every duration is a phrase of its own
 * (~300 phrases): seconds 10-50, minutes 1-60, quarter/half hours and hours 1-4. Every
 * phrase maps to a `timer` command run through [CommandRouter], like a user phrase.
 * Numbers are written as in the Vosk French vocabulary (`vingt-cinq`, `vingt et une`).
 */
object TimerGrammar {

    /** Said before the duration: « minuteur cinq minutes », « mets un minuteur de dix minutes ». */
    val START_PREFIXES = listOf("minuteur", "minuteur de", "lance un minuteur de", "mets un minuteur de")

    val PAUSE_PHRASES = listOf("pause", "pause minuteur", "minuteur en pause", "mets le minuteur en pause")
    val RESUME_PHRASES = listOf("reprends le minuteur", "relance le minuteur", "continue le minuteur")
    val STOP_PHRASES = listOf("stop", "stop minuteur", "arrête le minuteur", "annule le minuteur")

    private val UNITS = listOf(
        "", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix",
        "onze", "douze", "treize", "quatorze", "quinze", "seize", "dix-sept", "dix-huit", "dix-neuf",
    )
    private val TENS = mapOf(2 to "vingt", 3 to "trente", 4 to "quarante", 5 to "cinquante", 6 to "soixante")

    /** French number 1-69 in words; [feminine] gives « une » / « vingt et une ». */
    fun number(n: Int, feminine: Boolean = false): String {
        require(n in 1..69) { "number out of range" }
        val one = if (feminine) "une" else "un"
        if (n == 1) return one
        if (n < 20) return UNITS[n]
        val tens = TENS.getValue(n / 10)
        return when (val r = n % 10) {
            0 -> tens
            1 -> "$tens et $one"
            else -> "$tens-${UNITS[r]}"
        }
    }

    /** Spoken durations and their length in seconds, without duplicate text. */
    fun durations(): List<Pair<String, Int>> {
        val list = ArrayList<Pair<String, Int>>()
        for (s in listOf(10, 15, 20, 30, 40, 45, 50)) list += "${number(s, true)} secondes" to s
        list += "une minute" to 60
        for (m in 2..60) list += "${number(m, true)} minutes" to m * 60
        list += "un quart d'heure" to 15 * 60
        list += "une demi-heure" to 30 * 60
        list += "trois quarts d'heure" to 45 * 60
        list += "une heure" to 3600
        list += "une heure et quart" to 4500
        list += "une heure et demie" to 5400
        for (h in 2..4) list += "${number(h, true)} heures" to h * 3600
        list += "deux heures et demie" to 9000
        return list
    }

    /** `de` + « un »/« une » is elided: « minuteur d'une minute ». */
    private fun join(prefix: String, duration: String): String =
        if (prefix.endsWith(" de") && (duration.startsWith("un ") || duration.startsWith("une "))) {
            prefix.removeSuffix("de") + "d'" + duration
        } else {
            "$prefix $duration"
        }

    /** Every built-in phrase, with its command and its spoken confirmation. */
    fun phrases(): List<VoiceGrammar.Phrase> {
        val list = ArrayList<VoiceGrammar.Phrase>()
        for ((spoken, seconds) in durations()) {
            val command = """{"cmd":"timer","action":"start","seconds":$seconds}"""
            for (prefix in START_PREFIXES) {
                list += VoiceGrammar.Phrase(join(prefix, spoken), command, Replies.Reply(Replies.Kind.TIMER_STARTED, spoken))
            }
        }
        fun control(phrases: List<String>, action: String, reply: Replies.Kind) {
            for (p in phrases) list += VoiceGrammar.Phrase(p, """{"cmd":"timer","action":"$action"}""", Replies.Reply(reply))
        }
        control(PAUSE_PHRASES, "pause", Replies.Kind.TIMER_PAUSED)
        control(RESUME_PHRASES, "resume", Replies.Kind.TIMER_RESUMED)
        control(STOP_PHRASES, "stop", Replies.Kind.TIMER_STOPPED)
        return list
    }

    /** Short label shown on the overlay: « 45 s », « 5 min », « 1 min 30 », « 1 h 30 ». */
    fun label(seconds: Int): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return when {
            h > 0 && m == 0 && s == 0 -> "$h h"
            h > 0 && s == 0 -> "$h h ${"%02d".format(m)}"
            h > 0 -> "$h h ${"%02d".format(m)} min ${"%02d".format(s)}"
            m > 0 && s == 0 -> "$m min"
            m > 0 -> "$m min ${"%02d".format(s)}"
            else -> "$s s"
        }
    }

    /** Duration for the speech synthesis, digits included: « 1 heure 30 minutes ». */
    fun speech(seconds: Int): String {
        fun part(n: Int, unit: String) = if (n == 0) null else "$n $unit${if (n > 1) "s" else ""}"
        return listOfNotNull(
            part(seconds / 3600, "heure"), part(seconds % 3600 / 60, "minute"), part(seconds % 60, "seconde"),
        ).joinToString(" ")
    }

    /** Remaining time for the overlay: `4:05`, `12:00`, `1:02:03`. Rounded up to the second. */
    fun clock(remainingMs: Long): String {
        val total = ((remainingMs.coerceAtLeast(0) + 999) / 1000).toInt()
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
