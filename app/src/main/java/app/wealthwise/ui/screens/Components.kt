package app.wealthwise.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wealthwise.core.Currencies
import app.wealthwise.core.Money
import app.wealthwise.core.TxKind
import app.wealthwise.data.CategoryEntity
import app.wealthwise.data.TransactionEntity
import app.wealthwise.ui.Positive
import java.time.YearMonth
import java.time.format.DateTimeFormatter

val MONTH_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM")
val DAY_YEAR_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

fun money(minor: Long, currency: String) = Money.format(minor, currency)

/** Short label for a synced inbox: "me@gmail.com" stays as is. */
fun accountLabel(email: String?): String = email ?: "Gmail"

fun categoryColor(name: String, categories: List<CategoryEntity>): Color =
    categories.firstOrNull { it.name == name }?.let { Color(it.colorArgb) } ?: Color(0xFF64748B)

@Composable
fun MonthBar(month: YearMonth, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onPrev) { Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous month") }
        Text(month.format(MONTH_FMT), style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = onNext, enabled = month < YearMonth.now()) {
            Icon(Icons.Filled.ChevronRight, contentDescription = "Next month")
        }
    }
}

@Composable
fun ColorDot(color: Color, size: Dp = 12.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

/** "Cash", "To cash wallet" or the inbox it was synced from. */
fun walletLabel(t: TransactionEntity): String? = when {
    t.isCashIn -> if (t.isBusiness) "Business cash" else "To cash wallet"
    t.paidWithCash -> "Cash"
    t.accountEmail != null -> t.accountEmail
    else -> null
}

@Composable
fun TransactionRow(t: TransactionEntity, categories: List<CategoryEntity>, onClick: (() -> Unit)? = null) {
    val income = t.amountMinor < 0 && !t.isCashIn
    val neutral = t.txKind != TxKind.SPEND // moved, not earned or spent
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        modifier = if (onClick != null) Modifier.clickableRow(onClick) else Modifier,
        leadingContent = { ColorDot(categoryColor(t.category, categories), 14.dp) },
        headlineContent = { Text(t.merchant, maxLines = 1) },
        supportingContent = {
            Text(listOfNotNull(t.category, t.date.format(DAY_FMT), walletLabel(t), if (t.isBusiness && !t.isCashIn) "Business" else null).joinToString(" · "), maxLines = 1)
        },
        trailingContent = {
            Text(
                (if (income) "+" else "") + money(if (neutral) t.amountMinor else kotlin.math.abs(t.amountMinor), t.currency),
                color = when {
                    neutral -> muted
                    income -> Positive
                    else -> MaterialTheme.colorScheme.onSurface
                },
                fontWeight = FontWeight.SemiBold,
            )
        },
    )
}

/** Opens a searchable list of the world's currencies. */
@Composable
fun CurrencyPicker(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier.fillMaxWidth()) {
        val name = Currencies.info(selected)?.name
        Text(if (name != null) "$selected · $name" else selected, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
    }
    if (open) {
        var query by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Currency") },
            text = {
                Column {
                    OutlinedTextField(query, { query = it }, placeholder = { Text("Search, for example rupee") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    LazyColumn(Modifier.fillMaxWidth().height(320.dp)) {
                        items(Currencies.search(query), key = { it.code }) { c ->
                            Text(
                                "${c.code} · ${c.name}",
                                Modifier.fillMaxWidth().clickableRow { onSelect(c.code); open = false }.padding(vertical = 12.dp),
                                fontWeight = if (c.code == selected) FontWeight.Bold else null,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        )
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit) = this.clickable(onClick = onClick)

@Composable
fun CategoryPicker(selected: String, categories: List<CategoryEntity>, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            ColorDot(categoryColor(selected, categories))
            Text("  $selected", modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            categories.forEach { c ->
                DropdownMenuItem(
                    text = { Text(c.name) },
                    leadingIcon = { ColorDot(Color(c.colorArgb)) },
                    onClick = { onSelect(c.name); open = false },
                )
            }
        }
    }
}

/** Donut chart of category totals. */
@Composable
fun Donut(slices: List<Pair<Color, Long>>, modifier: Modifier = Modifier, thickness: Dp = 22.dp) {
    val total = slices.sumOf { it.second }.toFloat()
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        val stroke = thickness.toPx()
        val d = size.minDimension - stroke
        val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
        val arc = Size(d, d)
        if (total <= 0f) {
            drawArc(track, 0f, 360f, false, topLeft, arc, style = Stroke(stroke))
            return@Canvas
        }
        var start = -90f
        slices.forEach { (color, v) ->
            val sweep = 360f * v / total
            drawArc(color, start, (sweep - 1.5f).coerceAtLeast(0.5f), false, topLeft, arc, style = Stroke(stroke))
            start += sweep
        }
    }
}
