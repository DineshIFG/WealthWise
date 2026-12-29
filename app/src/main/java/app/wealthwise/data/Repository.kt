package app.wealthwise.data

import androidx.room.withTransaction
import app.wealthwise.core.Business
import app.wealthwise.core.CashRules
import app.wealthwise.core.CashWallet
import app.wealthwise.core.Categorizer
import app.wealthwise.core.CreditAction
import app.wealthwise.core.CreditMoney
import app.wealthwise.core.CsvImporter
import app.wealthwise.core.GoalPlan
import app.wealthwise.core.IncomeType
import app.wealthwise.core.MerchantNormalizer
import app.wealthwise.core.ParsedTransaction
import app.wealthwise.core.Purpose
import app.wealthwise.core.Source
import app.wealthwise.core.SpendItem
import app.wealthwise.core.TxKind
import app.wealthwise.core.Wallet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.YearMonth

/** The stored transaction as the core logic sees it. */
fun TransactionEntity.toItem() =
    SpendItem(yearMonth.toYearMonth(), category, merchant, amountMinor, currency, txKind, txWallet, txPurpose)

class Repository(private val db: AppDatabase, val settings: Settings) {
    val transactions: Flow<List<TransactionEntity>> = db.transactions().all()
    val categories: Flow<List<CategoryEntity>> = db.categories().all()
    val budgets: Flow<List<BudgetEntity>> = db.budgets().all()
    val emailAccounts: Flow<List<EmailAccountEntity>> = db.emailAccounts().all()
    val bills: Flow<List<BillEntity>> = db.bills().all()
    val lastDayClose: Flow<DayCloseEntity?> = db.dayCloses().last()
    val credit: Flow<List<CreditAccount>> = combine(db.credit().people(), db.credit().entries()) { people, entries ->
        val byPerson = entries.groupBy { it.personId }
        people.map { CreditAccount(it, byPerson[it.id].orEmpty()) }
    }
    val goals: Flow<List<GoalWithEntries>> = combine(db.goals().all(), db.goals().entries()) { goals, entries ->
        val byGoal = entries.groupBy { it.goalId }
        goals.map { g ->
            GoalWithEntries(
                g,
                GoalPlan(
                    g.targetMinor,
                    g.targetEpochDay?.let(LocalDate::ofEpochDay),
                    byGoal[g.id].orEmpty().map { LocalDate.ofEpochDay(it.epochDay) to it.amountMinor },
                ),
            )
        }
    }

    data class ImportResult(val added: Int, val duplicates: Int, val errors: List<String>)

    suspend fun ensureSeeded() {
        if (db.categories().count() > 0) return
        db.categories().insertAll(
            Categorizer.DEFAULT_CATEGORIES.mapIndexed { i, name ->
                CategoryEntity(name, PALETTE[i % PALETTE.size], i)
            },
        )
    }

    suspend fun importCsv(text: String): ImportResult {
        val parsed = CsvImporter.parse(text, settings.currency.value)
        val r = importParsed(parsed.transactions)
        return r.copy(errors = parsed.errors)
    }

    /** All transactions in the shared import/export CSV format, oldest first. */
    suspend fun exportCsv(): Pair<String, Int> {
        val rows = db.transactions().allOldestFirst()
        val parsed = rows.map {
            ParsedTransaction(
                date = it.date,
                amount = app.wealthwise.core.Money(it.amountMinor, it.currency),
                merchant = it.merchant,
                category = it.category,
                source = Source.valueOf(it.source),
                sourceName = it.sourceName,
                externalId = it.externalId,
                description = it.description,
                kind = it.txKind,
                wallet = it.txWallet,
                account = it.accountEmail,
                purpose = it.txPurpose,
            )
        }
        return app.wealthwise.core.CsvExporter.write(parsed) to rows.size
    }

    suspend fun isKnownExternal(id: String) = db.transactions().existsExternal(id)

