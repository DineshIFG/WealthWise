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
import app.wealthwise.ui.screens.HomeScreen
import app.wealthwise.ui.screens.PlanScreen
import app.wealthwise.ui.screens.PlanSection
import app.wealthwise.ui.screens.RecapScreen
import app.wealthwise.ui.screens.ReportScreen
import app.wealthwise.ui.screens.SettingsScreen
import app.wealthwise.ui.screens.SetupScreen
import app.wealthwise.ui.screens.SummaryScreen
import app.wealthwise.ui.screens.TransactionsScreen

class MainActivity : ComponentActivity() {
    /** Set when the user taps a notification: one of the OPEN_ values. */
    private val openRequest = androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { openRequest.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openRequest.value = intent?.getStringExtra(EXTRA_OPEN)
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
                    vm.refreshToday()
                    vm.autoSync(ctx)
                    onStopOrDispose { }
                }
                val setupDone by vm.setupDone.collectAsStateWithLifecycle()
                if (setupDone) WealthWiseRoot(vm, openRequest) else SetupScreen(vm)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_HOME = "home"
        const val OPEN_BUDGETS = "budgets"
        const val OPEN_BILLS = "bills"
        const val OPEN_RECAP = "recap"
        const val OPEN_CREDIT = "credit"
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Transactions("Spending", Icons.Filled.ReceiptLong),
    Plan("Plan", Icons.Filled.Savings),
    Summary("Summary", Icons.Filled.BarChart),
    Settings("Settings", Icons.Filled.Settings),
}

@Composable
private fun WealthWiseRoot(vm: AppViewModel, openRequest: androidx.compose.runtime.MutableState<String?>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var planSection by rememberSaveable { mutableIntStateOf(0) }
    var showRecap by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showReport by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(openRequest.value) {
        val request = openRequest.value ?: return@LaunchedEffect
        vm.month.value = java.time.YearMonth.now()
        showReport = false
        showRecap = request == MainActivity.OPEN_RECAP
        when (request) {
            MainActivity.OPEN_BUDGETS -> { planSection = PlanSection.Budgets.ordinal; tab = Tab.Plan.ordinal }
            MainActivity.OPEN_BILLS -> { planSection = PlanSection.Bills.ordinal; tab = Tab.Plan.ordinal }
            MainActivity.OPEN_CREDIT -> { planSection = PlanSection.Credit.ordinal; tab = Tab.Plan.ordinal }
            else -> tab = Tab.Home.ordinal
        }
        openRequest.value = null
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

    val recap by vm.recap.collectAsStateWithLifecycle()
    val shownRecap = recap
    if (showRecap && shownRecap != null) {
        RecapScreen(
            vm, shownRecap,
            onClose = { showRecap = false },
            onDone = {
                showRecap = false
                // The recap is finished and closed: a natural break for a capped full-screen ad.
                ads.maybeShowInterstitial(activity, Interstitial.RECAP_DONE)
            },
        )
        return
    }

    if (showReport) {
        ReportScreen(vm) { showReport = false }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        // Never a full-screen ad here: changing tabs is the user going somewhere (Google Play ads policy).
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (Tab.entries[tab]) {
            Tab.Home -> HomeScreen(vm, m, onSeeAll = { tab = Tab.Transactions.ordinal }, onOpenSettings = { tab = Tab.Settings.ordinal },
                onOpenPlan = { section -> planSection = section.ordinal; tab = Tab.Plan.ordinal }, onOpenRecap = { showRecap = true },
                onOpenReport = { showReport = true })
            Tab.Transactions -> TransactionsScreen(vm, m)
            Tab.Plan -> PlanScreen(vm, m, PlanSection.entries[planSection]) { planSection = it.ordinal }
            Tab.Summary -> SummaryScreen(vm, m)
            Tab.Settings -> SettingsScreen(vm, m)
        }
    }
}
