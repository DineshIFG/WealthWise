package app.wealthwise.core

/**
 * SQL for the Android Room database upgrades. Kept here (pure Kotlin) so the steps are unit tested
 * against a real SQLite database; the app wraps them in Room Migration objects.
 */
object DbMigrations {
    /**
     * Version 1 -> 2: cash wallet, multiple email accounts.
     * - kind / wallet on every transaction (existing rows: SPEND from the BANK).
     * - Existing ATM withdrawals become CASH_IN (money moved to cash), matching the new default setting.
     * - accountEmail: which connected inbox a synced transaction came from (filled in on first sync).
     * - fingerprint: Message-ID header, to skip the same alert arriving in two connected inboxes.
     * - email_accounts: the connected inboxes.
     */
    val V1_TO_V2: List<String> = listOf(
        "ALTER TABLE `transactions` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'SPEND'",
        "ALTER TABLE `transactions` ADD COLUMN `wallet` TEXT NOT NULL DEFAULT 'BANK'",
        "ALTER TABLE `transactions` ADD COLUMN `accountEmail` TEXT",
        "ALTER TABLE `transactions` ADD COLUMN `fingerprint` TEXT",
        "CREATE INDEX IF NOT EXISTS `index_transactions_accountEmail` ON `transactions` (`accountEmail`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_fingerprint` ON `transactions` (`fingerprint`)",
        "UPDATE `transactions` SET `kind` = 'CASH_IN' WHERE `category` = '${CashRules.CASH_WITHDRAWAL}' AND `amountMinor` > 0",
        "CREATE TABLE IF NOT EXISTS `email_accounts` (`email` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, " +
            "`lastSyncMillis` INTEGER NOT NULL, `needsSignIn` INTEGER NOT NULL, PRIMARY KEY(`email`))",
    )
}
