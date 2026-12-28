package app.wealthwise.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.wealthwise.core.AmountParser
import app.wealthwise.core.IncomeType
import app.wealthwise.ui.AppViewModel

/** First start of a new install: the currency (guessed from the country), then an optional income and first goal. */
@Composable
fun SetupScreen(vm: AppViewModel) {
    var currency by rememberSaveable { mutableStateOf(vm.currency.value) }
    var type by rememberSaveable { mutableStateOf(IncomeType.MONTHLY) }
    var income by rememberSaveable { mutableStateOf("") }
    var goalName by rememberSaveable { mutableStateOf("") }
    var goalAmount by rememberSaveable { mutableStateOf("") }
    val incomeMinor = AmountParser.toMinor(income)
    val goalMinor = AmountParser.toMinor(goalAmount)
    val incomeOk = type != IncomeType.MONTHLY || income.isBlank() || (incomeMinor != null && incomeMinor > 0)
    val goalOk = (goalName.isBlank() && goalAmount.isBlank()) || (goalName.isNotBlank() && goalMinor != null && goalMinor > 0)

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Welcome to WealthWise", style = MaterialTheme.typography.headlineMedium)
            Text("Know what you can spend, wherever you live. Everything stays on this phone.", style = MaterialTheme.typography.bodyMedium)

            Text("Your currency", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            CurrencyPicker(currency, { currency = it })

            Text("How do you earn?", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            IncomeTypePicker(type) { type = it }

            if (type == IncomeType.MONTHLY) {
                Text("Monthly income (optional)", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
                Text("Used to show how much is left to spend each day.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    income, { income = it }, label = { Text("Income a month ($currency)") }, singleLine = true, isError = !incomeOk,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
            }

            Text("Something to save for (optional)", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(goalName, { goalName = it }, label = { Text("Goal, for example Emergency fund") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                goalAmount, { goalAmount = it }, label = { Text("How much ($currency)") }, singleLine = true, isError = goalAmount.isNotBlank() && !goalOk,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )

            Button(
                enabled = incomeOk && goalOk,
                onClick = { vm.finishSetup(currency, type, incomeMinor?.takeIf { type == IncomeType.MONTHLY } ?: 0L, goalName, goalMinor ?: 0L) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) { Text("Start") }
            Text("You can change all of this later.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
