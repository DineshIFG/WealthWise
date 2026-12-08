package app.wealthwise.data

import app.wealthwise.core.Categorizer
import app.wealthwise.core.CsvImporter
import app.wealthwise.core.MerchantNormalizer
import app.wealthwise.core.ParsedTransaction
import app.wealthwise.core.Source
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth

class Repository(private val db: AppDatabase, val settings: Settings) {
    val transactions: Flow<List<TransactionEntity>> = db.transactions().all()
    val categories: Flow<List<CategoryEntity>> = db.categories().all()
    val budgets: Flow<List<BudgetEntity>> = db.budgets().all()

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
            )
        }
        return app.wealthwise.core.CsvExporter.write(parsed) to rows.size
    }

    suspend fun isKnownExternal(id: String) = db.transactions().existsExternal(id)

    suspend fun importParsed(list: List<ParsedTransaction>): ImportResult {
        val rules = db.merchantRules().all().associate { it.merchantKey to it.category }
        val categorizer = Categorizer(rules)
        val known = mutableSetOf<String>()
        var added = 0
        var dupes = 0
        for (p in list) {
            // A user rule beats the category in the file / parser; the parser beats keyword guessing.
            val category = rules[MerchantNormalizer.key(p.merchant)]
                ?: p.category
                ?: categorizer.categorize(p.merchant, p.description)
            ensureCategory(category, known)
            val id = db.transactions().insert(p.toEntity(category))
            if (id == -1L) dupes++ else added++
        }
        return ImportResult(added, dupes, emptyList())
    }

    suspend fun addManual(date: LocalDate, amountMinor: Long, merchant: String, category: String) {
        db.transactions().insert(
            TransactionEntity(
                epochDay = date.toEpochDay(),
                yearMonth = YearMonth.from(date).key(),
                amountMinor = amountMinor,
                currency = settings.currency.value,
                merchant = merchant.trim(),
                category = category,
                source = Source.MANUAL.name,
            ),
        )
    }

    /** Saves edits. If [applyToMerchant], all past and future transactions from this merchant get the same category. */
    suspend fun updateTransaction(t: TransactionEntity, applyToMerchant: Boolean) {
        db.transactions().update(t)
        if (applyToMerchant) {
            db.merchantRules().upsert(MerchantRuleEntity(MerchantNormalizer.key(t.merchant), t.category))
            db.transactions().recategorizeMerchant(t.merchant, t.category)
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

    private fun ParsedTransaction.toEntity(category: String) = TransactionEntity(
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
    )

    companion object {
        val PALETTE = listOf(
            0xFF0F766EL, 0xFF2563EBL, 0xFFDB2777L, 0xFFF59E0BL, 0xFF7C3AEDL, 0xFF16A34AL,
            0xFFDC2626L, 0xFF0891B2L, 0xFFEA580CL, 0xFF4F46E5L, 0xFF65A30DL, 0xFF9333EAL, 0xFF64748BL,
        )
    }
}
