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

    /** Deletes [a]; its records move to [moveTo], or are deleted along with it when null. */
    suspend fun deleteAccount(a: AccountEntity, moveTo: Long?) = db.withTransaction {
        if (moveTo != null) {
            db.transactions().moveAccount(a.id, moveTo)
        } else {
            db.transactions().hardDeleteByAccount(a.id)
            db.transactions().softDeleteByAccount(a.id)
        }
        db.accounts().delete(a)
    }
}
