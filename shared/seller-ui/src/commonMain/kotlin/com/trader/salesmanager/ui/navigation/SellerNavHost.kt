package com.trader.salesmanager.ui.navigation

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModel
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavGraphBuilder
import com.trader.core.domain.repository.WelcomeSettings
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.start.StartGreen
import com.trader.salesmanager.ui.start.WelcomeScreen
import com.trader.salesmanager.ui.theme.appColors
import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
import com.trader.salesmanager.ui.components.LocalShortWindow
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import com.trader.salesmanager.ui.activation.MerchantEvent
import com.trader.salesmanager.ui.activation.FreeStart
import com.trader.salesmanager.ui.activation.StartupState
import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeQuota
import com.trader.salesmanager.ui.free.FreeUseScreen
import com.trader.salesmanager.ui.free.LimitReachedScreen
import com.trader.salesmanager.ui.free.LocalPlan
import com.trader.salesmanager.ui.free.LockedScreen
import com.trader.salesmanager.ui.free.PaidFeature
import com.trader.salesmanager.ui.free.Plan
import com.trader.salesmanager.ui.free.paidFeatureOf
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.Shortcut
import com.trader.salesmanager.ui.inventory.list.StockFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/**
 * The seller's navigation, shared by Android and desktop: start-up gate, account alerts, bottom bar and every route.
 * [pendingNavigation] is one of [PendingNavigation]; it waits until the account may enter. [introPlayedBySystem]: the
 * system's launch screen shows the moving mark already, so it is not repeated here. [freeQuota] counts free use, which
 * [onStartFree] begins ([freeStart] says how that goes); its limits and locked pages are applied here, whichever way leads to a page.
 */
@Composable
fun SellerNavHost(
    screens: SellerScreens,
    startupState: StartupState,
    merchantEvents: Flow<MerchantEvent>,
    onCheckStartup: () -> Unit,
    onDeactivate: () -> Unit,
    pendingNavigation: String? = null,
    onNavigationHandled: () -> Unit = {},
    welcome: WelcomeSettings? = null,
    introPlayedBySystem: Boolean = false,
    freeQuota: FreeQuota? = null,
    onStartFree: () -> Unit = {},
    freeStart: FreeStart = FreeStart.READY
) {
    // The account is often known in the middle of the splash's movement; the movement is short and is let finish once.
    var introPlayed by rememberSaveable { mutableStateOf(introPlayedBySystem || startupState !is StartupState.Checking) }
    val splash = startupState is StartupState.Checking || !introPlayed
    Box(Modifier.fillMaxSize()) {
        SellerContent(
            splash, screens, startupState, merchantEvents, onCheckStartup, onDeactivate, pendingNavigation, onNavigationHandled, welcome,
            freeQuota, onStartFree, freeStart
        )
        AnimatedVisibility(splash, enter = EnterTransition.None, exit = fadeOut(tween(250))) {
            SplashCheckScreen(introPlayed, checking = startupState is StartupState.Checking, onIntroEnd = { introPlayed = true })
        }
    }
}

