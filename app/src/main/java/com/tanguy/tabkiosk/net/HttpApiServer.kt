package com.tanguy.tabkiosk.net

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.tanguy.tabkiosk.admin.KioskDeviceAdmin
import com.tanguy.tabkiosk.core.CommandRouter
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.LocalPages
import com.tanguy.tabkiosk.core.State
import com.tanguy.tabkiosk.core.UiHolder
import com.tanguy.tabkiosk.service.KioskService
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.HashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Small local HTTP API. Every route except /health requires the configured token,
 * either as the X-Token header or as a ?token= query parameter.
 *
 * Fail-closed (BUG-001): if the configured token is empty, every protected route
 * answers 401.
 */
class HttpApiServer(
    private val context: Context,
    private val config: ConfigStore,
) : NanoHTTPD(config.httpPort) {

    private val limiter = RateLimiter()

    override fun serve(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        if (session.method == NanoHTTPD.Method.OPTIONS) {
            return cors(newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/plain", ""))
        }
        val uri = session.uri ?: "/"

        if (uri == "/health") return cors(json(200, """{"ok":true}"""))
        // FEAT-036: static page without any data; everything it shows comes from the token-protected API.
        if (uri == "/admin" || uri == "/admin/") return admin()

        // FEAT-017: an IP that failed authentication too often is refused before any check.
        val ip = session.remoteIpAddress ?: "?"
        if (limiter.isBlocked(ip)) return cors(tooManyRequests())

        if (!authorized(session)) {
            limiter.recordFailure(ip)
            KioskLog.w("http", "401 ${session.method} $uri")
            return cors(json(401, """{"ok":false,"error":"unauthorized"}"""))
        }
        if (!limiter.allow(ip, config.httpRateLimit)) {
            KioskLog.w("http", "429 $uri")
            return cors(tooManyRequests())
        }

        return try {
            cors(route(session, uri))
        } catch (e: HttpError) {
            cors(errorJson(e.code, e.message ?: "error"))
        } catch (e: Exception) {
            KioskLog.e("http", "500 $uri : ${e.message ?: e.javaClass.simpleName}")
            cors(errorJson(500, e.message ?: e.javaClass.simpleName))
        }
    }

    private fun authorized(session: NanoHTTPD.IHTTPSession): Boolean {
        val expected = config.httpToken
        if (expected.isBlank()) return false
        val given = session.headers["x-token"]
            ?: session.parameters["token"]?.firstOrNull()
            ?: return false
        return MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())
    }

    private fun route(session: NanoHTTPD.IHTTPSession, uri: String): NanoHTTPD.Response {
        return when {
            uri == "/" || uri == "/index.html" -> local("status.html")
            uri.startsWith("/local/") -> local(uri.removePrefix("/local/"))
            uri == "/api/state" -> json(200, State.snapshot(context).toString())
            uri == "/api/ping" -> json(200, """{"ok":true,"pong":true}""")
            uri == "/api/logs" -> logs(session)
            uri == "/api/show" -> {
                val url = session.parameters["url"]?.firstOrNull() ?: ""
                val outcome = dispatchOnMain(JSONObject().put("cmd", "showUrl").put("url", url))
                json(outcome.status, outcome.body.toString())
            }
            uri == "/api/command" -> command(session)
            uri == "/api/config" -> config(session)
            uri == "/api/screenshot" -> screenshot(session)
            else -> json(404, """{"ok":false,"error":"not found"}""")
        }
    }

    private fun command(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val payload = jsonBody(session) ?: paramsToJson(session) ?: return nonScalar()
        val outcome = dispatchOnMain(payload)
        return json(outcome.status, outcome.body.toString())
    }

    /**
     * FEAT-003. `GET` exports the configuration (secrets only with `?secrets=1`);
     * `POST` imports a JSON object: all-or-nothing validation, then the policies, brightness
     * and transports are applied 1 s later so this response is delivered first.
     */
    private fun config(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        if (session.method == NanoHTTPD.Method.GET) {
            val secrets = session.parameters["secrets"]?.firstOrNull() == "1"
            val defaults = session.parameters["defaults"]?.firstOrNull() == "1"
            if (secrets) KioskLog.w("http", "export de configuration avec secrets")
            return json(200, JSONObject().put("ok", true).put("config", config.exportJson(secrets, defaults)).toString())
        }
        if (session.method != NanoHTTPD.Method.POST) return errorJson(405, "use GET or POST")
        val body = jsonBody(session) ?: return errorJson(400, "missing json body")
        val payload = body.optJSONObject("config") ?: body
        val applied = try {
            config.importJson(payload)
        } catch (e: IllegalArgumentException) {
            return errorJson(400, e.message ?: "invalid config")
        }
        KioskLog.w("http", "configuration importée : ${applied.size} clé(s)")
        Handler(Looper.getMainLooper()).postDelayed({
            KioskDeviceAdmin.applyPolicies(context)
            UiHolder.ui?.applyBrightness(config.brightness)
            KioskService.start(context)
        }, 1000)
        return json(200, JSONObject().put("ok", true).put("applied", JSONArray(applied)).toString())
    }

    /** POST/PUT JSON body, null if none. Throws [HttpError] for 413 / 400. */
    private fun jsonBody(session: NanoHTTPD.IHTTPSession): JSONObject? {
        if (session.method != NanoHTTPD.Method.POST && session.method != NanoHTTPD.Method.PUT) return null
        val length = session.headers["content-length"]?.trim()
        val size = length?.toLongOrNull()
        if (length != null && size == null) throw HttpError(400, "invalid content-length")
        if (size != null && size > MAX_BODY_BYTES) {
            KioskLog.w("http", "413 corps de $size octets")
            throw HttpError(413, "body too large (max $MAX_BODY_BYTES bytes)")
        }
        val body = body(session)
        if (body.isBlank()) return null
        return try {
            JSONObject(body)
        } catch (_: JSONException) {
            throw HttpError(400, "invalid json")
        }
    }

    private class HttpError(val code: Int, message: String) : Exception(message)

    private fun tooManyRequests(): NanoHTTPD.Response =
        errorJson(429, "too many requests").apply { addHeader("Retry-After", "60") }

    private fun nonScalar(): NanoHTTPD.Response =
        errorJson(400, "non-scalar parameter: use POST with a JSON body")

    private fun body(session: NanoHTTPD.IHTTPSession): String {
        return try {
            val map = HashMap<String, String>()
            session.parseBody(map)
            map["postData"] ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun dispatchOnMain(payload: JSONObject): CommandRouter.Outcome {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return CommandRouter.execute(context, payload)
        }
        var result = CommandRouter.Outcome(
            503,
            JSONObject().put("ok", false).put("error", "ui thread timeout"),
        )
        val latch = CountDownLatch(1)
        val posted = Handler(Looper.getMainLooper()).post {
            try {
                result = CommandRouter.execute(context, payload)
            } catch (e: Exception) {
                // execute() already catches; this is a last-resort guard (BUG-002).
                result = CommandRouter.Outcome(
                    500,
                    JSONObject().put("ok", false).put("error", e.message ?: "error"),
                )
            } finally {
                latch.countDown()
            }
        }
        if (!posted) return result
        latch.await(DISPATCH_TIMEOUT_S, TimeUnit.SECONDS)
        return result
    }

    /**
     * GET query parameters as a flat JSON object. Returns null when a parameter is not
     * scalar (repeated key or `name[]`), which GET cannot express (BUG-016).
     */
    private fun paramsToJson(session: NanoHTTPD.IHTTPSession): JSONObject? {
        val json = JSONObject()
        for ((key, values) in session.parameters) {
            if (key == "token") continue
            if (key.endsWith("[]") || values.size > 1) return null
            json.put(key, values.firstOrNull() ?: "")
        }
        return json
    }

    private fun logs(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val limit = session.parameters["limit"]?.firstOrNull()?.toIntOrNull() ?: KioskLog.CAPACITY
        val lines = KioskLog.tail(limit)
        val body = JSONObject()
            .put("ok", true)
            .put("count", lines.size)
            .put("lines", JSONArray(lines))
        return json(200, body.toString())
    }

    /** FEAT-012: `scale` 0.1-1 (défaut 1), `format` png|jpeg (défaut png), `quality` 1-100 (JPEG, défaut 80). */
    private fun screenshot(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val p = session.parameters
        val scale = p["scale"]?.firstOrNull()?.let {
            it.toFloatOrNull()?.takeIf { v -> v > 0f && v <= 1f } ?: return errorJson(400, "scale must be in ]0, 1]")
        } ?: 1f
        val format = (p["format"]?.firstOrNull() ?: "png").lowercase()
        val jpeg = when (format) {
            "png" -> false
            "jpeg", "jpg" -> true
            else -> return errorJson(400, "format must be png or jpeg")
        }
        val quality = p["quality"]?.firstOrNull()?.let {
            it.toIntOrNull()?.takeIf { v -> v in 1..100 } ?: return errorJson(400, "quality must be 1-100")
        } ?: 80

        val full: Bitmap = UiHolder.ui?.screenshotSync()
            ?: return json(503, """{"ok":false,"error":"ui not available"}""")
        val bitmap = if (scale < 1f) {
            val w = (full.width * scale).toInt().coerceAtLeast(1)
            val h = (full.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(full, w, h, true).also { full.recycle() }
        } else {
            full
        }
        val out = ByteArrayOutputStream()
        if (jpeg) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        } else {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        val bytes = out.toByteArray()
        return newFixedLengthResponse(
            NanoHTTPD.Response.Status.OK,
            if (jpeg) "image/jpeg" else "image/png",
            ByteArrayInputStream(bytes),
            bytes.size.toLong(),
        )
    }

    /** Only the whitelisted embedded pages are served; any other path is 404 (BUG-012). */
    private fun local(path: String): NanoHTTPD.Response {
        val page = if (path.isEmpty()) "status" else LocalPages.normalize(path)
        if (page == null || path.contains('/') || path.contains('\\')) {
            return newFixedLengthResponse(NanoHTTPD.Response.Status.NOT_FOUND, "text/plain", "not found")
        }
        return try {
            val text = context.assets.open("local/$page.html").bufferedReader().use { it.readText() }
            newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8", text)
        } catch (_: Exception) {
            newFixedLengthResponse(NanoHTTPD.Response.Status.NOT_FOUND, "text/plain", "not found")
        }
    }

    /**
     * FEAT-036: admin page (`assets/admin/index.html`). Public like `/health` because it holds no
     * data and runs nothing by itself: the token is typed in the page and sent as `X-Token`
     * to the API, never put in the URL. Strict CSP, no framing, no cache, no CORS header.
     */
    private fun admin(): NanoHTTPD.Response {
        val text = try {
            context.assets.open("admin/index.html").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            return newFixedLengthResponse(NanoHTTPD.Response.Status.NOT_FOUND, "text/plain", "not found")
        }
        return newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8", text).apply {
            addHeader(
                "Content-Security-Policy",
                "default-src 'none'; connect-src 'self'; img-src 'self' blob:; " +
                    "style-src 'unsafe-inline'; script-src 'unsafe-inline'; form-action 'none'; " +
                    "frame-ancestors 'none'; base-uri 'none'",
            )
            addHeader("X-Frame-Options", "DENY")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Referrer-Policy", "no-referrer")
            addHeader("Cache-Control", "no-store")
        }
    }

    private fun errorJson(code: Int, message: String): NanoHTTPD.Response =
        json(code, JSONObject().put("ok", false).put("error", message).toString())

    private fun json(code: Int, payload: String): NanoHTTPD.Response {
        val status = NanoHTTPD.Response.Status.lookup(code)
            ?: NanoHTTPD.Response.Status.INTERNAL_ERROR
        return newFixedLengthResponse(status, "application/json; charset=utf-8", payload)
    }

    private fun cors(response: NanoHTTPD.Response): NanoHTTPD.Response {
        response.addHeader("Access-Control-Allow-Origin", "*")
        response.addHeader("Access-Control-Allow-Headers", "Content-Type, X-Token")
        response.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        response.addHeader("Cache-Control", "no-store")
        return response
    }

    companion object {
        const val MAX_BODY_BYTES = 64 * 1024L
        private const val DISPATCH_TIMEOUT_S = 10L
    }
}
