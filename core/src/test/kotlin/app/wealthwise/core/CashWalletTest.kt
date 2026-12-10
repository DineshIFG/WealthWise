package app.wealthwise.core

import java.sql.DriverManager
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CashWalletTest {
    private val dec = YearMonth.of(2026, 12)

    private val items = listOf(
        // ATM withdrawal of 500 moved to cash: not spending.
        SpendItem(dec, "Cash withdrawal", "ATM - Mall", 50000, "AED", TxKind.CASH_IN, Wallet.BANK),
        // Cash payments from that money: spending, paid from the wallet.
        SpendItem(dec, "Groceries", "Corner shop", 12000, "AED", TxKind.SPEND, Wallet.CASH),
        SpendItem(dec, "Dining", "Cafeteria", 3000, "AED", TxKind.SPEND, Wallet.CASH),
        // A card purchase: spending from the bank, does not touch cash.
        SpendItem(dec, "Groceries", "Carrefour", 20000, "AED", TxKind.SPEND, Wallet.BANK),
    )

    @Test fun withdrawalIsNotCountedTwice() {
        val s = Summaries.month(items, dec, "AED")
        assertEquals(35000L, s.totalMinor, "only the cash payments and the card purchase are spending")
        assertEquals(50000L, s.cashInMinor)
        assertEquals(15000L, s.cashSpentMinor)
        assertTrue(s.byCategory.none { it.first == "Cash withdrawal" })
    }

    @Test fun balanceIsWithdrawnMinusCashSpent() {
        assertEquals(35000L, CashWallet.balance(items, "AED"))
        assertEquals(0L, CashWallet.balance(items, "LKR"))
    }

    @Test fun cashRefundGoesBackToWallet() {
        val withRefund = items + SpendItem(dec, "Dining", "Cafeteria", -1000, "AED", TxKind.SPEND, Wallet.CASH)
        assertEquals(36000L, CashWallet.balance(withRefund, "AED"))
    }

    @Test fun withdrawalAsSpendingWhenSettingIsOff() {
        val asSpend = items.map { if (it.kind == TxKind.CASH_IN) it.copy(kind = TxKind.SPEND) else it }
        assertEquals(85000L, Summaries.month(asSpend, dec, "AED").totalMinor)
        assertEquals(-15000L, CashWallet.balance(asSpend, "AED"))
    }

    @Test fun budgetsIgnoreCashInAndOtherCurrencies() {
        val more = items + SpendItem(dec, "Groceries", "Keells", 99900, "LKR")
        val b = Summaries.budgets(more, dec, mapOf("Groceries" to 40000L, "Cash withdrawal" to 10000L), "AED")
        assertEquals(32000L, b.first { it.category == "Groceries" }.spent.minor)
        assertEquals(0L, b.first { it.category == "Cash withdrawal" }.spent.minor)
    }

    @Test fun otherCurrenciesAreListedNotAdded() {
        val more = items + SpendItem(dec, "Groceries", "Keells", 99900, "LKR")
        val s = Summaries.month(more, dec, "AED")
        assertEquals(35000L, s.totalMinor)
        assertEquals(listOf("LKR" to 99900L), s.otherCurrencies)
    }

    @Test fun hasActivity() {
        assertTrue(CashWallet.hasActivity(items))
        assertFalse(CashWallet.hasActivity(listOf(SpendItem(dec, "Dining", "X", 100))))
    }
}

class CashRulesTest {
    @Test fun atmWithdrawalFollowsSetting() {
        assertEquals(TxKind.CASH_IN, CashRules.resolveKind(null, "Cash withdrawal", 50000, Wallet.BANK, treatAtmAsCash = true))
        assertEquals(TxKind.SPEND, CashRules.resolveKind(null, "Cash withdrawal", 50000, Wallet.BANK, treatAtmAsCash = false))
    }

    @Test fun explicitKindWins() {
        assertEquals(TxKind.SPEND, CashRules.resolveKind(TxKind.SPEND, "Cash withdrawal", 50000, Wallet.BANK, true))
        assertEquals(TxKind.CASH_IN, CashRules.resolveKind(TxKind.CASH_IN, "Other", 50000, Wallet.CASH, false))
    }

