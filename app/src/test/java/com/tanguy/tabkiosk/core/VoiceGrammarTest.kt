package com.tanguy.tabkiosk.core

import com.tanguy.tabkiosk.core.VoiceGrammar.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** v0.4.0: closed grammar, wake word and vocabulary (FEAT-025, FEAT-026, FEAT-029). */
class VoiceGrammarTest {

    private val grammar = VoiceGrammar.parse(
        """
        # commentaire
        Recharge   la page | {"cmd":"reload"}
        allume la lumière
        éteins l’écran
        """.trimIndent(),
    )
    private val phrases = grammar.phrases
    private val wake = "hey jarvis"

    @Test fun parseNormalisesAndKeepsCommands() {
        assertTrue(grammar.errors.isEmpty())
        assertEquals(listOf("recharge la page", "allume la lumière", "éteins l'écran"), phrases.map { it.text })
        assertEquals("{\"cmd\":\"reload\"}", phrases[0].command)
        assertNull(phrases[1].command)
    }

    @Test fun parseReportsErrors() {
        val bad = VoiceGrammar.parse("allume\nallume\nvolume 30\n| {\"cmd\":\"x\"}\nfoo | cmd")
        assertEquals(4, bad.errors.size)
        assertEquals(listOf("allume"), bad.phrases.map { it.text })
        val many = VoiceGrammar.parse((1..VoiceGrammar.MAX_PHRASES + 1).joinToString("\n") { "phrase " + "a".repeat(it) })
        assertFalse(many.errors.isEmpty())
    }

    @Test fun defaultGrammarIsValid() {
        val parsed = VoiceGrammar.parse(VoiceGrammar.DEFAULT_GRAMMAR)
        assertTrue(parsed.errors.toString(), parsed.errors.isEmpty())
        assertTrue(parsed.phrases.size >= 10)
        assertNull(VoiceGrammar.validateWake(VoiceGrammar.DEFAULT_WAKE))
    }

    @Test fun wakeValidation() {
        assertNull(VoiceGrammar.validateWake("  Hey   Jarvis "))
        assertNotNull(VoiceGrammar.validateWake(""))
        assertNotNull(VoiceGrammar.validateWake("ok 2"))
        assertNotNull(VoiceGrammar.validateWake("un deux trois quatre cinq"))
    }

    @Test fun grammarsAreJsonArraysWithUnk() {
        val g = VoiceGrammar.wakeGrammar("Hey Jarvis", phrases.take(1))
        assertEquals("[\"hey jarvis\",\"hey jarvis recharge la page\",\"[unk]\"]", g)
        assertEquals("[\"a\\\"b\",\"[unk]\"]", VoiceGrammar.jsonArray(listOf("a\"b", "[unk]")))
        assertTrue(VoiceGrammar.commandGrammar(phrases).endsWith(",\"[unk]\"]"))
    }

    @Test fun wordsCoverWakeAndPhrases() {
        val words = VoiceGrammar.words(wake, phrases)
        assertTrue(words.containsAll(listOf("hey", "jarvis", "recharge", "l'écran", "lumière")))
    }

    @Test fun decisions() {
        fun d(text: String, after: Boolean = false, conf: List<Double> = emptyList()) =
            VoiceGrammar.decide(text, wake, phrases, after, conf, 0.7)
        assertEquals(Decision.Nothing, d(""))
        assertEquals(Decision.Nothing, d("[unk]"))
        assertEquals(Decision.Nothing, d("allume la lumière")) // no wake word
        assertEquals(Decision.Wake, d("hey jarvis"))
        assertEquals(Decision.Command(phrases[1]), d("hey jarvis allume la lumière", conf = listOf(0.97, 1.0, 1.0, 0.96, 1.0)))
        assertEquals(Decision.Command(phrases[0]), d("recharge la page", after = true))
        assertTrue(d("hey jarvis [unk]") is Decision.Rejected)
        assertTrue(d("allume la lumière", after = true, conf = listOf(1.0, 0.5, 1.0)) is Decision.Rejected)
        assertEquals(Decision.Nothing, d("[unk]", after = true))
    }

    /** Cases measured with the real French model (synthetic speech, 2026-12-05). */
    @Test fun weakWakeIsIgnoredSilently() {
        fun d(text: String, conf: List<Double>) = VoiceGrammar.decide(text, wake, phrases, false, conf, 0.7)
        // « Hier soir, Jarvis et moi… » ⇒ « hey jarvis [unk] », « hey » at 0.56: no answer at all.
        assertEquals(Decision.Nothing, d("hey jarvis [unk]", listOf(0.555, 1.0, 0.888)))
        assertEquals(Decision.Nothing, d("hey jarvis", listOf(0.4, 1.0)))
        // Vosk's grammar is not strict: words around the wake word ⇒ ignored.
        assertEquals(Decision.Nothing, d("je hey ferme les volets je [unk]", listOf(0.92, 0.97, 0.64, 0.55, 0.88, 1.0, 1.0)))
        // Confident wake word, out-of-grammar command ⇒ rejected (answer if enabled).
        assertTrue(d("hey jarvis ferme [unk]", listOf(0.97, 1.0, 1.0, 0.95)) is Decision.Rejected)
    }

    @Test fun symbolTableIsRead() {
        // Header noise, then an OpenFst symbol table: magic, name, available key, size, entries.
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x74, 1, 2, 3, 0x74, 0xFB.toByte(), 0)) // partial magics
        fun int(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun long(v: Long) = out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
        fun str(s: String) = s.toByteArray().let { int(it.size); out.write(it) }
        int(2125658996)
        str("words.txt")
        long(3)
        long(3)
        listOf("<eps>", "jarvis", "l'écran").forEachIndexed { i, w -> str(w); long(i.toLong()) }
        val words = ArrayList<String>()
        VoiceGrammar.readSymbols(ByteArrayInputStream(out.toByteArray())) { words += it }
        assertEquals(listOf("<eps>", "jarvis", "l'écran"), words)
        assertEquals(setOf("hey"), VoiceGrammar.missingWords(setOf("hey", "jarvis"), words.asSequence()))
    }
}
