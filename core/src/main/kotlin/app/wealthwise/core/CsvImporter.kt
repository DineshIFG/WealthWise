package app.wealthwise.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Imports transactions from a CSV file.
 *
 * Expected header (extra columns are ignored, order does not matter):
 * date,amount,currency,merchant,category,source,message_id,description
 * Optional: kind (SPEND / CASH_IN), wallet (BANK / CASH), email_account, purpose (PERSONAL / BUSINESS).
 */
object CsvImporter {

    data class Result(
        val transactions: List<ParsedTransaction>,
        val errors: List<String>,
    )

    private val aliases = mapOf(
        "date" to listOf("date", "transaction_date", "txn_date", "posted_date"),
        "amount" to listOf("amount", "amt", "value", "debit"),
        "currency" to listOf("currency", "ccy"),
        "merchant" to listOf("merchant", "payee", "vendor", "name"),
        "category" to listOf("category"),
        "source" to listOf("source", "bank", "sender", "account"),
        "message_id" to listOf("message_id", "gmail_id", "gmail_message_id", "id"),
        "description" to listOf("description", "subject", "notes", "memo"),
        "kind" to listOf("kind", "type"),
        "wallet" to listOf("wallet", "paid_with"),
        "email_account" to listOf("email_account", "account_email", "synced_from"),
        "purpose" to listOf("purpose"),
    )

    private val dateFormats = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ofPattern("d-M-yyyy"),
        DateTimeFormatter.ofPattern("yyyy/M/d"),
        DateTimeFormatter.ofPattern("d MMM yyyy"),
    )

    fun parse(text: String, defaultCurrency: String = "AED"): Result {
        val rows = parseRows(text.removePrefix("﻿"))
        if (rows.isEmpty()) return Result(emptyList(), listOf("File is empty"))
        val header = rows.first().map { it.trim().lowercase().replace(' ', '_') }
        val idx = aliases.mapValues { (_, names) -> names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } }
        if (idx["date"] == null || idx["amount"] == null) {
            return Result(emptyList(), listOf("CSV needs at least 'date' and 'amount' columns"))
        }
        val out = mutableListOf<ParsedTransaction>()
        val errors = mutableListOf<String>()
        rows.drop(1).forEachIndexed { i, row ->
            val line = i + 2
            if (row.all { it.isBlank() }) return@forEachIndexed
            fun col(name: String) = idx[name]?.let { row.getOrNull(it)?.trim() }?.takeIf { it.isNotEmpty() }
            val date = col("date")?.let(::parseDate)
            val amount = col("amount")?.let(AmountParser::toMinor)
            if (date == null || amount == null) {
                errors += "Line $line: could not read date or amount"
                return@forEachIndexed
            }
            out += ParsedTransaction(
                date = date,
                amount = Money(amount, col("currency")?.let(Currencies::normalize) ?: defaultCurrency),
                merchant = col("merchant") ?: col("description") ?: "Unknown",
                category = col("category")?.let(Categorizer::currentName),
                source = Source.CSV,
                sourceName = col("source"),
                externalId = col("message_id"),
                description = col("description"),
                kind = TxKind.parse(col("kind")),
                wallet = Wallet.parse(col("wallet")) ?: Wallet.BANK,
                account = col("email_account"),
                purpose = Purpose.parse(col("purpose")),
            )
        }
        return Result(out, errors)
    }

    fun parseDate(s: String): LocalDate? {
        val trimmed = s.trim().take(10).let { if (s.trim().length > 10 && s[4] == '-') it else s.trim() }
        for (f in dateFormats) {
            try {
                return LocalDate.parse(trimmed, f)
            } catch (_: DateTimeParseException) {
            }
        }
        return null
    }

    /** Minimal RFC 4180 parser: quoted fields, escaped quotes, newlines inside quotes. */
    internal fun parseRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"'); i++
                    } else inQuotes = false
                } else field.append(c)
            } else when (c) {
                '"' -> inQuotes = true
                ',' -> { row.add(field.toString()); field.clear() }
                '\r' -> {}
                '\n' -> { row.add(field.toString()); field.clear(); rows.add(row); row = mutableListOf() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows
    }
}
