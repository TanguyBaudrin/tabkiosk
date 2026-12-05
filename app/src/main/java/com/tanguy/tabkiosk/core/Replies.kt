package com.tanguy.tabkiosk.core

import kotlin.random.Random

/**
 * FEAT-038: spoken replies with variations. Each [Kind] has about ten short sentences; a
 * [Picker] draws one at random but never one of the last [Picker.memory] said for that kind.
 * Pure logic, tested on the JVM. [say] keeps one shared picker: call it on the main thread.
 *
 * `{s}` is the subject: a spoken duration (« cinq minutes », « 5 minutes ») or a timer label.
 */
object Replies {

    enum class Kind { OK, FAILED, NOT_UNDERSTOOD, TIMER_STARTED, TIMER_PAUSED, TIMER_RESUMED, TIMER_STOPPED, TIMER_DONE, TIMER_DONE_NAMED }

    data class Reply(val kind: Kind, val subject: String? = null)

    /** Kinds whose sentences need a subject. */
    val WITH_SUBJECT = setOf(Kind.TIMER_STARTED, Kind.TIMER_DONE, Kind.TIMER_DONE_NAMED)

    val TEMPLATES: Map<Kind, List<String>> = mapOf(
        Kind.OK to listOf(
            "D'accord", "C'est fait", "Ça marche", "Très bien", "Entendu",
            "C'est noté", "Et voilà", "Pas de souci", "Bien reçu", "C'est parti",
        ),
        Kind.FAILED to listOf(
            "Je n'ai pas pu le faire", "Ça n'a pas marché", "Désolé, ça n'a pas fonctionné",
            "Impossible pour le moment", "Oups, il y a eu un souci", "Je n'y arrive pas",
            "Ça a échoué", "Désolé, je n'ai pas réussi", "Quelque chose a coincé", "Ça ne veut pas, désolé",
        ),
        Kind.NOT_UNDERSTOOD to listOf(
            "Je n'ai pas compris", "Pardon ?", "Tu peux répéter ?", "Je n'ai pas saisi", "Comment ?",
            "Désolé, je n'ai pas compris", "Tu peux le redire ?", "Je ne connais pas cette phrase",
            "Excuse-moi, tu disais ?", "Je n'ai pas bien entendu",
        ),
        Kind.TIMER_STARTED to listOf(
            "Minuteur de {s}", "C'est parti pour {s}", "Minuteur de {s} lancé", "{s}, c'est parti",
            "Je lance {s}", "D'accord, {s}", "Top départ, {s}", "Je te préviens dans {s}",
            "Va pour {s}", "{s} au compteur",
        ),
        Kind.TIMER_PAUSED to listOf(
            "Minuteur en pause", "Je mets en pause", "Pause", "C'est en pause", "Minuteur suspendu",
            "Je fige le minuteur", "On fait une pause", "Le minuteur attend", "En pause", "Décompte suspendu",
        ),
        Kind.TIMER_RESUMED to listOf(
            "Minuteur relancé", "C'est reparti", "Je relance", "On reprend", "Le décompte reprend",
            "Et c'est reparti", "Minuteur reparti", "Je reprends le minuteur", "Reprise du minuteur", "Ça repart",
        ),
        Kind.TIMER_STOPPED to listOf(
            "Minuteur arrêté", "Minuteur annulé", "C'est arrêté", "J'arrête le minuteur", "Plus de minuteur",
            "Le minuteur est coupé", "Je coupe le minuteur", "Minuteur supprimé", "C'est annulé", "Stop, c'est fait",
        ),
        Kind.TIMER_DONE to listOf(
            "Minuteur de {s} terminé", "Le minuteur de {s} est terminé", "Fin du minuteur de {s}",
            "Ton minuteur de {s} a sonné", "Temps écoulé pour le minuteur de {s}", "Minuteur de {s} fini",
            "Ça y est, le minuteur de {s} est fini", "Attention, minuteur de {s} terminé",
            "Hop, minuteur de {s} terminé", "Le minuteur de {s} vient de se terminer",
        ),
        Kind.TIMER_DONE_NAMED to listOf(
            "Minuteur {s} terminé", "Le minuteur {s} est terminé", "Fin du minuteur {s}",
            "Ton minuteur {s} a sonné", "Temps écoulé pour {s}", "{s}, c'est l'heure", "C'est l'heure pour {s}",
            "Minuteur {s} fini", "Attention, minuteur {s} terminé", "Le minuteur {s} vient de se terminer",
        ),
    )

    /** « de un/une/1 » is elided (« d'une minute »); 1 heure/minute/seconde is feminine. */
    private val ELISION = Regex("""\bde (un|une|1) """)

    /** Puts [subject] in [template], elides « de », capitalises the first letter. */
    fun render(template: String, subject: String?): String {
        val filled = template.replace("{s}", subject.orEmpty())
        val elided = ELISION.replace(filled) { m ->
            "d'" + (if (m.groupValues[1] == "1") "une" else m.groupValues[1]) + " "
        }
        return elided.replaceFirstChar { it.uppercaseChar() }
    }

    class Picker(private val random: Random = Random.Default, val memory: Int = 3) {
        private val recent = HashMap<Kind, ArrayDeque<Int>>()

        fun pick(reply: Reply): String {
            val templates = TEMPLATES.getValue(reply.kind)
            val last = recent.getOrPut(reply.kind) { ArrayDeque() }
            val choices = templates.indices.filter { it !in last }
            val index = choices[random.nextInt(choices.size)]
            last.addLast(index)
            while (last.size > minOf(memory, templates.size - 1)) last.removeFirst()
            return render(templates[index], reply.subject)
        }
    }

    private val shared = Picker()

    /** Main thread only. */
    fun say(reply: Reply): String = shared.pick(reply)

    fun say(kind: Kind, subject: String? = null): String = say(Reply(kind, subject))
}
