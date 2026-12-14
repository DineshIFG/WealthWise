package app.wealthwise.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.ads.AdUnits
import app.wealthwise.ads.BannerSlot
import app.wealthwise.ads.rememberBanner
import app.wealthwise.ui.AppViewModel
import java.time.format.DateTimeFormatter

private val SHORT_MONTH = DateTimeFormatter.ofPattern("MMM")

@Composable
fun SummaryScreen(vm: AppViewModel, modifier: Modifier) {
    val month by vm.month.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val banner = if (summary.byCategory.isNotEmpty()) rememberBanner(AdUnits.summaryBanner) else null

    LazyColumn(modifier.fillMaxSize()) {
        item { MonthBar(month, vm::previousMonth, vm::nextMonth) }
        item {
            Card(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Spending, last 6 months", style = MaterialTheme.typography.titleSmall)
                    val max = (trend.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
                    Canvas(Modifier.fillMaxWidth().height(140.dp).padding(top = 12.dp)) {
                        val n = trend.size.coerceAtLeast(1)
                        val slot = size.width / n
                        val barW = slot * 0.55f
                        trend.forEachIndexed { i, (ym, v) ->
                            val h = size.height * v / max
                            drawRoundRect(
                                color = if (ym == month) primary else muted,
                                topLeft = Offset(i * slot + (slot - barW) / 2, size.height - h),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(6f, 6f),
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        trend.forEach { (ym, _) ->
                            Text(ym.format(SHORT_MONTH), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Spent", style = MaterialTheme.typography.labelMedium)
                    Text(money(summary.totalMinor, cur), fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text("Income", style = MaterialTheme.typography.labelMedium)
                    Text(money(summary.incomeMinor, cur), fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Text("Categories", Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall) }
        items(summary.byCategory) { (cat, amount) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ColorDot(categoryColor(cat, cats))
                Text(cat, Modifier.weight(1f).padding(start = 8.dp))
                Text(money(amount, cur))
            }
        }
        if (banner != null) item(key = "ad_summary_banner") { BannerSlot(banner) }
        item {
            HorizontalDivider(Modifier.padding(top = 12.dp))
            Text("Top merchants", Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall)
        }
        items(summary.topMerchants) { (merchant, amount) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(merchant, Modifier.weight(1f))
                Text(money(amount, cur))
            }
        }
    }
}
