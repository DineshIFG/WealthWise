package app.wealthwise.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import app.wealthwise.ads.AdUnits
import app.wealthwise.ads.BannerSlot
import app.wealthwise.ads.rememberBanner
import app.wealthwise.core.AmountParser
import app.wealthwise.core.BillFrequency
import app.wealthwise.core.Categorizer
import app.wealthwise.core.IncomeType
import app.wealthwise.core.Purpose
import app.wealthwise.core.Wallet
import app.wealthwise.data.BillEntity
import app.wealthwise.data.CategoryEntity
import app.wealthwise.data.GoalEntity
import app.wealthwise.data.GoalWithEntries
import app.wealthwise.notify.rememberNotificationAccess
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Positive
import app.wealthwise.ui.Teal
import app.wealthwise.ui.Warning
import java.time.LocalDate
import java.time.YearMonth

enum class PlanSection { Budgets, Goals, Bills, Credit }

/** Budgets, savings goals and bills: everything about the months ahead. */
@Composable
fun PlanScreen(vm: AppViewModel, modifier: Modifier, section: PlanSection, onSection: (PlanSection) -> Unit) {
    val type by vm.incomeType.collectAsStateWithLifecycle()
    val credit by vm.credit.collectAsStateWithLifecycle()
    // The credit book is for people paid by the day or by customers, so a salary doesn't show it.
    val sections = PlanSection.entries.filter { it != PlanSection.Credit || type != IncomeType.MONTHLY || credit.isNotEmpty() || section == it }
    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = sections.indexOf(section)) {
            sections.forEach { s ->
                Tab(selected = s == section, onClick = { onSection(s) }, text = { Text(s.name) })
            }
        }
        when (section) {
            PlanSection.Budgets -> BudgetsScreen(vm, Modifier)
            PlanSection.Goals -> GoalsSection(vm)
            PlanSection.Bills -> BillsSection(vm)
            PlanSection.Credit -> CreditSection(vm)
        }
    }
}

// ---------------------------------------------------------------- goals

