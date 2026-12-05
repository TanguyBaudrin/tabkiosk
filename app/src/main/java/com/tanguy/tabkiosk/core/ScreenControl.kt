package com.tanguy.tabkiosk.core

import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.tanguy.tabkiosk.admin.KioskDeviceAdmin
import com.tanguy.tabkiosk.ui.KioskActivity

object ScreenControl {

    @SuppressLint("WakelockTimeout", "Deprecation")
    fun on(context: Context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE,
            "tabkiosk:wake",
        )
        wakeLock.acquire(15_000)
        SleepSchedule.onInteraction()

        UiHolder.ui?.setScreen(true)

        val intent = Intent(context, KioskActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(KioskActivity.EXTRA_WAKE, true)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // Background activity start can be refused on some OEM builds.
            KioskLog.w("screen", "réveil : activité non relancée (${e.javaClass.simpleName})")
        }
    }

    fun off(context: Context) {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = KioskDeviceAdmin.component(context)
        if (dpm.isAdminActive(admin)) {
            dpm.lockNow()
        } else {
            // Fallback: dim the app window to the minimum.
            UiHolder.ui?.applyBrightness(1)
            KioskLog.w("screen", "screenOff sans admin : luminosité minimale, écran allumé")
        }
    }

    /** Real screen state (BUG-007): false after the power button, a timeout or lockNow(). */
    fun isInteractive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
    }

    fun isAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(ComponentName(context, KioskDeviceAdmin::class.java))
    }
}
