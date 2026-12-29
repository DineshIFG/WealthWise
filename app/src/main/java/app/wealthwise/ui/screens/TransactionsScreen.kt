package app.wealthwise.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberDatePickerState
import app.wealthwise.core.AmountParser
import app.wealthwise.core.Business
import app.wealthwise.core.CashRules
import app.wealthwise.core.IncomeType
import app.wealthwise.core.Purpose
import app.wealthwise.core.TxKind
import app.wealthwise.core.Wallet
import app.wealthwise.data.CategoryEntity
import app.wealthwise.data.TransactionEntity
import app.wealthwise.data.key
import androidx.compose.ui.platform.LocalContext
import app.wealthwise.ads.AdUnits
import app.wealthwise.ads.Interstitial
import app.wealthwise.ads.NativeAdCard
import app.wealthwise.ads.findActivity
import app.wealthwise.ads.rememberAds
import app.wealthwise.ads.rememberNativeAd
import app.wealthwise.ui.AppViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun TransactionsScreen(vm: AppViewModel, modifier: Modifier) {
    val month by vm.month.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val atmAsCash by vm.treatAtmAsCash.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var sourceFilter by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<TransactionEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var purposeFilter by remember { mutableStateOf<Purpose?>(null) }
    val business = vm.incomeType.collectAsStateWithLifecycle().value == IncomeType.BUSINESS
    val ads = rememberAds()
    val activity = LocalContext.current.findActivity()
    val nativeAd = rememberNativeAd(AdUnits.spendingNative)

    val inMonth = txs.filter { it.yearMonth == month.key() }
    // "Cash" plus each inbox, shown only when there is more than one source to pick from.
    val sources = inMonth.mapNotNull { sourceKey(it) }.distinct().sorted()
    val shown = inMonth.filter { t ->
        (categoryFilter == null || t.category == categoryFilter) &&
            (purposeFilter == null || t.txPurpose == purposeFilter) &&
            (sourceFilter == null || sourceKey(t) == sourceFilter) &&
            (query.isBlank() || t.merchant.contains(query, true) || t.description.orEmpty().contains(query, true))
    }
    val usedCats = inMonth.map { it.category }.distinct().sorted()
    val spent = shown.filter { it.txKind == TxKind.SPEND && it.amountMinor > 0 && it.currency == cur }.sumOf { it.amountMinor }

    Box(modifier.fillMaxSize()) {
        Column {
            MonthBar(month, vm::previousMonth, vm::nextMonth)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text("Search merchant") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = categoryFilter == null, onClick = { categoryFilter = null }, label = { Text("All") })
                usedCats.forEach { c ->
                    FilterChip(selected = categoryFilter == c, onClick = { categoryFilter = if (categoryFilter == c) null else c }, label = { Text(c) })
                }
            }
            if (business || purposeFilter != null) {
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to "Everything", Purpose.BUSINESS to "Business", Purpose.PERSONAL to "Personal").forEach { (p, label) ->
                        FilterChip(selected = purposeFilter == p, onClick = { purposeFilter = p }, label = { Text(label) })
                    }
                }
            }
            if (sources.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = sourceFilter == null, onClick = { sourceFilter = null }, label = { Text("All sources") })
                    sources.forEach { s ->
                        FilterChip(selected = sourceFilter == s, onClick = { sourceFilter = if (sourceFilter == s) null else s }, label = { Text(s) })
                    }
                }
            }
            Text(
                "${shown.size} transactions · ${money(spent, cur)} spent",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            // Bottom padding keeps the last row (and any ad) clear of the + button.
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp)) {
                // One native ad after the 5th transaction (or after the list if it is shorter, min 3 rows).
                val before = shown.take(NATIVE_AD_AFTER)
                items(before, key = { it.id }) { t -> TransactionRow(t, cats) { editing = t } }
                if (nativeAd != null && shown.size >= 3) item(key = "ad_spending_native") { NativeAdCard(nativeAd) }
                items(shown.drop(NATIVE_AD_AFTER), key = { it.id }) { t -> TransactionRow(t, cats) { editing = t } }
            }
        }
        FloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Filled.Add, contentDescription = "Add a payment")
        }
    }

    editing?.let { t ->
        EditTransactionDialog(
            t, cats, business,
            onDismiss = { editing = null },
            onSave = { updated, applyAll -> vm.updateTransaction(updated, applyAll); editing = null },
            onDelete = { vm.deleteTransaction(t); editing = null },
        )
    }
    if (adding) {
        AddPaymentDialog(
            cats, cur, atmAsCash, business, purposeFilter ?: Purpose.PERSONAL, onDismiss = { adding = false },
        ) { date, amount, merchant, category, currency, wallet, note, purpose ->
            vm.addManual(date, amount, merchant, category, currency, wallet, note, purpose); adding = false
            ads.maybeShowInterstitial(activity, Interstitial.PAYMENT_SAVED)
        }
    }
}

/** Filter key: "Cash" for cash activity, the inbox for synced rows, null for other manual / CSV rows. */
private const val NATIVE_AD_AFTER = 5

private fun sourceKey(t: TransactionEntity): String? = when {
    t.txWallet == Wallet.CASH -> "Cash"
    t.source == "GMAIL" -> accountLabel(t.accountEmail)
    else -> null
}

