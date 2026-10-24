package com.emmy.spendingtracker.sms

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Parses MTN Rwanda M-Money SMS for outgoing money only:
 *  - "*165*S*500 RWF transferred to Angelique MUKAMASABO (2507...) at 2026-09-27 18:54:54 .Fee: 20RWF.Balance: 90434RWF..."
 *  - "TxId:30848703659*S*Your payment of 2,700 RWF to DAVY GROUP Ltd 1464079 was completed at 2026-09-27 19:02:27. Balance: 87,734 RWF. Fee 0 RWF..."
 * "Received" messages (and anything else) return null.
 */
object MomoParser {

    enum class Kind { PAYMENT, TRANSFER }

    data class Parsed(
        val kind: Kind,
        val amount: Long,
        val fee: Long,
        val counterparty: String,
        val phone: String?,
        val dateText: String?,
        val txId: String?,
        val balance: Long?,
    ) {
        fun key(fallbackTime: Long): String =
            txId?.let { "TX:$it" } ?: "${kind.name}:${dateText ?: fallbackTime}:$amount:${counterparty.lowercase()}"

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

    fun parse(body: String): Parsed? {
        val text = body.replace(Regex("\\s+"), " ").trim()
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

    private fun String.toAmount(): Long? = replace(",", "").toLongOrNull()
    private fun String.cleanName(): String = trim().trimEnd('.', ',', ':').ifBlank { "M-Money" }
}
