package com.tanguy.tabkiosk

import android.app.Application
import com.tanguy.tabkiosk.core.AppContext
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.ProfileManager
import com.tanguy.tabkiosk.core.Timers

class KioskApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.init(this)
        ConfigStore(this).ensureDefaults()
        // FEAT-034: must run before anything creates a WebView or touches CookieManager.
        ProfileManager.applyPending(this)
        // FEAT-037: timers saved before a process restart (profile switch, crash).
        Timers.init(this)
    }
}
