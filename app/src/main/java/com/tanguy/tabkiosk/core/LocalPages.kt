package com.tanguy.tabkiosk.core

import android.net.Uri

/** Whitelist of the pages embedded in assets/local (BUG-011, BUG-012). */
object LocalPages {

    val PAGES = setOf("status", "screensaver", "offline", "alert")

    const val ASSET_PREFIX = "file:///android_asset/local/"

    /** `status`, `status.html` ⇒ `status` ; anything else ⇒ null. */
    fun normalize(name: String?): String? {
        val trimmed = name?.trim()?.trimStart('/') ?: return null
        val base = trimmed.removeSuffix(".html")
        return base.takeIf { it in PAGES }
    }

    /** FEAT-011: query parameters each page understands. */
    val PARAMS: Map<String, Set<String>> = mapOf(
        "alert" to setOf("title", "msg"),
        "offline" to setOf("reason"),
    )

    fun url(page: String, params: Map<String, String> = emptyMap()): String {
        val base = "$ASSET_PREFIX$page.html"
        val allowed = PARAMS[page] ?: emptySet()
        val query = params.filterKeys { it in allowed }
            .map { (k, v) -> "$k=" + Uri.encode(v) }
            .joinToString("&")
        return if (query.isEmpty()) base else "$base?$query"
    }
}
