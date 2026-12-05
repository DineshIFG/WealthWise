package app.wealthwise.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.YearMonth

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["externalId"], unique = true), Index("yearMonth"), Index("category")],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    /** yyyyMM, e.g. 202612, for fast month queries. */
    val yearMonth: Int,
    /** Minor units. Positive = spending, negative = income / refund. */
    val amountMinor: Long,
    val currency: String,
    val merchant: String,
    val category: String,
    /** GMAIL, CSV or MANUAL. */
    val source: String,
    val sourceName: String? = null,
    /** Gmail message id; unique so the same email is never counted twice. */
    val externalId: String? = null,
    val description: String? = null,
    val note: String? = null,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(epochDay)
}

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val colorArgb: Long,
    val sortOrder: Int,
)

/** A monthly limit for a category. The same limit applies every month. */
@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val category: String,
    val limitMinor: Long,
)

/** "Transactions from this merchant go in this category." */
@Entity(tableName = "merchant_rules")
data class MerchantRuleEntity(
    @PrimaryKey val merchantKey: String,
    val category: String,
)

fun YearMonth.key(): Int = year * 100 + monthValue
fun Int.toYearMonth(): YearMonth = YearMonth.of(this / 100, this % 100)
