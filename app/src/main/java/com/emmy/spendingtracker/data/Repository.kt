package com.emmy.spendingtracker.data

import androidx.room.withTransaction

class Repository(private val db: AppDatabase) {
    val transactions = db.transactions().observeAll()
    val categories = db.categories().observeAll()
    val accounts = db.accounts().observeAll()

    suspend fun getTransaction(id: Long) = db.transactions().getById(id)

    suspend fun saveTransaction(t: TransactionEntity): Long =
        if (t.id == 0L) db.transactions().insert(t) else { db.transactions().update(t); t.id }

    suspend fun deleteTransaction(t: TransactionEntity) {
        if (t.smsKey != null) db.transactions().softDelete(t.id) else db.transactions().hardDelete(t.id)
    }

    /** @return true if this SMS was new and got recorded. */
    suspend fun insertFromSms(t: TransactionEntity): Boolean = db.transactions().insertIgnore(t) != -1L

    suspend fun saveCategory(c: CategoryEntity) {
        if (c.id == 0L) db.categories().insert(c) else db.categories().update(c)
    }

    suspend fun deleteCategory(c: CategoryEntity) = db.withTransaction {
        db.transactions().clearCategory(c.id)
        db.categories().delete(c)
    }

    suspend fun saveAccount(a: AccountEntity) {
        if (a.id == 0L) db.accounts().insert(a) else db.accounts().update(a)
    }

    suspend fun deleteAccount(a: AccountEntity) = db.withTransaction {
        db.transactions().moveAccount(a.id, Defaults.ACC_CASH)
        db.accounts().delete(a)
    }
}
