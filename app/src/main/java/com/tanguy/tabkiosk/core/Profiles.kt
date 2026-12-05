package com.tanguy.tabkiosk.core

import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * FEAT-034: a browsing profile. Index 0 is the shared profile ("Commun"), always present,
 * without PIN; 1..[Profiles.COUNT] are the configurable slots. Only the WebView data
 * (cookies, localStorage, IndexedDB) differs between profiles.
 */
data class Profile(val index: Int, val name: String, val hasPin: Boolean)

/** Pure helpers for profiles, testable on the JVM. */
object Profiles {

    const val COUNT = 5
    const val MAX_NAME = 16
    const val DEFAULT_NAME = "Commun"

    private val PIN_RE = Regex("^\\d{4}$")
    private val HASH_RE = Regex("^[0-9a-f]{32}:[0-9a-f]{64}$")
    private val random = SecureRandom()

    fun isValidPin(pin: String): Boolean = PIN_RE.matches(pin)

    /** Stored form of a PIN hash: empty (no PIN) or `salt:sha256` in hex. */
    fun isValidPinHash(stored: String): Boolean = stored.isEmpty() || HASH_RE.matches(stored)

    /** `salt:sha256(salt + pin)` in hex; a random salt when [salt] is null. */
    fun hashPin(pin: String, salt: ByteArray? = null): String {
        val s = salt ?: ByteArray(16).also { random.nextBytes(it) }
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(s)
            update(pin.toByteArray(Charsets.UTF_8))
        }.digest()
        return hex(s) + ":" + hex(digest)
    }

    /** True if [pin] matches [stored]. An empty [stored] (no PIN) always matches. */
    fun verifyPin(pin: String, stored: String): Boolean {
        if (stored.isEmpty()) return true
        if (!HASH_RE.matches(stored)) return false
        val salt = unhex(stored.substringBefore(':'))
        return MessageDigest.isEqual(hashPin(pin, salt).toByteArray(), stored.toByteArray())
    }

    /**
     * Null if [name] is acceptable for a user slot, else the reason. An empty name is
     * valid (it clears the slot). [others] are the names of the other slots.
     */
    fun validateName(name: String, others: Collection<String>): String? = when {
        name.isEmpty() -> null
        name.length > MAX_NAME -> "name longer than $MAX_NAME characters"
        name.equals(DEFAULT_NAME, ignoreCase = true) -> "name reserved"
        others.any { it.equals(name, ignoreCase = true) } -> "name already used"
        else -> null
    }

    /** Index of the profile called [name] (case-insensitive), or null. */
    fun indexOf(name: String, profiles: List<Profile>): Int? =
        profiles.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }?.index

    /**
     * Swaps the live WebView data folder [live] so that it belongs to profile [target].
     * Inactive profiles are kept in `[store]/<n>/app_webview`; `[store]/live` records the
     * owner of [live]. Must run before any WebView exists in the process. Returns true if
     * folders were moved. Renames on one file system are atomic; the marker is written
     * last, so an interrupted swap only ever loses nothing or yields an empty profile.
     * When [keep] says the current owner no longer exists (deleted profile), its data is
     * discarded instead of parked.
     */
    fun swapDataDir(live: File, store: File, target: Int, keep: (Int) -> Boolean = { true }): Boolean {
        store.mkdirs()
        val marker = File(store, "live")
        val current = marker.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
        if (current == target) return false
        if (live.exists() && !keep(current)) {
            live.deleteRecursively()
        } else if (live.exists()) {
            val parked = File(File(store, current.toString()), live.name)
            parked.parentFile?.mkdirs()
            if (parked.exists()) parked.deleteRecursively()
            if (!live.renameTo(parked)) throw IllegalStateException("cannot park profile $current")
        }
        val incoming = File(File(store, target.toString()), live.name)
        if (incoming.exists() && !incoming.renameTo(live)) {
            throw IllegalStateException("cannot restore profile $target")
        }
        marker.writeText(target.toString())
        return true
    }

    /** Removes the stored data of profile [index] (never the live folder). */
    fun deleteStored(store: File, index: Int) {
        File(store, index.toString()).deleteRecursively()
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun unhex(s: String): ByteArray =
        ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
