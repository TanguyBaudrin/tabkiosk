package com.tanguy.tabkiosk.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import com.tanguy.tabkiosk.service.KioskService
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * FEAT-015: APK update driven by HTTP/MQTT.
 *
 * Download (http/https, ≤ [MAX_APK_BYTES]) → optional SHA-256 check → package name, signing
 * certificate and versionCode checks against the installed app → PackageInstaller session.
 * As device owner the install is silent; otherwise Android asks for confirmation on screen.
 * The same signature is mandatory, which keeps the device owner across updates.
 * Progress is in [KioskRuntime.updateStatus], the logs and an MQTT `update` event.
 */
object Updater {

    const val MAX_APK_BYTES = 100L * 1024 * 1024
    private const val APK_NAME = "update.apk"

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "tabkiosk-updater").apply { isDaemon = true }
    }

    @Volatile private var busy = false

    /** Validates the request and starts the download in the background. */
    fun start(context: Context, url: String, sha256: String?) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            throw CommandRouter.InvalidCommand("update url must be http(s)")
        }
        val expected = sha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (expected != null && !Regex("^[0-9a-f]{64}$").matches(expected)) {
            throw CommandRouter.InvalidCommand("sha256 must be 64 hex characters")
        }
        synchronized(this) {
            if (busy) throw CommandRouter.InvalidCommand("update already running")
            busy = true
        }
        val app = context.applicationContext
        report(app, "downloading", "téléchargement ${KioskLog.redactUrl(trimmed)}")
        worker.execute {
            try {
                val apk = download(app, trimmed)
                verify(app, apk, expected)
                install(app, apk)
            } catch (e: Exception) {
                report(app, "failed", "échec : ${e.message ?: e.javaClass.simpleName}", error = true)
                File(app.cacheDir, APK_NAME).delete()
            } finally {
                busy = false
            }
        }
    }

    private fun download(context: Context, url: String): File {
        val target = File(context.cacheDir, APK_NAME)
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val announced = connection.contentLengthLong
            if (announced > MAX_APK_BYTES) throw IllegalStateException("apk too large")
            var total = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_APK_BYTES) throw IllegalStateException("apk too large")
                        output.write(buffer, 0, n)
                    }
                }
            }
            KioskLog.i("update", "téléchargé : ${total / 1024} Ko")
            return target
        } finally {
            connection.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun verify(context: Context, apk: File, expectedSha256: String?) {
        if (expectedSha256 != null) {
            val actual = sha256(apk)
            if (actual != expectedSha256) throw IllegalStateException("sha256 mismatch")
        }
        val pm = context.packageManager
        val archive: PackageInfo = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES)
            ?: throw IllegalStateException("not a valid apk")
        if (archive.packageName != context.packageName) {
            throw IllegalStateException("wrong package: ${archive.packageName}")
        }
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        val mine = installed.signatures.orEmpty().map { it.toCharsString() }.toSet()
        val theirs = archive.signatures.orEmpty().map { it.toCharsString() }.toSet()
        if (theirs.isEmpty() || mine != theirs) throw IllegalStateException("signature mismatch")
        if (archive.versionCode < installed.versionCode) {
            throw IllegalStateException("downgrade refused (${archive.versionCode} < ${installed.versionCode})")
        }
        report(context, "verified", "vérifié : ${archive.versionName} (${archive.versionCode})")
    }

    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            FileInputStream(apk).use { input ->
                session.openWrite(APK_NAME, 0, apk.length()).use { output ->
                    input.copyTo(output, 64 * 1024)
                    session.fsync(output)
                }
            }
            // Must stay mutable: the installer fills in the status extras.
            val pending = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, UpdateStatusReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT,
            )
            report(context, "installing", "installation (session $sessionId)")
            session.commit(pending.intentSender)
        }
        apk.delete()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    internal fun report(context: Context, status: String, message: String, error: Boolean = false) {
        KioskRuntime.updateStatus = status
        if (error) KioskLog.e("update", message) else KioskLog.i("update", message)
        KioskService.event("update", org.json.JSONObject().put("ok", !error).put("status", status).put("message", message))
        KioskService.publishNow()
    }
}

/** Receives the PackageInstaller result. On success the process is replaced and relaunched. */
class UpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Not device owner: Android asks for confirmation on screen.
                Updater.report(context, "confirm", "confirmation requise sur la tablette")
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { confirm?.let { context.startActivity(it) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.report(context, "installed", "installée")
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status"
                Updater.report(context, "failed", "refusée : $message", error = true)
            }
        }
    }
}
