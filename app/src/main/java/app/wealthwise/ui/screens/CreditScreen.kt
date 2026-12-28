package app.wealthwise.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import app.wealthwise.ads.AdUnits
import app.wealthwise.ads.BannerSlot
import app.wealthwise.ads.rememberBanner
import app.wealthwise.core.AmountParser
import app.wealthwise.core.CreditAction
import app.wealthwise.core.Wallet
import app.wealthwise.data.CreditAccount
import app.wealthwise.data.CreditEntryEntity
import app.wealthwise.data.CreditPersonEntity
import app.wealthwise.notify.rememberNotificationAccess
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Positive
import java.time.LocalDate

private fun balanceText(minor: Long, currency: String) = when {
    minor > 0 -> "owes you ${money(minor, currency)}"
    minor < 0 -> "you owe ${money(-minor, currency)}"
    else -> "settled"
}

@Composable
private fun balanceColor(minor: Long) = when {
    minor > 0 -> Positive
    minor < 0 -> Danger
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** The credit book: who owes the user, and who the user owes. */
@Composable
fun CreditSection(vm: AppViewModel) {
    val accounts by vm.credit.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    var openId by remember { mutableStateOf<Long?>(null) }
    var adding by remember { mutableStateOf<CreditAccount?>(null) }
    val banner = if (accounts.isNotEmpty()) rememberBanner(AdUnits.budgetsBanner) else null
    val main = accounts.filter { it.person.currency == cur }
    val owedToMe = main.sumOf { it.balanceMinor.coerceAtLeast(0) }
    val iOwe = -main.sumOf { it.balanceMinor.coerceAtMost(0) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)) {
            if (accounts.isEmpty()) item {
                Text(
                    "Nobody in your credit book yet. Tap + when you sell on credit, lend money, or take something to pay later.",
                    Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium,
                )
            } else item(key = "totals") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Owed to you", style = MaterialTheme.typography.labelMedium)
                        Text(money(owedToMe, cur), color = Positive, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("You owe", style = MaterialTheme.typography.labelMedium)
                        Text(money(iOwe, cur), color = if (iOwe > 0) Danger else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // Settled people go last.
            items(accounts.sortedBy { it.balanceMinor == 0L }, key = { it.person.id }) { a ->
                Card(onClick = { openId = a.person.id }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.person.name, fontWeight = FontWeight.SemiBold)
                            Text(balanceText(a.balanceMinor, a.person.currency), color = balanceColor(a.balanceMinor), style = MaterialTheme.typography.bodyMedium)
                            a.person.remindEpochDay?.takeIf { a.balanceMinor != 0L }?.let {
                                Text("Reminder: ${dueLabel(LocalDate.ofEpochDay(it), today)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        TextButton(onClick = { adding = a }) { Text(if (a.balanceMinor == 0L) "Add" else "Paid") }
                    }
                }
            }
            if (banner != null) item(key = "ad_credit_banner") { BannerSlot(banner) }
        }
        FloatingActionButton(
            onClick = { adding = CreditAccount(CreditPersonEntity(name = "", currency = cur, createdAt = System.currentTimeMillis()), emptyList()) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Filled.Add, contentDescription = "Add to the credit book") }
    }

    accounts.firstOrNull { it.person.id == openId }?.let { a ->
        if (adding == null) CreditPersonDialog(
            a,
            onDismiss = { openId = null },
            onAdd = { adding = a },
            onUpdate = { vm.updateCreditPerson(it) },
            onDeleteEntry = { vm.deleteCreditEntry(it) },
            onDelete = { vm.deleteCreditPerson(a.person.id); openId = null },
        )
    }
    adding?.let { a ->
        CreditEntryDialog(a, onDismiss = { adding = null }) { person, action, date, amount, loan, wallet, note ->
            vm.addCredit(person, action, date, amount, loan, wallet, note); adding = null
        }
    }
}

@Composable
private fun CreditPersonDialog(
    a: CreditAccount, onDismiss: () -> Unit, onAdd: () -> Unit, onUpdate: (CreditPersonEntity) -> Unit,
    onDeleteEntry: (CreditEntryEntity) -> Unit, onDelete: () -> Unit,
) {
    val notifications = rememberNotificationAccess()
    var confirmDelete by remember { mutableStateOf(false) }
    val p = a.person
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(p.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(balanceText(a.balanceMinor, p.currency).replaceFirstChar { it.uppercase() }, color = balanceColor(a.balanceMinor), style = MaterialTheme.typography.titleMedium)
                Button(onClick = onAdd) { Text("Add an entry") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = p.remindEpochDay != null, onCheckedChange = { on ->
                        onUpdate(p.copy(remindEpochDay = if (on) LocalDate.now().plusDays(7).toEpochDay() else null))
                        if (on && !notifications.allowed) notifications.request()
                    })
                    Text("Remind me")
                }
                p.remindEpochDay?.let { day -> DateButton(LocalDate.ofEpochDay(day), "On") { onUpdate(p.copy(remindEpochDay = it.toEpochDay())) } }
                a.entries.forEach { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text((if (e.amountMinor > 0) "+" else "") + money(e.amountMinor, p.currency), color = balanceColor(e.amountMinor))
                            Text(
                                listOfNotNull(LocalDate.ofEpochDay(e.epochDay).format(DAY_YEAR_FMT), if (e.loan) "loan" else null, e.note).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        IconButton(onClick = { onDeleteEntry(e) }) { Icon(Icons.Filled.Delete, contentDescription = "Delete entry") }
                    }
                }
                if (confirmDelete) Text("This removes ${p.name} and all entries. Payments already recorded stay in Spending.", color = Danger, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                Text(if (confirmDelete) "Yes, delete" else "Delete person", color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreditEntryDialog(
    a: CreditAccount, onDismiss: () -> Unit,
    onSave: (CreditPersonEntity, CreditAction, LocalDate, Long, Boolean, Wallet?, String?) -> Unit,
) {
    val isNew = a.person.id == 0L
    var name by remember { mutableStateOf(a.person.name) }
    var currency by remember { mutableStateOf(a.person.currency) }
    var action by remember { mutableStateOf(CreditAction.suggested(a.balanceMinor)) }
    var amount by remember { mutableStateOf("") }
    // Paying back a loan is not income or a cost, so repayments start from what the last debt was.
    val lastWasLoan = a.entries.firstOrNull()?.loan == true
    var loan by remember { mutableStateOf(lastWasLoan) }
    var wallet by remember { mutableStateOf<Wallet?>(Wallet.CASH) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var note by remember { mutableStateOf("") }
    val minor = AmountParser.toMinor(amount)
    val movesMoney = loan || !action.isNewDebt
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add to the credit book" else a.person.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isNew) OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Someone new has no debt to pay back yet.
                    CreditAction.entries.filter { !isNew || it.isNewDebt }.forEach { x ->
                        FilterChip(selected = action == x, onClick = { action = x }, label = { Text(x.label) })
                    }
                }
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount ($currency)") }, singleLine = true,
                    isError = amount.isNotEmpty() && (minor == null || minor <= 0),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !loan, onClick = { loan = false }, label = { Text("Goods or work") })
                    FilterChip(selected = loan, onClick = { loan = true }, label = { Text("Money loan") })
                }
                if (movesMoney) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = wallet == Wallet.CASH, onClick = { wallet = Wallet.CASH }, label = { Text("Cash") })
                    FilterChip(selected = wallet == Wallet.BANK, onClick = { wallet = Wallet.BANK }, label = { Text("Card / bank") })
                    FilterChip(selected = wallet == null, onClick = { wallet = null }, label = { Text("Only in the book") })
                }
                Text(effectText(action, loan, wallet), style = MaterialTheme.typography.bodySmall)
                if (isNew) CurrencyPicker(currency, { currency = it })
                DateButton(date) { date = it }
                OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && minor != null && minor > 0, onClick = {
                onSave(a.person.copy(name = name.trim(), currency = currency), action, date, minor!!, loan, if (movesMoney) wallet else null, note)
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Says what the entry does outside the credit book. */
private fun effectText(action: CreditAction, loan: Boolean, wallet: Wallet?): String = when {
    !loan && action == CreditAction.GAVE -> "It becomes income when they pay you."
    !loan && action == CreditAction.TOOK -> "It becomes a cost when you pay."
    wallet == null -> "Your income, costs and cash stay as they are."
    loan && wallet == Wallet.CASH -> "Changes your cash, but is not income or a cost."
    loan -> "Not income or a cost."
    action == CreditAction.THEY_PAID -> "Added to your income."
    else -> "Added to your costs."
}
