package com.emmy.spendingtracker.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE isDeleted = 0 ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 ORDER BY timestamp DESC")
    suspend fun getAll(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    /** SMS income for [accountId] since [since] that hasn't reached the Google Sheet yet, oldest first. */
    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND type = 'INCOME' AND smsKey IS NOT NULL " +
            "AND sheetSynced = 0 AND accountId = :accountId AND timestamp >= :since ORDER BY timestamp ASC LIMIT :limit"
    )
    suspend fun pendingForSheet(accountId: Long, since: Long, limit: Int): List<TransactionEntity>

    @Query(
        "SELECT COUNT(*) FROM transactions WHERE isDeleted = 0 AND type = 'INCOME' AND smsKey IS NOT NULL " +
            "AND sheetSynced = 0 AND accountId = :accountId AND timestamp >= :since"
    )
    suspend fun countPendingForSheet(accountId: Long, since: Long): Int

    @Query("UPDATE transactions SET sheetSynced = 1 WHERE id IN (:ids)")
    suspend fun markSheetSynced(ids: List<Long>)

    /**
     * The M-Money SMS just before [timestamp] (ties broken by [id]) on [accountId] that states a balance.
     * Deleted records count too: the balance in their SMS is still real.
     */
    @Query(
        "SELECT * FROM transactions WHERE accountId = :accountId AND smsKey IS NOT NULL AND balanceAfter IS NOT NULL " +
            "AND (timestamp < :timestamp OR (timestamp = :timestamp AND id < :id)) ORDER BY timestamp DESC, id DESC LIMIT 1"
    )
    suspend fun previousWithBalance(accountId: Long, timestamp: Long, id: Long): TransactionEntity?

    @Insert
    suspend fun insert(t: TransactionEntity): Long

    /** Returns -1 when a record with the same smsKey already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(t: TransactionEntity): Long

    @Update
    suspend fun update(t: TransactionEntity)

    @Query("UPDATE transactions SET isDeleted = 1 WHERE id = :id")
    suspend fun softDelete(id: Long)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun hardDelete(id: Long)

    @Query("UPDATE transactions SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategory(categoryId: Long)

    @Query("UPDATE transactions SET accountId = :to WHERE accountId = :from")
    suspend fun moveAccount(from: Long, to: Long)

    @Query("DELETE FROM transactions WHERE accountId = :accountId AND smsKey IS NULL")
    suspend fun hardDeleteByAccount(accountId: Long)

    /** SMS records are only soft-deleted so a re-scan of the inbox doesn't bring them back. */
    @Query("UPDATE transactions SET isDeleted = 1 WHERE accountId = :accountId AND smsKey IS NOT NULL")
    suspend fun softDeleteByAccount(accountId: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY id")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM categories WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Insert
    suspend fun insert(c: CategoryEntity): Long

    @Update
    suspend fun update(c: CategoryEntity)

    @Delete
    suspend fun delete(c: CategoryEntity)
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY id")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY id")
    suspend fun getAll(): List<AccountEntity>

    @Insert
    suspend fun insert(a: AccountEntity): Long

    @Update
    suspend fun update(a: AccountEntity)

    @Delete
    suspend fun delete(a: AccountEntity)
}
