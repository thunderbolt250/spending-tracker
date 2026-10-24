package com.emmy.spendingtracker.util

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var userName: String
        get() = sp.getString("name", "Emmy") ?: "Emmy"
        set(v) = sp.edit().putString("name", v).apply()

    /** Capture M-Money SMS as they arrive. */
    var autoCapture: Boolean
        get() = sp.getBoolean("auto_capture", true)
        set(v) = sp.edit().putBoolean("auto_capture", v).apply()

    /** Only accept messages from the M-Money sender. */
    var senderFilter: Boolean
        get() = sp.getBoolean("sender_filter", true)
        set(v) = sp.edit().putBoolean("sender_filter", v).apply()

    var lastScan: Long
        get() = sp.getLong("last_scan", 0L)
        set(v) = sp.edit().putLong("last_scan", v).apply()
}
