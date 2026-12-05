package com.tanguy.tabkiosk.boot

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tanguy.tabkiosk.core.ConfigStore
import com.tanguy.tabkiosk.core.KioskLog
import com.tanguy.tabkiosk.core.UiHolder
import com.tanguy.tabkiosk.service.KioskService
import com.tanguy.tabkiosk.ui.KioskActivity

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val config = ConfigStore(context)
        KioskLog.i("boot", intent?.action?.substringAfterLast('.') ?: "boot")
        KioskService.start(context)
        Watchdog.schedule(context)
        if (config.launchOnBoot) Watchdog.launchActivity(context)
    }
}

object Watchdog {
    private const val REQUEST_CODE = 42
    private const val PERIOD_MS = 5 * 60 * 1000L

    fun schedule(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, WatchdogReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + 60_000,
            PERIOD_MS,
            pending,
        )
    }

    /** Some OEMs block activity starts from the background: never crash, log instead. */
    fun launchActivity(context: Context): Boolean {
        val launch = Intent(context, KioskActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(launch)
            true
        } catch (e: Exception) {
            KioskLog.w("watchdog", "activité non relancée : ${e.javaClass.simpleName}")
            false
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, WatchdogReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.cancel(pending)
    }
}

/**
 * Every ~5 min (inexact). Restarts the service if it was stopped or killed, and the kiosk
 * activity if it was destroyed while `launch_on_boot` is on (BUG-009).
 * Limit: alarms are cancelled by `force-stop`, so nothing can relaunch a force-stopped app
 * until the next boot or manual launch.
 */
class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (KioskService.instance == null) {
            KioskLog.w("watchdog", "service absent : relance")
            KioskService.start(context)
        }
        if (UiHolder.ui == null && ConfigStore(context).launchOnBoot) {
            KioskLog.w("watchdog", "activité absente : relance")
            Watchdog.launchActivity(context)
        }
    }
}
