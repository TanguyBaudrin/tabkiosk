package com.tanguy.tabkiosk.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import com.tanguy.tabkiosk.BuildConfig
import com.tanguy.tabkiosk.R
import com.tanguy.tabkiosk.admin.KioskDeviceAdmin
import com.tanguy.tabkiosk.boot.Watchdog
import com.tanguy.tabkiosk.core.CommandRouter
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.KioskRuntime
import com.tanguy.tabkiosk.core.LocalPages
import com.tanguy.tabkiosk.core.Profile
import com.tanguy.tabkiosk.core.ProfileManager
import com.tanguy.tabkiosk.core.Profiles
import com.tanguy.tabkiosk.core.KioskUi
import com.tanguy.tabkiosk.core.SleepSchedule
import com.tanguy.tabkiosk.core.State
import com.tanguy.tabkiosk.core.Sys
import com.tanguy.tabkiosk.core.UiHolder
import com.tanguy.tabkiosk.core.Voice
import com.tanguy.tabkiosk.service.KioskService
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class KioskActivity : Activity(), KioskUi {

    private lateinit var config: ConfigStore
    private lateinit var webView: WebView
    private lateinit var root: FrameLayout
    private lateinit var shortcutBar: ShortcutBar
    private lateinit var voiceDot: View
    private lateinit var timerOverlay: TimerOverlay
    /** Asked once per activity: a refusal must not reopen the dialog at every onResume. */
    private var microphoneAsked = false

    private val handler = Handler(Looper.getMainLooper())
    private val tapTimes = ArrayList<Long>()
    private var showingOffline = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = ConfigStore(this)
        KioskDeviceAdmin.applyPolicies(this)
        KioskService.start(this)

        setupWindow()
        buildUi()
        UiHolder.ui = this
        applyRuntimePrefs()

        if (!handleIntent(intent)) {
            val start = config.startUrl.takeIf { it.isNotBlank() && CommandRouter.isAllowed(it) }
                ?: LocalPages.url("status")
            webView.loadUrl(start)
        }

        applyKioskLock()
        KioskService.publishNow()
    }

    override fun onResume() {
        super.onResume()
        UiHolder.ui = this
        hideSystemUi()
        applyRuntimePrefs()
        // FEAT-031/034: picks up shortcuts and profiles edited in the settings.
        refreshShortcuts()
        showVoiceIndicator(Voice.micOpen, Voice.status == "active")
        refreshTimers()
        requestMicrophoneIfNeeded()
    }

    /** v0.4.0: without device owner, the microphone is granted through the system dialog. */
    private fun requestMicrophoneIfNeeded() {
        if (microphoneAsked || !config.voiceEnabled || Voice.hasPermission(this)) return
        if (KioskDeviceAdmin.isDeviceOwner(this)) return
        microphoneAsked = true
        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), REQUEST_MICROPHONE)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MICROPHONE) Voice.sync(this)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
        hideSystemUi()
    }

    /** FEAT-007: every touch resets the idle-sleep timer. */
    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        SleepSchedule.onInteraction()
        return super.dispatchTouchEvent(ev)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun onDestroy() {
        if (UiHolder.ui === this) UiHolder.ui = null
        if (::timerOverlay.isInitialized) timerOverlay.release()
        KioskLog.w("ui", "activité détruite")
        if (isFinishing) Watchdog.schedule(this)
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (config.kioskLock && KioskDeviceAdmin.isDeviceOwner(this)) return
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    // ---------------------------------------------------------------- window

    private fun setupWindow() {
        hideSystemUi()
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
    }

    private fun applyRuntimePrefs() {
        if (config.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        applyBrightness(config.brightness)
    }

    @SuppressLint("InlinedApi")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    // --------------------------------------------------------------- webview

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildUi() {
        root = FrameLayout(this)
        webView = WebView(this)

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadsImagesAutomatically = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.defaultTextEncodingName = "UTF-8"
        if (Build.VERSION.SDK_INT >= 21) {
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        settings.userAgentString = (settings.userAgentString ?: "") + " TabKiosk/${BuildConfig.VERSION_NAME}"
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)

        webView.setBackgroundColor(0xFF000000.toInt())
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                return handleUrl(request?.url?.toString() ?: return false)
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return handleUrl(url ?: return false)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                KioskRuntime.currentUrl = url
                KioskRuntime.lastError = null
                shortcutBar.setActive(url)
                if (url != null && !url.contains("offline.html")) showingOffline = false
                KioskService.publishNow()
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame != true) return
                val description = error?.description?.toString() ?: "erreur réseau"
                KioskRuntime.lastError = description
                KioskService.publishNow()
                if (!showingOffline) {
                    showingOffline = true
                    val page = "file:///android_asset/local/offline.html?reason=" +
                        Uri.encode(description)
                    view?.loadUrl(page)
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                if (icon != null) shortcutBar.onPageIcon(view?.url, icon)
            }
        }
        webView.addJavascriptInterface(Bridge(), "TabKiosk")

        // FEAT-031: [shortcut bar | WebView]; the bar is GONE when no shortcut is set.
        shortcutBar = ShortcutBar(this, FaviconCache(this), ::pickProfile) { shortcut ->
            CommandRouter.execute(this, JSONObject().put("cmd", "shortcut").put("index", shortcut.index))
        }
        val content = LinearLayout(this)
        content.orientation = LinearLayout.HORIZONTAL
        content.addView(
            shortcutBar,
            LinearLayout.LayoutParams(
                (ShortcutBar.WIDTH_DP * resources.displayMetrics.density).toInt(),
                LinearLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        content.addView(webView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        root.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        refreshShortcuts()
        addSettingsHotspot()
        addVoiceIndicator()
        addTimerOverlay()
        setContentView(root)
    }

    private fun addSettingsHotspot() {
        val size = (56 * resources.displayMetrics.density).toInt()
        val hotspot = View(this)
        hotspot.setBackgroundColor(0x01000000)
        val params = FrameLayout.LayoutParams(size, size)
        params.leftMargin = 0
        params.topMargin = 0
        root.addView(hotspot, params)
        hotspot.setOnClickListener { onHotspotTap() }
    }

    /** FR-VOI-03: dot in the top-right corner, visible whenever the microphone is open. */
    private fun addVoiceIndicator() {
        val density = resources.displayMetrics.density
        val size = (14 * density).toInt()
        voiceDot = View(this)
        voiceDot.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setStroke((1 * density).toInt(), 0x80000000.toInt())
        }
        voiceDot.visibility = View.GONE
        voiceDot.contentDescription = getString(R.string.voice_indicator)
        val params = FrameLayout.LayoutParams(size, size, android.view.Gravity.TOP or android.view.Gravity.END)
        params.topMargin = (10 * density).toInt()
        params.rightMargin = (10 * density).toInt()
        root.addView(voiceDot, params)
    }

    /** FEAT-037: timer cards in the top-right corner, below the voice dot. */
    private fun addTimerOverlay() {
        val density = resources.displayMetrics.density
        timerOverlay = TimerOverlay(this) { action, id ->
            val outcome = CommandRouter.execute(this, JSONObject().put("cmd", "timer").put("action", action).put("id", id))
            if (outcome.status != 200) refreshTimers() // timer gone meanwhile: redraw
        }
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.TOP or android.view.Gravity.END,
        )
        params.topMargin = (34 * density).toInt()
        params.rightMargin = (12 * density).toInt()
        root.addView(timerOverlay, params)
        timerOverlay.refresh()
    }

    override fun refreshTimers() {
        if (::timerOverlay.isInitialized) timerOverlay.refresh()
    }

    override fun showVoiceIndicator(micOpen: Boolean, active: Boolean) {
        if (!::voiceDot.isInitialized) return
        voiceDot.visibility = if (micOpen) View.VISIBLE else View.GONE
        (voiceDot.background as? android.graphics.drawable.GradientDrawable)
            ?.setColor(if (active) 0xFFEF4444.toInt() else 0x99FFFFFF.toInt())
        voiceDot.scaleX = if (active) 1.5f else 1f
        voiceDot.scaleY = voiceDot.scaleX
        voiceDot.bringToFront()
    }

    private fun onHotspotTap() {
        val now = System.currentTimeMillis()
        tapTimes.add(now)
        tapTimes.removeAll { now - it > 4000 }
        if (tapTimes.size >= 5) {
            tapTimes.clear()
            requestSettings()
        }
    }

    /**
     * PIN dialog. Besides opening the settings, it offers to leave lock task (FEAT-006)
     * when the kiosk is locked, or to lock again when it was suspended.
     */
    private fun requestSettings() {
        val input = EditText(this)
        input.hint = "PIN"
        input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.pin_dialog_title)
            .setView(input)
            .setPositiveButton(R.string.pin_ok) { _, _ ->
                if (checkPin(input.text.toString())) {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
            }
            .setNegativeButton(R.string.pin_cancel, null)
        if (Sys.isLockTaskActive(this)) {
            builder.setNeutralButton(R.string.kiosk_exit) { _, _ ->
                if (checkPin(input.text.toString())) exitKiosk()
            }
        } else if (KioskRuntime.kioskSuspended && config.kioskLock) {
            builder.setNeutralButton(R.string.kiosk_relock) { _, _ ->
                if (checkPin(input.text.toString())) enterKiosk()
            }
        }
        builder.show()
    }

    private fun checkPin(pin: String): Boolean {
        if (pin == config.pin) return true
        KioskLog.w("ui", "PIN incorrect")
        flashMessage(getString(R.string.pin_wrong))
        return false
    }

    // ------------------------------------------------------------------ url

    /** Returns true if the intent displayed something (TD-016: no more `pendingUrl`). */
    private fun handleIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        val wake = intent.getBooleanExtra(EXTRA_WAKE, false)
        if (wake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true)
        }
        val url = intent.getStringExtra(EXTRA_URL) ?: intent.dataString
        intent.removeExtra(EXTRA_URL)
        intent.data = null
        if (url.isNullOrBlank()) return false
        return when {
            url.startsWith("tabkiosk://") -> {
                handleUrl(url)
                val path = url.removePrefix("tabkiosk://").trim('/')
                listOf("url/", "show/", "page/").any { path.startsWith(it) }
            }
            CommandRouter.isAllowed(url) -> { showUrl(url); true }
            else -> false
        }
    }

    private fun handleUrl(url: String): Boolean {
        if (url.startsWith("tabkiosk://")) {
            val path = url.removePrefix("tabkiosk://").trim('/')
            when {
                path.startsWith("url/") -> showUrl(Uri.decode(path.removePrefix("url/")))
                path.startsWith("show/") -> showUrl(Uri.decode(path.removePrefix("show/")))
                path.startsWith("page/") -> {
                    val page = path.removePrefix("page/")
                    if (LocalPages.normalize(page) != null) {
                        showLocal(page)
                    } else {
                        flashMessage(getString(R.string.unknown_page, page))
                    }
                }
                path == "settings" -> requestSettings()
                path == "reload" -> reload()
                path == "home" -> CommandRouter.execute(this, JSONObject().put("cmd", "home"))
                else -> flashMessage("Commande inconnue : $path")
            }
            return true
        }
        if (url.startsWith("intent:")) {
            runCatching { startActivity(Intent.parseUri(url, Intent.URI_INTENT_SCHEME)) }
            return true
        }
        // FEAT-014: links and redirects in the page obey the whitelist too.
        if ((url.startsWith("http://") || url.startsWith("https://")) && !CommandRouter.isAllowed(url)) {
            KioskLog.w("ui", "navigation bloquée (liste blanche) : ${KioskLog.redactUrl(url)}")
            flashMessage(getString(R.string.url_blocked))
            return true
        }
        return false
    }

    // -------------------------------------------------------------- KioskUi

    override fun showUrl(url: String) {
        if (!CommandRouter.isAllowed(url)) return
        showingOffline = false
        KioskRuntime.currentUrl = url
        webView.loadUrl(url)
    }

    /** Unknown names are ignored; the router answers 400 before reaching here (BUG-011). */
    override fun showLocal(page: String, params: Map<String, String>) {
        val name = LocalPages.normalize(page) ?: return
        showingOffline = false
        webView.loadUrl(LocalPages.url(name, params))
    }

    override fun reload() {
        showingOffline = false
        webView.reload()
    }

    override fun goBack() {
        if (webView.canGoBack()) webView.goBack()
    }

    override fun goForward() {
        if (webView.canGoForward()) webView.goForward()
    }

    override fun evaluateJs(code: String) {
        if (code.isBlank() || !config.allowJs) return
        webView.evaluateJavascript(code, null)
    }

    override fun applyBrightness(value: Int) {
        val clamped = value.coerceIn(1, 255)
        KioskRuntime.brightness = clamped
        val params = window.attributes
        params.screenBrightness = clamped / 255f
        window.attributes = params
    }

    override fun setScreen(on: Boolean) {
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        KioskService.publishNow()
    }

    override fun flashMessage(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun openSettings() = requestSettings()

    override fun refreshShortcuts() {
        val profiles = config.profiles
        val active = config.activeProfile
        val shown = if (profiles.size > 1) profiles.firstOrNull { it.index == active } ?: profiles[0] else null
        shortcutBar.bind(config.shortcuts, shown)
    }

    // ------------------------------------------------------------- FEAT-034

    private var profileFailures = 0
    private var profileLockedUntil = 0L

    /** Profile button: list of profiles, then the profile PIN if it has one. */
    private fun pickProfile() {
        val profiles = config.profiles
        val active = config.activeProfile
        val names = profiles.map { if (it.index == active) "✓ ${it.name}" else it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.profile_dialog_title)
            .setItems(names) { _, which ->
                val profile = profiles[which]
                when {
                    profile.index == active -> Unit
                    profile.hasPin -> askProfilePin(profile)
                    else -> ProfileManager.switchTo(this, profile.index)
                }
            }
            .setNegativeButton(R.string.pin_cancel, null)
            .show()
    }

    private fun askProfilePin(profile: Profile) {
        val now = SystemClock.elapsedRealtime()
        if (now < profileLockedUntil) {
            flashMessage(getString(R.string.profile_locked, ((profileLockedUntil - now) / 1000 + 1).toInt()))
            return
        }
        val input = EditText(this)
        input.hint = "PIN"
        input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        input.filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.profile_pin_title, profile.name))
            .setView(input)
            .setPositiveButton(R.string.profile_switch) { _, _ ->
                if (Profiles.verifyPin(input.text.toString(), config.profilePinHash(profile.index))) {
                    profileFailures = 0
                    ProfileManager.switchTo(this, profile.index)
                } else {
                    profileFailures++
                    // Never log the PIN itself (exposed by /api/logs).
                    KioskLog.w("profile", "PIN de profil incorrect (${profile.name})")
                    if (profileFailures >= MAX_PIN_FAILURES) {
                        profileFailures = 0
                        profileLockedUntil = SystemClock.elapsedRealtime() + PIN_LOCKOUT_MS
                    }
                    flashMessage(getString(R.string.pin_wrong))
                }
            }
            .setNegativeButton(R.string.pin_cancel, null)
            .show()
    }

    override fun isLocalPage(): Boolean {
        val url = webView.url ?: return false
        return url.startsWith("file:///android_asset/") ||
            url.startsWith("http://127.0.0.1:") ||
            url.startsWith("http://localhost:")
    }

    override fun screenshotSync(): Bitmap? {
        if (Looper.myLooper() == Looper.getMainLooper()) return drawScreenshot()
        var bitmap: Bitmap? = null
        val latch = CountDownLatch(1)
        handler.post {
            bitmap = drawScreenshot()
            latch.countDown()
        }
        latch.await(5, TimeUnit.SECONDS)
        return bitmap
    }

    private fun drawScreenshot(): Bitmap? = try {
        val width = webView.width.coerceAtLeast(1)
        val height = webView.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        webView.draw(Canvas(bitmap))
        bitmap
    } catch (_: Exception) {
        null
    }

    private fun applyKioskLock() {
        if (!config.kioskLock || KioskRuntime.kioskSuspended) return
        if (KioskDeviceAdmin.isDeviceOwner(this)) {
            runCatching { startLockTask() }
                .onFailure { KioskLog.e("kiosk", "lock task impossible : ${it.message}") }
        } else {
            flashMessage(getString(R.string.kiosk_not_owner))
        }
    }

    override fun exitKiosk(): Boolean {
        if (!Sys.isLockTaskActive(this)) return false
        KioskRuntime.kioskSuspended = true
        runCatching { stopLockTask() }
            .onFailure { KioskLog.e("kiosk", "stopLockTask : ${it.message}") }
        KioskDeviceAdmin.setStatusBarDisabled(this, false)
        KioskLog.w("kiosk", "lock task levé par PIN")
        flashMessage(getString(R.string.kiosk_exited))
        KioskService.publishNow()
        return true
    }

    override fun enterKiosk(): Boolean {
        if (!config.kioskLock || !KioskDeviceAdmin.isDeviceOwner(this)) return false
        KioskRuntime.kioskSuspended = false
        KioskDeviceAdmin.setStatusBarDisabled(this, true)
        val started = runCatching { startLockTask() }.isSuccess
        if (started) KioskLog.i("kiosk", "lock task réactivé")
        KioskService.publishNow()
        return started
    }

    // --------------------------------------------------------------- bridge

    inner class Bridge {
        @JavascriptInterface
        fun state(): String = State.snapshot(this@KioskActivity).toString()

        @JavascriptInterface
        fun version(): String = BuildConfig.VERSION_NAME

        @JavascriptInterface
        fun isKiosk(): Boolean = KioskDeviceAdmin.isDeviceOwner(this@KioskActivity)

        @JavascriptInterface
        fun openSettings() {
            if (!isLocalPage()) return
            runOnUiThread { requestSettings() }
        }

        @JavascriptInterface
        fun command(json: String) {
            if (!isLocalPage()) return
            runOnUiThread {
                try {
                    CommandRouter.dispatch(this@KioskActivity, JSONObject(json))
                } catch (e: Exception) {
                    flashMessage("Commande invalide : ${e.message}")
                }
            }
        }
    }

    companion object {
        const val EXTRA_URL = "com.tanguy.tabkiosk.extra.URL"
        const val EXTRA_WAKE = "com.tanguy.tabkiosk.extra.WAKE"
        private const val MAX_PIN_FAILURES = 5
        private const val PIN_LOCKOUT_MS = 30_000L
        private const val REQUEST_MICROPHONE = 42
    }
}
