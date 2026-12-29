package app.wealthwise.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.ads.AdUnits
import app.wealthwise.ads.BannerSlot
import app.wealthwise.ads.rememberBanner
import app.wealthwise.core.AmountParser
import app.wealthwise.core.BusinessReport
import app.wealthwise.core.IncomeType
import app.wealthwise.core.Purpose
import app.wealthwise.core.TxKind
import app.wealthwise.core.Wallet
import app.wealthwise.notify.rememberNotificationAccess
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import app.wealthwise.ui.Positive
import app.wealthwise.ui.ReportPdf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

private val cardModifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)

/** Salary, daily income or a small business. */
@Composable
fun IncomeTypePicker(selected: IncomeType, onSelect: (IncomeType) -> Unit) {
    Column {
        IncomeType.entries.forEach { t ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = t == selected, onClick = { onSelect(t) }).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = t == selected, onClick = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(t.label)
                    Text(t.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun PurposeChips(selected: Purpose, onSelect: (Purpose) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == Purpose.BUSINESS, onClick = { onSelect(Purpose.BUSINESS) }, label = { Text("Business") })
        FilterChip(selected = selected == Purpose.PERSONAL, onClick = { onSelect(Purpose.PERSONAL) }, label = { Text("Personal") })
    }
}

@Composable
fun WalletChips(selected: Wallet, onSelect: (Wallet) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == Wallet.CASH, onClick = { onSelect(Wallet.CASH) }, label = { Text("Cash") })
        FilterChip(selected = selected == Wallet.BANK, onClick = { onSelect(Wallet.BANK) }, label = { Text("Card / bank") })
    }
}

/** Today's income for people paid by the day, and today's profit and cash for a business. Nothing for a salary. */
@Composable
fun EarningsCard(vm: AppViewModel, onAddCost: () -> Unit, onOpenReport: () -> Unit) {
    val type by vm.incomeType.collectAsStateWithLifecycle()
    when (type) {
        IncomeType.MONTHLY -> return
        IncomeType.DAILY -> DailyIncomeCard(vm)
        IncomeType.BUSINESS -> BusinessCard(vm, onAddCost, onOpenReport)
    }
}

@Composable
private fun DailyIncomeCard(vm: AppViewModel) {
    val items by vm.dated.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val average by vm.averageDay.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    val earned = -items.filter { it.date == today && it.item.kind == TxKind.SPEND && it.item.amountMinor < 0 && it.item.currency == cur }
        .sumOf { it.item.amountMinor }
    Card(cardModifier) {
        Column(Modifier.padding(16.dp)) {
            Text("Earned today", style = MaterialTheme.typography.labelLarge)
            Text(money(earned, cur), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = if (earned > 0) Positive else MaterialTheme.colorScheme.onSurface)
            average?.let { Text("Average day: ${money(it.perDayMinor, cur)}", style = MaterialTheme.typography.bodySmall) }
            Button(onClick = { adding = true }, modifier = Modifier.padding(top = 8.dp)) { Text("+ Income") }
        }
    }
    if (adding) AddIncomeDialog(vm) { adding = false }
}