@Composable
private fun SellerContent(
    splash: Boolean,
    screens: SellerScreens,
    startupState: StartupState,
    merchantEvents: Flow<MerchantEvent>,
    onCheckStartup: () -> Unit,
    onDeactivate: () -> Unit,
    pendingNavigation: String?,
    onNavigationHandled: () -> Unit,
    welcome: WelcomeSettings?,
    freeQuota: FreeQuota?,
    onStartFree: () -> Unit,
    freeStart: FreeStart
) {
    val navController = rememberNavController()
    var customerForm by rememberSaveable { mutableStateOf<Long?>(null) }
    val forms = viewModel { FormViewModels() }
    val closeForm = { customerForm = null; forms.viewModelStore.clear() }
    var liveBlockMessage by remember {
        mutableStateOf<String?>(null)
    }
    var inventoryInitialFilter by remember {
        mutableStateOf<StockFilter?>(null)
    }

    LaunchedEffect(merchantEvents) {
        merchantEvents.collect { event ->
            val msg = when (event) {
                is MerchantEvent.Disabled -> "تم تعطيل حسابك من قِبل الإدارة."
                is MerchantEvent.Deleted -> "تم حذف حسابك. تواصل مع الإدارة."
                is MerchantEvent.Expired -> "انتهت مدة اشتراكك. تواصل مع الإدارة للتجديد."
                is MerchantEvent.ExpiryWarning -> null
            }
            if (msg != null) liveBlockMessage = msg
        }
    }

    liveBlockMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = {},
            icon = {
                Icon(Icons.Rounded.Warning, null, tint = appColors.owed)
            },
            title = {
                Text("تنبيه", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(msg)
            },
            confirmButton = {
                Button(onClick = {
                    liveBlockMessage = null
                    closeForm()
                    onDeactivate()
                    navController.navigate(Screen.Activation.route) {
                        popUpTo(0) {
                            inclusive = true
                        }
                    }
                }) {
                    Text("حسناً")
                }
            }
        )
    }

    if (splash) return
    if (startupState is StartupState.Blocked) {
        BlockedScreen(
            message = startupState.message,
            canRetry = startupState.canRetry,
            onRetry = onCheckStartup
        )
        return
    }
    if (startupState == StartupState.NeedActivation && welcome != null) {
        var shown by remember { mutableStateOf<Boolean?>(null) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(welcome) { shown = welcome.wasShown() }
        when (shown) {
            null -> { Box(Modifier.fillMaxSize().background(StartGreen)); return }
            false -> {
                WelcomeScreen(onDone = { shown = true; scope.launch { welcome.setShown() } })
                return
            }
            else -> Unit
        }
    }

    val start = when {
        startupState != StartupState.Proceed && startupState !is StartupState.ProceedFree ->
            Screen.Activation.route
        else -> Screen.Home.route
    }

    val isFree = startupState is StartupState.ProceedFree
    val usage = remember(isFree, freeQuota) { if (isFree && freeQuota != null) freeQuota.observe() else flowOf(null) }
        .collectAsStateWithLifecycle(null)
    val plan = remember(isFree, usage) {
        if (!isFree) Plan()
        else Plan(
            isFree = true, usage = usage,
            showLocked = { navController.navigate(Screen.Locked.createRoute(it)) { launchSingleTop = true } },
            showFreeUse = { navController.navigate(Screen.FreeUse.route) { launchSingleTop = true } },
            enterCode = { navController.navigate(Screen.Activation.route) { launchSingleTop = true } },
            goBack = { navController.navigateUp() }
        )
    }

    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val isNavigationReady = currentBackStackEntry != null
    LaunchedEffect(pendingNavigation, startupState, isNavigationReady) {
        if (!isNavigationReady) return@LaunchedEffect
        if (startupState == StartupState.Proceed || startupState is StartupState.ProceedFree) {
            when (pendingNavigation) {
                PendingNavigation.SETTINGS -> {
                    navController.navigate(Screen.Settings.route)
                    onNavigationHandled()
                }
                PendingNavigation.LOW_STOCK -> {
                    inventoryInitialFilter = StockFilter.ATTENTION
                    navController.navigateToMainTab(
                        Screen.Inventory.route,
                        navController.currentDestination?.route
                    )
                    onNavigationHandled()
                }
            }
        }
    }

    val currentRoute = currentBackStackEntry?.destination?.route
    ShortcutNavigation(navController) { customerForm != null }
    val showBottomNavigation = isMainBottomNavRoute(currentRoute)

    SystemBackHandler(
        enabled = showBottomNavigation && currentRoute != Screen.Home.route
    ) {
        navController.navigateToMainTab(Screen.Home.route, currentRoute)
    }

    var leaveFor by remember { mutableStateOf<String?>(null) }
    leaveFor?.let { target ->
        AlertDialog(
            onDismissRequest = { leaveFor = null },
            title = { Text("مغادرة الصفحة؟") },
            text = { Text("ما كتبته هنا لم يُحفظ بعد، وسيضيع إذا غادرت.") },
            confirmButton = {
                TextButton(onClick = { leaveFor = null; navController.openSection(target, currentRoute) }) {
                    Text("مغادرة", color = appColors.owed)
                }
            },
            dismissButton = { TextButton(onClick = { leaveFor = null }) { Text("البقاء") } }
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Before the account is open there are no other pages to go to.
        val short = maxHeight < 480.dp && maxWidth >= 520.dp // a phone held sideways
        val wide = (short || maxWidth >= 600.dp) && start == Screen.Home.route && currentRoute != Screen.Activation.route
        val rail = short || maxWidth < 900.dp
        CompositionLocalProvider(LocalWideLayout provides wide, LocalShortWindow provides short, LocalPlan provides plan) {
        // An account that is opened early can still be closed by the server's answer, with its forms.
        customerForm?.takeIf { start == Screen.Home.route }?.let { id ->
            CompositionLocalProvider(LocalViewModelStoreOwner provides forms) {
                screens.CustomerForm(id.takeIf { it != NEW_CUSTOMER }, closeForm)
            }
        }
        Row(Modifier.fillMaxSize()) {
        if (wide) {
            val open = { target: String ->
                val locked = isFree && currentRoute?.let(::paidFeatureOf) != null
                if (holdsUnsavedWork(currentRoute) && !locked) leaveFor = target else navController.openSection(target, currentRoute)
            }
            if (rail) SideRail(currentRoute, open) else SideNavigation(currentRoute, open)
        }
        Scaffold(
            // A camera or the buttons of the system can be at the sides. The start page is painted behind them.
            modifier = Modifier.weight(1f).then(
                if (currentRoute == Screen.Activation.route) Modifier
                else if (wide) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) // the navigation keeps clear of these
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            ),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomNavigation && !wide) {
                    MainBottomNavigationBar(
                        currentRoute = currentRoute,
                        onTabSelected = { route ->
                            navController.navigateToMainTab(route, currentRoute)
                        }
                    )
                }
            }
        ) { contentPadding ->
            NavHost(
                navController = navController,
                startDestination = start,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .consumeWindowInsets(contentPadding),
                enterTransition = {
                    if (
                        isMainBottomNavRoute(initialState.destination.route) &&
                        isMainBottomNavRoute(targetState.destination.route)
                    ) {
                        fadeIn(tween(220))
                    } else {
                        slideInHorizontally(tween(280)) {
                            it / 4
                        } + fadeIn(tween(280))
                    }
                },
                exitTransition = {
                    if (
                        isMainBottomNavRoute(initialState.destination.route) &&
                        isMainBottomNavRoute(targetState.destination.route)
                    ) {
                        fadeOut(tween(220))
                    } else {
                        slideOutHorizontally(tween(280)) {
                            -it / 4
                        } + fadeOut(tween(280))
                    }
                },
                popEnterTransition = {
                    if (
                        isMainBottomNavRoute(initialState.destination.route) &&
                        isMainBottomNavRoute(targetState.destination.route)
                    ) {
                        fadeIn(tween(220))
                    } else {
                        slideInHorizontally(tween(280)) {
                            -it / 4
                        } + fadeIn(tween(280))
                    }
                },
                popExitTransition = {
                    if (
                        isMainBottomNavRoute(initialState.destination.route) &&
                        isMainBottomNavRoute(targetState.destination.route)
                    ) {
                        fadeOut(tween(220))
                    } else {
                        slideOutHorizontally(tween(280)) {
                            it / 4
                        } + fadeOut(tween(280))
                    }
                }
            ) {
        page(Screen.Activation.route, wide = true) {
            screens.Activation(
                onActivated = onCheckStartup,
                onFreeUse = { if (isFree) navController.popBackStack(Screen.Home.route, false) else navController.navigate(Screen.FreeUse.route) }
            )
        }
        page(Screen.FreeUse.route, wide = true) {
            FreeUseScreen(plan.usage, onStartFree.takeUnless { isFree }, plan.enterCode, onNavigateUp = { navController.navigateUp() }, freeStart)
        }
        page(Screen.Locked.route, listOf(navArgument("feature") { type = NavType.StringType })) { back ->
            LockedScreen(PaidFeature.valueOf(back.stringArgument("feature")), canGoBack = true)
        }
        page(Screen.LimitReached.route, listOf(navArgument("period") { type = NavType.StringType })) { back ->
            LimitReachedScreen(FreePeriod.valueOf(back.stringArgument("period")))
        }

        page(Screen.Home.route, wide = true) {
            screens.Home(
                onNavigateToTransactions = {
                    navController.navigate(Screen.TransactionsList.route)
                },
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onNavigateToChat = {
                    navController.navigate(Screen.Chat.route)
                },
                onAddTransaction = {
                    navController.navigate(Screen.AddTransaction.createRoute())
                },
                onTransactionClick = { id ->
                    navController.navigate(Screen.TransactionDetails.createRoute(id))
                },
                onCustomerClick = { id ->
                    navController.navigate(Screen.CustomerDetails.createRoute(id))
                }
            )
        }
        page(Screen.CustomersList.route) {
            screens.Customers(
                onNavigateUp = {
                    navController.navigateToMainTab(Screen.Home.route, currentRoute)
                },
                onCustomerClick = {
                    navController.navigate(Screen.CustomerDetails.createRoute(it))
                },
                onAddCustomer = {
                    customerForm = NEW_CUSTOMER
                }
            )
        }
        page(
            Screen.CustomerDetails.route,
            listOf(navArgument("customerId") {
                type = NavType.LongType
            })
        ) { back ->
            val id = back.longArgument("customerId")
            screens.CustomerDetails(
                customerId = id,
                onNavigateUp = {
                    navController.navigateUp()
                },
                onEditCustomer = {
                    customerForm = id
                },
                onAddTransaction = {
                    navController.navigate(Screen.AddTransaction.createRoute(id))
                },
                onTransactionClick = {
                    navController.navigate(Screen.TransactionDetails.createRoute(it))
                }
            )
        }
        page(Screen.TransactionsList.route) {
            screens.Transactions(
                onNavigateUp = {
                    navController.navigateUp()
                },
                onTransactionClick = {
                    navController.navigate(Screen.TransactionDetails.createRoute(it))
                },
                onAddTransaction = {
                    navController.navigate(Screen.AddTransaction.createRoute())
                }
            )
        }
        page(
            Screen.AddTransaction.route,
            wide = true,
            arguments = listOf(navArgument("customerId") {
                type = NavType.LongType
                defaultValue = -1L
            })
        ) { back ->
            val preselectedId = back.longArgument("customerId").takeIf {
                it != -1L
            }

            val linesJson by back.savedStateHandle
                .getStateFlow<String?>("invoice_lines_json", null)
                .collectAsStateWithLifecycle()

            val full = { period: FreePeriod ->
                navController.navigate(Screen.LimitReached.createRoute(period)) { popUpTo(Screen.AddTransaction.route) { inclusive = true } }
            }
            WithinFreeLimits(freeQuota.takeIf { isFree }, full) { screens.AddEditTransaction(
                transactionId = null,
                preselectedCustomerId = preselectedId,
                invoiceLinesJson = linesJson,
                onInvoiceLinesApplied = { back.savedStateHandle.remove<String>("invoice_lines_json") },
                onNavigateUp = {
                    navController.navigateUp()
                },
                onNavigateToInvoiceItems = { customerName, existingLinesJson ->

                    if (existingLinesJson != null) {
                        navController.currentBackStackEntry
                            ?.savedStateHandle?.set("existing_lines_json", existingLinesJson)
                    } else {
                        navController.currentBackStackEntry
                            ?.savedStateHandle?.remove<String>("existing_lines_json")
                    }
                    navController.navigate(Screen.InvoiceItems.createRoute(customerName))
                }
            ) }
        }
        page(
            Screen.EditTransaction.route,
            wide = true,
            arguments = listOf(navArgument("transactionId") {
                type = NavType.LongType
            })
        ) { back ->
            val linesJson by back.savedStateHandle
                .getStateFlow<String?>("invoice_lines_json", null)
                .collectAsStateWithLifecycle()

            screens.AddEditTransaction(
                transactionId = back.longArgument("transactionId"),
                preselectedCustomerId = null,
                invoiceLinesJson = linesJson,
                onInvoiceLinesApplied = { back.savedStateHandle.remove<String>("invoice_lines_json") },
                onNavigateUp = {
                    navController.navigateUp()
                },
                onNavigateToInvoiceItems = { customerName, existingLinesJson ->
                    if (existingLinesJson != null) {
                        navController.currentBackStackEntry
                            ?.savedStateHandle?.set("existing_lines_json", existingLinesJson)
                    } else {
                        navController.currentBackStackEntry
                            ?.savedStateHandle?.remove<String>("existing_lines_json")
                    }
                    navController.navigate(Screen.InvoiceItems.createRoute(customerName))
                }
            )
        }
        page(
            Screen.TransactionDetails.route,
            listOf(navArgument("transactionId") {
                type = NavType.LongType
            })
        ) { back ->
            val id = back.longArgument("transactionId")
            screens.TransactionDetails(
                transactionId = id,
                onNavigateUp = {
                    navController.navigateUp()
                },
                onEdit = {
                    navController.navigate(Screen.EditTransaction.createRoute(it))
                },
                onNavigateToReturn = { txId ->
                    // هذا هو السطر الذي يفتح شاشة المرتجعات
                    navController.navigate(
                        Screen.ReturnProcess.createRoute(txId)
                    )
                })
        }
        page(Screen.Debts.route) {
            screens.Debts(
                onNavigateUp = {
                    navController.navigateToMainTab(Screen.Home.route, currentRoute)
                },
                onCustomerClick = {
                    navController.navigate(Screen.CustomerDetails.createRoute(it))
                }
            )
        }
        page(Screen.Reports.route, wide = true) {
            screens.Reports(
                onNavigateUp = {
                    navController.navigateToMainTab(Screen.Home.route, currentRoute)
                },
                onViewDayTransactions = { dateMillis ->
                    navController.navigate(Screen.DayTransactions.createRoute(dateMillis))
                }
            )
        }
        page(Screen.PaymentMethods.route) {
            screens.PaymentMethods(onNavigateUp = {
                navController.navigateUp()
            })
        }
        page(Screen.CashBoxes.route) {
            screens.CashBoxes(onNavigateUp = {
                navController.navigateUp()
            })
        }
        page(Screen.Settings.route) {
            screens.Settings(
                onNavigateUp = {
                    navController.navigateUp()
                },
                onNavigateToPaymentMethods = {
                    navController.navigate(Screen.PaymentMethods.route)
                },
                onNavigateToCashBoxes = {
                    navController.navigate(Screen.CashBoxes.route)
                },
                onNavigateToChat = {
                    navController.navigate(Screen.Chat.route)
                },
                onNavigateToBackup = {
                    navController.navigate(Screen.Backup.route)
                }
            )
        }
        page(Screen.Backup.route) {
            screens.Backup(onNavigateUp = { navController.navigateUp() })
        }
        page(Screen.Sessions.route) {
            screens.Sessions(
                onNavigateUp = {
                    navController.navigateUp()
                }
            )
        }
        page(Screen.Chat.route) {
            screens.Chat(onNavigateUp = {
                navController.navigateUp()
            })
        }
        page(
            Screen.DayTransactions.route,
            listOf(navArgument("dateMillis") {
                type = NavType.LongType
            })
        ) { back ->
            val dateMillis = back.longArgument("dateMillis")
            screens.DayTransactions(
                dateMillis = dateMillis,
                onNavigateUp = {
                    navController.navigateUp()
                },
                onTransactionClick = { id ->
                    navController.navigate(Screen.TransactionDetails.createRoute(id))
                }
            )
        }
        // ── v2 — المخزن ──────────────────────────────────────────
        page(Screen.Inventory.route) {
            screens.Inventory(
                onNavigateUp = {
                    navController.navigateToMainTab(Screen.Home.route, currentRoute)
                },
                onProductClick = { id ->
                    navController.navigate(Screen.ProductDetail.createRoute(id))
                },
                onAddProduct = { barcode ->
                    navController.navigate(Screen.AddProduct.createRoute(barcode))
                },
                onInventorySession = {
                    navController.navigate(Screen.InventorySession.route)
                },
                onStockReports = {
                    navController.navigate(Screen.StockReports.route)
                },
                initialFilter = inventoryInitialFilter,
                onInitialFilterApplied = { inventoryInitialFilter = null }
            )
        }
        page(
            Screen.AddProduct.route,
            listOf(navArgument("barcode") {
                type = NavType.StringType; defaultValue = ""
            })
        ) { back ->
            val barcode = back.stringArgument("barcode").ifEmpty { null }
            screens.AddEditProduct(
                productId = null,
                initialBarcode = barcode,
                onNavigateUp = {
                    navController.navigateUp()
                }
            )
        }
        page(
            Screen.EditProduct.route,
            listOf(navArgument("productId") {
                type = NavType.StringType
            })
        ) { back ->
            screens.AddEditProduct(
                productId = back.stringArgument("productId"),
                initialBarcode = null,
                onNavigateUp = {
                    navController.navigateUp()
                }
            )
        }
        page(
            Screen.ProductDetail.route,
            listOf(navArgument("productId") {
                type = NavType.StringType
            })
        ) { back ->
            val productId = back.stringArgument("productId")
            screens.ProductDetail(
                productId = productId,
                onNavigateUp = {
                    navController.navigateUp()
                },
                onEdit = { id ->
                    navController.navigate(Screen.EditProduct.createRoute(id))
                }
            )
        }
        page(Screen.InventorySession.route) {
            screens.InventorySession(
                onNavigateUp = {
                    navController.navigateUp()
                }
            )
        }
        page(Screen.StockReports.route) {
            screens.StockReports(onNavigateUp = {
                navController.navigateUp()
            })
        }
        page(
            Screen.InvoiceItems.route,
            listOf(navArgument("customerName") {
                type = NavType.StringType
            })
        ) { back ->
            // NavType.StringType already decodes the route argument once.
            val customerName = back.stringArgument("customerName")
            val existingLinesJson = navController.previousBackStackEntry
                ?.savedStateHandle?.get<String>("existing_lines_json")
            screens.InvoiceItems(
                customerName = customerName,
                existingLinesJson = existingLinesJson,
                onNavigateUp = {
                    navController.navigateUp()
                },
                onConfirm = { linesJson ->
                    navController.previousBackStackEntry
                        ?.savedStateHandle?.remove<String>("existing_lines_json")
                    navController.previousBackStackEntry
                        ?.savedStateHandle?.set("invoice_lines_json", linesJson)
                    navController.navigateUp()
                }
            )
        }

        page(
            Screen.ReturnProcess.route,
            arguments = listOf(navArgument("transactionId") {
                type = NavType.LongType
            })
        ) { back ->
            val txId = back.longArgument("transactionId")
            screens.ReturnProcess(
                transactionId = txId,
                onNavigateUp = {
                    navController.navigateUp()
                },
                onReturnSuccess = {
                    // ✅ يرجع لشاشة التفاصيل مباشرة
                    navController.popBackStack()
                }
            )
        }

        // ── Phase 4.3 — RBAC / Employees ─────────────────────────
        page(Screen.EmployeeManagement.route) {
            screens.EmployeeManagement(
                onNavigateUp = { navController.navigateUp() }
            )
        }
            }
        }
        }
        }
    }
}

