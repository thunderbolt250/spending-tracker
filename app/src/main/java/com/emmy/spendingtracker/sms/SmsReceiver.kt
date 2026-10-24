package com.emmy.spendingtracker.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.emmy.spendingtracker.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!Prefs(context).autoCapture) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val appContext = context.applicationContext
        // Long SMS arrive in several parts; stitch them per sender.
        val bySender = messages.groupBy { it.originatingAddress ?: "" }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                bySender.forEach { (address, parts) ->
                    val body = parts.joinToString("") { it.messageBody ?: "" }
                    SmsImporter.handle(appContext, address, body, parts.first().timestampMillis, notify = true)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