    suspend fun importParsed(list: List<ParsedTransaction>): ImportResult {
        val allRules = db.merchantRules().all()
        val rules = allRules.associate { it.merchantKey to it.category }
        val purposes = allRules.associate { it.merchantKey to it.purpose }
        val categorizer = Categorizer(rules)
        val known = mutableSetOf<String>()
        val treatAtmAsCash = settings.treatAtmAsCash.value
        var added = 0
        var dupes = 0
        for (p in list) {
            // The same alert delivered to two connected inboxes has the same Message-ID.
            val fp = p.fingerprint
            if (fp != null && db.transactions().existsFingerprint(fp)) { dupes++; continue }
            // A user rule beats the category in the file / parser; the parser beats keyword guessing.
            val category = rules[MerchantNormalizer.key(p.merchant)]
                ?: p.category
                ?: categorizer.categorize(p.merchant, p.description)
            ensureCategory(category, known)
            val kind = CashRules.resolveKind(p.kind, category, p.amount.minor, p.wallet, treatAtmAsCash)
            val id = db.transactions().insert(p.toEntity(category, kind, p.purpose ?: Purpose.parse(purposes[MerchantNormalizer.key(p.merchant)]) ?: Purpose.PERSONAL))
            if (id == -1L) dupes++ else added++
        }
        return ImportResult(added, dupes, emptyList())
    }

    /** A payment (or income, if negative) entered by hand, paid from [wallet]. */
    suspend fun addManual(
        date: LocalDate,
        amountMinor: Long,
        merchant: String,
        category: String,
        currency: String = settings.currency.value,
        wallet: Wallet = Wallet.CASH,
        note: String? = null,
        purpose: Purpose = Purpose.PERSONAL,
        kind: TxKind = TxKind.SPEND,
    ): Long {
        ensureCategory(category, mutableSetOf())
        return db.transactions().insert(
            TransactionEntity(
                epochDay = date.toEpochDay(),
                yearMonth = YearMonth.from(date).key(),
                amountMinor = amountMinor,
                currency = currency,
                merchant = merchant.trim(),
                category = category,
                source = Source.MANUAL.name,
                wallet = wallet.name,
                kind = kind.name,
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                purpose = purpose.name,
            ),
        )
    }

    /** Cash that came into the wallet without an ATM email (starting cash, cash received). Not income or spending. */
    suspend fun addCash(date: LocalDate, amountMinor: Long, currency: String, note: String?, purpose: Purpose = Purpose.PERSONAL): Long {
        ensureCategory(CashRules.CASH_WITHDRAWAL, mutableSetOf())
        return db.transactions().insert(
            TransactionEntity(
                epochDay = date.toEpochDay(),
                yearMonth = YearMonth.from(date).key(),
                amountMinor = amountMinor,
                currency = currency,
                merchant = note?.trim()?.takeIf { it.isNotEmpty() } ?: CashRules.CASH_ADDED_MERCHANT,
                category = CashRules.CASH_WITHDRAWAL,
                source = Source.MANUAL.name,
                kind = TxKind.CASH_IN.name,
                wallet = Wallet.CASH.name,
                purpose = purpose.name,
            ),
        )
    }

    /** Applies the ATM setting to all bank withdrawals already stored, then saves it. */
    suspend fun setTreatAtmAsCash(on: Boolean) {
        settings.setTreatAtmAsCash(on)
        db.transactions().setWithdrawalKind(if (on) TxKind.CASH_IN.name else TxKind.SPEND.name, CashRules.CASH_WITHDRAWAL)
    }

    suspend fun countInCurrency(code: String) = db.transactions().countInCurrency(code)

    /** Sets the app currency. With [relabelExisting], transactions in the old currency are marked as the new one (no conversion). */
    suspend fun setCurrency(code: String, relabelExisting: Boolean) {
        val old = settings.currency.value
        settings.setCurrency(code)
        val new = settings.currency.value
        if (relabelExisting && old != new) {
            db.transactions().relabelCurrency(old, new)
            db.goals().relabelCurrency(old, new)
            db.bills().relabelCurrency(old, new)
            db.credit().relabelCurrency(old, new)
        }
    }

