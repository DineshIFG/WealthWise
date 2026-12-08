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
        assertEquals("2026-10-01,-0.05,AED,Refund,,,,", lines[1])
        assertEquals("2026-11-02,1717.40,AED,DirectRemit to Sri Lanka,Remittance to Sri Lanka,Emirates NBD alert,abc,\"ref, \"\"X\"\"\"", lines[2])
    }

    @Test fun roundTripsThroughImporter() {
        val original = CsvImporter.parse(javaClass.getResource("/sample-transactions.csv")!!.readText()).transactions
        val again = CsvImporter.parse(CsvExporter.write(original))
        assertTrue(again.errors.isEmpty())
        assertEquals(original.sortedBy { it.date }.map { it.copy(source = Source.CSV) }, again.transactions)
    }
}
