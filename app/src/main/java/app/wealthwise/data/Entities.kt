package app.wealthwise.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.wealthwise.core.BillFrequency
import app.wealthwise.core.BillPlan
import app.wealthwise.core.GoalPlan
import app.wealthwise.core.Purpose
import app.wealthwise.core.TxKind
import app.wealthwise.core.Wallet
import java.time.LocalDate
import java.time.YearMonth

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["externalId"], unique = true), Index("yearMonth"), Index("category"),
        Index("accountEmail"), Index("fingerprint"),
    ],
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
    /** SPEND, CASH_IN (money moved into the cash wallet, e.g. an ATM withdrawal) or DRAWING. See [TxKind]. */
    val kind: String = TxKind.SPEND.name,
    /** BANK or CASH: which wallet paid. */
    val wallet: String = Wallet.BANK.name,
    /** The connected email account this was synced from; null for manual / CSV rows. */
    val accountEmail: String? = null,
    /** RFC 822 Message-ID of the email, to skip the same alert arriving in two connected inboxes. */
    val fingerprint: String? = null,
    /** PERSONAL or BUSINESS. See [Purpose]. */
    val purpose: String = Purpose.PERSONAL.name,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(epochDay)
    val txKind: TxKind get() = TxKind.parse(kind) ?: TxKind.SPEND
    val txWallet: Wallet get() = Wallet.parse(wallet) ?: Wallet.BANK
    val txPurpose: Purpose get() = Purpose.parse(purpose) ?: Purpose.PERSONAL
    val isBusiness: Boolean get() = txPurpose == Purpose.BUSINESS
    val isCashIn: Boolean get() = txKind == TxKind.CASH_IN
    val paidWithCash: Boolean get() = txWallet == Wallet.CASH && txKind == TxKind.SPEND
}

/** A connected Gmail inbox. Each bank may send its alerts to a different one. */
@Entity(tableName = "email_accounts")
data class EmailAccountEntity(
    @PrimaryKey val email: String,
    val addedAt: Long,
    /** Epoch millis of the last successful sync of this inbox, 0 if never. */
    val lastSyncMillis: Long = 0,
    /** True when Google needs the user to sign in to this account again. */
    val needsSignIn: Boolean = false,
)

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

/** "Transactions from this merchant go in this category", and are personal or business when [purpose] is set. */
@Entity(tableName = "merchant_rules")
data class MerchantRuleEntity(
    @PrimaryKey val merchantKey: String,
    val category: String,
    val purpose: String? = null,
)

/** Something the user saves for. The money saved is the sum of its [GoalEntryEntity] rows. */
@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetMinor: Long,
    val currency: String,
    val targetEpochDay: Long? = null,
    val createdAt: Long,
)

/** Money put into a goal, or taken out of it (negative). Not spending. */
@Entity(tableName = "goal_entries", indices = [Index("goalId")])
data class GoalEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long,
    val epochDay: Long,
    val amountMinor: Long,
)

/** A bill or subscription that comes back every week, month or year. */
@Entity(tableName = "bills")
data class BillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountMinor: Long,
    val currency: String,
    val category: String,
    /** A [BillFrequency] name. */
    val frequency: String,
    val nextDueEpochDay: Long,
    /** Day of the month the user chose, kept so the 31st survives shorter months. */
    val anchorDay: Int,
    /** The due date the user was already reminded about. */
    val remindedForEpochDay: Long? = null,
    /** PERSONAL or BUSINESS, copied to its payments. */
    val purpose: String = Purpose.PERSONAL.name,
) {
    val isBusiness: Boolean get() = purpose == Purpose.BUSINESS.name
    val nextDue: LocalDate get() = LocalDate.ofEpochDay(nextDueEpochDay)
    val plan: BillPlan get() = BillPlan(amountMinor, nextDue, BillFrequency.parse(frequency), anchorDay)
}

/** The business cash counted at the end of a day. */
@Entity(tableName = "day_closes")
data class DayCloseEntity(
    @PrimaryKey val epochDay: Long,
    val currency: String,
    /** What should have been there. */
    val expectedMinor: Long,
    val countedMinor: Long,
    /** The transaction that corrects the business cash by the difference, if there was one. */
    val transactionId: Long? = null,
) {
    val differenceMinor: Long get() = countedMinor - expectedMinor
}

/** Someone in the credit book. */
@Entity(tableName = "credit_people")
data class CreditPersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val currency: String,
    val createdAt: Long,
    /** The day to remind the user about this balance. */
    val remindEpochDay: Long? = null,
    val remindedForEpochDay: Long? = null,
)

@Entity(tableName = "credit_entries", indices = [Index("personId")])
data class CreditEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val epochDay: Long,
    /** Positive = they owe the user more, negative = less (or the user owes them). */
    val amountMinor: Long,
    /** Money was lent or paid back, rather than goods or work. */
    val loan: Boolean,
    val note: String? = null,
    /** The transaction this entry added, removed together with it. */
    val transactionId: Long? = null,
)

/** A person with their entries, newest first. Positive balance = they owe the user. */
data class CreditAccount(val person: CreditPersonEntity, val entries: List<CreditEntryEntity>) {
    val balanceMinor: Long get() = entries.sumOf { it.amountMinor }
}

/** A goal with its money, as the screens use it. */
data class GoalWithEntries(val goal: GoalEntity, val plan: GoalPlan)

fun YearMonth.key(): Int = year * 100 + monthValue
fun Int.toYearMonth(): YearMonth = YearMonth.of(this / 100, this % 100)
