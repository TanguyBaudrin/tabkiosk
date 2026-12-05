package com.tanguy.tabkiosk.core

import com.tanguy.tabkiosk.core.TimerBook.State
import com.tanguy.tabkiosk.core.VoiceGrammar.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** FEAT-037: timers, their voice phrases and their display. */
class TimersTest {

    private fun refused(block: () -> Unit): String {
        try {
            block()
        } catch (e: TimerBook.Refused) {
            return e.message!!
        }
        fail("expected Refused")
        return ""
    }

    @Test fun numbersInFrench() {
        assertEquals("une", TimerGrammar.number(1, feminine = true))
        assertEquals("dix-sept", TimerGrammar.number(17))
        assertEquals("vingt et une", TimerGrammar.number(21, feminine = true))
        assertEquals("vingt-cinq", TimerGrammar.number(25))
        assertEquals("soixante", TimerGrammar.number(60))
    }

    @Test fun phrasesAreValidAndMapToCommands() {
        val phrases = TimerGrammar.phrases()
        assertEquals("duplicate phrase", phrases.size, phrases.map { it.text }.toSet().size)
        // Same rules as a user grammar line: letters, apostrophe, hyphen, ≤ 64 characters.
        val lines = phrases.joinToString("\n") { it.text }
        val parsed = VoiceGrammar.parse(lines)
        assertEquals(listOf("more than ${VoiceGrammar.MAX_PHRASES} phrases"), parsed.errors)
        assertEquals(phrases.map { it.text }, parsed.phrases.map { it.text }) // already normalised
        val five = phrases.first { it.text == "mets un minuteur de cinq minutes" }
        assertEquals("""{"cmd":"timer","action":"start","seconds":300}""", five.command)
        assertEquals(Replies.Reply(Replies.Kind.TIMER_STARTED, "cinq minutes"), five.reply)
        assertEquals(Replies.Reply(Replies.Kind.TIMER_STOPPED), phrases.first { it.text == "arrête le minuteur" }.reply)
        assertTrue(phrases.any { it.text == "lance un minuteur d'un quart d'heure" })
        assertTrue(phrases.any { it.text == "minuteur vingt et une minutes" })
        assertEquals("""{"cmd":"timer","action":"stop"}""", phrases.first { it.text == "arrête le minuteur" }.command)
    }

    @Test fun voiceDecisionWithBuiltInPhrases() {
        val user = VoiceGrammar.parse("stop | {\"cmd\":\"home\"}\nallume la lumière").phrases
        val all = VoiceGrammar.merge(user, TimerGrammar.phrases())
        // A user phrase wins over a built-in one with the same text.
        assertEquals("{\"cmd\":\"home\"}", all.first { it.text == "stop" }.command)
        assertEquals(1, all.count { it.text == "stop" })
        val d = VoiceGrammar.decide("hey jarvis minuteur dix minutes", "hey jarvis", all, false, emptyList(), 0.7)
        assertTrue(d is Decision.Command)
        assertEquals("""{"cmd":"timer","action":"start","seconds":600}""", (d as Decision.Command).phrase.command)
    }

    @Test fun startValidates() {
        val book = TimerBook()
        assertEquals("seconds must be 1-86400", refused { book.start(0, null, 0) })
        assertEquals("label longer than 32", refused { book.start(60, "x".repeat(33), 0) })
        repeat(TimerBook.MAX_TIMERS) { book.start(60, null, 0) }
        assertEquals("too many timers (max 5)", refused { book.start(60, null, 0) })
        assertEquals(listOf(1, 2, 3, 4, 5), book.all.map { it.id })
        assertEquals("1 min", book.all[0].label)
    }

    @Test fun pauseResumeKeepRemainingTime() {
        val book = TimerBook()
        val t = book.start(300, "Pâtes", 1_000)
        book.pause(null, 61_000)
        assertEquals(State.PAUSED, book.all[0].state)
        assertEquals(240_000, book.all[0].remaining(500_000))
        assertEquals("no running timer", refused { book.pause(null, 70_000) })
        assertEquals(State.PAUSED, book.pause(t.id, 70_000)[0].state) // idempotent with an id
        book.resume(null, 100_000)
        assertEquals(340_000L, book.all[0].endsAt)
        assertEquals("no paused timer", refused { book.resume(null, 100_000) })
        assertEquals("timer 9 not found", refused { book.pause(9, 0) })
    }

    @Test fun ringingThenStopOrExpire() {
        val book = TimerBook()
        book.start(10, null, 0)
        book.start(60, null, 0)
        assertEquals(10_000L, book.nextDeadline())
        assertTrue(book.due(9_999).isEmpty())
        assertEquals(listOf(1), book.due(10_000).map { it.id })
        assertTrue(book.isRinging())
        assertEquals(60_000L, book.nextDeadline())
        // « stop » without id silences the ringing timer and keeps the other.
        assertEquals(listOf(1), book.stop(null).map { it.id })
        assertEquals(listOf(2), book.all.map { it.id })
        book.due(60_000)
        assertEquals(60_000 + TimerBook.RING_MS, book.nextDeadline())
        assertTrue(book.expire(60_000 + TimerBook.RING_MS - 1).isEmpty())
        assertEquals(listOf(2), book.expire(60_000 + TimerBook.RING_MS).map { it.id })
        assertNull(book.nextDeadline())
        assertEquals("no timer", refused { book.stop(null) })
    }

    @Test fun stopWithoutRingingRemovesAll() {
        val book = TimerBook()
        book.start(10, null, 0)
        book.start(20, null, 0)
        assertEquals(2, book.stop(null).size)
        assertTrue(book.isEmpty())
    }

    @Test fun restoreKeepsIdsUnique() {
        val book = TimerBook()
        book.restore(TimerBook.Timer(4, "5 min", 300, State.PAUSED, remainingMs = 1_000))
        book.restore(TimerBook.Timer(4, "doublon", 300, State.PAUSED))
        assertEquals(1, book.all.size)
        assertEquals(5, book.start(60, null, 0).id)
        assertFalse(book.isRinging())
    }

    @Test fun labelsAndClock() {
        assertEquals("45 s", TimerGrammar.label(45))
        assertEquals("5 min", TimerGrammar.label(300))
        assertEquals("1 min 30", TimerGrammar.label(90))
        assertEquals("1 h 30", TimerGrammar.label(5400))
        assertEquals("2 h", TimerGrammar.label(7200))
        assertEquals("1 heure 30 minutes", TimerGrammar.speech(5400))
        assertEquals("1 minute 1 seconde", TimerGrammar.speech(61))
        assertEquals("5:00", TimerGrammar.clock(300_000))
        assertEquals("0:01", TimerGrammar.clock(1))
        assertEquals("1:02:03", TimerGrammar.clock(3_723_000))
        assertEquals("0:00", TimerGrammar.clock(-5))
    }
}
