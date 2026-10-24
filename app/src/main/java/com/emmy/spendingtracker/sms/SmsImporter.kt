package com.emmy.spendingtracker.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.emmy.spendingtracker.app
import com.emmy.spendingtracker.data.Defaults
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.TxSource
import com.emmy.spendingtracker.data.TxType
import com.emmy.spendingtracker.util.Notifier
import com.emmy.spendingtracker.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SmsImporter {

    private val SENDER_HINTS = listOf("m-money", "mmoney", "momo", "mtn")

    fun isMomoSender(address: String?): Boolean {
        val a = address?.lowercase() ?: return false
        return SENDER_HINTS.any { a.contains(it) }
    }

    fun toTransaction(body: String, smsTime: Long): TransactionEntity? {
        val p = MomoParser.parse(body) ?: return null
        return TransactionEntity(
            title = p.counterparty,
            amount = p.amount,
            fee = p.fee,
            type = TxType.EXPENSE,
            categoryId = if (p.kind == MomoParser.Kind.PAYMENT) Defaults.CAT_PAYMENTS else Defaults.CAT_TRANSFERS,
            accountId = Defaults.ACC_MOMO,
            timestamp = p.timestamp(smsTime),
            source = TxSource.SMS,
            smsKey = p.key(smsTime),
            counterpartyPhone = p.phone,
            balanceAfter = p.balance,
            rawSms = body,
        )
    }

    /** Parse one SMS and store it if it's an M-Money payment/transfer. Returns true if newly recorded. */
    suspend fun handle(context: Context, address: String?, body: String, smsTime: Long, notify: Boolean): Boolean {
        val prefs = Prefs(context)
        if (prefs.senderFilter && !isMomoSender(address)) return false
        val tx = toTransaction(body, smsTime) ?: return false
        val inserted = context.app().repo.insertFromSms(tx)
        if (inserted && notify) Notifier.captured(context, tx)
        return inserted
    }

    fun hasReadPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** Scan the SMS inbox from [since] (epoch ms). Returns how many new expenses were added. */
    suspend fun scanInbox(context: Context, since: Long): Int = withContext(Dispatchers.IO) {
        if (!hasReadPermission(context)) return@withContext 0
        var added = 0
        try {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} >= ?",
                arrayOf(since.toString()),
                "${Telephony.Sms.DATE} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val body = c.getString(1) ?: continue
                    if (handle(context, c.getString(0), body, c.getLong(2), notify = false)) added++
                }
            }
        } catch (_: SecurityException) {
        }
        added
    }
}