    @Test fun onlyPositiveBankWithdrawals() {
        assertEquals(TxKind.SPEND, CashRules.resolveKind(null, "Cash withdrawal", -50000, Wallet.BANK, true))
        assertEquals(TxKind.SPEND, CashRules.resolveKind(null, "Groceries", 50000, Wallet.BANK, true))
        assertEquals(TxKind.SPEND, CashRules.resolveKind(null, "Cash withdrawal", 50000, Wallet.CASH, true))
    }

    @Test fun genericAtmAlertIsTaggedAsWithdrawal() {
        val email = EmailMessage("a1", "Bank <alerts@bank.lk>", "ATM Cash Withdrawal",
            "LKR 10,000.00 was withdrawn from your account at ATM COLOMBO 03 on 04/12/2026.", LocalDate.of(2026, 12, 4))
        val t = EmailParsers.parse(email)!!
        assertEquals("Cash withdrawal", t.category)
        assertEquals("ATM withdrawal", t.merchant)
        assertEquals(1000000L, t.amount.minor)
    }

    @Test fun enbdAtmIsCashWithdrawalCategory() {
        val email = EmailMessage("a2", "ATMBanking@emiratesnbd.com", "Cash Withdrawal",
            "Amount: AED 500.00\nMachine location: *MALL ATM*", LocalDate.of(2026, 12, 4))
        assertEquals(CashRules.CASH_WITHDRAWAL, EmailParsers.parse(email)!!.category)
    }
}

class CurrencyTest {
    @Test fun formatsByCurrencyDecimals() {
        assertEquals("AED 1,234.50", Money(123450, "AED").format())
        assertEquals("-LKR 20.00", Money(-2000, "LKR").format())
        assertEquals("JPY 1,235", Money(123450, "JPY").format())
        assertEquals("XYZ 1.05", Money(105, "XYZ").format())
    }

    @Test fun normalize() {
        assertEquals("LKR", Currencies.normalize(" lkr "))
        assertEquals(null, Currencies.normalize("Rs."))
        assertEquals(0, Currencies.decimals("jpy"))
        assertTrue(Currencies.all.map { it.code }.containsAll(listOf("AED", "LKR", "USD")))
    }
}

/** Runs the Room 1 -> 2 migration SQL on a real SQLite database shaped like version 1. */
class DbMigrationTest {
    private val v1Schema = "CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`epochDay` INTEGER NOT NULL, `yearMonth` INTEGER NOT NULL, `amountMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, " +
        "`merchant` TEXT NOT NULL, `category` TEXT NOT NULL, `source` TEXT NOT NULL, `sourceName` TEXT, `externalId` TEXT, " +
        "`description` TEXT, `note` TEXT)"

    @Test fun migratesExistingRows() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            c.createStatement().use { st ->
                st.execute(v1Schema)
                st.execute("CREATE UNIQUE INDEX `index_transactions_externalId` ON `transactions` (`externalId`)")
                st.execute("INSERT INTO transactions (epochDay, yearMonth, amountMinor, currency, merchant, category, source, externalId) " +
                    "VALUES (20000, 202612, 50000, 'AED', 'ATM - Mall', 'Cash withdrawal', 'GMAIL', 'g1')")
                st.execute("INSERT INTO transactions (epochDay, yearMonth, amountMinor, currency, merchant, category, source) " +
                    "VALUES (20000, 202612, 2500, 'AED', 'KFC', 'Dining', 'MANUAL')")
                DbMigrations.V1_TO_V2.forEach { st.execute(it) }

                st.executeQuery("SELECT merchant, kind, wallet, accountEmail FROM transactions ORDER BY id").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("CASH_IN", rs.getString("kind"))
                    assertEquals("BANK", rs.getString("wallet"))
                    assertEquals(null, rs.getString("accountEmail"))
                    assertTrue(rs.next())
                    assertEquals("SPEND", rs.getString("kind"))
                    assertEquals("BANK", rs.getString("wallet"))
                }
                st.execute("INSERT INTO email_accounts (email, addedAt, lastSyncMillis, needsSignIn) VALUES ('a@gmail.com', 1, 0, 0)")
                st.executeQuery("SELECT COUNT(*) FROM email_accounts").use { rs -> rs.next(); assertEquals(1, rs.getInt(1)) }
            }
        }
    }
}
