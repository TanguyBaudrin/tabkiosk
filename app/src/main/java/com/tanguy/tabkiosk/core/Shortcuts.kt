package com.tanguy.tabkiosk.core

import java.net.URI

/** FEAT-031: one button of the left bar. [index] is 1-based and stable (the settings slot). */
data class Shortcut(val index: Int, val url: String, val label: String)

/** Pure helpers for the shortcut bar, testable on the JVM. */
object Shortcuts {

    const val COUNT = 5
    const val MAX_LABEL = 24

    /**
     * Shared by the settings screen and `setShortcut` (FEAT-033): null if valid, else the
     * reason. An empty URL is valid (it clears the slot).
     */
    fun validate(url: String, label: String, whitelist: List<String>): String? = when {
        url.isNotEmpty() && !UrlPolicy.isAllowed(url, whitelist) -> "url not allowed"
        label.length > MAX_LABEL -> "label longer than $MAX_LABEL characters"
        else -> null
    }

    /** `scheme://host[:port]`, lower case, or null for a non-http(s) or broken URL. */
    fun originOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        val port = when {
            uri.port == -1 -> ""
            scheme == "http" && uri.port == 80 -> ""
            scheme == "https" && uri.port == 443 -> ""
            else -> ":${uri.port}"
        }
        return "$scheme://$host$port"
    }

    /** Placeholder letter: first letter of the label, else of the host (without `www.`). */
    fun initial(label: String, url: String): String {
        val source = label.trim().ifEmpty {
            runCatching { URI(url.trim()).host }.getOrNull()?.removePrefix("www.").orEmpty()
        }
        val ch = source.firstOrNull { it.isLetterOrDigit() } ?: return "?"
        return ch.uppercaseChar().toString()
    }

    private val LINK_RE = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val REL_RE = Regex("\\brel\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE)
    private val HREF_RE = Regex("\\bhref\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE)

    /**
     * Icon declared by the page [html], resolved against [pageUrl]. Prefers
     * `apple-touch-icon` (larger), then `icon` / `shortcut icon`. SVG icons are skipped
     * because `BitmapFactory` cannot decode them. Null if none.
     */
    fun parseIconHref(html: String, pageUrl: String): String? {
        var touch: String? = null
        var icon: String? = null
        for (tag in LINK_RE.findAll(html)) {
            val rel = attr(REL_RE, tag.value)?.lowercase()?.split(Regex("\\s+")) ?: continue
            val href = attr(HREF_RE, tag.value)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (href.substringBefore('?').lowercase().endsWith(".svg")) continue
            if (href.startsWith("data:")) continue
            when {
                touch == null && ("apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel) -> touch = href
                icon == null && "icon" in rel -> icon = href
            }
        }
        val chosen = touch ?: icon ?: return null
        return runCatching { URI(pageUrl.trim()).resolve(chosen.replace(" ", "%20")).toString() }.getOrNull()
    }

    private fun attr(re: Regex, tag: String): String? {
        val m = re.find(tag) ?: return null
        return m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
    }
}
