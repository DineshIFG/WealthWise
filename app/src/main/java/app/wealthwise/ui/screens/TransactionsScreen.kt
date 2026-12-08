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
import app.wealthwise.core.AmountParser
import app.wealthwise.core.Categorizer
import app.wealthwise.data.CategoryEntity
import app.wealthwise.data.TransactionEntity
import app.wealthwise.data.key
import app.wealthwise.ui.AppViewModel
import java.time.LocalDate

@Composable
fun TransactionsScreen(vm: AppViewModel, modifier: Modifier) {
    val month by vm.month.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<TransactionEntity?>(null) }
    var adding by remember { mutableStateOf(false) }

    val inMonth = txs.filter { it.yearMonth == month.key() }
    val shown = inMonth.filter { t ->
        (categoryFilter == null || t.category == categoryFilter) &&
            (query.isBlank() || t.merchant.contains(query, true) || t.description.orEmpty().contains(query, true))
    }
    val usedCats = inMonth.map { it.category }.distinct().sorted()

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
            Text(
                "${shown.size} transactions · ${money(shown.filter { it.amountMinor > 0 && Categorizer.countsAsSpending(it.category) }.sumOf { it.amountMinor }, cur)} spent",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { t -> TransactionRow(t, cats) { editing = t } }
            }
        }
        FloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Filled.Add, contentDescription = "Add transaction")
        }
    }

    editing?.let { t ->
        EditTransactionDialog(
            t, cats,
            onDismiss = { editing = null },
            onSave = { updated, applyAll -> vm.updateTransaction(updated, applyAll); editing = null },
            onDelete = { vm.deleteTransaction(t); editing = null },
        )
    }
    if (adding) {
        AddTransactionDialog(cats, onDismiss = { adding = false }) { amount, merchant, category ->
            vm.addManual(LocalDate.now(), amount, merchant, category); adding = false
        }
    }
}

@Composable
private fun EditTransactionDialog(
    t: TransactionEntity,
    cats: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var merchant by remember { mutableStateOf(t.merchant) }
    var amount by remember { mutableStateOf(String.format(java.util.Locale.US, "%.2f", t.amountMinor / 100.0)) }
    var category by remember { mutableStateOf(t.category) }
    var applyAll by remember { mutableStateOf(false) }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${t.date.format(DAY_FMT)} · from ${t.sourceName ?: t.source.lowercase()}", style = MaterialTheme.typography.bodySmall)
                t.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(merchant, { merchant = it }, label = { Text("Merchant") }, singleLine = true)
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount (negative = income)") }, singleLine = true,
                    isError = minor == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                CategoryPicker(category, cats, { category = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(applyAll, { applyAll = it })
                    Text("Always use this category for $merchant")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && merchant.isNotBlank(), onClick = {
                onSave(t.copy(merchant = merchant.trim(), amountMinor = minor!!, category = category), applyAll)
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
private fun AddTransactionDialog(cats: List<CategoryEntity>, onDismiss: () -> Unit, onAdd: (Long, String, String) -> Unit) {
    var merchant by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(cats.firstOrNull()?.name ?: "Other") }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add spending (today)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(merchant, { merchant = it }, label = { Text("Merchant") }, singleLine = true)
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                CategoryPicker(category, cats, { category = it })
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && merchant.isNotBlank(), onClick = { onAdd(minor!!, merchant, category) }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
