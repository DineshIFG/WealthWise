package app.wealthwise.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.gmail.GmailAuth
import app.wealthwise.ui.AppViewModel
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(vm: AppViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val lastSync by vm.lastGmailSync.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val needsSignIn by vm.gmailNeedsSignIn.collectAsStateWithLifecycle()
    var currencyText by remember(cur) { mutableStateOf(cur) }
    var newCategory by remember { mutableStateOf("") }

    fun handle(outcome: GmailAuth.Outcome, launch: (IntentSenderRequest) -> Unit) {
        when (outcome) {
            is GmailAuth.Outcome.Token -> vm.syncGmail(outcome.accessToken)
            is GmailAuth.Outcome.NeedsConsent -> launch(IntentSenderRequest.Builder(outcome.pendingIntent.intentSender).build())
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            runCatching { GmailAuth.fromConsentResult(context, res.data) }
                .onSuccess { o -> if (o is GmailAuth.Outcome.Token) vm.syncGmail(o.accessToken) }
                .onFailure { vm.status.value = "Google sign-in failed: ${it.message}" }
        } else {
            vm.status.value = "Gmail access was not granted"
        }
    }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(context, uri)
    }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            }.getOrElse { vm.status.value = "Could not read file: ${it.message}"; return@rememberLauncherForActivityResult }
            vm.importCsv(text)
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Gmail", style = MaterialTheme.typography.titleMedium)
                Text(
                    "WealthWise reads your bank alerts and receipts with read-only access. Emails never leave your phone.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (lastSync != 0L) {
                    Text(
                        "New emails sync automatically when you open the app and about every 6 hours in the background.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (needsSignIn) {
                    Text(
                        "Google needs you to sign in again. Tap Connect Gmail.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    if (lastSync == 0L) "Not synced yet"
                    else "Last sync: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastSync))}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !syncing, onClick = {
                        val activity = context as? Activity ?: return@Button
                        scope.launch {
                            runCatching { GmailAuth.authorize(activity) }
                                .onSuccess { handle(it) { req -> consentLauncher.launch(req) } }
                                .onFailure { vm.status.value = "Google sign-in failed: ${it.message}" }
                        }
                    }) { Text(if (lastSync == 0L || needsSignIn) "Connect Gmail" else "Sync now") }
                    if (syncing) {
                        CircularProgressIndicator(Modifier.padding(start = 12.dp).size(20.dp), strokeWidth = 2.dp)
                    }
                }
                if (syncing && status != null) Text(status!!, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Import CSV", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Columns: date, amount, currency, merchant, category, source, message_id, description. Rows already imported are skipped.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { csvPicker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) }) {
                    Text("Choose CSV file")
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Save all your transactions as a CSV file (for example to Google Drive). Import it again on any phone, Android or iPhone, to restore them.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { exportPicker.launch("wealthwise-backup-${java.time.LocalDate.now()}.csv") }) {
                    Text("Export all transactions (CSV)")
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Currency", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(currencyText, { currencyText = it.uppercase().take(3) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { vm.setCurrency(currencyText) }, modifier = Modifier.padding(start = 8.dp)) { Text("Save") }
                }
                Text("Used for totals, budgets and manual entries.", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add a category", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newCategory, { newCategory = it }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { vm.addCategory(newCategory); newCategory = "" }, modifier = Modifier.padding(start = 8.dp)) { Text("Add") }
                }
            }
        }
    }
}
