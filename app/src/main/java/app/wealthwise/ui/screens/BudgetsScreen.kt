package app.wealthwise.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.core.AmountParser
import app.wealthwise.core.BudgetStatus
import app.wealthwise.core.Categorizer
import androidx.compose.ui.platform.LocalContext
import app.wealthwise.ads.AdUnits
import app.wealthwise.ads.BannerSlot
import app.wealthwise.ads.Interstitial
import app.wealthwise.ads.findActivity
import app.wealthwise.ads.rememberAds
import app.wealthwise.ads.rememberBanner
import app.wealthwise.notify.rememberNotificationAccess
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Teal
import app.wealthwise.ui.Warning

@Composable
fun BudgetsScreen(vm: AppViewModel, modifier: Modifier) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<String, Long>?>(null) }
    val ads = rememberAds()
    val activity = LocalContext.current.findActivity()
    val banner = if (budgets.isNotEmpty()) rememberBanner(AdUnits.budgetsBanner) else null
    val alertsOn by vm.budgetAlerts.collectAsStateWithLifecycle()
    val notifications = rememberNotificationAccess { granted -> if (granted) vm.checkBudgetAlerts() }

    Box(modifier.fillMaxSize()) {
        // Bottom padding keeps the last card and the banner clear of the + button.
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp)) {
            item { MonthBar(month, vm::previousMonth, vm::nextMonth) }
            if (budgets.isEmpty()) {
                item {
                    Text(
                        "No budgets yet. Tap + to set a monthly limit for a category, for example Raffles & draws.",
                        Modifier.padding(24.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                item {
                    val limit = budgets.sumOf { it.limit.minor }
                    val spent = budgets.sumOf { it.spent.minor }
                    Text(
                        "Budgeted ${money(limit, cur)} · spent ${money(spent, cur)}",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (budgets.isNotEmpty() && alertsOn && !notifications.allowed) {
                item(key = "notifications_off") {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Allow notifications to get an alert at 80% and 100% of a budget.",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = notifications.request) { Text("Allow") }
                        }
                    }
                }
            }
            items(budgets, key = { it.category }) { b -> BudgetCard(b, cur) { editing = b.category to b.limit.minor } }
            if (banner != null) item(key = "ad_budgets_banner") { BannerSlot(banner) }
        }
        FloatingActionButton(onClick = { editing = "" to 0L }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Filled.Add, contentDescription = "Add budget")
        }
    }

    editing?.let { (cat, limit) ->
        var category by remember(cat) { mutableStateOf(cat.ifEmpty { cats.firstOrNull { c -> budgets.none { it.category == c.name } && c.name != Categorizer.INCOME }?.name ?: "Other" }) }
        var amount by remember(cat) { mutableStateOf(if (limit > 0) (limit / 100).toString() else "") }
        val minor = AmountParser.toMinor(amount)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (cat.isEmpty()) "New monthly budget" else "Edit budget") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (cat.isEmpty()) CategoryPicker(category, cats.filter { it.name != Categorizer.INCOME }, { category = it })
                    else Text(cat, style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        amount, { amount = it }, label = { Text("Monthly limit ($cur)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Text("The same limit applies every month.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = minor != null && minor > 0, onClick = {
                    vm.setBudget(category, minor!!)
                    editing = null
                    // First budget with alerts on: ask for notification permission (Android 13+) instead of an ad.
                    if (cat.isEmpty() && budgets.isEmpty() && alertsOn && !notifications.allowed) notifications.request()
                    // A new budget was created: the dialog is closed, the work is saved, a natural break.
                    else if (cat.isEmpty()) ads.maybeShowInterstitial(activity, Interstitial.BUDGET_SAVED)
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (cat.isNotEmpty()) TextButton(onClick = { vm.setBudget(cat, 0); editing = null }) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun BudgetCard(b: BudgetStatus, cur: String, onClick: () -> Unit) {
    val color = when (b.level) {
        BudgetStatus.Level.OK -> Teal
        BudgetStatus.Level.WARNING -> Warning
        BudgetStatus.Level.OVER -> Danger
    }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.category, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("${money(b.spent.minor, cur)} / ${money(b.limit.minor, cur)}", style = MaterialTheme.typography.bodySmall)
            }
            LinearProgressIndicator(
                progress = { b.fraction.toFloat().coerceIn(0f, 1f) },
                color = color,
                modifier = Modifier.fillMaxWidth().height(8.dp).padding(top = 6.dp),
            )
            Text(
                if (b.level == BudgetStatus.Level.OVER) "Over by ${money(-b.remaining.minor, cur)}" else "${money(b.remaining.minor, cur)} left",
                color = color,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
