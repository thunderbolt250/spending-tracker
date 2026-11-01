package com.emmy.spendingtracker.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.emmy.spendingtracker.pc.SheetSync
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
        // Which SIM this arrived on; resolved to a slot (and an account) in SmsImporter.
        val subId = SimResolver.subIdFromIntent(intent)
        // Long SMS arrive in several parts; stitch them per sender.
        val bySender = messages.groupBy { it.originatingAddress ?: "" }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            var added = false
            try {
                bySender.forEach { (address, parts) ->
                    val body = parts.joinToString("") { it.messageBody ?: "" }
                    val outcome = SmsImporter.handle(appContext, address, body, parts.first().timestampMillis, subId, notify = true)
                    if (outcome == SmsImporter.Outcome.ADDED) added = true
                }
            } finally {
                pending.finish()
            }
            // Not held under goAsync's time limit; anything that doesn't get through is retried later.
            if (added) SheetSync.syncPending(appContext)
        }
    }
}
