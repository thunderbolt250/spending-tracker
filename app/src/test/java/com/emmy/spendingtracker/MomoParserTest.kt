package com.emmy.spendingtracker

import com.emmy.spendingtracker.sms.MomoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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

    @Test fun receivedIsIgnored() {
        val sms = "You have received 10000 RWF from John DOE (*********123) on your mobile money account at 2026-09-27 10:00:00. Message from sender: . Your new balance:100434 RWF."
        assertNull(MomoParser.parse(sms))
    }
}
