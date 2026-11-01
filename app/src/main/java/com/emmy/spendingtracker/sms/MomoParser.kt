package com.emmy.spendingtracker.sms

import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Parses MTN Rwanda M-Money SMS:
 *  - "*165*S*500 RWF transferred to Angelique MUKAMASABO (2507...) at 2026-09-27 18:54:54 .Fee: 20RWF.Balance: 90434RWF..."
 *  - "TxId:30848703659*S*Your payment of 2,700 RWF to DAVY GROUP Ltd 1464079 was completed at 2026-09-27 19:02:27. Balance: 87,734 RWF. Fee 0 RWF..."
 *  - "You have received 5000 RWF from NAME (*********540) at 2026-10-28 21:23:33 . Balance:2718450 RWF. FT Id: 31549996538."
 *    (optionally with "Message from sender: ..." before the balance)
 * Anything else returns null.
 */
object MomoParser {

    enum class Kind { PAYMENT, TRANSFER, RECEIVED }

    data class Parsed(
        val kind: Kind,
        val amount: Long,
        val fee: Long,
        val counterparty: String,
        val phone: String?,
        val dateText: String?,
        val txId: String?,
        val balance: Long?,
        /** "FT Id" of a received message. */
        val ftId: String? = null,
        /** "Message from sender: ..." of a received message, when not empty. */
        val senderMessage: String? = null,
    ) {
        val isIncome: Boolean get() = kind == Kind.RECEIVED

        /**
         * Duplicate-detection key. Received messages use the FT Id, or else a hash of SIM slot + body + time;
         * payments/transfers keep their original keys so already-imported records are still recognised.
         */
        fun key(fallbackTime: Long, body: String = "", slot: Int? = null): String {
            if (kind == Kind.RECEIVED) {
                return ftId?.let { "RCV:FT:$it" }
                    ?: ("RCV:H:" + sha256("${slot ?: "?"}|${normalize(body)}|${dateText ?: fallbackTime}"))
            }
            return txId?.let { "TX:$it" } ?: "${kind.name}:${dateText ?: fallbackTime}:$amount:${counterparty.lowercase()}"
        }

        fun timestamp(fallback: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
            dateText?.let {
                runCatching { LocalDateTime.parse(it, DATE_FMT).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
            } ?: fallback
    }

    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private const val DATE = """(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})"""
    private val I = RegexOption.IGNORE_CASE

    private val TRANSFER = Regex("""([\d,]+)\s*RWF transferred to (.+?)\s*(?:\((\+?\d+)\))?\s+at\s+$DATE""", I)
    private val TRANSFER_NO_DATE = Regex("""([\d,]+)\s*RWF transferred to (.+?)\s*\((\+?\d+)\)""", I)
    private val PAYMENT = Regex(
        """payment of ([\d,]+)\s*RWF to (.+?)\s+(?:(\d{3,})\s+)?(?:with token\s*[\w-]*\s+)?(?:was|has been)\s+completed(?:\s+at\s+$DATE)?""",
        I
    )
    private val FEE = Regex("""Fee\s*(?:was)?\s*:?\s*([\d,]+)\s*RWF""", I)
    private val BALANCE = Regex("""Balance\s*:?\s*([\d,]+)\s*RWF""", I)
    private val TXID = Regex("""TxId\s*:?\s*(\d+)""", I)

    /** "You have received X RWF from NAME (*****540) [on your mobile money account] [at DATE]" */
    private val RECEIVED = Regex(
        """^You have received ([\d,]+)\s*RWF from (.+?)\s*\(([*\d+ ]+)\)(?:\s*on your mobile money account)?(?:\s*at\s*$DATE)?""",
        I
    )
    /** Same, without the masked number: the date marks the end of the name. */
    private val RECEIVED_NO_NUMBER = Regex("""^You have received ([\d,]+)\s*RWF from (.+?)\s+at\s*$DATE""", I)
    private val FT_ID = Regex("""FT\s*Id\s*:?\s*(\d+)""", I)
    private val SENDER_MESSAGE = Regex("""Message from sender\s*:\s*(.*?)\s*\.?\s*(?:Your new )?Balance\s*:""", I)

    fun parse(body: String): Parsed? {
        val text = normalize(body)
        if (text.startsWith("You have received", ignoreCase = true)) return parseReceived(text)
        val fee = FEE.find(text)?.groupValues?.get(1)?.toAmount() ?: 0L
        val balance = BALANCE.find(text)?.groupValues?.get(1)?.toAmount()
        val txId = TXID.find(text)?.groupValues?.get(1)

        (TRANSFER.find(text) ?: TRANSFER_NO_DATE.find(text))?.let { m ->
            val amount = m.groupValues[1].toAmount() ?: return null
            return Parsed(
                kind = Kind.TRANSFER,
                amount = amount,
                fee = fee,
                counterparty = m.groupValues[2].cleanName(),
                phone = m.groupValues.getOrNull(3)?.ifBlank { null },
                dateText = m.groupValues.getOrNull(4)?.ifBlank { null },
                txId = txId,
                balance = balance,
            )
        }

        PAYMENT.find(text)?.let { m ->
            val amount = m.groupValues[1].toAmount() ?: return null
            return Parsed(
                kind = Kind.PAYMENT,
                amount = amount,
                fee = fee,
                counterparty = m.groupValues[2].cleanName(),
                phone = null,
                dateText = m.groupValues[4].ifBlank { null },
                txId = txId,
                balance = balance,
            )
        }
        return null
    }

    private fun parseReceived(text: String): Parsed? {
        val withNumber = RECEIVED.find(text)
        val m = withNumber ?: RECEIVED_NO_NUMBER.find(text) ?: return null
        val amount = m.groupValues[1].toAmount()?.takeIf { it > 0 } ?: return null
        val rest = text.substring(m.range.last + 1)
        return Parsed(
            kind = Kind.RECEIVED,
            amount = amount,
            fee = 0,
            counterparty = m.groupValues[2].cleanName(),
            phone = if (withNumber != null) m.groupValues[3].replace(" ", "").ifBlank { null } else null,
            dateText = (if (withNumber != null) m.groupValues[4] else m.groupValues[3]).ifBlank { null },
            txId = null,
            // The last balance/FT Id in the message, so a sender's message can't be mistaken for them
            balance = BALANCE.findAll(rest).lastOrNull()?.groupValues?.get(1)?.toAmount(),
            ftId = FT_ID.findAll(rest).lastOrNull()?.groupValues?.get(1),
            senderMessage = SENDER_MESSAGE.find(rest)?.groupValues?.get(1)?.trim()?.trimEnd('.')?.trim()?.ifBlank { null },
        )
    }

    private fun normalize(body: String): String = body.replace(Regex("\\s+"), " ").trim()

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun String.toAmount(): Long? = replace(",", "").toLongOrNull()
    private fun String.cleanName(): String = trim().trimEnd('.', ',', ':').ifBlank { "M-Money" }
}
