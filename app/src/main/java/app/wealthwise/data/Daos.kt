package app.wealthwise.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY epochDay DESC, id DESC")
    fun all(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY epochDay ASC, id ASC")
    suspend fun allOldestFirst(): List<TransactionEntity>

    /** One month (yyyyMM), for the budget alert check. */
    @Query("SELECT * FROM transactions WHERE yearMonth = :yearMonth")
    suspend fun inMonth(yearMonth: Int): List<TransactionEntity>

    /** Returns -1 when a transaction with the same externalId already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(t: TransactionEntity): Long

    @Update
    suspend fun update(t: TransactionEntity)

    @Delete
    suspend fun delete(t: TransactionEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE externalId = :externalId)")
    suspend fun existsExternal(externalId: String): Boolean

    @Query("UPDATE transactions SET category = :category WHERE merchant = :merchant")
    suspend fun recategorizeMerchant(merchant: String, category: String)

    @Query("UPDATE transactions SET purpose = :purpose WHERE merchant = :merchant AND kind = 'SPEND'")
    suspend fun setMerchantPurpose(merchant: String, purpose: String)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE transactions SET category = :to WHERE category = :from")
    suspend fun renameCategory(from: String, to: String)

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE fingerprint = :fingerprint)")
    suspend fun existsFingerprint(fingerprint: String): Boolean

    /** Sets SPEND / CASH_IN on all bank ATM withdrawals (when the setting changes). */
    @Query("UPDATE transactions SET kind = :kind WHERE category = :category AND amountMinor > 0 AND wallet = 'BANK'")
    suspend fun setWithdrawalKind(kind: String, category: String)

    /** Gives synced rows from before multiple accounts their inbox. */
    @Query("UPDATE transactions SET accountEmail = :email WHERE source = 'GMAIL' AND accountEmail IS NULL")
    suspend fun assignUnownedGmail(email: String)

    @Query("DELETE FROM transactions WHERE accountEmail = :email")
    suspend fun deleteForAccount(email: String): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE currency = :currency")
    suspend fun countInCurrency(currency: String): Int

    /** Changes the currency label only (no conversion), for when the wrong currency was set. */
    @Query("UPDATE transactions SET currency = :to WHERE currency = :from")
    suspend fun relabelCurrency(from: String, to: String)
}

@Dao
interface EmailAccountDao {
    @Query("SELECT * FROM email_accounts ORDER BY addedAt")
    fun all(): Flow<List<EmailAccountEntity>>

    @Query("SELECT * FROM email_accounts ORDER BY addedAt")
    suspend fun list(): List<EmailAccountEntity>

    @Query("SELECT * FROM email_accounts WHERE email = :email")
    suspend fun get(email: String): EmailAccountEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(a: EmailAccountEntity)

    @Query("UPDATE email_accounts SET lastSyncMillis = :millis, needsSignIn = 0 WHERE email = :email")
    suspend fun markSynced(email: String, millis: Long)

    @Query("UPDATE email_accounts SET needsSignIn = :value WHERE email = :email")
    suspend fun setNeedsSignIn(email: String, value: Boolean)

    @Query("DELETE FROM email_accounts WHERE email = :email")
    suspend fun delete(email: String)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    fun all(): Flow<List<CategoryEntity>>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<CategoryEntity>)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets")
    fun all(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun list(): List<BudgetEntity>

    @Upsert
    suspend fun upsert(b: BudgetEntity)

    @Query("DELETE FROM budgets WHERE category = :category")
    suspend fun delete(category: String)
}

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules")
    suspend fun all(): List<MerchantRuleEntity>

    @Upsert
    suspend fun upsert(r: MerchantRuleEntity)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY createdAt")
    fun all(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goal_entries ORDER BY epochDay, id")
    fun entries(): Flow<List<GoalEntryEntity>>

    @Insert
    suspend fun insert(g: GoalEntity): Long

    @Update
    suspend fun update(g: GoalEntity)

    @Insert
    suspend fun insertEntry(e: GoalEntryEntity)

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM goal_entries WHERE goalId = :id")
    suspend fun deleteEntries(id: Long)

    @Query("UPDATE goals SET currency = :to WHERE currency = :from")
    suspend fun relabelCurrency(from: String, to: String)
}

@Dao
interface BillDao {
    @Query("SELECT * FROM bills ORDER BY nextDueEpochDay, name")
    fun all(): Flow<List<BillEntity>>

    @Query("SELECT * FROM bills ORDER BY nextDueEpochDay, name")
    suspend fun list(): List<BillEntity>

    @Insert
    suspend fun insert(b: BillEntity)

    @Update
    suspend fun update(b: BillEntity)

    @Query("UPDATE bills SET remindedForEpochDay = :due WHERE id = :id")
    suspend fun markReminded(id: Long, due: Long)

    @Query("DELETE FROM bills WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE bills SET currency = :to WHERE currency = :from")
    suspend fun relabelCurrency(from: String, to: String)
}

@Dao
interface DayCloseDao {
    @Query("SELECT * FROM day_closes ORDER BY epochDay DESC LIMIT 1")
    fun last(): Flow<DayCloseEntity?>

    @Query("SELECT * FROM day_closes WHERE epochDay = :epochDay")
    suspend fun get(epochDay: Long): DayCloseEntity?

    @Upsert
    suspend fun upsert(c: DayCloseEntity)
}

@Dao
interface CreditDao {
    @Query("SELECT * FROM credit_people ORDER BY name COLLATE NOCASE")
    fun people(): Flow<List<CreditPersonEntity>>

    @Query("SELECT * FROM credit_people")
    suspend fun listPeople(): List<CreditPersonEntity>

    @Query("SELECT * FROM credit_entries ORDER BY epochDay DESC, id DESC")
    fun entries(): Flow<List<CreditEntryEntity>>

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM credit_entries WHERE personId = :id")
    suspend fun balance(id: Long): Long

    @Insert
    suspend fun insertPerson(p: CreditPersonEntity): Long

    @Update
    suspend fun updatePerson(p: CreditPersonEntity)

    @Insert
    suspend fun insertEntry(e: CreditEntryEntity)

    @Delete
    suspend fun deleteEntry(e: CreditEntryEntity)

    @Query("DELETE FROM credit_people WHERE id = :id")
    suspend fun deletePerson(id: Long)

    @Query("DELETE FROM credit_entries WHERE personId = :id")
    suspend fun deleteEntries(id: Long)

    @Query("UPDATE credit_people SET remindedForEpochDay = :day WHERE id = :id")
    suspend fun markReminded(id: Long, day: Long)

    @Query("UPDATE credit_people SET currency = :to WHERE currency = :from")
    suspend fun relabelCurrency(from: String, to: String)
}
