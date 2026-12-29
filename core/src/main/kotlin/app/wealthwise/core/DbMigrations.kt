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

    /**
     * Version 2 -> 3: savings goals and bills, and the "Remittance to Sri Lanka" category becomes
     * "Remittance" (the app is for every country). Budgets, rules and transactions keep pointing at it.
     */
    val V2_TO_V3: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `goals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
            "`targetMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `targetEpochDay` INTEGER, `createdAt` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `goal_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, " +
            "`epochDay` INTEGER NOT NULL, `amountMinor` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_goal_entries_goalId` ON `goal_entries` (`goalId`)",
        "CREATE TABLE IF NOT EXISTS `bills` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
            "`amountMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `category` TEXT NOT NULL, `frequency` TEXT NOT NULL, " +
            "`nextDueEpochDay` INTEGER NOT NULL, `anchorDay` INTEGER NOT NULL, `remindedForEpochDay` INTEGER)",
        "UPDATE `transactions` SET `category` = '${Categorizer.REMITTANCE}' WHERE `category` = '${Categorizer.LEGACY_REMITTANCE}'",
        "UPDATE `merchant_rules` SET `category` = '${Categorizer.REMITTANCE}' WHERE `category` = '${Categorizer.LEGACY_REMITTANCE}'",
        // category / name are primary keys: if the new name already exists, the old row is dropped instead.
        "UPDATE OR IGNORE `budgets` SET `category` = '${Categorizer.REMITTANCE}' WHERE `category` = '${Categorizer.LEGACY_REMITTANCE}'",
        "DELETE FROM `budgets` WHERE `category` = '${Categorizer.LEGACY_REMITTANCE}'",
        "UPDATE OR IGNORE `categories` SET `name` = '${Categorizer.REMITTANCE}' WHERE `name` = '${Categorizer.LEGACY_REMITTANCE}'",
        "DELETE FROM `categories` WHERE `name` = '${Categorizer.LEGACY_REMITTANCE}'",
    )

    /**
     * Version 3 -> 4: money of the household and of a small business kept apart, the end-of-day cash count
     * and the credit book. Everything stored so far is personal.
     */
    val V3_TO_V4: List<String> = listOf(
        "ALTER TABLE `transactions` ADD COLUMN `purpose` TEXT NOT NULL DEFAULT 'PERSONAL'",
        "ALTER TABLE `bills` ADD COLUMN `purpose` TEXT NOT NULL DEFAULT 'PERSONAL'",
        "ALTER TABLE `merchant_rules` ADD COLUMN `purpose` TEXT",
        "CREATE TABLE IF NOT EXISTS `day_closes` (`epochDay` INTEGER NOT NULL, `currency` TEXT NOT NULL, " +
            "`expectedMinor` INTEGER NOT NULL, `countedMinor` INTEGER NOT NULL, `transactionId` INTEGER, PRIMARY KEY(`epochDay`))",
        "CREATE TABLE IF NOT EXISTS `credit_people` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
            "`currency` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `remindEpochDay` INTEGER, `remindedForEpochDay` INTEGER)",
        "CREATE TABLE IF NOT EXISTS `credit_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `personId` INTEGER NOT NULL, " +
            "`epochDay` INTEGER NOT NULL, `amountMinor` INTEGER NOT NULL, `loan` INTEGER NOT NULL, `note` TEXT, `transactionId` INTEGER)",
        "CREATE INDEX IF NOT EXISTS `index_credit_entries_personId` ON `credit_entries` (`personId`)",
    )
}
