package com.tanguy.tabkiosk.core

import android.annotation.SuppressLint
import android.content.Context

/**
 * Holds the application context so that services, broadcast receivers and the
 * embedded HTTP/MQTT layers do not need to pass it around.
 */
@SuppressLint("StaticFieldLeak")
object AppContext {
    private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun get(): Context? = app

    fun require(): Context = app ?: error("AppContext has not been initialised")
}
