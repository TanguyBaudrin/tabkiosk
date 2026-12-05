package com.tanguy.tabkiosk.core

import com.tanguy.tabkiosk.core.Replies.Kind
import com.tanguy.tabkiosk.core.Replies.Reply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** FEAT-038: spoken replies with variations. */
class RepliesTest {

    @Test fun everyKindHasTenDistinctShortSentences() {
        for (kind in Kind.entries) {
            val templates = Replies.TEMPLATES.getValue(kind)
            assertTrue("$kind: ${templates.size}", templates.size >= 10)
            assertEquals("$kind has duplicates", templates.size, templates.toSet().size)
            for (t in templates) {
                assertEquals("$kind « $t »", kind in Replies.WITH_SUBJECT, "{s}" in t)
                assertTrue("« $t » too long", t.length <= 48)
            }
        }
    }

    @Test fun renderElidesAndCapitalises() {
        assertEquals("Minuteur de cinq minutes", Replies.render("Minuteur de {s}", "cinq minutes"))
        assertEquals("Minuteur d'une minute", Replies.render("Minuteur de {s}", "une minute"))
        assertEquals("Minuteur d'un quart d'heure lancé", Replies.render("Minuteur de {s} lancé", "un quart d'heure"))
        assertEquals("Fin du minuteur d'une heure 30 minutes", Replies.render("Fin du minuteur de {s}", "1 heure 30 minutes"))
        assertEquals("Minuteur de 15 minutes fini", Replies.render("Minuteur de {s} fini", "15 minutes"))
        assertEquals("Cinq minutes, c'est parti", Replies.render("{s}, c'est parti", "cinq minutes"))
        assertEquals("D'accord", Replies.render("D'accord", null))
    }

    @Test fun pickerNeverRepeatsRecentSentencesAndUsesThemAll() {
        val picker = Replies.Picker(Random(42))
        val said = ArrayList<String>()
        repeat(500) { said += picker.pick(Reply(Kind.OK)) }
        for (i in said.indices) {
            for (back in 1..picker.memory) if (i - back >= 0) assertFalse("repeat at $i", said[i] == said[i - back])
        }
        assertEquals(Replies.TEMPLATES.getValue(Kind.OK).toSet(), said.toSet())
    }

    @Test fun pickerKeepsOneMemoryPerKind() {
        val picker = Replies.Picker(Random(7))
        repeat(100) {
            val reply = picker.pick(Reply(Kind.TIMER_STARTED, "cinq minutes"))
            assertTrue(reply, "cinq minutes" in reply.lowercase())
            assertFalse(reply, "{s}" in reply)
            picker.pick(Reply(Kind.NOT_UNDERSTOOD))
        }
    }
}
