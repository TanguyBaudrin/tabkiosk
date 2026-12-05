package com.tanguy.tabkiosk.net

import android.os.SystemClock

/**
 * FEAT-017: fixed one-minute windows per client IP.
 * - Authentication failures: at most [MAX_AUTH_FAILURES] per minute, then every request from
 *   that IP gets 429 until the window ends (slows down token guessing).
 * - Authenticated requests: at most `http_rate_limit` per minute (0 = unlimited).
 */
class RateLimiter {

    private class Window(var start: Long, var count: Int)

    private val requests = HashMap<String, Window>()
    private val failures = HashMap<String, Window>()

    @Synchronized
    fun isBlocked(ip: String): Boolean = current(failures, ip).count >= MAX_AUTH_FAILURES

    @Synchronized
    fun recordFailure(ip: String) {
        current(failures, ip).count++
    }

    /** Counts the request; false if [limit] is exceeded. */
    @Synchronized
    fun allow(ip: String, limit: Int): Boolean {
        if (limit <= 0) return true
        val window = current(requests, ip)
        window.count++
        return window.count <= limit
    }

    private fun current(map: HashMap<String, Window>, ip: String): Window {
        val now = SystemClock.elapsedRealtime()
        if (map.size > MAX_TRACKED) map.entries.removeAll { now - it.value.start >= WINDOW_MS }
        val window = map.getOrPut(ip) { Window(now, 0) }
        if (now - window.start >= WINDOW_MS) {
            window.start = now
            window.count = 0
        }
        return window
    }

    companion object {
        const val WINDOW_MS = 60_000L
        const val MAX_AUTH_FAILURES = 10
        private const val MAX_TRACKED = 256
    }
}
