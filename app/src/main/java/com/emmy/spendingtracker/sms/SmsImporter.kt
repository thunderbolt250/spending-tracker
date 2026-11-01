package com.emmy.spendingtracker.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.emmy.spendingtracker.app
import com.emmy.spendingtracker.data.AccountEntity
import com.emmy.spendingtracker.data.Defaults
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.TxSource
import com.emmy.spendingtracker.data.TxType
import com.emmy.spendingtracker.data.forSlot
import com.emmy.spendingtracker.util.Notifier
import com.emmy.spendingtracker.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SmsImporter {

    private const val TAG = "SmsImporter"
    private val SENDER_HINTS = listOf("m-money", "mmoney", "momo", "mtn")

    enum class Outcome { ADDED, DUPLICATE, IGNORED, SKIPPED_NO_SIM, SKIPPED_NO_ACCOUNT }

    data class ScanResult(val added: Int = 0, val skipped: Int = 0)

    fun isMomoSender(address: String?): Boolean {
        val a = address?.lowercase() ?: return false
        return SENDER_HINTS.any { a.contains(it) }
    }

    private fun toTransaction(p: MomoParser.Parsed, body: String, smsTime: Long, accountId: Long, slot: Int?) = TransactionEntity(
        title = p.counterparty,
        amount = p.amount,
        fee = p.fee,
        type = if (p.isIncome) TxType.INCOME else TxType.EXPENSE,
        categoryId = when (p.kind) {
            MomoParser.Kind.PAYMENT -> Defaults.CAT_PAYMENTS
            MomoParser.Kind.TRANSFER -> Defaults.CAT_TRANSFERS
            MomoParser.Kind.RECEIVED -> Defaults.CAT_OTHER_INCOME
        },
        accountId = accountId,
        timestamp = p.timestamp(smsTime),
        note = if (p.isIncome) receivedNote(p) else "",
        source = TxSource.SMS,
        smsKey = p.key(smsTime, body, slot),
        counterpartyPhone = p.phone,
        balanceAfter = p.balance,
        rawSms = body,
    )

    private fun receivedNote(p: MomoParser.Parsed) = buildList {
        add("Received from ${p.counterparty}" + (p.phone?.let { " ($it)" } ?: ""))
        p.senderMessage?.let { add("Message: $it") }
        p.ftId?.let { add("FT Id: $it") }
    }.joinToString("\n")

    /**
     * Parse one SMS and store it in the account linked to the SIM it arrived on.
     * [slotOf] turns the message's subscription ID into a SIM slot.
     * [onlySlots] restricts a backfill to one account's SIMs; other messages are ignored.
     */
    suspend fun handle(
        context: Context,
        address: String?,
        body: String,
        smsTime: Long,
        subId: Int,
        notify: Boolean,
        accounts: List<AccountEntity>? = null,
        slotOf: (Int) -> Int? = { SimResolver.slotFor(context, it) },
        onlySlots: Set<Int>? = null,
    ): Outcome {
        val prefs = Prefs(context)
        val momoSender = isMomoSender(address)
        if (prefs.senderFilter && !momoSender) return Outcome.IGNORED
        val p = MomoParser.parse(body) ?: return Outcome.IGNORED
        // Income is only ever taken from the real M-Money sender, so a look-alike text can't add fake money.
        if (p.isIncome && !momoSender) return Outcome.IGNORED

        val slot = slotOf(subId)
        if (slot == null) {
            Log.w(TAG, "Skipped ${p.kind} SMS from $address at $smsTime: SIM unknown (subId=$subId)")
            return Outcome.SKIPPED_NO_SIM
        }
        if (onlySlots != null && slot !in onlySlots) return Outcome.IGNORED
        val repo = context.app().repo
        val account = (accounts ?: repo.getAccounts()).forSlot(slot)
        if (account == null) {
            Log.w(TAG, "Skipped ${p.kind} SMS from $address at $smsTime: no account linked to ${SimResolver.slotName(slot)}")
            return Outcome.SKIPPED_NO_ACCOUNT
        }

        val tx = toTransaction(p, body, smsTime, account.id, slot)
        val inserted = repo.insertFromSms(tx)
        if (inserted && notify) Notifier.captured(context, tx)
        return if (inserted) Outcome.ADDED else Outcome.DUPLICATE
    }

    fun hasReadPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /**
     * Scan the SMS inbox from [since] (epoch ms). Already-recorded messages are skipped, so this is safe to repeat.
     * [onlySlots] limits it to one account's SIMs (backfill).
     */
    suspend fun scanInbox(context: Context, since: Long, onlySlots: Set<Int>? = null): ScanResult = withContext(Dispatchers.IO) {
        if (!hasReadPermission(context)) return@withContext ScanResult()
        var added = 0
        var skipped = 0
        val accounts = context.app().repo.getAccounts()
        val slotOf = SimResolver.cachedSlots(context)
        try {
            queryInbox(context, since)?.use { c ->
                val hasSub = c.columnCount > 3
                while (c.moveToNext()) {
                    val body = c.getString(1) ?: continue
                    val subId = if (hasSub && !c.isNull(3)) c.getInt(3) else SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    when (handle(context, c.getString(0), body, c.getLong(2), subId, false, accounts, slotOf, onlySlots)) {
                        Outcome.ADDED -> added++
                        Outcome.SKIPPED_NO_SIM, Outcome.SKIPPED_NO_ACCOUNT -> skipped++
                        else -> {}
                    }
                }
            }
        } catch (_: SecurityException) {
        }
        if (skipped > 0) Log.w(TAG, "Inbox scan skipped $skipped M-Money message(s) whose SIM couldn't be matched to an account")
        ScanResult(added, skipped)
    }

    /** Inbox rows of (address, body, date[, sub_id]); falls back to no sub_id on devices without that column. */
    private fun queryInbox(context: Context, since: Long): Cursor? {
        val base = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        fun query(projection: Array<String>) = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, projection,
            "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC"
        )
        return try {
            query(base + Telephony.Sms.SUBSCRIPTION_ID)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "SMS inbox has no sub_id column; SIM can't be determined", e)
            query(base)
        } catch (e: android.database.SQLException) {
            Log.w(TAG, "SMS inbox has no sub_id column; SIM can't be determined", e)
            query(base)
        }
    }
}
