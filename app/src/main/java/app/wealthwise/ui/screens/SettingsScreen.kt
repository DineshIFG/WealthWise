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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wealthwise.core.IncomeType
import app.wealthwise.data.EmailAccountEntity
import app.wealthwise.gmail.GmailAuth
import app.wealthwise.notify.rememberNotificationAccess
import app.wealthwise.ads.findActivity
import app.wealthwise.ads.rememberAds
import app.wealthwise.ui.AppViewModel
import app.wealthwise.ui.Danger
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(vm: AppViewModel, modifier: Modifier) {
    val billReminders by vm.billReminders.collectAsStateWithLifecycle()
    val checkInReminder by vm.checkInReminder.collectAsStateWithLifecycle()
    val recapReminder by vm.weeklyRecapReminder.collectAsStateWithLifecycle()
    val income by vm.plannedIncome.collectAsStateWithLifecycle()
    val incomeType by vm.incomeType.collectAsStateWithLifecycle()
    var editingIncome by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur by vm.currency.collectAsStateWithLifecycle()
    val atmAsCash by vm.treatAtmAsCash.collectAsStateWithLifecycle()
    val budgetAlerts by vm.budgetAlerts.collectAsStateWithLifecycle()
    val notifications = rememberNotificationAccess { granted -> if (granted) vm.checkBudgetAlerts() }
    val accounts by vm.emailAccounts.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    var newCategory by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<EmailAccountEntity?>(null) }
    var currencyChange by remember { mutableStateOf<Pair<String, Int>?>(null) } // new code, rows in old currency

    // The inbox waiting for Google's consent screen, and whether it is a new one (connect) or a reconnect.
    var pendingEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingIsNew by rememberSaveable { mutableStateOf(true) }

    fun onToken(email: String, isNew: Boolean, token: String) =
        if (isNew) vm.connectAccount(email, token) else vm.syncAccount(email, token)

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val email = pendingEmail ?: return@rememberLauncherForActivityResult
        pendingEmail = null
        if (res.resultCode == Activity.RESULT_OK) {
            runCatching { GmailAuth.fromConsentResult(context, res.data) }
                .onSuccess { o -> if (o is GmailAuth.Outcome.Token) onToken(email, pendingIsNew, o.accessToken) }
                .onFailure { vm.status.value = "Google sign-in failed: ${it.message}" }
        } else {
            vm.status.value = "Gmail access was not granted for $email"
        }
    }

    fun authorize(email: String, isNew: Boolean) {
        val activity = context as? Activity ?: return
        scope.launch {
            runCatching { GmailAuth.authorize(activity, email) }
                .onSuccess { o ->
                    when (o) {
                        is GmailAuth.Outcome.Token -> onToken(email, isNew, o.accessToken)
                        is GmailAuth.Outcome.NeedsConsent -> {
                            pendingEmail = email
                            pendingIsNew = isNew
                            consentLauncher.launch(IntentSenderRequest.Builder(o.pendingIntent.intentSender).build())
                        }
                    }
                }
                .onFailure { vm.status.value = "Google sign-in failed: ${it.message}" }
        }
    }

    val accountPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val email = GmailAuth.pickedEmail(res.data) ?: return@rememberLauncherForActivityResult
        if (accounts.any { it.email == email }) vm.status.value = "$email is already connected"
        else authorize(email, isNew = true)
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
                Text("Email accounts", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Connect every Gmail inbox your banks send alerts to. WealthWise reads them with read-only access, and emails never leave your phone. " +
                        "New emails sync when you open the app and about every 6 hours.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (accounts.isEmpty()) {
                    Text("No inbox connected yet.", style = MaterialTheme.typography.bodySmall)
                }
                accounts.forEach { a ->
                    HorizontalDivider()
                    AccountRow(
                        a,
                        enabled = !syncing,
                        onReconnect = { authorize(a.email, isNew = false) },
                        onRemove = { removing = a },
                    )
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !syncing, onClick = { accountPicker.launch(GmailAuth.accountPickerIntent()) }) {
                        Text(if (accounts.isEmpty()) "Connect Gmail" else "Add another inbox")
                    }
                    if (accounts.isNotEmpty()) {
                        OutlinedButton(enabled = !syncing, onClick = { vm.syncAll(context) }) { Text("Sync all") }
                    }
                    if (syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                if (syncing && status != null) Text(status!!, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Only Gmail for now. For Outlook, Yahoo or work email, set that mailbox to forward bank alerts to a connected Gmail.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Budget alerts", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notify me near and over my budgets", Modifier.weight(1f))
                    Switch(checked = budgetAlerts, onCheckedChange = { on ->
                        vm.setBudgetAlerts(on)
                        if (on && !notifications.allowed) notifications.request()
                    })
                }
                Text(
                    "A notification when a category reaches 80% of its monthly budget and again when it goes over, once each per month. " +
                        "Checked after each Gmail sync and each payment you add. The lock screen only shows \"Budget alert\".",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (budgetAlerts && !notifications.allowed) {
                    Text("Notifications are off for WealthWise, so alerts can't be shown.", color = Danger, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = notifications.request) { Text("Allow notifications") }
                        TextButton(onClick = notifications.openSettings) { Text("Open settings") }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reminders", style = MaterialTheme.typography.titleMedium)
                fun turned(on: Boolean) { if (on && !notifications.allowed) notifications.request() }
                ReminderSwitch("Bills due tomorrow and credit book", billReminders) { vm.setBillReminders(it); turned(it) }
                ReminderSwitch("Daily check-in", checkInReminder) { vm.setCheckInReminder(it); turned(it) }
                ReminderSwitch("Weekly recap on Sunday", recapReminder) { vm.setWeeklyRecapReminder(it); turned(it) }
                Text(
                    "Sent around 8 PM. The check-in reminder only comes on days you haven't checked in, and stops after a week away.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("How you earn", style = MaterialTheme.typography.titleMedium)
                IncomeTypePicker(incomeType) { vm.setIncomeType(it) }
                if (incomeType == IncomeType.MONTHLY) {
                    Text("Income a month: " + if (income > 0) money(income, cur) else "not set", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { editingIncome = true }) { Text(if (income > 0) "Change" else "Set") }
                }
            }
        }
        if (editingIncome) IncomeDialog(income, cur, onDismiss = { editingIncome = false }) { vm.setPlannedIncome(it); editingIncome = false }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cash wallet", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ATM withdrawals go to the cash wallet", Modifier.weight(1f))
                    Switch(checked = atmAsCash, onCheckedChange = { vm.setTreatAtmAsCash(it) })
                }
                Text(
                    if (atmAsCash) {
                        "A withdrawal moves money from the bank to cash and is not counted as spending. " +
                            "Add your cash payments with + on the Spending tab; they come out of the cash wallet, so nothing is counted twice."
                    } else {
                        "Withdrawals count as spending (category Cash withdrawal). Don't also add the cash payments by hand, or they count twice."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Changing this updates all ATM withdrawals. You can still change a single one when you edit it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Currency", style = MaterialTheme.typography.titleMedium)
                CurrencyPicker(cur, onSelect = { code ->
                    if (code == cur) return@CurrencyPicker
                    scope.launch {
                        val n = vm.countInCurrency(cur)
                        if (n == 0) vm.setCurrency(code, relabelExisting = false) else currencyChange = code to n
                    }
                })
                Text(
                    "Totals, budgets and the cash wallet are shown in this currency. Transactions in other currencies are listed separately, not converted.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Import CSV", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Columns: date, amount, currency, merchant, category, source, message_id, description (optional: kind, wallet, email_account, purpose). Rows already imported are skipped.",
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
                    "Save all your transactions as a CSV file (for example to Google Drive). Import it again on any phone, Android or iPhone, to restore them. Goals, bills, budgets and the credit book are not in this file yet.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { exportPicker.launch("wealthwise-backup-${java.time.LocalDate.now()}.csv") }) {
                    Text("Export all transactions (CSV)")
                }
            }
        }

        AdsCard()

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

    removing?.let { a ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${a.email}?") },
            text = { Text("WealthWise stops reading this inbox. Keep the transactions already synced from it, or delete them too?") },
            confirmButton = {
                Row {
                    TextButton(onClick = { vm.removeAccount(context, a.email, deleteTransactions = true); removing = null }) {
                        Text("Delete them", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { vm.removeAccount(context, a.email, deleteTransactions = false); removing = null }) {
                        Text("Keep them")
                    }
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }

    currencyChange?.let { (code, n) ->
        AlertDialog(
            onDismissRequest = { currencyChange = null },
            title = { Text("Change currency to $code?") },
            text = {
                Text(
                    "You have $n transactions in $cur. Keep them in $cur (they will show under other currencies), " +
                        "or mark them as $code if $cur was set by mistake? Amounts are not converted.",
                )
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { vm.setCurrency(code, relabelExisting = true); currencyChange = null }) { Text("Mark as $code") }
                    TextButton(onClick = { vm.setCurrency(code, relabelExisting = false); currencyChange = null }) { Text("Keep $cur") }
                }
            },
            dismissButton = { TextButton(onClick = { currencyChange = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AccountRow(a: EmailAccountEntity, enabled: Boolean, onReconnect: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Email, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(a.email, style = MaterialTheme.typography.bodyMedium)
            when {
                a.needsSignIn -> Text("Google needs you to sign in again", color = Danger, style = MaterialTheme.typography.bodySmall)
                a.lastSyncMillis == 0L -> Text("Not synced yet", style = MaterialTheme.typography.bodySmall)
                else -> Text(
                    "Last sync ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(a.lastSyncMillis))}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        TextButton(enabled = enabled, onClick = onReconnect) { Text(if (a.needsSignIn) "Reconnect" else "Sync") }
        IconButton(enabled = enabled, onClick = onRemove) { Icon(Icons.Filled.Delete, contentDescription = "Remove ${a.email}") }
    }
}

/** Ads: watch a rewarded video for 24 hours without ads, and change ad consent where the law requires it. */
@Composable
private fun AdsCard() {
    val ads = rememberAds()
    if (!ads.enabled) return
    val activity = LocalContext.current.findActivity()
    val rewardedReady by ads.rewardedReady.collectAsStateWithLifecycle()
    val adFreeUntil by ads.adFreeUntil.collectAsStateWithLifecycle()
    val privacyRequired by ads.privacyOptionsRequired.collectAsStateWithLifecycle()
    val adFree = System.currentTimeMillis() < adFreeUntil
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ads", style = MaterialTheme.typography.titleMedium)
            Text(
                "Ads keep WealthWise free. They never use your emails or transactions: your financial data stays on your phone.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (adFree) {
                Text(
                    "No ads until " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(adFreeUntil)) + ".",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedButton(enabled = rewardedReady && activity != null, onClick = { activity?.let { ads.showRewarded(it) {} } }) {
                Text(if (adFree) "Watch a short video: 24 more hours without ads" else "Watch a short video: no ads for 24 hours")
            }
            if (privacyRequired) {
                TextButton(onClick = { activity?.let { ads.showPrivacyOptions(it) } }) { Text("Ad privacy choices") }
            }
        }
    }
}

@Composable
private fun ReminderSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
