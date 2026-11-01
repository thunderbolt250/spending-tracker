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

    /** Serve records to the Windows app on the local network. */
    var pcShare: Boolean
        get() = sp.getBoolean("pc_share", false)
        set(v) = sp.edit().putBoolean("pc_share", v).apply()

    /** PIN the Windows app must send; created on first use. */
    val pcPin: String
        get() = sp.getString("pc_pin", null) ?: newPcPin()

    fun newPcPin(): String {
        val pin = (java.security.SecureRandom().nextInt(900_000) + 100_000).toString()
        sp.edit().putString("pc_pin", pin).apply()
        return pin
    }

    /** Google Apps Script web-app URL that appends received payments to the sheet. */
    var sheetUrl: String
        get() = sp.getString("sheet_url", "") ?: ""
        set(v) = sp.edit().putString("sheet_url", v).apply()

    var sheetToken: String
        get() = sp.getString("sheet_token", "") ?: ""
        set(v) = sp.edit().putString("sheet_token", v).apply()

    /** Account whose received payments go to the sheet; -1 = off. */
    var sheetAccountId: Long
        get() = sp.getLong("sheet_account", -1L)
        set(v) = sp.edit().putLong("sheet_account", v).apply()

    /** Only payments received from this time on are sent. */
    var sheetSince: Long
        get() = sp.getLong("sheet_since", 0L)
        set(v) = sp.edit().putLong("sheet_since", v).apply()

    /** Outcome of the last send, shown in Settings and the PC app. */
    var sheetLastResult: String
        get() = sp.getString("sheet_last", "") ?: ""
        set(v) = sp.edit().putString("sheet_last", v).apply()
}
