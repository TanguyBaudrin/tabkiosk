package com.tanguy.tabkiosk.core

import android.util.Log
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * In-memory ring buffer of the last [CAPACITY] log lines, exposed by GET /api/logs.
 * Lines are also forwarded to logcat. Never log tokens, passwords or PINs here:
 * use [redactUrl] for any URL that may carry credentials in its query string.
 */
object KioskLog {

    const val CAPACITY = 200
    private const val TAG = "TabKiosk"

    private val lines = ArrayDeque<String>(CAPACITY)
    private val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)

    fun i(area: String, msg: String) = add('I', area, msg)
    fun w(area: String, msg: String) = add('W', area, msg)
    fun e(area: String, msg: String) = add('E', area, msg)

    /** Most recent lines, oldest first, at most [limit]. */
    fun tail(limit: Int = CAPACITY): List<String> = synchronized(lines) {
        val all = lines.toList()
        all.takeLast(limit.coerceIn(1, CAPACITY))
    }

    /** Drops query string and fragment, which may carry tokens. */
    fun redactUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val cut = url.indexOfAny(charArrayOf('?', '#'))
        return if (cut >= 0) url.substring(0, cut) + "?…" else url
    }

    private fun add(level: Char, area: String, msg: String) {
        val line = synchronized(format) { format.format(Date()) } + " $level $area: $msg"
        synchronized(lines) {
            if (lines.size >= CAPACITY) lines.removeFirst()
            lines.addLast(line)
        }
        when (level) {
            'E' -> Log.e(TAG, "$area: $msg")
            'W' -> Log.w(TAG, "$area: $msg")
            else -> Log.i(TAG, "$area: $msg")
        }
    }
}
