package app.wealthwise.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.wealthwise.core.IncomeType
import app.wealthwise.core.TxKind
import app.wealthwise.notify.rememberNotificationAccess
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Positive

private val cardModifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)

/** Income minus spending, unpaid bills and savings, as an amount per day. */
@Composable
fun LeftToSpendCard(vm: AppViewModel) {
    val left by vm.leftToSpend.collectAsStateWithLifecycle()
    val income by vm.plannedIncome.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val type by vm.incomeType.collectAsStateWithLifecycle()
    val average by vm.averageDay.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    var addingIncome by remember { mutableStateOf(false) }

    Card(cardModifier) {
        Column(Modifier.padding(16.dp)) {
            val l = left
            if (l == null) {
                Text("Left to spend", style = MaterialTheme.typography.labelLarge)
                if (type == IncomeType.MONTHLY) {
                    Text("Add your monthly income to see how much you can spend each day after bills and savings.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { editing = true }) { Text("Set monthly income") }
                } else {
                    Text("Add what you earn with + Income to see how much you can spend each day after bills and savings.", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                if (l.leftMinor >= 0) {
                    Text("You can spend today", style = MaterialTheme.typography.labelLarge)
                    Text(money(l.perDayMinor, cur), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${money(l.leftMinor, cur)} left for ${l.daysLeft} day${if (l.daysLeft == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text("Over this month by", style = MaterialTheme.typography.labelLarge)
                    Text(money(-l.leftMinor, cur), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Danger)
                }
                val parts = buildList {
                    add("Income ${money(l.incomeMinor, cur)}")
                    add("spent ${money(l.spentMinor, cur)}")
                    if (l.billsMinor > 0) add("bills to pay ${money(l.billsMinor, cur)}")
                    if (l.goalsMinor > 0) add("savings ${money(l.goalsMinor, cur)}")
                }
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (type == IncomeType.MONTHLY) Row {
                    TextButton(onClick = { editing = true }) { Text(if (income > 0) "Change income" else "Set monthly income") }
                    TextButton(onClick = { addingIncome = true }) { Text("+ Income") }
                } else Text(
                    average?.let { "Income so far this month, plus your average day (${money(it.perDayMinor, cur)}) for the days to come." }
                        ?: "Based on this month's income so far. After a week it uses your average day.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (addingIncome) AddIncomeDialog(vm) { addingIncome = false }
    if (editing) IncomeDialog(income, cur, onDismiss = { editing = false }) { vm.setPlannedIncome(it); editing = false }
}

@Composable
fun IncomeDialog(current: Long, currency: String, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var amount by remember { mutableStateOf(if (current > 0) AmountParser.toInput(current) else "") }
    val minor = if (amount.isBlank()) 0L else AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Monthly income") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Income a month ($currency)") }, singleLine = true,
                    isError = minor == null || minor < 0,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text("If more than this comes in during a month, the higher amount is used.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = minor != null && minor >= 0, onClick = { onSave(minor!!) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One tap a day to confirm that today's spending is complete. */
@Composable
fun CheckInCard(vm: AppViewModel, onAddPayment: () -> Unit) {
    val streak by vm.streak.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val remind by vm.checkInReminder.collectAsStateWithLifecycle()
    val notifications = rememberNotificationAccess()
    val spentToday = txs.filter { it.date == today && it.txKind == TxKind.SPEND && it.amountMinor > 0 }
    val total = spentToday.filter { it.currency == cur }.sumOf { it.amountMinor }
    val days = streak.current(today)

    Card(cardModifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Daily check-in", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                if (days > 0) Text("$days day${if (days == 1) "" else "s"} in a row", style = MaterialTheme.typography.labelLarge, color = Positive)
            }
            Text(
                if (spentToday.isEmpty()) "No payments recorded today." else "Today: ${spentToday.size} payment${if (spentToday.size == 1) "" else "s"}, ${money(total, cur)}.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (streak.checkedIn(today)) {
                Text(
                    if (streak.best > days) "Checked. Your best run is ${streak.best} days." else "Checked. See you tomorrow!",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (remind && !notifications.allowed) TextButton(onClick = notifications.request) { Text("Remind me in the evening") }
            } else {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::checkIn) { Text(if (spentToday.isEmpty()) "I spent nothing" else "That's all") }
                    OutlinedButton(onClick = onAddPayment) { Text("Add a payment") }
                }
            }
        }
    }
}

@Composable
fun RecapCard(vm: AppViewModel, onOpen: () -> Unit) {
    val recap by vm.recap.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val r = recap ?: return
    Card(onClick = onOpen, modifier = cardModifier) {
        Column(Modifier.padding(16.dp)) {
            Text("Your week in money", style = MaterialTheme.typography.labelLarge)
            val change = r.changePercent?.let { if (it < 0) ", ${-it}% less than the week before" else if (it > 0) ", $it% more than the week before" else "" }.orEmpty()
            Text("${money(r.totalMinor, cur)} from ${r.start.format(DAY_FMT)}$change.", style = MaterialTheme.typography.bodyMedium)
            Text("Tap to see it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Bills due in the next week and the goals, each opening its part of the Plan tab. */
@Composable
fun PlanCards(vm: AppViewModel, onOpenPlan: (PlanSection) -> Unit) {
    val bills by vm.bills.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val due = bills.filter { it.nextDue <= today.plusDays(7) }
    Column {
        if (due.isNotEmpty()) Card(onClick = { onOpenPlan(PlanSection.Bills) }, modifier = cardModifier) {
            Column(Modifier.padding(16.dp)) {
                Text("Bills this week", style = MaterialTheme.typography.labelLarge)
                due.take(3).forEach { b ->
                    Row {
                        Text(b.name, Modifier.weight(1f))
                        Text(
                            "${money(b.amountMinor, b.currency)}, ${dueLabel(b.nextDue, today)}",
                            color = if (b.nextDue < today) Danger else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (due.size > 3) Text("and ${due.size - 3} more", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(onClick = { onOpenPlan(PlanSection.Goals) }, modifier = cardModifier) {
            Column(Modifier.padding(16.dp)) {
                Text("Savings goals", style = MaterialTheme.typography.labelLarge)
                if (goals.isEmpty()) Text("Save for something: a trip, a phone, an emergency fund. Tap to start.", style = MaterialTheme.typography.bodySmall)
                goals.take(3).forEach { g ->
                    Row {
                        Text(g.goal.name, Modifier.weight(1f))
                        Text("${(g.plan.fraction * 100).toInt()}% of ${money(g.goal.targetMinor, g.goal.currency)}", color = if (g.plan.reached) Positive else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}
