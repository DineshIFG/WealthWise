package app.wealthwise.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.core.BudgetStatus
import app.wealthwise.core.WeeklyRecap
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Positive
import app.wealthwise.ui.Warning
import java.time.format.TextStyle
import java.util.Locale

private const val PAGES = 4

/** The week in four pages. [onDone] after the last page, [onClose] when the user leaves earlier. */
@Composable
fun RecapScreen(vm: AppViewModel, recap: WeeklyRecap, onClose: () -> Unit, onDone: () -> Unit) {
    val cur by vm.currency.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val left by vm.leftToSpend.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler { if (page > 0) page-- else onClose() }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${recap.start.format(DAY_FMT)} to ${recap.end.format(DAY_FMT)}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = onClose) { Text("Close") }
            }
            LinearProgressIndicator(progress = { (page + 1f) / PAGES }, modifier = Modifier.fillMaxWidth())
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (page) {
                    0 -> {
                        Title("You spent")
                        Text(money(recap.totalMinor, cur), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        Text("${recap.count} payment${if (recap.count == 1) "" else "s"} this week")
                        when (val c = recap.changePercent) {
                            null -> Text("Nothing to compare with the week before yet.")
                            0 -> Text("About the same as the week before.")
                            else -> Text(
                                if (c < 0) "${-c}% less than the week before. Well done!" else "$c% more than the week before.",
                                color = if (c < 0) Positive else Warning, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    1 -> {
                        Title("Day by day")
                        DayBars(recap)
                        Text(
                            when (val n = recap.noSpendDays) {
                                0 -> "You spent something every day."
                                1 -> "1 day with no spending."
                                else -> "$n days with no spending."
                            },
                        )
                    }
                    2 -> {
                        Title("Where it went")
                        recap.topCategories.forEach { (cat, amount) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ColorDot(categoryColor(cat, cats), 14.dp)
                                Text(cat, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                                Text(money(amount, cur), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        recap.biggest?.let {
                            Spacer(Modifier.height(12.dp))
                            Text("Biggest payment", style = MaterialTheme.typography.labelLarge)
                            Text("${it.item.merchant}: ${money(it.item.amountMinor, cur)}, ${it.date.format(DAY_FMT)}")
                        }
                    }
                    else -> {
                        Title("The rest of the month")
                        val l = left
                        if (l != null) {
                            Text(
                                if (l.leftMinor >= 0) "${money(l.perDayMinor, cur)} a day" else "${money(-l.leftMinor, cur)} over",
                                style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                                color = if (l.leftMinor >= 0) MaterialTheme.colorScheme.onSurface else Danger,
                            )
                            Text(if (l.leftMinor >= 0) "left to spend after bills and savings." else "your income, after bills and savings.")
                        }
                        val tight = budgets.filter { it.level != BudgetStatus.Level.OK }
                        if (tight.isNotEmpty()) {
                            Text("Budgets to watch", style = MaterialTheme.typography.labelLarge)
                            tight.forEach { b ->
                                Text("${b.category}: ${(b.fraction * 100).toInt()}% used", color = if (b.level == BudgetStatus.Level.OVER) Danger else Warning)
                            }
                        } else if (budgets.isNotEmpty()) Text("All your budgets are on track.", color = Positive)
                        if (l == null && budgets.isEmpty()) Text("Set a monthly income in Settings, or a budget in Plan, to see how the month is going.")
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page > 0) OutlinedButton(onClick = { page-- }, modifier = Modifier.weight(1f)) { Text("Back") }
                Button(onClick = { if (page < PAGES - 1) page++ else onDone() }, modifier = Modifier.weight(1f)) {
                    Text(if (page < PAGES - 1) "Next" else "Done")
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall)

@Composable
private fun DayBars(recap: WeeklyRecap) {
    val color = MaterialTheme.colorScheme.primary
    val max = recap.byDay.maxOf { it.second }.coerceAtLeast(1L)
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val slot = size.width / recap.byDay.size
        val w = slot * 0.6f
        recap.byDay.forEachIndexed { i, (_, v) ->
            // A thin line marks a day without spending.
            val h = (size.height * v / max).coerceAtLeast(3f)
            drawRoundRect(color, Offset(i * slot + (slot - w) / 2, size.height - h), Size(w, h), CornerRadius(8f, 8f))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        recap.byDay.forEach { (day, _) ->
            Text(
                day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), Modifier.weight(1f),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}
