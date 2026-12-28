package app.wealthwise.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CsvExporterTest {
    @Test fun formatsAmountsAndQuotes() {
        val csv = CsvExporter.write(
            listOf(
                ParsedTransaction(LocalDate.of(2026, 11, 2), Money(171740, "AED"), "DirectRemit to Sri Lanka", "Remittance to Sri Lanka", Source.GMAIL, "Emirates NBD alert", "abc", "ref, \"X\""),
                ParsedTransaction(LocalDate.of(2026, 10, 1), Money(-5, "AED"), "Refund", null, Source.MANUAL),
            ),
        )
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(CsvExporter.HEADER, lines[0])
        assertEquals("2026-10-01,-0.05,AED,Refund,,,,,SPEND,BANK,,PERSONAL", lines[1])
        assertEquals("2026-11-02,1717.40,AED,DirectRemit to Sri Lanka,Remittance to Sri Lanka,Emirates NBD alert,abc,\"ref, \"\"X\"\"\",SPEND,BANK,,PERSONAL", lines[2])
    }

    @Test fun roundTripsThroughImporter() {
        val original = CsvImporter.parse(javaClass.getResource("/sample-transactions.csv")!!.readText()).transactions
        val again = CsvImporter.parse(CsvExporter.write(original))
        assertTrue(again.errors.isEmpty())
        assertEquals(original.sortedBy { it.date }.map { it.copy(source = Source.CSV, kind = it.kind ?: TxKind.SPEND, purpose = Purpose.PERSONAL) }, again.transactions)
    }

    @Test fun roundTripsCashWalletAndAccount() {
        val rows = listOf(
            ParsedTransaction(LocalDate.of(2026, 12, 1), Money(50000, "AED"), "ATM withdrawal", "Cash withdrawal", Source.GMAIL,
                kind = TxKind.CASH_IN, account = "me@gmail.com"),
            ParsedTransaction(LocalDate.of(2026, 12, 2), Money(1500, "AED"), "Tea shop", "Dining", Source.MANUAL, wallet = Wallet.CASH),
        )
        val back = CsvImporter.parse(CsvExporter.write(rows)).transactions
        assertEquals(TxKind.CASH_IN, back[0].kind)
        assertEquals("me@gmail.com", back[0].account)
        assertEquals(Wallet.CASH, back[1].wallet)
        assertEquals(Wallet.BANK, back[0].wallet)
    }

    @Test fun oldBackupsWithoutNewColumnsStillImport() {
        val t = CsvImporter.parse("date,amount,currency,merchant,category,source,message_id,description\n2026-12-01,10,AED,X,,,,\n")
            .transactions.single()
        assertEquals(null, t.kind)
        assertEquals(Wallet.BANK, t.wallet)
        assertEquals(null, t.account)
    }
}