    // --- Savings goals ---

    suspend fun saveGoal(goal: GoalEntity) {
        if (goal.id == 0L) db.goals().insert(goal) else db.goals().update(goal)
    }

    /** Puts money into a goal; a negative amount takes it out. */
    suspend fun addToGoal(goalId: Long, date: LocalDate, amountMinor: Long) =
        db.goals().insertEntry(GoalEntryEntity(goalId = goalId, epochDay = date.toEpochDay(), amountMinor = amountMinor))

    suspend fun deleteGoal(id: Long) {
        db.goals().deleteEntries(id)
        db.goals().delete(id)
    }

    // --- Bills ---

    suspend fun saveBill(bill: BillEntity) = if (bill.id == 0L) db.bills().insert(bill) else db.bills().update(bill)

    suspend fun deleteBill(id: Long) = db.bills().delete(id)

    /** Moves the bill to its next due date. With [recordFrom], the payment is also added as spending from that wallet. */
    suspend fun payBill(bill: BillEntity, date: LocalDate, recordFrom: Wallet?) {
        if (recordFrom != null) addManual(date, bill.amountMinor, bill.name, bill.category, bill.currency, recordFrom, purpose = if (bill.isBusiness) Purpose.BUSINESS else Purpose.PERSONAL)
        db.bills().update(bill.copy(nextDueEpochDay = bill.plan.dueAfter(bill.nextDue).toEpochDay()))
    }

    // --- Business ---

    suspend fun setIncomeType(type: IncomeType) {
        settings.setIncomeType(type)
        if (type == IncomeType.BUSINESS) Business.CATEGORIES.forEach { addCategory(it) }
    }

    /**
     * Saves the business cash counted at the end of [date]. A difference is corrected with a cash transaction
     * that is neither income nor a cost, so the next day starts from the real amount. Counting again replaces it.
     */
    suspend fun closeDay(date: LocalDate, currency: String, countedMinor: Long) = db.withTransaction {
        db.dayCloses().get(date.toEpochDay())?.transactionId?.let { db.transactions().deleteById(it) }
        val expected = CashWallet.balance(db.transactions().allOldestFirst().map { it.toItem() }, currency, Purpose.BUSINESS)
        val difference = countedMinor - expected
        val id = if (difference == 0L) null else addCash(date, difference, currency, Business.COUNT_MERCHANT, Purpose.BUSINESS)
        db.dayCloses().upsert(DayCloseEntity(date.toEpochDay(), currency, expected, countedMinor, id))
    }

    // --- Credit book ---

    /** Adds an entry, for a new person when [person] has no id yet, and what it did to the user's money. */
    suspend fun addCredit(
        person: CreditPersonEntity, action: CreditAction, date: LocalDate, amountMinor: Long, loan: Boolean, wallet: Wallet?,
        note: String?, purpose: Purpose,
    ) = db.withTransaction {
        val personId = if (person.id == 0L) db.credit().insertPerson(person) else person.id
        val effect = CreditMoney.effect(action, amountMinor, loan, wallet)
        val txId = when {
            effect == null -> null
            effect.kind == TxKind.CASH_IN -> addCash(date, effect.amountMinor, person.currency, person.name, purpose)
            else -> {
                val income = effect.amountMinor < 0
                val category = when {
                    purpose == Purpose.BUSINESS -> if (income) Business.SALES else Business.STOCK
                    else -> if (income) Categorizer.INCOME else Categorizer.OTHER
                }
                addManual(date, effect.amountMinor, person.name, category, person.currency, wallet ?: Wallet.CASH, note, purpose)
            }
        }
        db.credit().insertEntry(
            CreditEntryEntity(
                personId = personId, epochDay = date.toEpochDay(), amountMinor = action.signed(amountMinor), loan = loan,
                note = note?.trim()?.takeIf { it.isNotEmpty() }, transactionId = txId,
            ),
        )
    }

