package com.tanguy.tabkiosk.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import com.tanguy.tabkiosk.BuildConfig
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.Shortcuts
import com.tanguy.tabkiosk.core.UrlPolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * FEAT-031: favicons of the shortcut buttons.
 *
 * Fetched directly from the site (no third-party service, LAN hosts work), on a single
 * background thread, cached as PNG in `cacheDir/favicons/<sha1(origin)>.png`. Callbacks
 * always run on the main thread. Also fed by `WebChromeClient.onReceivedIcon`.
 */
class FaviconCache(context: Context) {

    private val dir = File(context.cacheDir, "favicons").apply { mkdirs() }
    private val main = Handler(Looper.getMainLooper())
    private val inFlight = HashSet<String>()

    /** Cached icon now if any; fetches in the background if missing or stale, then calls [onIcon]. */
    fun load(url: String, onIcon: (Bitmap) -> Unit): Bitmap? {
        val origin = Shortcuts.originOf(url) ?: return null
        val file = fileFor(origin)
        val cached = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        val stale = cached == null || System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS
        if (stale && UrlPolicy.isAllowed(url) && synchronized(inFlight) { inFlight.add(origin) }) {
            executor.execute {
                val icon = try {
                    fetch(url, origin)
                } catch (e: Exception) {
                    KioskLog.w("favicon", "${KioskLog.redactUrl(url)} : ${e.javaClass.simpleName}")
                    null
                } finally {
                    synchronized(inFlight) { inFlight.remove(origin) }
                }
                if (icon != null) {
                    save(file, icon)
                    main.post { onIcon(icon) }
                }
            }
        }
        return cached
    }

    /** Icon reported by the WebView for a visited page: stored if its origin is a shortcut's. */
    fun store(pageUrl: String, icon: Bitmap) {
        val origin = Shortcuts.originOf(pageUrl) ?: return
        val scaled = scale(icon)
        executor.execute { save(fileFor(origin), scaled) }
    }

    private fun fetch(pageUrl: String, origin: String): Bitmap? {
        val html = runCatching { String(get(pageUrl, MAX_HTML), Charsets.UTF_8) }.getOrNull()
        val candidates = listOfNotNull(
            html?.let { Shortcuts.parseIconHref(it, pageUrl) },
            "$origin/favicon.ico",
        ).distinct()
        for (candidate in candidates) {
            if (!UrlPolicy.isAllowed(candidate)) continue
            val bytes = runCatching { get(candidate, MAX_ICON) }.getOrNull() ?: continue
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
            return scale(bitmap)
        }
        return null
    }

    private fun get(url: String, max: Int): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "TabKiosk/${BuildConfig.VERSION_NAME}")
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            return conn.inputStream.use { readAtMost(it, max) }
        } finally {
            conn.disconnect()
        }
    }

    private fun readAtMost(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun scale(bitmap: Bitmap): Bitmap =
        if (bitmap.width <= SIZE_PX && bitmap.height <= SIZE_PX) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, SIZE_PX, SIZE_PX, true)
        }

    private fun save(file: File, bitmap: Bitmap) {
        runCatching {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun fileFor(origin: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(origin.toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) } + ".png")
    }

    companion object {
        private val executor = Executors.newSingleThreadExecutor()
        private const val TIMEOUT_MS = 5_000
        private const val MAX_HTML = 64 * 1024
        private const val MAX_ICON = 256 * 1024
        private const val SIZE_PX = 96
        private const val MAX_AGE_MS = 7L * 24 * 3600 * 1000
    }
}
