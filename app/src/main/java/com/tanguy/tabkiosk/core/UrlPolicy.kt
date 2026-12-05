package com.tanguy.tabkiosk.core

import java.net.URI

/**
 * Which URLs may be displayed.
 *
 * 1. Scheme: `http://`, `https://`, `file:///android_asset/`, `about:` only.
 * 2. FEAT-014: if `url_whitelist` is not empty, an http(s) URL must also match one of its
 *    patterns. Embedded pages (`file:///android_asset/`) and `about:` are always allowed.
 *
 * Patterns, one per line, case-insensitive:
 * - `example.com`        : this host exactly, any port;
 * - `*.example.com`      : any subdomain of example.com (not example.com itself);
 * - `192.168.1.10:8123`  : this host and this port only.
 */
object UrlPolicy {

    fun schemeAllowed(url: String): Boolean =
        url.startsWith("http://") ||
            url.startsWith("https://") ||
            url.startsWith("file:///android_asset/") ||
            url.startsWith("about:")

    fun isAllowed(url: String, whitelist: List<String>): Boolean {
        if (!schemeAllowed(url)) return false
        if (!url.startsWith("http://") && !url.startsWith("https://")) return true
        if (whitelist.isEmpty()) return true
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        val port = if (uri.port != -1) uri.port else if (url.startsWith("https://")) 443 else 80
        return whitelist.any { matches(it, host, port) }
    }

    /** Current whitelist from the configuration (empty if the app context is not ready). */
    fun isAllowed(url: String): Boolean {
        val list = AppContext.get()?.let { ConfigStore(it).urlWhitelist } ?: emptyList()
        return isAllowed(url, list)
    }

    internal fun matches(pattern: String, host: String, port: Int): Boolean {
        val p = pattern.trim().lowercase()
        if (p.isEmpty()) return false
        val colon = p.lastIndexOf(':')
        val (hostPattern, portPattern) =
            if (colon > 0 && p.substring(colon + 1).all { it.isDigit() }) {
                p.substring(0, colon) to p.substring(colon + 1).toIntOrNull()
            } else {
                p to null
            }
        if (portPattern != null && portPattern != port) return false
        return if (hostPattern.startsWith("*.")) {
            host.endsWith(hostPattern.substring(1))
        } else {
            host == hostPattern
        }
    }

    /** Light syntax check for the settings screen. */
    fun isValidPattern(pattern: String): Boolean =
        Regex("^(\\*\\.)?[a-z0-9.-]+(:\\d{1,5})?$").matches(pattern.trim().lowercase())
}
