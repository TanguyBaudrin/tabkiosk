package com.tanguy.tabkiosk.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.webkit.CookieManager
import com.tanguy.tabkiosk.service.KioskService
import com.tanguy.tabkiosk.ui.KioskActivity
import org.json.JSONObject
import java.io.File

/**
 * FEAT-034: browsing profiles.
 *
 * Android 8.1 offers no per-profile WebView storage (no AndroidX, `setDataDirectorySuffix`
 * is API 28+), and Chromium keeps its data folder open for the life of the process. So a
 * switch records the target profile, restarts the process, and [applyPending] swaps the
 * `app_webview` folder before any WebView exists.
 */
object ProfileManager {

    private const val WEBVIEW_DIR = "app_webview"
    private const val STORE_DIR = "profiles"
    private const val HTTP_CACHE_DIR = "org.chromium.android_webview"
    private const val RESTART_DELAY_MS = 800L
    private const val RELAUNCH_DELAY_MS = 1_200L

    @Volatile private var switching = false

    /**
     * Called first in `KioskApp.onCreate`. Never throws: a failure keeps the current data
     * and is logged.
     */
    fun applyPending(context: Context) {
        val config = ConfigStore(context)
        val dataDir = context.applicationInfo.dataDir?.let { File(it) } ?: return
        val target = config.activeProfile
        try {
            val swapped = Profiles.swapDataDir(
                File(dataDir, WEBVIEW_DIR),
                File(dataDir, STORE_DIR),
                target,
            ) { index -> index == 0 || config.profileName(index).isNotBlank() }
            if (swapped) {
                File(context.cacheDir, HTTP_CACHE_DIR).deleteRecursively()
                KioskLog.i("profile", "profil actif : ${config.profileName(target)}")
            }
        } catch (e: Exception) {
            KioskLog.e("profile", "bascule de profil impossible : ${e.message}")
        }
    }

    /**
     * Shared validation for the settings screen and `setProfile`: null if valid, else the
     * reason. [pin] null = unchanged; [clearPin] removes it.
     */
    fun validate(config: ConfigStore, index: Int, name: String, pin: String?): String? {
        if (index !in 1..Profiles.COUNT) return "index must be 1-${Profiles.COUNT}"
        val others = (1..Profiles.COUNT).filter { it != index }.map { config.profileName(it) }.filter { it.isNotBlank() }
        Profiles.validateName(name, others)?.let { return it }
        if (pin != null && !Profiles.isValidPin(pin)) return "pin must be 4 digits"
        return null
    }

    /**
     * Saves slot [index]. An empty [name] deletes the profile and its data (switching to
     * "Commun" if it was active). Returns true if a restart was scheduled.
     */
    fun save(context: Context, index: Int, name: String, pin: String?, clearPin: Boolean): Boolean {
        val config = ConfigStore(context)
        val hash = when {
            name.isBlank() || clearPin -> ""
            pin != null -> Profiles.hashPin(pin)
            else -> config.profilePinHash(index)
        }
        val wasActive = config.activeProfile == index
        config.setProfile(index, name, hash)
        var restarting = false
        if (name.isBlank()) {
            deleteData(context, index)
            if (wasActive) restarting = switchTo(context, 0)
        }
        KioskService.discoveryChanged()
        UiHolder.ui?.refreshShortcuts()
        KioskService.publishNow()
        return restarting
    }

    /** Stored data of an inactive profile; the live one is discarded at the next start. */
    private fun deleteData(context: Context, index: Int) {
        val dataDir = context.applicationInfo.dataDir?.let { File(it) } ?: return
        Profiles.deleteStored(File(dataDir, STORE_DIR), index)
        KioskLog.w("profile", "données du profil $index supprimées")
    }

    /**
     * Switches to profile [index] by restarting the app. Main thread. Returns false if it
     * is already active (nothing to do). The caller answers first: the process dies
     * [RESTART_DELAY_MS] later.
     */
    fun switchTo(context: Context, index: Int): Boolean {
        val config = ConfigStore(context)
        val app = context.applicationContext
        if (switching) return true
        if (index == currentLive(app) && index == config.activeProfile) return false
        switching = true
        runCatching { CookieManager.getInstance().flush() }
        config.activeProfile = index
        KioskLog.w("profile", "bascule vers « ${config.profileName(index)} » : redémarrage")
        KioskService.event("profile", JSONObject().put("index", index).put("name", config.profileName(index)))
        UiHolder.ui?.flashMessage("Changement de profil…")
        scheduleRelaunch(app)
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { CookieManager.getInstance().flush() }
            Process.killProcess(Process.myPid())
        }, RESTART_DELAY_MS)
        return true
    }

    /** Profile that owns the live WebView folder in this process. */
    private fun currentLive(context: Context): Int {
        val dataDir = context.applicationInfo.dataDir?.let { File(it) } ?: return 0
        return File(File(dataDir, STORE_DIR), "live").takeIf { it.exists() }
            ?.readText()?.trim()?.toIntOrNull() ?: 0
    }

    private fun scheduleRelaunch(context: Context) {
        val intent = Intent(context, KioskActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val pending = PendingIntent.getActivity(
            context, 43, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setExact(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + RELAUNCH_DELAY_MS, pending)
    }
}