    suspend fun updateCreditPerson(p: CreditPersonEntity) = db.credit().updatePerson(p)

    suspend fun deleteCreditEntry(e: CreditEntryEntity) = db.withTransaction {
        e.transactionId?.let { db.transactions().deleteById(it) }
        db.credit().deleteEntry(e)
    }

    /** Removes the person from the book. Payments already recorded stay, because that money did move. */
    suspend fun deleteCreditPerson(id: Long) = db.withTransaction {
        db.credit().deleteEntries(id)
        db.credit().deletePerson(id)
    }

    // --- Email accounts ---

    suspend fun accounts(): List<EmailAccountEntity> = db.emailAccounts().list()

    suspend fun account(email: String): EmailAccountEntity? = db.emailAccounts().get(email)

    suspend fun addAccount(email: String, lastSyncMillis: Long = 0L) =
        db.emailAccounts().insert(EmailAccountEntity(email.lowercase(), System.currentTimeMillis(), lastSyncMillis))

    suspend fun markSynced(email: String, millis: Long) = db.emailAccounts().markSynced(email, millis)

    suspend fun setNeedsSignIn(email: String, value: Boolean) = db.emailAccounts().setNeedsSignIn(email, value)

    /** Synced rows from the single-account version get this inbox. */
    suspend fun assignUnownedGmail(email: String) = db.transactions().assignUnownedGmail(email)

    /** Disconnects an inbox. Its transactions stay unless [deleteTransactions]. Returns how many were deleted. */
    suspend fun removeAccount(email: String, deleteTransactions: Boolean): Int {
        db.emailAccounts().delete(email)
        return if (deleteTransactions) db.transactions().deleteForAccount(email) else 0
    }

    /** Saves edits. If [applyToMerchant], all past and future transactions from this merchant get the same category. */
    suspend fun updateTransaction(t: TransactionEntity, applyToMerchant: Boolean) {
        db.transactions().update(t)
        if (applyToMerchant) {
            db.merchantRules().upsert(MerchantRuleEntity(MerchantNormalizer.key(t.merchant), t.category, t.purpose))
            db.transactions().recategorizeMerchant(t.merchant, t.category)
            db.transactions().setMerchantPurpose(t.merchant, t.purpose)
        }
    }

    suspend fun deleteTransaction(t: TransactionEntity) = db.transactions().delete(t)

    suspend fun setBudget(category: String, limitMinor: Long) =
        if (limitMinor <= 0) db.budgets().delete(category) else db.budgets().upsert(BudgetEntity(category, limitMinor))

    suspend fun addCategory(name: String) = ensureCategory(name.trim(), mutableSetOf())

    private suspend fun ensureCategory(name: String, known: MutableSet<String>) {
        if (name in known) return
        known += name
        db.categories().insertAll(listOf(CategoryEntity(name, PALETTE[(name.hashCode() and 0x7fffffff) % PALETTE.size], 100)))
    }

    private fun ParsedTransaction.toEntity(category: String, kind: TxKind, purpose: Purpose) = TransactionEntity(
        epochDay = date.toEpochDay(),
        yearMonth = YearMonth.from(date).key(),
        amountMinor = amount.minor,
        currency = amount.currency,
        merchant = merchant,
        category = category,
        source = source.name,
        sourceName = sourceName,
        externalId = externalId,
        description = description,
        kind = kind.name,
        wallet = wallet.name,
        accountEmail = account,
        fingerprint = fingerprint,
        purpose = purpose.name,
    )

    companion object {
        val PALETTE = listOf(
            0xFF0F766EL, 0xFF2563EBL, 0xFFDB2777L, 0xFFF59E0BL, 0xFF7C3AEDL, 0xFF16A34AL,
            0xFFDC2626L, 0xFF0891B2L, 0xFFEA580CL, 0xFF4F46E5L, 0xFF65A30DL, 0xFF9333EAL, 0xFF64748BL,
        )
    }
}
