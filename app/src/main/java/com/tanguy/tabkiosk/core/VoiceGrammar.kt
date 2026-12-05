package com.tanguy.tabkiosk.core

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.util.Locale

/**
 * Pure logic of the voice feature (v0.4.0): closed grammar, wake word, decisions on a
 * recognised text, and the vocabulary of a Vosk model. No Android or Vosk dependency,
 * tested on the JVM.
 *
 * Grammar format (`voice_grammar`), one phrase per line:
 * ```
 * # comment
 * recharge la page | {"cmd":"reload"}
 * allume la lumière
 * ```
 * The optional part after `|` is a command run on the tablet through [CommandRouter].
 * A phrase without command is only published (`voice` event) for the home automation.
 */
object VoiceGrammar {

    const val DEFAULT_WAKE = "hey jarvis"
    const val MAX_PHRASES = 50
    const val MAX_PHRASE_LENGTH = 64
    const val MAX_WAKE_WORDS = 4
    const val UNK = "[unk]"

    val DEFAULT_GRAMMAR: String = listOf(
        "# Une phrase par ligne. Après « | » : commande exécutée sur la tablette (facultatif).",
        "# Sans commande, la phrase est seulement publiée (événement voice) pour la domotique.",
        "recharge la page | {\"cmd\":\"reload\"}",
        "page d'accueil | {\"cmd\":\"home\"}",
        "éteins l'écran | {\"cmd\":\"screenOff\"}",
        "coupe le son | {\"cmd\":\"mute\"}",
        "remets le son | {\"cmd\":\"unmute\"}",
        "allume la lumière",
        "éteins la lumière",
        "allume le salon",
        "éteins le salon",
        "ouvre les volets",
        "ferme les volets",
        "bonne nuit",
        "je pars",
        "je suis rentré",
        "quelle heure est-il",
    ).joinToString("\n")

    /** [reply] replaces the generic confirmation when `voice_reply` is on (built-in timer phrases, FEAT-037/038). */
    data class Phrase(val text: String, val command: String?, val reply: Replies.Reply? = null)

    /**
     * User phrases first, then the [builtIn] ones whose text is not already taken: a user
     * phrase always wins (FEAT-037).
     */
    fun merge(user: List<Phrase>, builtIn: List<Phrase>): List<Phrase> {
        val taken = user.mapTo(HashSet()) { it.text }
        return user + builtIn.filter { taken.add(it.text) }
    }

    data class Parsed(val phrases: List<Phrase>, val errors: List<String>)

    /** Outcome of a final recognition result. */
    sealed class Decision {
        /** Silence, noise or `[unk]`: nothing to do. */
        object Nothing : Decision()
        /** The wake word alone: open the command window. */
        object Wake : Decision()
        /** A grammar phrase, said after the wake word (same breath or in the window). */
        data class Command(val phrase: Phrase) : Decision()
        /** Wake word followed by something outside the grammar, or confidence too low. */
        data class Rejected(val text: String) : Decision()
    }

    private val ALLOWED = Regex("^[\\p{L}' -]+$")
    private val SPACES = Regex("\\s+")

    /** Lower case, typographic apostrophe → `'`, single spaces. Vosk vocabularies use `'`. */
    fun normalize(text: String): String =
        text.replace('’', '\'').replace('ʼ', '\'')
            .lowercase(Locale.FRENCH).trim().replace(SPACES, " ")

    /** Null if valid, else a message. 1 to [MAX_WAKE_WORDS] words, letters only. */
    fun validateWake(wake: String): String? {
        val w = normalize(wake)
        return when {
            w.isEmpty() -> "wake word is empty"
            !ALLOWED.matches(w) -> "wake word: letters, apostrophe and hyphen only"
            w.split(' ').size > MAX_WAKE_WORDS -> "wake word: $MAX_WAKE_WORDS words max"
            else -> null
        }
    }