/** A new sale when free use has room for one. Asked once: the sale that takes the last place must not lose its own page. */
@Composable
private fun WithinFreeLimits(quota: FreeQuota?, onFull: (FreePeriod) -> Unit, newSale: @Composable () -> Unit) {
    if (quota == null) return newSale()
    var room by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(quota) {
        if (room) return@LaunchedEffect
        val reached = quota.observe().first().reached
        if (reached == null) room = true else onFull(reached)
    }
    if (room) newSale()
}

/**
 * A route whose page is a readable column in a wide window; a [wide] page lays itself out over the whole width.
 * Free use sees what is missing in the place of a page that needs an account.
 */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    wide: Boolean = false,
    content: @Composable (NavBackStackEntry) -> Unit
) = composable(route, arguments) { entry ->
    val locked = paidFeatureOf(route)
    if (locked != null && LocalPlan.current.isFree) LockedScreen(locked, canGoBack = !isMainBottomNavRoute(route))
    else if (wide) content(entry)
    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 960.dp).fillMaxSize()) { content(entry) }
    }
}

/** From the side navigation: one page above home, so that "back" never walks through a section that was left. */
private fun NavHostController.openSection(target: String, currentRoute: String?) {
    when {
        target == currentRoute || target == Screen.AddTransaction.createRoute() && currentRoute == Screen.AddTransaction.route -> Unit
        isMainBottomNavRoute(target) && isMainBottomNavRoute(currentRoute) -> navigateToMainTab(target, currentRoute)
        else -> navigate(target) {
            if (!isMainBottomNavRoute(currentRoute) || isMainBottomNavRoute(target)) popUpTo(Screen.Home.route)
            launchSingleTop = true
        }
    }
}