@Composable
private fun BusinessCard(vm: AppViewModel, onAddCost: () -> Unit, onOpenReport: () -> Unit) {
    val items by vm.dated.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val cash by vm.businessCash.collectAsStateWithLifecycle()
    val bills by vm.bills.collectAsStateWithLifecycle()
    val close by vm.lastDayClose.collectAsStateWithLifecycle()
    val streak by vm.streak.collectAsStateWithLifecycle()
    val remind by vm.checkInReminder.collectAsStateWithLifecycle()
    val notifications = rememberNotificationAccess()
    var adding by remember { mutableStateOf(false) }
    var taking by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val r = BusinessReport.build(items, today, today, cur)
    val setAside = bills.filter { it.isBusiness && it.currency == cur }.sumOf { it.plan.perDayMinor }
    val closedToday = close?.takeIf { it.epochDay == today.toEpochDay() }
    val days = streak.current(today)

    Card(cardModifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Business profit today", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                if (days > 0) Text("$days day${if (days == 1) "" else "s"} in a row", style = MaterialTheme.typography.labelLarge, color = Positive)
            }
            Text(
                money(r.profitMinor, cur), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                color = if (r.profitMinor < 0) Danger else if (r.profitMinor > 0) Positive else MaterialTheme.colorScheme.onSurface,
            )
            Text("Income ${money(r.incomeMinor, cur)} · costs ${money(r.costMinor, cur)}", style = MaterialTheme.typography.bodyMedium)
            Text("Business cash: ${money(cash, cur)}", style = MaterialTheme.typography.bodyMedium, color = if (cash < 0) Danger else MaterialTheme.colorScheme.onSurface)
            if (setAside > 0) Text(
                "Put aside ${money(setAside, cur)} a day for the business bills in Plan.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            closedToday?.let { Text("Day closed. ${differenceText(it.differenceMinor, it.currency)}", style = MaterialTheme.typography.bodySmall) }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { adding = true }) { Text("+ Income") }
                OutlinedButton(onClick = onAddCost) { Text("+ Cost") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = { closing = true }) { Text(if (closedToday == null) "Close the day" else "Count again") }
                TextButton(onClick = { taking = true }) { Text("Take home") }
                TextButton(onClick = onOpenReport) { Text("Report") }
            }
            if (closedToday != null && remind && !notifications.allowed) {
                TextButton(onClick = notifications.request) { Text("Remind me in the evening") }
            }
        }
    }
    if (adding) AddIncomeDialog(vm) { adding = false }
    if (taking) TakeHomeDialog(cur, cash, onDismiss = { taking = false }) { amount, wallet -> vm.takeHome(LocalDate.now(), amount, wallet); taking = false }
    if (closing) {
        // Counting again: compare with what should have been there before the earlier correction.
        val expected = cash - (closedToday?.takeIf { it.transactionId != null }?.differenceMinor ?: 0L)
        CloseDayDialog(cur, expected, onDismiss = { closing = false }) { vm.closeDay(it); closing = false }
    }
}

private fun differenceText(minor: Long, currency: String) = when {
    minor == 0L -> "The cash is exactly right."
    minor < 0 -> "${money(-minor, currency)} short."
    else -> "${money(minor, currency)} more than expected."
}

