package com.tanguy.tabkiosk.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.KioskRuntime
import com.tanguy.tabkiosk.ui.KioskActivity

class KioskDeviceAdmin : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        applyPolicies(context)
    }

    companion object {
        fun component(context: Context): ComponentName =
            ComponentName(context, KioskDeviceAdmin::class.java)

        fun isAdminActive(context: Context): Boolean {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            return dpm.isAdminActive(component(context))
        }

        fun isDeviceOwner(context: Context): Boolean {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            return dpm.isDeviceOwnerApp(context.packageName)
        }

        /** Device owner only; no-op otherwise. */
        fun setStatusBarDisabled(context: Context, disabled: Boolean) {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (!dpm.isDeviceOwnerApp(context.packageName)) return
            runCatching { dpm.setStatusBarDisabled(component(context), disabled) }
        }

        /**
         * Applied only when the app is device owner. Safe to call repeatedly.
         */
        fun applyPolicies(context: Context) {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (!dpm.isDeviceOwnerApp(context.packageName)) return
            val admin = component(context)

            runCatching { dpm.setLockTaskPackages(admin, arrayOf(context.packageName)) }
            // FEAT-006: while the kiosk is suspended with the PIN, keep the status bar usable.
            runCatching { dpm.setStatusBarDisabled(admin, !KioskRuntime.kioskSuspended) }
            runCatching { dpm.setKeyguardDisabled(admin, true) }
            if (Build.VERSION.SDK_INT >= 28) {
                runCatching { dpm.setLockTaskFeatures(admin, 0) }
            }
            runCatching {
                val filter = IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addCategory(Intent.CATEGORY_DEFAULT)
                }
                dpm.addPersistentPreferredActivity(
                    admin,
                    filter,
                    ComponentName(context, KioskActivity::class.java),
                )
            }
            runCatching {
                dpm.setGlobalSetting(admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "1")
            }
            // FEAT-005: reversible from the settings (or a config import).
            val block = ConfigStore(context).blockUninstall
            runCatching { dpm.setUninstallBlocked(admin, context.packageName, block) }
                .onFailure { KioskLog.e("admin", "setUninstallBlocked : ${it.message}") }
        }

        fun isUninstallBlocked(context: Context): Boolean {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (!dpm.isDeviceOwnerApp(context.packageName)) return false
            return runCatching { dpm.isUninstallBlocked(component(context), context.packageName) }
                .getOrDefault(false)
        }

        /** FEAT-004: device owner only (API 24+). Throws if the reboot is refused. */
        fun reboot(context: Context) {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            check(dpm.isDeviceOwnerApp(context.packageName)) { "device owner required" }
            dpm.reboot(component(context))
        }
    }
}
