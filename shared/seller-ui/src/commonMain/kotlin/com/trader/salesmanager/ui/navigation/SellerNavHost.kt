package com.trader.salesmanager.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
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
import com.trader.salesmanager.ui.activation.StartupState
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.Shortcut
import com.trader.salesmanager.ui.inventory.list.StockFilter
import kotlinx.coroutines.flow.Flow

/**
 * The seller's navigation, shared by Android and desktop: start-up gate, account alerts, bottom bar and every route.
 * [pendingNavigation] is one of [PendingNavigation]; it waits until the account may enter.
 */
@Composable
fun SellerNavHost(
    screens: SellerScreens,
    startupState: StartupState,
    merchantEvents: Flow<MerchantEvent>,
    onCheckStartup: () -> Unit,
    onDeactivate: () -> Unit,
    pendingNavigation: String? = null,
    onNavigationHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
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
                Icon(Icons.Rounded.Warning, null, tint = Color(0xFFF59E0B))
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

    when (startupState) {
        is StartupState.Checking -> {
            SplashCheckScreen()
            return
        }

        is StartupState.Blocked -> {
            BlockedScreen(
                message = startupState.message,
                canRetry = startupState.canRetry,
                onRetry = onCheckStartup
            )
            return
        }

        else -> {
            /* ACTIVE or NeedActivation — continue to NavHost */
        }
    }

    val start = when {
        startupState != StartupState.Proceed && startupState !is StartupState.ProceedFree ->
            Screen.Activation.route
        else -> Screen.Home.route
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
    ShortcutNavigation(navController)
    val showBottomNavigation = isMainBottomNavRoute(currentRoute)

    SystemBackHandler(
        enabled = showBottomNavigation && currentRoute != Screen.Home.route
    ) {
        navController.navigateToMainTab(Screen.Home.route, currentRoute)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomNavigation) {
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
        composable(Screen.Activation.route) {
            screens.Activation(
                onActivated = onCheckStartup,
                onFreeStart = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Activation.route) {
                            inclusive = true
                        }
                    }
                }
            )
        }

        composable(Screen.Home.route) {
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
        composable(Screen.CustomersList.route) {
            screens.Customers(
                onNavigateUp = {
                    navController.navigateToMainTab(Screen.Home.route, currentRoute)
                },
                onCustomerClick = {
                    navController.navigate(Screen.CustomerDetails.createRoute(it))
                },
                onAddCustomer = {
                    navController.navigate(Screen.AddCustomer.route)
                }
            )
        }
        composable(Screen.AddCustomer.route) {
            screens.AddEditCustomer(customerId = null, onNavigateUp = {
                navController.navigateUp()
            })
        }
        composable(
            Screen.EditCustomer.route,
            listOf(navArgument("customerId") {
                type = NavType.LongType
            })
        ) {
            screens.AddEditCustomer(
                customerId = it.longArgument("customerId"),
                onNavigateUp = {
                    navController.navigateUp()
                }
            )
        }
        composable(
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
                    navController.navigate(Screen.EditCustomer.createRoute(id))
                },
                onAddTransaction = {
                    navController.navigate(Screen.AddTransaction.createRoute(id))
                },
                onTransactionClick = {
                    navController.navigate(Screen.TransactionDetails.createRoute(it))
                }
            )
        }
        composable(Screen.TransactionsList.route) {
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
        composable(
            Screen.AddTransaction.route,
            listOf(navArgument("customerId") {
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

            screens.AddEditTransaction(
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
            )
        }
        composable(
            Screen.EditTransaction.route,
            listOf(navArgument("transactionId") {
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
        composable(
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
        composable(Screen.Debts.route) {
            screens.Debts(
                onNavigateUp = {
                    navController.navigateToMainTab(Screen.Home.route, currentRoute)
                },
                onCustomerClick = {
                    navController.navigate(Screen.CustomerDetails.createRoute(it))
                }
            )
        }
        composable(Screen.Reports.route) {
            screens.Reports(
                onNavigateUp = {
                    navController.navigateToMainTab(Screen.Home.route, currentRoute)
                },
                onViewDayTransactions = { dateMillis ->
                    navController.navigate(Screen.DayTransactions.createRoute(dateMillis))
                }
            )
        }
        composable(Screen.PaymentMethods.route) {
            screens.PaymentMethods(onNavigateUp = {
                navController.navigateUp()
            })
        }
        composable(Screen.CashBoxes.route) {
            screens.CashBoxes(onNavigateUp = {
                navController.navigateUp()
            })
        }
        composable(Screen.Settings.route) {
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
        composable(Screen.Backup.route) {
            screens.Backup(onNavigateUp = { navController.navigateUp() })
        }
        composable(Screen.Sessions.route) {
            screens.Sessions(
                onNavigateUp = {
                    navController.navigateUp()
                }
            )
        }
        composable(Screen.Chat.route) {
            screens.Chat(onNavigateUp = {
                navController.navigateUp()
            })
        }
        composable(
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
        composable(Screen.Inventory.route) {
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
        composable(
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
        composable(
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
        composable(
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
        composable(Screen.InventorySession.route) {
            screens.InventorySession(
                onNavigateUp = {
                    navController.navigateUp()
                }
            )
        }
        composable(Screen.StockReports.route) {
            screens.StockReports(onNavigateUp = {
                navController.navigateUp()
            })
        }
        composable(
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

        composable(
            route = Screen.ReturnProcess.route,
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
        composable(Screen.EmployeeManagement.route) {
            screens.EmployeeManagement(
                onNavigateUp = { navController.navigateUp() }
            )
        }
            }
        }
    }
}

private fun NavBackStackEntry.longArgument(name: String): Long = checkNotNull(arguments).read { getLong(name) }

private fun NavBackStackEntry.stringArgument(name: String): String = checkNotNull(arguments).read { getString(name) }

/** Keyboard shortcuts work where the same buttons are visible: a form that is being filled in is never left by one. */
@Composable
private fun ShortcutNavigation(navController: NavHostController) {
    val input = LocalComputerInput.current ?: return
    LaunchedEffect(input, navController) {
        input.shortcuts.collect { shortcut ->
            val route = navController.currentDestination?.route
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
