package app.wealthwise.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.core.BudgetStatus
import app.wealthwise.data.key
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Positive
import app.wealthwise.ui.Warning

@Composable
fun HomeScreen(vm: AppViewModel, modifier: Modifier, onSeeAll: () -> Unit, onOpenSettings: () -> Unit) {
    val month by vm.month.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()

    if (txs.isEmpty()) {
        Column(modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Welcome to WealthWise", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text("Connect Gmail or import a CSV to see your spending.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onOpenSettings) { Text("Get started") }
        }
        return
    }

    val recent = txs.filter { it.yearMonth == month.key() }.take(5)
    val alerts = budgets.filter { it.level != BudgetStatus.Level.OK }

    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
        item { MonthBar(month, vm::previousMonth, vm::nextMonth) }
        item {
            Card(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
                        Donut(summary.byCategory.map { categoryColor(it.first, cats) to it.second }, Modifier.size(120.dp))
                        Text("${summary.byCategory.size}\ncategories", style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("Spent", style = MaterialTheme.typography.labelLarge)
                        Text(money(summary.totalMinor, cur), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("Income", style = MaterialTheme.typography.labelLarge)
                        Text(money(summary.incomeMinor, cur), color = Positive, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        val net = summary.incomeMinor - summary.totalMinor
                        Text("Left over ${money(net, cur)}", style = MaterialTheme.typography.bodySmall, color = if (net < 0) Danger else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (alerts.isNotEmpty()) {
            item { Text("Budget alerts", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleSmall) }
            items(alerts) { b ->
                val over = b.level == BudgetStatus.Level.OVER
                Text(
                    if (over) "${b.category}: over budget by ${money(-b.remaining.minor, cur)}"
                    else "${b.category}: ${(b.fraction * 100).toInt()}% used, ${money(b.remaining.minor, cur)} left",
                    color = if (over) Danger else Warning,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        item { Text("By category", Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall) }
        items(summary.byCategory) { (cat, amount) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ColorDot(categoryColor(cat, cats))
                Text(cat, Modifier.weight(1f).padding(start = 8.dp))
                val pct = if (summary.totalMinor > 0) amount * 100 / summary.totalMinor else 0
                Text("$pct%  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(money(amount, cur), fontWeight = FontWeight.Medium)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onSeeAll) { Text("See all") }
            }
        }
        items(recent, key = { it.id }) { TransactionRow(it, cats) }
    }
}
