package com.tanguy.tabkiosk.core

import android.graphics.Bitmap

/** Runtime state shared between the UI, the HTTP server and the MQTT client. */
object KioskRuntime {
    @Volatile var currentUrl: String? = null
    @Volatile var brightness: Int = -1
    @Volatile var lastError: String? = null

    /**
     * FEAT-006: lock task left on purpose with the PIN. Not persisted: a reboot or a
     * process restart locks again when `kiosk_lock` is on.
     */
    @Volatile var kioskSuspended: Boolean = false

    /** FEAT-007: last touch or wake command, `SystemClock.elapsedRealtime()`. */
    @Volatile var lastInteraction: Long = android.os.SystemClock.elapsedRealtime()

    /** FEAT-015: progress of the last APK update, empty if none. */
    @Volatile var updateStatus: String = ""
}

/**
 * The subset of the kiosk UI that remote commands are allowed to drive.
 * Implemented by KioskActivity.
 */
interface KioskUi {
    fun showUrl(url: String)
    /** FEAT-011: [params] become the page query string (whitelisted by [LocalPages]). */
    fun showLocal(page: String, params: Map<String, String> = emptyMap())
    fun reload()
    fun goBack()
    fun goForward()
    fun evaluateJs(code: String)
    fun applyBrightness(value: Int)
    fun setScreen(on: Boolean)
    fun flashMessage(msg: String)
    /** FEAT-033: rebuilds the shortcut bar from the configuration. */
    fun refreshShortcuts()
    fun openSettings()
    fun screenshotSync(): Bitmap?
    fun isLocalPage(): Boolean

    /** FEAT-006: leaves lock task. Returns false if the app is not in lock task. */
    fun exitKiosk(): Boolean

    /** FR-VOI-03: microphone indicator; [micOpen] false hides it, [active] after the wake word. */
    fun showVoiceIndicator(micOpen: Boolean, active: Boolean)

    /** FEAT-037: redraws the timer overlay from [Timers]. */
    fun refreshTimers()

    /** FEAT-006: re-enters lock task. Returns false if not device owner or `kiosk_lock` is off. */
    fun enterKiosk(): Boolean
}

object UiHolder {
    @Volatile var ui: KioskUi? = null
}
