package com.emmy.spendingtracker

import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.TxType
import com.emmy.spendingtracker.pc.SheetSync
import com.emmy.spendingtracker.sms.MomoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BalanceGapTest {

    private fun tx(sms: String): TransactionEntity {
        val p = MomoParser.parse(sms)!!
        return TransactionEntity(
            title = p.counterparty, amount = p.amount, fee = p.fee,
            type = if (p.kind == MomoParser.Kind.RECEIVED) TxType.INCOME else TxType.EXPENSE,
            balanceAfter = p.balance, rawSms = sms,
        )
    }

    private val kazeem = tx("You have received 5000 RWF from KAZEEM FATAI OLABAMIJI (*********719) at 2026-11-05 16:04:08 . Balance:3408450 RWF. FT Id: 31728546439.")
    private val gustave = tx("You have received 20000 RWF from Gustave HARINTWARI (*********907) at 2026-11-05 17:34:03 . Balance:3448450 RWF. FT Id: 31730886806.")
    private val elie = tx("You have received 20000 RWF from Elie BITONDA TUYIZERE (*********737) at 2026-11-05 22:25:52 . Balance:3488450 RWF. FT Id: 31738827439.")
    private val melissa = tx("You have received 20000 RWF from Melissa IKIREZI CYUZUZO (*********658) at 2026-11-05 23:22:50 . Balance:3508450 RWF. FT Id: 31739200330.")

    @Test fun missingSmsShowsAsGap() {
        // 3,408,450 + 20,000 should be 3,428,450, but Gustave's SMS says 3,448,450
        assertEquals(20_000L, SheetSync.balanceGap(gustave, kazeem))
    }

    @Test fun secondGapInTheSameEvening() {
        // 3,448,450 + 20,000 should be 3,468,450, but Elie's SMS says 3,488,450
        assertEquals(20_000L, SheetSync.balanceGap(elie, gustave))
    }

    @Test fun consecutivePaymentsHaveNoGap() {
        assertEquals(0L, SheetSync.balanceGap(melissa, elie))
    }

    @Test fun spendingInBetweenIsNegative() {
        // A transfer out between the two (its SMS lost) makes the balance lower than expected
        val afterSpending = gustave.copy(balanceAfter = 3_400_000)
        assertEquals(-28_450L, SheetSync.balanceGap(afterSpending, kazeem))
    }

    @Test fun spendingSmsIsUsedAsTheStartingPoint() {
        val transfer = tx("*165*S*48450 RWF transferred to Justine UWASE (250788000000) at 2026-11-05 17:00:00 .Fee: 100RWF.Balance: 3360000RWF.")
        assertEquals(0L, SheetSync.balanceGap(gustave.copy(balanceAfter = 3_380_000), transfer))
    }

    @Test fun unknownBalanceMeansNoGap() {
        assertNull(SheetSync.balanceGap(gustave, null))
        assertNull(SheetSync.balanceGap(gustave, kazeem.copy(balanceAfter = null)))
    }
}
