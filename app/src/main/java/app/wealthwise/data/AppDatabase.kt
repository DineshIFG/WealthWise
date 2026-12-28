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
        EmailAccountEntity::class, GoalEntity::class, GoalEntryEntity::class, BillEntity::class,
        DayCloseEntity::class, CreditPersonEntity::class, CreditEntryEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactions(): TransactionDao
    abstract fun categories(): CategoryDao
    abstract fun budgets(): BudgetDao
    abstract fun merchantRules(): MerchantRuleDao
    abstract fun emailAccounts(): EmailAccountDao
    abstract fun goals(): GoalDao
    abstract fun bills(): BillDao
    abstract fun dayCloses(): DayCloseDao
    abstract fun credit(): CreditDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "wealthwise.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build().also { instance = it }
        }

        /** Business money, day closes and the credit book. Unit tested in core. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DbMigrations.V3_TO_V4.forEach(db::execSQL)
            }
        }

        /** Savings goals, bills, and the country-neutral remittance category. Unit tested in core. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DbMigrations.V2_TO_V3.forEach(db::execSQL)
            }
        }

        /** Cash wallet + multiple email accounts. The SQL is unit tested in core (DbMigrationTest). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DbMigrations.V1_TO_V2.forEach(db::execSQL)
            }
        }
    }
}
