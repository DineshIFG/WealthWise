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

    @Query("UPDATE transactions SET category = :to WHERE category = :from")
    suspend fun renameCategory(from: String, to: String)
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
