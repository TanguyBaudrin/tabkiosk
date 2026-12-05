package com.tanguy.tabkiosk.core

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Vosk model on disk (v0.4.0, FR-VOI-08). Downloaded on demand from `voice_model_url`,
 * checked against `voice_model_sha256` (mandatory: the model is parsed by native code),
 * unzipped into `filesDir/voice/model`, then its vocabulary is extracted to
 * `filesDir/voice/vocab.txt`. Runs on the caller's thread (the voice thread).
 *
 * Only the zip is fetched over the network; no audio ever leaves the device.
 */
object VoiceModel {

    const val DEFAULT_URL = "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip"
    const val DEFAULT_SHA256 = "cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad"

    private const val MAX_ZIP_BYTES = 300L * 1024 * 1024
    private const val MAX_UNZIPPED_BYTES = 600L * 1024 * 1024
    private const val ZIP_NAME = "voice-model.zip"

    private fun root(context: Context) = File(context.filesDir, "voice")
    fun modelDir(context: Context) = File(root(context), "model")
    fun vocabFile(context: Context) = File(root(context), "vocab.txt")
    private fun marker(context: Context) = File(root(context), "model.sha256")

    /** True when the installed model is the one configured by [sha256]. */
    fun isInstalled(context: Context, sha256: String): Boolean =
        File(modelDir(context), "am/final.mdl").isFile && vocabFile(context).isFile &&
            runCatching { marker(context).readText().trim() }.getOrNull() == sha256.lowercase()

    /** Downloads, checks and installs the model. Throws with a short message on failure. */
    fun install(context: Context, url: String, sha256: String, cancelled: () -> Boolean, progress: (String) -> Unit) {
        val expected = sha256.trim().lowercase()
        require(isValidSha256(expected)) { "voice_model_sha256 must be 64 hex characters" }
        require(isValidUrl(url)) { "voice_model_url must be http(s)" }
        val zip = File(context.cacheDir, ZIP_NAME)
        val dir = root(context).apply { mkdirs() }
        val staging = File(dir, "staging")
        try {
            progress("downloading")
            val actual = download(url.trim(), zip, cancelled)
            if (actual != expected) throw IllegalStateException("sha256 mismatch")
            progress("unpacking")
            staging.deleteRecursively()
            if (cancelled()) throw InterruptedException()
            unzip(zip, staging, cancelled)
            zip.delete()
            val model = findModelRoot(staging) ?: throw IllegalStateException("not a Vosk model (am/final.mdl missing)")
            val vocab = File(dir, "vocab.txt.tmp")
            extractVocabulary(model, vocab)
            // Swap in: old model removed only once the new one is complete.
            marker(context).delete()
            modelDir(context).deleteRecursively()
            if (!model.renameTo(modelDir(context))) throw IllegalStateException("cannot move model")
            if (!vocab.renameTo(vocabFile(context))) throw IllegalStateException("cannot move vocabulary")
            marker(context).writeText(expected)
            KioskLog.i("voice", "modèle installé")
        } finally {
            zip.delete()
            staging.deleteRecursively()
        }
    }

    /** Words of the grammar absent from the installed model; empty if unknown. */
    fun missingWords(context: Context, needed: Set<String>): Set<String> {
        val file = vocabFile(context)
        if (!file.isFile) return emptySet()
        return file.bufferedReader().useLines { VoiceGrammar.missingWords(needed, it) }
    }

    fun isValidSha256(value: String): Boolean = Regex("^[0-9a-f]{64}$").matches(value.trim().lowercase())

    fun isValidUrl(value: String): Boolean = value.trim().let {
        (it.startsWith("https://") || it.startsWith("http://")) && it.length > 8
    }

    /** Returns the SHA-256 of what was written. */
    private fun download(url: String, target: File, cancelled: () -> Boolean): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            if (connection.contentLengthLong > MAX_ZIP_BYTES) throw IllegalStateException("model too large")
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            DigestInputStream(connection.inputStream, digest).use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled()) throw InterruptedException()
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_ZIP_BYTES) throw IllegalStateException("model too large")
                        output.write(buffer, 0, n)
                    }
                }
            }
            KioskLog.i("voice", "modèle téléchargé : ${total / 1024} Ko")
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            connection.disconnect()
        }
    }

    /** Refuses entries escaping [target] (zip slip) and bounds the unpacked size. */
    private fun unzip(zip: File, target: File, cancelled: () -> Boolean) {
        val base = target.canonicalFile
        base.mkdirs()
        var total = 0L
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (cancelled()) throw InterruptedException()
                val out = File(base, entry.name).canonicalFile
                if (!out.path.startsWith(base.path + File.separator)) throw IllegalStateException("invalid zip entry")
                if (entry.isDirectory) {
                    out.mkdirs()
                    continue
                }
                out.parentFile?.mkdirs()
                out.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_UNZIPPED_BYTES) throw IllegalStateException("model too large")
                        output.write(buffer, 0, n)
                    }
                }
            }
        }
    }

    /** The model may sit at the root of the zip or in one top-level folder. */
    private fun findModelRoot(dir: File): File? {
        if (File(dir, "am/final.mdl").isFile) return dir
        return dir.listFiles()?.firstOrNull { it.isDirectory && File(it, "am/final.mdl").isFile }
    }

    /** `graph/words.txt` (large models) or the symbol table of `graph/Gr.fst` (small ones). */
    private fun extractVocabulary(model: File, target: File) {
        val words = File(model, "graph/words.txt")
        target.bufferedWriter().use { out ->
            if (words.isFile) {
                words.bufferedReader().useLines { lines ->
                    lines.forEach { line -> out.write(line.substringBefore(' ')); out.write("\n") }
                }
            } else {
                val fst = File(model, "graph/Gr.fst")
                if (!fst.isFile) throw IllegalStateException("no vocabulary in model")
                fst.inputStream().use { input -> VoiceGrammar.readSymbols(input) { out.write(it); out.write("\n") } }
            }
        }
    }
}
