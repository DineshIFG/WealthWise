package app.wealthwise.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import app.wealthwise.core.BusinessReport
import app.wealthwise.core.Money
import java.io.File
import java.time.format.DateTimeFormatter

/** The business report as an A4 PDF, made on the phone and handed to the app the user picks. */
object ReportPdf {
    private const val WIDTH = 595
    private const val HEIGHT = 842
    private const val MARGIN = 48f
    private val DAY = DateTimeFormatter.ofPattern("EEE, d MMM")

    fun share(context: Context, report: BusinessReport, title: String, currency: String) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "business-report-${report.start}.pdf")
        write(file, report, title, currency)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Business report, $title")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, "Share report"))
    }

    private fun write(file: File, r: BusinessReport, title: String, currency: String) {
        val doc = PdfDocument()
        val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
        val bold = Paint(normal).apply { typeface = Typeface.DEFAULT_BOLD }
        val heading = Paint(bold).apply { textSize = 15f }
        val big = Paint(bold).apply { textSize = 24f }
        val small = Paint(normal).apply { textSize = 10f; color = 0xFF666666.toInt() }
        var number = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        fun room(height: Float) {
            if (page != null && y + height <= HEIGHT - MARGIN) return
            page?.let(doc::finishPage)
            page = doc.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, ++number).create())
            y = MARGIN
        }
        fun text(s: String, paint: Paint, height: Float) {
            room(height); y += height
            page!!.canvas.drawText(s, MARGIN, y, paint)
        }
        fun line(label: String, minor: Long, paint: Paint = normal) {
            text(label, paint, 20f)
            val value = Money.format(minor, currency)
            page!!.canvas.drawText(value, WIDTH - MARGIN - paint.measureText(value), y, paint)
        }

        text("Business report", big, 28f)
        text(title, normal, 20f)
        y += 12f
        line("Income", r.incomeMinor)
        line("Costs", r.costMinor)
        line("Profit", r.profitMinor, bold)
        r.previousProfitMinor?.let { line("Profit in the period before", it) }
        line("Taken home by the owner", r.drawnMinor)
        if (r.costsByCategory.isNotEmpty()) {
            y += 12f
            text("Costs by category", heading, 24f)
            r.costsByCategory.forEach { (category, minor) -> line(category, minor) }
        }
        y += 12f
        text("Profit by day", heading, 24f)
        r.byDay.filter { it.second != 0L }.forEach { (day, minor) -> line(day.format(DAY), minor) }
        y += 12f
        text("Counts money on the day it is received or paid. Made with WealthWise from the owner's own records.", small, 16f)
        page?.let(doc::finishPage)
        try {
            file.outputStream().use(doc::writeTo)
        } finally {
            doc.close()
        }
    }
}
