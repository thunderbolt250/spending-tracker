package com.emmy.spendingtracker.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object TxType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
}

object TxSource {
    const val MANUAL = "MANUAL"
    const val SMS = "SMS"
}

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["smsKey"], unique = true), Index(value = ["timestamp"])]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Long,
    val fee: Long = 0,
    val type: String = TxType.EXPENSE,
    val categoryId: Long? = null,
    val accountId: Long = Defaults.ACC_MOMO,
    val timestamp: Long = System.currentTimeMillis(),
    val note: String = "",
    val source: String = TxSource.MANUAL,
    /** Unique key for SMS-captured records, used to avoid importing the same message twice. */
    val smsKey: String? = null,
    val counterpartyPhone: String? = null,
    val balanceAfter: Long? = null,
    val rawSms: String? = null,
    /** SMS records are soft-deleted so a re-scan of the inbox doesn't bring them back. */
    val isDeleted: Boolean = false,
    /** Already sent to the Google Sheet; added in DB v4. */
    @ColumnInfo(defaultValue = "0") val sheetSynced: Boolean = false,
)

/** What this transaction does to the balance (amount + any M-Money fee). */
val TransactionEntity.total: Long get() = amount + fee
val TransactionEntity.isIncome: Boolean get() = type == TxType.INCOME
val TransactionEntity.signed: Long get() = if (isIncome) total else -total

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val color: Long,
    val iconKey: String,
    val isSystem: Boolean = false,
)

/** Which SIM's M-Money SMS feed an account. Slot 0 = SIM 1, slot 1 = SIM 2. */
object SimSource {
    const val NONE = "NONE"
    const val SIM1 = "SIM1"
    const val SIM2 = "SIM2"
    const val BOTH = "BOTH"

    val all = listOf(SIM1, SIM2, BOTH, NONE)

    fun slots(source: String): Set<Int> = when (source) {
        SIM1 -> setOf(0)
        SIM2 -> setOf(1)
        BOTH -> setOf(0, 1)
        else -> emptySet()
    }
}

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String,
    val style: Int = 0,
    val isSystem: Boolean = false,
    /** One of [SimSource]; added in DB v3. */
    @ColumnInfo(defaultValue = SimSource.NONE) val simSource: String = SimSource.NONE,
)

val AccountEntity.simSlots: Set<Int> get() = SimSource.slots(simSource)

/** The account whose SIM setting covers [slot], if any. */
fun List<AccountEntity>.forSlot(slot: Int): AccountEntity? = firstOrNull { slot in it.simSlots }

/** Another account already linked to one of the SIMs in [source], which blocks [account] from using it. */
fun List<AccountEntity>.simConflict(account: AccountEntity, source: String): AccountEntity? {
    val wanted = SimSource.slots(source)
    return firstOrNull { it.id != account.id && it.simSlots.any { s -> s in wanted } }
}

object Defaults {
    /** Removed in DB v2; kept so the migration can move its records. */
    const val ACC_CASH_REMOVED = 1L
    const val ACC_MOMO = 2L
    const val CAT_PAYMENTS = 1L
    const val CAT_TRANSFERS = 2L
    /** Default category for "You have received" M-Money SMS. */
    const val CAT_OTHER_INCOME = 14L

    val accounts = listOf(
        AccountEntity(ACC_MOMO, "MoMo", "phone", 1, true),
    )

    val categories = listOf(
        CategoryEntity(CAT_PAYMENTS, "Payments", TxType.EXPENSE, 0xFF0A84FF, "payments", true),
        CategoryEntity(CAT_TRANSFERS, "Transfers", TxType.EXPENSE, 0xFF5E5CE6, "transfer", true),
        CategoryEntity(3, "Food", TxType.EXPENSE, 0xFFBF5AF2, "food"),
        CategoryEntity(4, "Transport", TxType.EXPENSE, 0xFFFF9F0A, "transport"),
        CategoryEntity(5, "Airtime & Data", TxType.EXPENSE, 0xFF40C8E0, "airtime"),
        CategoryEntity(6, "Bills & Utilities", TxType.EXPENSE, 0xFFFFD60A, "bills"),
        CategoryEntity(7, "Shopping", TxType.EXPENSE, 0xFFFF375F, "shopping"),
        CategoryEntity(8, "Entertainment", TxType.EXPENSE, 0xFF30D158, "entertainment"),
        CategoryEntity(9, "Health", TxType.EXPENSE, 0xFFFF453A, "health"),
        CategoryEntity(10, "Education", TxType.EXPENSE, 0xFF64D2FF, "education"),
        CategoryEntity(11, "Other", TxType.EXPENSE, 0xFFAC8E68, "other"),
        CategoryEntity(12, "Salary", TxType.INCOME, 0xFF30D158, "salary"),
        CategoryEntity(13, "Allowance", TxType.INCOME, 0xFF40C8E0, "gift"),
        CategoryEntity(CAT_OTHER_INCOME, "Other Income", TxType.INCOME, 0xFFFFD60A, "savings"),
    )
}