@Composable
private fun GoalsSection(vm: AppViewModel) {
    val goals by vm.goals.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<GoalEntity?>(null) }
    var moving by remember { mutableStateOf<Pair<GoalWithEntries, Boolean>?>(null) }
    val banner = if (goals.isNotEmpty()) rememberBanner(AdUnits.budgetsBanner) else null

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)) {
            if (goals.isEmpty()) item {
                Text(
                    "Nothing to save for yet. Tap + to add a goal, for example an emergency fund, a trip or a phone.",
                    Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
            items(goals, key = { it.goal.id }) { g ->
                GoalCard(g, YearMonth.from(today), onEdit = { editing = g.goal }, onAdd = { moving = g to true }, onTake = { moving = g to false })
            }
            if (banner != null) item(key = "ad_goals_banner") { BannerSlot(banner) }
        }
        FloatingActionButton(
            onClick = { editing = GoalEntity(name = "", targetMinor = 0, currency = cur, createdAt = System.currentTimeMillis()) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Filled.Add, contentDescription = "Add goal") }
    }

    editing?.let { g ->
        GoalDialog(g, onDismiss = { editing = null }, onSave = { vm.saveGoal(it); editing = null }, onDelete = { vm.deleteGoal(g.id); editing = null })
    }
    moving?.let { (g, adding) ->
        var amount by remember(g.goal.id, adding) { mutableStateOf("") }
        val minor = AmountParser.toMinor(amount)
        val ok = minor != null && minor > 0 && (adding || minor <= g.plan.savedMinor)
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text(if (adding) "Add to ${g.goal.name}" else "Take out of ${g.goal.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        amount, { amount = it }, label = { Text("Amount (${g.goal.currency})") }, singleLine = true,
                        isError = amount.isNotEmpty() && !ok,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Text(
                        if (adding) "WealthWise only keeps count. Move the money in your bank or put the cash aside yourself."
                        else "${money(g.plan.savedMinor, g.goal.currency)} saved.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = { vm.addToGoal(g.goal.id, if (adding) minor!! else -minor!!); moving = null }) {
                    Text(if (adding) "Add" else "Take out")
                }
            },
            dismissButton = { TextButton(onClick = { moving = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun GoalCard(g: GoalWithEntries, month: YearMonth, onEdit: () -> Unit, onAdd: () -> Unit, onTake: () -> Unit) {
    val cur = g.goal.currency
    val p = g.plan
    Card(onClick = onEdit, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.goal.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("${(p.fraction * 100).toInt()}%", fontWeight = FontWeight.Bold, color = if (p.reached) Positive else Teal)
            }
            LinearProgressIndicator(
                progress = { p.fraction.toFloat() },
                color = if (p.reached) Positive else Teal,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp),
            )
            Text("${money(p.savedMinor, cur)} of ${money(p.targetMinor, cur)}", style = MaterialTheme.typography.bodyMedium)
            val note = when {
                p.reached -> "You did it!"
                p.targetDate == null -> "${money(p.remainingMinor, cur)} to go"
                else -> {
                    val left = p.neededIn(month) - p.savedIn(month)
                    "By ${p.targetDate!!.format(DAY_YEAR_FMT)}: " +
                        if (left > 0) "save ${money(left, cur)} more this month" else "on track this month"
                }
            }
            Text(note, style = MaterialTheme.typography.bodySmall, color = if (p.reached) Positive else MaterialTheme.colorScheme.onSurfaceVariant)
            Row {
                TextButton(onClick = onAdd) { Text("Add money") }
                if (p.savedMinor > 0) TextButton(onClick = onTake) { Text("Take out") }
            }
        }
    }
}

@Composable
private fun GoalDialog(goal: GoalEntity, onDismiss: () -> Unit, onSave: (GoalEntity) -> Unit, onDelete: () -> Unit) {
    val isNew = goal.id == 0L
    var name by remember { mutableStateOf(goal.name) }
    var amount by remember { mutableStateOf(if (goal.targetMinor > 0) AmountParser.toInput(goal.targetMinor) else "") }
    var date by remember { mutableStateOf(goal.targetEpochDay?.let(LocalDate::ofEpochDay)) }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New savings goal" else "Edit goal") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("What for") }, singleLine = true)
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("How much (${goal.currency})") }, singleLine = true,
                    isError = amount.isNotEmpty() && (minor == null || minor <= 0),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = date != null, onCheckedChange = { date = if (it) LocalDate.now().plusMonths(6) else null })
                    Text("I want it by a date")
                }
                date?.let { d -> DateButton(d, "By") { date = it } }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && minor != null && minor > 0, onClick = {
                onSave(goal.copy(name = name.trim(), targetMinor = minor!!, targetEpochDay = date?.toEpochDay()))
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

// ---------------------------------------------------------------- bills

/** "today", "tomorrow", "in 5 days", "3 days overdue". */
fun dueLabel(due: LocalDate, today: LocalDate): String {
    val days = due.toEpochDay() - today.toEpochDay()
    return when {
        days == 0L -> "today"
        days == 1L -> "tomorrow"
        days > 1 -> "in $days days"
        days == -1L -> "1 day overdue"
        else -> "${-days} days overdue"
    }
}

@Composable
private fun BillsSection(vm: AppViewModel) {
    val bills by vm.bills.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.emailAccounts.collectAsStateWithLifecycle()
    val business = vm.incomeType.collectAsStateWithLifecycle().value == IncomeType.BUSINESS
    val remindersOn by vm.billReminders.collectAsStateWithLifecycle()
    val notifications = rememberNotificationAccess()
    var editing by remember { mutableStateOf<BillEntity?>(null) }
    var paying by remember { mutableStateOf<BillEntity?>(null) }
    val banner = if (bills.isNotEmpty()) rememberBanner(AdUnits.budgetsBanner) else null

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)) {
            if (bills.isEmpty()) item {
                Text(
                    "No bills yet. Tap + to add rent, electricity, internet or a subscription, and get a reminder the evening before it is due.",
                    Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (bills.isNotEmpty() && remindersOn && !notifications.allowed) item(key = "notifications_off") {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Allow notifications to be reminded before a bill is due.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = notifications.request) { Text("Allow") }
                    }
                }
            }
            items(bills, key = { it.id }) { b -> BillCard(b, today, cats, onEdit = { editing = b }, onPaid = { paying = b }) }
            if (banner != null) item(key = "ad_bills_banner") { BannerSlot(banner) }
        }
        FloatingActionButton(
            onClick = {
                val category = cats.firstOrNull { it.name == "Bills & Utilities" }?.name ?: Categorizer.OTHER
                editing = BillEntity(
                    name = "", amountMinor = 0, currency = cur, category = category, frequency = BillFrequency.MONTHLY.name,
                    nextDueEpochDay = today.toEpochDay(), anchorDay = today.dayOfMonth,
                )
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Filled.Add, contentDescription = "Add bill") }
    }

    editing?.let { b ->
        BillDialog(b, cats, business, onDismiss = { editing = null }, onSave = { vm.saveBill(it); editing = null }, onDelete = { vm.deleteBill(b.id); editing = null })
    }
    paying?.let { b ->
        PayBillDialog(b, syncsEmail = accounts.isNotEmpty(), onDismiss = { paying = null }) { wallet -> vm.payBill(b, wallet); paying = null }
    }
}

