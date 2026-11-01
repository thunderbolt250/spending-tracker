package com.emmy.spendingtracker

import com.emmy.spendingtracker.data.AccountEntity
import com.emmy.spendingtracker.data.SimSource
import com.emmy.spendingtracker.data.forSlot
import com.emmy.spendingtracker.data.simConflict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimRoutingTest {

    private val guild = AccountEntity(1, "Guild MOMO Account", "phone", simSource = SimSource.SIM1)
    private val personal = AccountEntity(2, "Personal MOMO Account", "phone", simSource = SimSource.SIM2)
    private val cash = AccountEntity(3, "Cash", "wallet")

    @Test fun routesBySlot() {
        val accounts = listOf(cash, guild, personal)
        assertEquals(guild, accounts.forSlot(0))
        assertEquals(personal, accounts.forSlot(1))
    }

    @Test fun noLinkedAccountMeansNoRoute() {
        assertNull(listOf(cash).forSlot(0))
        assertNull(listOf(guild).forSlot(1))
    }

    @Test fun bothCoversEitherSlot() {
        val both = cash.copy(simSource = SimSource.BOTH)
        assertEquals(both, listOf(both).forSlot(0))
        assertEquals(both, listOf(both).forSlot(1))
    }

    @Test fun simCanOnlyBelongToOneAccount() {
        val accounts = listOf(cash, guild, personal)
        assertEquals(guild, accounts.simConflict(cash, SimSource.SIM1))
        assertEquals(personal, accounts.simConflict(cash, SimSource.SIM2))
        assertEquals(guild, accounts.simConflict(cash, SimSource.BOTH))
        assertNull(accounts.simConflict(cash, SimSource.NONE))
        // An account keeping its own SIM isn't a conflict
        assertNull(accounts.simConflict(guild, SimSource.SIM1))
        assertEquals(personal, accounts.simConflict(guild, SimSource.BOTH))
    }
}
