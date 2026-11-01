package com.emmy.spendingtracker

import com.emmy.spendingtracker.sms.MomoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class MomoParserTest {

    @Test fun transfer() {
        val sms = "*165*S*500 RWF transferred to Angelique MUKAMASABO (250783171723) at 2026-09-27 18:54:54 .Fee: 20RWF.Balance: 90434RWF.Dial *182*1*3# and send money abroad *RW#"
        val p = MomoParser.parse(sms)!!
        assertEquals(MomoParser.Kind.TRANSFER, p.kind)
        assertEquals(500L, p.amount)
        assertEquals(20L, p.fee)
        assertEquals("Angelique MUKAMASABO", p.counterparty)
        assertEquals("250783171723", p.phone)
        assertEquals("2026-09-27 18:54:54", p.dateText)
        assertEquals(90434L, p.balance)
    }

    @Test fun transferUserExample() {
        val sms = "*165*S*3000 RWF transferred to Justine TUYIZERE (250795398455) at 2026-10-28 14:00:05 .Fee: 100RWF.Balance: 30164RWF."
        val p = MomoParser.parse(sms)!!
        assertEquals(MomoParser.Kind.TRANSFER, p.kind)
        assertEquals(3000L, p.amount)
        assertEquals(100L, p.fee)
        assertEquals("Justine TUYIZERE", p.counterparty)
        assertEquals("250795398455", p.phone)
        assertEquals("2026-10-28 14:00:05", p.dateText)
        assertEquals(30164L, p.balance)
        // Expense keys are unchanged from before, so already-imported transfers are still recognised.
        assertEquals("TRANSFER:2026-10-28 14:00:05:3000:justine tuyizere", p.key(0, sms, 1))
    }

    @Test fun transferWithLineBreaks() {
        val sms = "*165*S*6000\nRWF transferred\nto Constance\nMUKANDAHIRO\n(250786228004)\nat 2026-09-27 19:10:01 .Fee: 100RWF.Balance: 81634RWF."
        val p = MomoParser.parse(sms)!!
        assertEquals(6000L, p.amount)
        assertEquals("Constance MUKANDAHIRO", p.counterparty)
        assertEquals(100L, p.fee)
    }

    @Test fun payment() {
        val sms = "TxId:30848703659*S*Your payment of 2,700 RWF to DAVY GROUP Ltd 1464079 was completed at 2026-09-27 19:02:27. Balance: 87,734 RWF. Fee 0 RWF.*EN#"
        val p = MomoParser.parse(sms)!!
        assertEquals(MomoParser.Kind.PAYMENT, p.kind)
        assertEquals(2700L, p.amount)
        assertEquals(0L, p.fee)
        assertEquals("DAVY GROUP Ltd", p.counterparty)
        assertEquals("30848703659", p.txId)
        assertEquals(87734L, p.balance)
        assertEquals("TX:30848703659", p.key(0))
    }

    @Test fun airtimePayment() {
        val sms = "*162*TxId:1234567*S*Your payment of 1,000 RWF to Airtime with token  has been completed at 2026-09-28 08:00:00. Fee was 0 RWF. Your new balance: 5,000 RWF ."
        val p = MomoParser.parse(sms)!!
        assertEquals(1000L, p.amount)
        assertEquals("Airtime", p.counterparty)
    }

    // --- Received (income) ---

    private val formatA = "You have received 5000 RWF from NCHIFOR FAITH WENYI EBOB (*********540) at 2026-10-28 21:23:33 . Balance:2718450 RWF. FT Id: 31549996538."
    private val formatB = "You have received 20000 RWF from HATEGEKIMANA MERCI ARSENE (*********915) at 2026-10-28 14:26:15. Message from sender: Sender:HATEGEKIMANA MERCI ARSENE,AcctId:4008100611864,FSPId:085,FSP:EquityBank. Balance:2713450 RWF. FT Id: 31538518418."

    @Test fun receivedFormatA() {
        val p = MomoParser.parse(formatA)!!
        assertEquals(MomoParser.Kind.RECEIVED, p.kind)
        assertTrue(p.isIncome)
        assertEquals(5000L, p.amount)
        assertEquals(0L, p.fee)
        assertEquals("NCHIFOR FAITH WENYI EBOB", p.counterparty)
        assertEquals("*********540", p.phone)
        assertEquals("2026-10-28 21:23:33", p.dateText)
        assertEquals(2718450L, p.balance)
        assertEquals("31549996538", p.ftId)
        assertNull(p.senderMessage)
        assertEquals("RCV:FT:31549996538", p.key(0, formatA, 0))
    }

    @Test fun receivedFormatB() {
        val p = MomoParser.parse(formatB)!!
        assertEquals(MomoParser.Kind.RECEIVED, p.kind)
        assertEquals(20000L, p.amount)
        assertEquals("HATEGEKIMANA MERCI ARSENE", p.counterparty)
        assertEquals("*********915", p.phone)
        assertEquals("2026-10-28 14:26:15", p.dateText)
        assertEquals("Sender:HATEGEKIMANA MERCI ARSENE,AcctId:4008100611864,FSPId:085,FSP:EquityBank", p.senderMessage)
        assertEquals(2713450L, p.balance)
        assertEquals("31538518418", p.ftId)
    }

    @Test fun receivedUsesBodyDateNotSmsTime() {
        val p = MomoParser.parse(formatA)!!
        val expected = java.time.LocalDateTime.of(2026, 10, 28, 21, 23, 33).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(expected, p.timestamp(fallback = 123L, zone = ZoneOffset.UTC))
    }

    @Test fun receivedToleratesSpacingVariations() {
        val sms = "You have received  5000 RWF from NCHIFOR FAITH\nWENYI EBOB (*********540) at 2026-10-28 21:23:33. Balance: 2718450 RWF.FT Id:31549996538"
        val p = MomoParser.parse(sms)!!
        assertEquals(5000L, p.amount)
        assertEquals("NCHIFOR FAITH WENYI EBOB", p.counterparty)
        assertEquals("2026-10-28 21:23:33", p.dateText)
        assertEquals(2718450L, p.balance)
        assertEquals("31549996538", p.ftId)
    }

    @Test fun receivedOlderFormatWithEmptySenderMessage() {
        val sms = "You have received 10000 RWF from John DOE (*********123) on your mobile money account at 2026-09-27 10:00:00. Message from sender: . Your new balance:100434 RWF."
        val p = MomoParser.parse(sms)!!
        assertEquals(MomoParser.Kind.RECEIVED, p.kind)
        assertEquals(10000L, p.amount)
        assertEquals("John DOE", p.counterparty)
        assertEquals("2026-09-27 10:00:00", p.dateText)
        assertEquals(100434L, p.balance)
        assertNull(p.senderMessage)
        assertNull(p.ftId)
    }

    @Test fun receivedWithoutFtIdKeyedByHashOfSimBodyAndTime() {
        val sms = formatA.substringBefore(" FT Id")
        val p = MomoParser.parse(sms)!!
        assertNull(p.ftId)
        val sim1 = p.key(1000L, sms, 0)
        assertTrue(sim1.startsWith("RCV:H:"))
        assertEquals(sim1, p.key(1000L, sms, 0))
        // Same text spread differently over lines (e.g. multi-part SMS) gives the same key
        assertEquals(sim1, p.key(1000L, sms.replace(" (", "\n("), 0))
        assertNotEquals(sim1, p.key(1000L, sms, 1))
    }

    @Test fun senderMessageCannotFakeBalanceOrFtId() {
        val sms = "You have received 100 RWF from EVE (*********111) at 2026-10-28 10:00:00. Message from sender: Balance:999 RWF FT Id: 1. Balance:5000 RWF. FT Id: 222."
        val p = MomoParser.parse(sms)!!
        assertEquals(5000L, p.balance)
        assertEquals("222", p.ftId)
    }

    // --- Malformed ---

    @Test fun malformedMessagesAreIgnored() {
        listOf(
            "",
            "Hello, your MoMo PIN was changed.",
            "You have received RWF from NOBODY (*********540) at 2026-10-28 21:23:33 . Balance:2718450 RWF.",
            "You have received abc RWF from NCHIFOR (*********540) at 2026-10-28 21:23:33 .",
            "You have received 0 RWF from NCHIFOR (*********540) at 2026-10-28 21:23:33 .",
            "You have received 5000 RWF from SOMEONE",
            "You have received 5000 USD from NCHIFOR (*********540) at 2026-10-28 21:23:33 .",
            "RWF transferred to someone",
            "Your payment of RWF to X was completed",
        ).forEach { assertNull("Should not parse: $it", MomoParser.parse(it)) }
    }

    @Test fun receivedWithBadDateFallsBackToSmsTime() {
        val sms = "You have received 5000 RWF from NCHIFOR (*********540) at 2026-13-45 99:99:99 . Balance:1 RWF. FT Id: 9."
        val p = MomoParser.parse(sms)!!
        assertEquals(5000L, p.amount)
        assertEquals(42L, p.timestamp(42L))
    }
}