@Composable
private fun BillCard(b: BillEntity, today: LocalDate, cats: List<CategoryEntity>, onEdit: () -> Unit, onPaid: () -> Unit) {
    val soon = b.nextDue <= today.plusDays(3)
    Card(onClick = onEdit, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ColorDot(categoryColor(b.category, cats))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(b.name, fontWeight = FontWeight.SemiBold)
                Text(money(b.amountMinor, b.currency), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${b.nextDue.format(DAY_FMT)}, ${dueLabel(b.nextDue, today)} · ${BillFrequency.parse(b.frequency).label.lowercase()}${if (b.isBusiness) " · business" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (b.nextDue < today) Danger else if (soon) Warning else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onPaid) { Text("Paid") }
        }
    }
}

@Composable
private fun PayBillDialog(b: BillEntity, syncsEmail: Boolean, onDismiss: () -> Unit, onPaid: (Wallet?) -> Unit) {
    // With Gmail connected the bank alert usually adds this payment by itself, so the default avoids counting it twice.
    var record by remember { mutableStateOf(!syncsEmail) }
    var wallet by remember { mutableStateOf(Wallet.BANK) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${b.name} paid") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Next one is due ${b.plan.dueAfter(b.nextDue).format(DAY_YEAR_FMT)}.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = record, onCheckedChange = { record = it })
                    Text("Add ${money(b.amountMinor, b.currency)} to my spending")
                }
                if (record) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = wallet == Wallet.BANK, onClick = { wallet = Wallet.BANK }, label = { Text("Card / bank") })
                    FilterChip(selected = wallet == Wallet.CASH, onClick = { wallet = Wallet.CASH }, label = { Text("Cash") })
                }
                if (syncsEmail) Text(
                    "If your bank emails you about this payment, leave it off: the email adds it.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPaid(if (record) wallet else null) }) { Text("Mark as paid") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun BillDialog(bill: BillEntity, cats: List<CategoryEntity>, business: Boolean, onDismiss: () -> Unit, onSave: (BillEntity) -> Unit, onDelete: () -> Unit) {
    val isNew = bill.id == 0L
    var name by remember { mutableStateOf(bill.name) }
    var amount by remember { mutableStateOf(if (bill.amountMinor > 0) AmountParser.toInput(bill.amountMinor) else "") }
    var currency by remember { mutableStateOf(bill.currency) }
    var category by remember { mutableStateOf(bill.category) }
    var frequency by remember { mutableStateOf(BillFrequency.parse(bill.frequency)) }
    var due by remember { mutableStateOf(bill.nextDue) }
    var purpose by remember { mutableStateOf(Purpose.parse(bill.purpose) ?: Purpose.PERSONAL) }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New bill" else "Edit bill") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name, for example Rent") }, singleLine = true)
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount") }, singleLine = true,
                    isError = amount.isNotEmpty() && (minor == null || minor <= 0),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (business || bill.isBusiness) PurposeChips(purpose) { purpose = it }
                CurrencyPicker(currency, { currency = it })
                CategoryPicker(category, cats.filter { it.name != Categorizer.INCOME }, { category = it })
                BillFrequency.entries.forEach { f ->
                    FilterChip(selected = frequency == f, onClick = { frequency = f }, label = { Text(f.label) })
                }
                DateButton(due, "Next due") { due = it }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && minor != null && minor > 0, onClick = {
                // Keep the original day (such as the 31st) unless the date itself was changed.
                val anchor = if (due == bill.nextDue) bill.anchorDay else due.dayOfMonth
                onSave(
                    bill.copy(
                        name = name.trim(), amountMinor = minor!!, currency = currency, category = category,
                        frequency = frequency.name, nextDueEpochDay = due.toEpochDay(), anchorDay = anchor, purpose = purpose.name,
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
