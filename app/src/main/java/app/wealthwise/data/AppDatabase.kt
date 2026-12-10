package app.wealthwise.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.wealthwise.core.DbMigrations

@Database(
    entities = [
        TransactionEntity::class, CategoryEntity::class, BudgetEntity::class, MerchantRuleEntity::class,
        EmailAccountEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactions(): TransactionDao
    abstract fun categories(): CategoryDao
    abstract fun budgets(): BudgetDao
    abstract fun merchantRules(): MerchantRuleDao
    abstract fun emailAccounts(): EmailAccountDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "wealthwise.db")
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }

        /** Cash wallet + multiple email accounts. The SQL is unit tested in core (DbMigrationTest). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DbMigrations.V1_TO_V2.forEach(db::execSQL)
            }
        }
    }
}