/** Made to be quick: the amount is ready to type and everything else has a sensible default. */
@Composable
fun AddIncomeDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val type by vm.incomeType.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    var amount by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(cur) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var wallet by remember { mutableStateOf(if (type == IncomeType.MONTHLY) Wallet.BANK else Wallet.CASH) }
    var purpose by remember { mutableStateOf(if (type == IncomeType.BUSINESS) Purpose.BUSINESS else Purpose.PERSONAL) }
    val minor = AmountParser.toMinor(amount)
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add income") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount ($currency)") }, singleLine = true,
                    isError = amount.isNotEmpty() && (minor == null || minor <= 0), modifier = Modifier.focusRequester(focus),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                WalletChips(wallet) { wallet = it }
                if (type == IncomeType.BUSINESS) PurposeChips(purpose) { purpose = it }
                OutlinedTextField(from, { from = it }, label = { Text("From (optional)") }, singleLine = true)
                CurrencyPicker(currency, { currency = it })
                DateButton(date) { date = it }
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor > 0, onClick = { vm.addIncome(date, minor!!, from.trim(), currency, wallet, purpose); onDismiss() }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
private fun TakeHomeDialog(currency: String, cash: Long, onDismiss: () -> Unit, onSave: (Long, Wallet) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var wallet by remember { mutableStateOf(Wallet.CASH) }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Take money home") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Amount ($currency)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                WalletChips(wallet) { wallet = it }
                Text(
                    if (wallet == Wallet.CASH) "Moves from the business cash (${money(cash, currency)}) to your own cash wallet. It is not a cost, so your profit stays right."
                    else "It is not a cost, so your profit stays right.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(enabled = minor != null && minor > 0, onClick = { onSave(minor!!, wallet) }) { Text("Take home") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CloseDayDialog(currency: String, expected: Long, onDismiss: () -> Unit, onClose: (Long) -> Unit) {
    var amount by remember { mutableStateOf("") }
    val minor = AmountParser.toMinor(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Close the day") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Count the business cash you have now.")
                OutlinedTextField(
                    amount, { amount = it }, label = { Text("Cash counted ($currency)") }, singleLine = true,
                    isError = amount.isNotEmpty() && (minor == null || minor < 0),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text("There should be ${money(expected, currency)}.", style = MaterialTheme.typography.bodyMedium)
                if (minor != null && minor >= 0) Text(
                    differenceText(minor - expected, currency), fontWeight = FontWeight.SemiBold,
                    color = if (minor < expected) Danger else Positive,
                )
                Text("Tomorrow starts from the amount you counted. A difference does not change your profit.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = minor != null && minor >= 0, onClick = { onClose(minor!!) }) { Text("Close the day") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The business by week or month, with a PDF to share. */
@Composable
fun ReportScreen(vm: AppViewModel, onClose: () -> Unit) {
    val items by vm.dated.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    var monthly by rememberSaveable { mutableStateOf(false) }
    var back by rememberSaveable { mutableIntStateOf(0) } // how many weeks or months ago
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    val report = remember(items, today, cur, monthly, back) {
        if (monthly) BusinessReport.month(items, YearMonth.from(today).minusMonths(back.toLong()), cur)
        else BusinessReport.week(items, today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(back.toLong()), cur)
    }
    val title = if (monthly) YearMonth.from(report.start).format(MONTH_FMT) else "${report.start.format(DAY_YEAR_FMT)} to ${report.end.format(DAY_YEAR_FMT)}"
    val banner = if (!report.isEmpty) rememberBanner(AdUnits.summaryBanner) else null

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Business report", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onClose) { Text("Close") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !monthly, onClick = { monthly = false; back = 0 }, label = { Text("Week") })
                FilterChip(selected = monthly, onClick = { monthly = true; back = 0 }, label = { Text("Month") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { back++ }) { Icon(Icons.Filled.ChevronLeft, contentDescription = "Earlier") }
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton(onClick = { back-- }, enabled = back > 0) { Icon(Icons.Filled.ChevronRight, contentDescription = "Later") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (report.isEmpty) {
                    Text("Nothing recorded for the business in this time.")
                } else {
                    Text("Profit", style = MaterialTheme.typography.labelLarge)
                    Text(
                        money(report.profitMinor, cur), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                        color = if (report.profitMinor < 0) Danger else Positive,
                    )
                    report.previousProfitMinor?.let { Text("${if (monthly) "Month" else "Week"} before: ${money(it, cur)}", style = MaterialTheme.typography.bodySmall) }
                    ReportLine("Income", money(report.incomeMinor, cur))
                    ReportLine("Costs", money(report.costMinor, cur))
                    ReportLine("Taken home", money(report.drawnMinor, cur))
                    report.bestDay?.let { (day, minor) -> ReportLine("Best day", "${day.format(DAY_FMT)}, ${money(minor, cur)}") }
                    HorizontalDivider()
                    Text("Profit by day", style = MaterialTheme.typography.titleSmall)
                    ProfitBars(report)
                    if (report.costsByCategory.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Costs", style = MaterialTheme.typography.titleSmall)
                        report.costsByCategory.forEach { (cat, minor) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ColorDot(categoryColor(cat, cats))
                                Text(cat, Modifier.weight(1f).padding(start = 8.dp))
                                Text(money(minor, cur))
                            }
                        }
                    }
                    Text(
                        "Counts money on the day it is received or paid. Sales on credit count when they are paid.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (banner != null) BannerSlot(banner)
                }
            }
            Button(
                enabled = !report.isEmpty,
                onClick = { runCatching { ReportPdf.share(context, report, title, cur) }.onFailure { vm.status.value = "Could not share the report: ${it.message}" } },
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) { Text("Share as PDF") }
        }
    }
}

@Composable
private fun ReportLine(label: String, value: String) {
    Row { Text(label, Modifier.weight(1f)); Text(value, fontWeight = FontWeight.SemiBold) }
}

/** Profits above the line, losses below it. */
@Composable
private fun ProfitBars(r: BusinessReport) {
    val high = r.byDay.maxOf { it.second }.coerceAtLeast(0L)
    val low = r.byDay.minOf { it.second }.coerceAtMost(0L)
    val span = (high - low).coerceAtLeast(1L).toFloat()
    val line = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val zero = size.height * high / span
        val slot = size.width / r.byDay.size
        val barW = slot * 0.6f
        r.byDay.forEachIndexed { i, (_, v) ->
            val h = size.height * abs(v) / span
            if (v != 0L) drawRoundRect(
                color = if (v < 0) Danger else Positive,
                topLeft = Offset(i * slot + (slot - barW) / 2, if (v > 0) zero - h else zero),
                size = Size(barW, h), cornerRadius = CornerRadius(4f, 4f),
            )
        }
        drawLine(line, Offset(0f, zero), Offset(size.width, zero), strokeWidth = 2f)
    }
    Row {
        Text(r.start.format(DAY_FMT), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
        Text(r.end.format(DAY_FMT), style = MaterialTheme.typography.labelSmall)
    }
}
