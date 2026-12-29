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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.core.BudgetStatus
import app.wealthwise.core.IncomeType
import app.wealthwise.core.Purpose
import app.wealthwise.data.key
import androidx.compose.ui.platform.LocalContext
import app.wealthwise.ads.AdUnits
import app.wealthwise.ads.BannerSlot
import app.wealthwise.ads.Interstitial
import app.wealthwise.ads.findActivity
import app.wealthwise.ads.rememberAds
import app.wealthwise.ads.rememberBanner
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Positive
import app.wealthwise.ui.Warning

@Composable
fun HomeScreen(
    vm: AppViewModel, modifier: Modifier, onSeeAll: () -> Unit, onOpenSettings: () -> Unit,
    onOpenPlan: (PlanSection) -> Unit, onOpenRecap: () -> Unit, onOpenReport: () -> Unit,
) {
    val month by vm.month.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val cash by vm.cashBalances.collectAsStateWithLifecycle()
    val atmAsCash by vm.treatAtmAsCash.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val type by vm.incomeType.collectAsStateWithLifecycle()
    val business = type == IncomeType.BUSINESS
    var paymentPurpose by remember { mutableStateOf(Purpose.PERSONAL) }
    var addingPayment by remember { mutableStateOf(false) }
    val addPayment = { paymentPurpose = Purpose.PERSONAL; addingPayment = true }
    val addCost = { paymentPurpose = Purpose.BUSINESS; addingPayment = true }
    var addingCash by remember { mutableStateOf(false) }
    val ads = rememberAds()
    val activity = LocalContext.current.findActivity()

    if (addingPayment) {
        AddPaymentDialog(cats, cur, atmAsCash, business, paymentPurpose, onDismiss = { addingPayment = false }) { date, amount, merchant, category, currency, wallet, note, purpose ->
            vm.addManual(date, amount, merchant, category, currency, wallet, note, purpose); addingPayment = false
            ads.maybeShowInterstitial(activity, Interstitial.PAYMENT_SAVED)
        }
    }
    if (addingCash) {
        AddCashDialog(cur, onDismiss = { addingCash = false }) { date, amount, currency, note ->
            vm.addCash(date, amount, currency, note); addingCash = false
            ads.maybeShowInterstitial(activity, Interstitial.PAYMENT_SAVED)
        }
    }

    if (txs.isEmpty()) {
        LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Welcome to WealthWise", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text("Add a payment, connect your Gmail inboxes or import a CSV to see your spending.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = addPayment) { Text("Add a payment") }
                    TextButton(onClick = onOpenSettings) { Text("Connect email") }
                }
            }
            item { EarningsCard(vm, addCost, onOpenReport) }
            item { LeftToSpendCard(vm) }
            if (!business) item { CheckInCard(vm, addPayment) }
            item { PlanCards(vm, onOpenPlan) }
        }
        return
    }

    // No ads on the empty welcome screen above (first launch); the banner starts once there is data.
    val banner = rememberBanner(AdUnits.homeBanner)
    val recent = txs.filter { it.yearMonth == month.key() }.take(5)
    val alerts = budgets.filter { it.level != BudgetStatus.Level.OK }

    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
        item { MonthBar(month, vm::previousMonth, vm::nextMonth) }
        // Only about now, so not shown while looking back at an older month.
        if (month == java.time.YearMonth.from(today)) {
            item(key = "earnings") { EarningsCard(vm, addCost, onOpenReport) }
            item(key = "left_to_spend") { LeftToSpendCard(vm) }
            // A business closes its day instead.
            if (!business) item(key = "check_in") { CheckInCard(vm, addPayment) }
            item(key = "recap") { RecapCard(vm, onOpenRecap) }
            item(key = "plan") { PlanCards(vm, onOpenPlan) }
        }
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
                if (summary.otherCurrencies.isNotEmpty()) {
                    Text(
                        "Also spent, not in totals: " + summary.otherCurrencies.joinToString { (c, v) -> money(v, c) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
            }
        }
        item {
            CashWalletCard(
                balances = cash,
                currency = cur,
                movedThisMonth = summary.cashInMinor,
                spentThisMonth = summary.cashSpentMinor,
                onAddPayment = addPayment,
                onAddCash = { addingCash = true },
            )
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
        // Between "By category" (not tappable) and "Recent", away from buttons.
        if (banner != null) item(key = "ad_home_banner") { BannerSlot(banner) }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onSeeAll) { Text("See all") }
            }
        }
        items(recent, key = { it.id }) { TransactionRow(it, cats) }
    }
}

/** Cash in hand: withdrawals and cash added, minus cash payments. */
@Composable
private fun CashWalletCard(
    balances: Map<String, Long>?,
    currency: String,
    movedThisMonth: Long,
    spentThisMonth: Long,
    onAddPayment: () -> Unit,
    onAddCash: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Cash wallet", style = MaterialTheme.typography.labelLarge)
            if (balances == null) {
                Text(
                    "Track cash: ATM withdrawals from your emails land here, and the cash payments you add come out of it.",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                val main = balances[currency] ?: 0L
                Text(money(main, currency), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (main < 0) Danger else MaterialTheme.colorScheme.onSurface)
                balances.filterKeys { it != currency }.filterValues { it != 0L }.forEach { (c, v) ->
                    Text(money(v, c), style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "This month: ${money(movedThisMonth, currency)} in, ${money(spentThisMonth, currency)} spent in cash",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (main < 0) {
                    Text(
                        "More cash spent than withdrawn. Add the cash you already had with Add cash.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Danger,
                    )
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddPayment) { Text("Add cash payment") }
                OutlinedButton(onClick = onAddCash) { Text("Add cash") }
            }
        }
    }
}