@Composable
private fun EditTransactionDialog(
    t: TransactionEntity,
    cats: List<CategoryEntity>,
    business: Boolean,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var merchant by remember { mutableStateOf(t.merchant) }
    var amount by remember { mutableStateOf(String.format(java.util.Locale.US, "%.2f", t.amountMinor / 100.0)) }
    var category by remember { mutableStateOf(t.category) }
    var applyAll by remember { mutableStateOf(false) }
    var cashIn by remember { mutableStateOf(t.isCashIn) }
    var paidCash by remember { mutableStateOf(t.txWallet == Wallet.CASH) }
    var purpose by remember { mutableStateOf(t.txPurpose) }
    val minor = AmountParser.toMinor(amount)
    // A bank withdrawal can be moved in or out of the cash wallet; anything else can be marked as paid with cash.
    val isWithdrawal = t.txWallet == Wallet.BANK && (t.isCashIn || t.category == CashRules.CASH_WITHDRAWAL)
    val from = when {
        t.accountEmail != null -> t.accountEmail
        t.sourceName != null -> t.sourceName
        else -> t.source.lowercase()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit transaction") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${t.date.format(DAY_FMT)} · from $from · ${t.currency}", style = MaterialTheme.typography.bodySmall)
                t.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(merchant, { merchant = it }, label = { Text("Merchant") }, singleLine = true)
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount (negative = income)") }, singleLine = true,
                    isError = minor == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                CategoryPicker(category, cats, { category = it })
                // Money taken home always comes out of the business.
                if ((business || t.isBusiness) && t.txKind != TxKind.DRAWING) PurposeChips(purpose) { purpose = it }
                if (isWithdrawal) {
                    SwitchRow("Move to cash wallet (not spending)", cashIn) { cashIn = it }
                } else if (!t.isCashIn) {
                    SwitchRow("Paid with cash", paidCash) { paidCash = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(applyAll, { applyAll = it })
                    Text("Always use this category for $merchant")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && merchant.isNotBlank(), onClick = {
                val kind = if (isWithdrawal) (if (cashIn) TxKind.CASH_IN else TxKind.SPEND) else t.txKind
                val wallet = if (isWithdrawal || t.isCashIn) t.txWallet else if (paidCash) Wallet.CASH else Wallet.BANK
                onSave(
                    t.copy(merchant = merchant.trim(), amountMinor = minor!!, category = category, kind = kind.name, wallet = wallet.name, purpose = purpose.name),
                    applyAll,
                )
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun defaultCategory(cats: List<CategoryEntity>, purpose: Purpose): String =
    if (purpose == Purpose.BUSINESS) Business.STOCK else cats.firstOrNull { it.name != CashRules.CASH_WITHDRAWAL }?.name ?: "Other"

/** A payment entered by hand. Cash is the default: card and bank payments usually come from email. */
@Composable
fun AddPaymentDialog(
    cats: List<CategoryEntity>,
    appCurrency: String,
    atmAsCash: Boolean,
    business: Boolean,
    initialPurpose: Purpose,
    onDismiss: () -> Unit,
    onAdd: (LocalDate, Long, String, String, String, Wallet, String?, Purpose) -> Unit,
) {
    var wallet by remember { mutableStateOf(Wallet.CASH) }
    var merchant by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(appCurrency) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var note by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf(if (business) initialPurpose else Purpose.PERSONAL) }
    var category by remember { mutableStateOf(defaultCategory(cats, purpose)) }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (purpose == Purpose.BUSINESS) "Add a business cost" else "Add a payment") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = wallet == Wallet.CASH, onClick = { wallet = Wallet.CASH }, label = { Text("Cash") })
                    FilterChip(selected = wallet == Wallet.BANK, onClick = { wallet = Wallet.BANK }, label = { Text("Card / bank") })
                }
                if (business) PurposeChips(purpose) { p ->
                    if (category == defaultCategory(cats, purpose)) category = defaultCategory(cats, p)
                    purpose = p
                }
                if (wallet == Wallet.CASH && !atmAsCash && purpose == Purpose.PERSONAL) {
                    Text(
                        "ATM withdrawals are counted as spending right now, so this cash payment counts twice. Turn on \"ATM withdrawals go to the cash wallet\" in Settings.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount") }, singleLine = true,
                    isError = amount.isNotEmpty() && minor == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(merchant, { merchant = it }, label = { Text("Paid to / what for") }, singleLine = true)
                CategoryPicker(category, cats, { category = it })
                CurrencyPicker(currency, { currency = it })
                DateButton(date) { date = it }
                OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor != 0L && merchant.isNotBlank(), onClick = {
                onAdd(date, minor!!, merchant, category, currency, wallet, note, purpose)
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Cash that came in without an ATM email: starting cash in hand, cash received. Not income, not spending. */
@Composable
fun AddCashDialog(appCurrency: String, onDismiss: () -> Unit, onAdd: (LocalDate, Long, String, String?) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(appCurrency) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var note by remember { mutableStateOf("") }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add cash to wallet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "For cash you already have, or cash received. ATM withdrawals from your synced emails are added automatically.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                CurrencyPicker(currency, { currency = it })
                DateButton(date) { date = it }
                OutlinedTextField(note, { note = it }, label = { Text("Note, e.g. Cash in hand") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor > 0, onClick = { onAdd(date, minor!!, currency, note) }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateButton(date: LocalDate, label: String = "Date", onChange: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: ${date.format(if (date.year == LocalDate.now().year) DAY_FMT else DAY_YEAR_FMT)}") }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}
