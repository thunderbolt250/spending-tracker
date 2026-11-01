package com.emmy.spendingtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [TransactionEntity::class, CategoryEntity::class, AccountEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactions(): TransactionDao
    abstract fun categories(): CategoryDao
    abstract fun accounts(): AccountDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "spending.db")
                .addCallback(SeedCallback)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
                .also { instance = it }
        }
    }
}

/** v2: the Cash account was removed; its records move to MoMo. */
private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "UPDATE transactions SET accountId = ? WHERE accountId = ?",
            arrayOf<Any>(Defaults.ACC_MOMO, Defaults.ACC_CASH_REMOVED)
        )
        db.execSQL("DELETE FROM accounts WHERE id = ?", arrayOf<Any>(Defaults.ACC_CASH_REMOVED))
    }
}

/** v3: accounts can be linked to a SIM. Existing accounts start as "None" (manual only). */
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN simSource TEXT NOT NULL DEFAULT '${SimSource.NONE}'")
    }
}

/** v4: remembers which received payments were already sent to the Google Sheet. */
private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN sheetSynced INTEGER NOT NULL DEFAULT 0")
    }
}

private object SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        Defaults.accounts.forEach {
            db.execSQL(
                "INSERT INTO accounts (id, name, iconKey, style, isSystem) VALUES (?, ?, ?, ?, ?)",
                arrayOf<Any>(it.id, it.name, it.iconKey, it.style, if (it.isSystem) 1 else 0)
            )
        }
        Defaults.categories.forEach {
            db.execSQL(
                "INSERT INTO categories (id, name, type, color, iconKey, isSystem) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(it.id, it.name, it.type, it.color, it.iconKey, if (it.isSystem) 1 else 0)
            )
        }
    }
}
