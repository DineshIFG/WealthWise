package app.wealthwise.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wealthwise.WealthWiseApp
import app.wealthwise.ads.Interstitial
import app.wealthwise.ads.findActivity
import app.wealthwise.ads.rememberAds
import app.wealthwise.ui.screens.BudgetsScreen
import app.wealthwise.ui.screens.HomeScreen
import app.wealthwise.ui.screens.SettingsScreen
import app.wealthwise.ui.screens.SummaryScreen
import app.wealthwise.ui.screens.TransactionsScreen

class MainActivity : ComponentActivity() {
    /** Set when the user taps a budget alert: the Budgets tab opens. */
    private val openBudgets = androidx.compose.runtime.mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_BUDGETS, false)) openBudgets.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent?.getBooleanExtra(EXTRA_OPEN_BUDGETS, false) == true) openBudgets.value = true
        enableEdgeToEdge()
        val container = (application as WealthWiseApp).container
        // Ad consent (UMP). Shows Google's consent form only where the law requires it (EEA, UK, ...).
        container.ads.gatherConsent(this)
        setContent {
            WealthWiseTheme {
                val vm: AppViewModel = viewModel(factory = viewModelFactory { initializer { AppViewModel(container) } })
                val ctx = androidx.compose.ui.platform.LocalContext.current
                // Quiet Gmail sync each time the app comes to the foreground.
                androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
                    vm.autoSync(ctx)
                    onStopOrDispose { }
                }
                WealthWiseRoot(vm, openBudgets)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_BUDGETS = "open_budgets"
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Transactions("Spending", Icons.Filled.ReceiptLong),
    Budgets("Budgets", Icons.Filled.Savings),
    Summary("Summary", Icons.Filled.BarChart),
    Settings("Settings", Icons.Filled.Settings),
}

@Composable
private fun WealthWiseRoot(vm: AppViewModel, openBudgets: androidx.compose.runtime.MutableState<Boolean>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(openBudgets.value) {
        if (openBudgets.value) {
            vm.month.value = java.time.YearMonth.now()
            tab = Tab.Budgets.ordinal
            openBudgets.value = false
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val status by vm.status.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val ads = rememberAds()
    val activity = androidx.compose.ui.platform.LocalContext.current.findActivity()
    LaunchedEffect(tab) { ads.currentScreen = Tab.entries[tab].name }

    LaunchedEffect(status, syncing) {
        val msg = status
        if (msg != null && !syncing) {
            snackbar.showSnackbar(msg)
            vm.clearStatus()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = {
                            // Opening Summary is a natural page change: a capped interstitial may show first.
                            if (t == Tab.Summary && tab != i) ads.maybeShowInterstitial(activity, Interstitial.SUMMARY_OPEN)
                            tab = i
                        },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (Tab.entries[tab]) {
            Tab.Home -> HomeScreen(vm, m, onSeeAll = { tab = Tab.Transactions.ordinal }, onOpenSettings = { tab = Tab.Settings.ordinal })
            Tab.Transactions -> TransactionsScreen(vm, m)
            Tab.Budgets -> BudgetsScreen(vm, m)
            Tab.Summary -> SummaryScreen(vm, m)
            Tab.Settings -> SettingsScreen(vm, m)
        }
    }
}