private fun NavBackStackEntry.longArgument(name: String): Long = checkNotNull(arguments).read { getLong(name) }

private fun NavBackStackEntry.stringArgument(name: String): String = checkNotNull(arguments).read { getString(name) }

private const val NEW_CUSTOMER = 0L

/** Owns the view models of the form that is shown over a page: each opening starts empty, and a rotation keeps it. */
private class FormViewModels : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    override fun onCleared() = viewModelStore.clear()
}

/** Keyboard shortcuts work where the same buttons are visible: a form that is being filled in is never left by one. */
@Composable
private fun ShortcutNavigation(navController: NavHostController, formIsOpen: () -> Boolean) {
    val input = LocalComputerInput.current ?: return
    val busy by rememberUpdatedState(formIsOpen)
    LaunchedEffect(input, navController) {
        input.shortcuts.collect { shortcut ->
            val route = navController.currentDestination?.route
            if (busy()) return@collect
            if (!isMainBottomNavRoute(route) && !(route == Screen.TransactionsList.route && shortcut == Shortcut.NEW_SALE)) return@collect
            when (shortcut) {
                Shortcut.NEW_SALE -> navController.navigate(Screen.AddTransaction.createRoute())
                Shortcut.SALES -> navController.navigate(Screen.TransactionsList.route)
                Shortcut.SETTINGS -> navController.navigate(Screen.Settings.route)
                Shortcut.HOME -> navController.navigateToMainTab(Screen.Home.route, route)
                Shortcut.CUSTOMERS -> navController.navigateToMainTab(Screen.CustomersList.route, route)
                Shortcut.STOCK -> navController.navigateToMainTab(Screen.Inventory.route, route)
                Shortcut.DEBTS -> navController.navigateToMainTab(Screen.Debts.route, route)
                Shortcut.REPORTS -> navController.navigateToMainTab(Screen.Reports.route, route)
            }
        }
    }
}