    fun parse(text: String): Parsed {
        val phrases = ArrayList<Phrase>()
        val errors = ArrayList<String>()
        text.lineSequence().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val bar = line.indexOf('|')
            val phrase = normalize(if (bar < 0) line else line.substring(0, bar))
            val command = if (bar < 0) null else line.substring(bar + 1).trim().ifEmpty { null }
            val n = i + 1
            when {
                phrase.isEmpty() -> errors += "line $n: empty phrase"
                phrase.length > MAX_PHRASE_LENGTH -> errors += "line $n: phrase longer than $MAX_PHRASE_LENGTH"
                !ALLOWED.matches(phrase) -> errors += "line $n: letters, apostrophe and hyphen only"
                phrases.any { it.text == phrase } -> errors += "line $n: duplicate phrase"
                command != null && !(command.startsWith("{") && command.endsWith("}")) ->
                    errors += "line $n: command must be a JSON object"
                else -> phrases += Phrase(phrase, command)
            }
        }
        if (phrases.size > MAX_PHRASES) errors += "more than $MAX_PHRASES phrases"
        return Parsed(phrases, errors)
    }

    /**
     * First recogniser: the wake word alone, the wake word followed by each phrase (said
     * in one breath), and `[unk]` so that anything else is not forced into the grammar.
     */
    fun wakeGrammar(wake: String, phrases: List<Phrase>): String {
        val w = normalize(wake)
        return jsonArray(listOf(w) + phrases.map { "$w ${it.text}" } + UNK)
    }

    /** Second recogniser, used during the command window after a lone wake word. */
    fun commandGrammar(phrases: List<Phrase>): String = jsonArray(phrases.map { it.text } + UNK)

    /** Every word the grammar needs, to be checked against the model vocabulary. */
    fun words(wake: String, phrases: List<Phrase>): Set<String> =
        (listOf(normalize(wake)) + phrases.map { it.text })
            .flatMap { it.split(' ') }.filter { it.isNotEmpty() }.toSortedSet()

    /**
     * Decision on a final result. [afterWake] is true in the command window, where the
     * wake word is no longer expected. [confidences] are Vosk's per-word confidences (0-1),
     * in the order of the words of [text] (missing ones count as 1); [threshold] is 0-1.
     *
     * Vosk's runtime grammar is not strict (it can return « je hey ferme les volets »), so
     * the text must be exactly the wake word, optionally followed by a phrase. A wake word
     * heard with low confidence is ignored silently: ordinary speech mentioning « Jarvis »
     * must not answer « Je n'ai pas compris ».
     */
    fun decide(
        text: String,
        wake: String,
        phrases: List<Phrase>,
        afterWake: Boolean,
        confidences: List<Double>,
        threshold: Double,
    ): Decision {
        val t = normalize(text)
        if (t.isEmpty() || t == UNK) return Decision.Nothing
        val w = normalize(wake)
        val wakeWords = if (afterWake) 0 else w.split(' ').size
        val rest = when {
            afterWake -> t
            t == w -> ""
            t.startsWith("$w ") -> t.substring(w.length + 1)
            else -> return Decision.Nothing // speech without the wake word: ignored
        }
        fun conf(i: Int) = confidences.getOrElse(i) { 1.0 }
        if ((0 until wakeWords).any { conf(it) < threshold }) return Decision.Nothing
        if (rest.isEmpty()) return Decision.Wake
        val restWords = rest.split(' ').size
        if ((wakeWords until wakeWords + restWords).any { conf(it) < threshold }) return Decision.Rejected(t)
        val phrase = phrases.firstOrNull { it.text == rest } ?: return Decision.Rejected(t)
        return Decision.Command(phrase)
    }

    fun jsonArray(items: List<String>): String = items.joinToString(",", "[", "]") { s ->
        buildString {
            append('"')
            for (c in s) {
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    else -> if (c < ' ') append(' ') else append(c)
                }
            }
            append('"')
        }
    }

    // ------------------------------------------------------------ vocabulary

    /** OpenFst `SymbolTable` magic number, written little-endian in `Gr.fst`. */
    private const val SYMBOL_MAGIC = 2125658996
    private const val MAX_SYMBOL_BYTES = 512

    /**
     * Words of a Vosk model, read from the symbol table embedded in `graph/Gr.fst` (small
     * models have no `words.txt`). Streams the file once; [sink] receives each word.
     * Throws if no symbol table is found.
     */
    fun readSymbols(input: InputStream, sink: (String) -> Unit) {
        val data = DataInputStream(input.buffered(64 * 1024))
        // Find the magic number (little-endian bytes 74 FB B2 7E).
        val magic = byteArrayOf(0x74, 0xFB.toByte(), 0xB2.toByte(), 0x7E)
        var matched = 0
        while (matched < 4) {
            val b = data.read()
            if (b < 0) throw EOFException("no symbol table")
            matched = when {
                b.toByte() == magic[matched] -> matched + 1
                b.toByte() == magic[0] -> 1
                else -> 0
            }
        }
        readString(data) // table name
        readLong(data) // available key
        val size = readLong(data)
        require(size in 1..10_000_000) { "invalid symbol table size" }
        for (i in 0 until size) {
            sink(readString(data))
            readLong(data) // key
        }
    }

    /** Words of [needed] absent from [vocabulary] (one word per line). */
    fun missingWords(needed: Set<String>, vocabulary: Sequence<String>): Set<String> {
        val left = needed.toMutableSet()
        for (word in vocabulary) {
            left.remove(word)
            if (left.isEmpty()) break
        }
        return left
    }

    private fun readInt(data: DataInputStream): Int = Integer.reverseBytes(data.readInt())

    private fun readLong(data: DataInputStream): Long = java.lang.Long.reverseBytes(data.readLong())

    private fun readString(data: DataInputStream): String {
        val n = readInt(data)
        require(n in 0..MAX_SYMBOL_BYTES) { "invalid symbol length" }
        val bytes = ByteArray(n)
        data.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}
