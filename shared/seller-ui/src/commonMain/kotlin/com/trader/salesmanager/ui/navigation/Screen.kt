package com.trader.salesmanager.ui.navigation

import com.trader.core.domain.free.FreePeriod
import com.trader.salesmanager.ui.free.PaidFeature

sealed class Screen(val route: String) {
    object Activation : Screen("activation")
    object FreeUse : Screen("free_use")
    object Locked : Screen("locked/{feature}") {
        fun createRoute(feature: PaidFeature) = "locked/${feature.name}"
    }
    object LimitReached : Screen("limit_reached/{period}") {
        fun createRoute(period: FreePeriod) = "limit_reached/${period.name}"
    }
    object Home : Screen("home")
    object CustomersList : Screen("customers_list")
    object CustomerDetails : Screen("customer_details/{customerId}") {
        fun createRoute(id: Long) = "customer_details/$id"
    }

    object TransactionsList : Screen("transactions_list")
    object AddTransaction : Screen("add_transaction?customerId={customerId}") {
        fun createRoute(customerId: Long? = null) =
            if (customerId != null) "add_transaction?customerId=$customerId" else "add_transaction?customerId=-1"
    }

    object EditTransaction : Screen("edit_transaction/{transactionId}") {
        fun createRoute(id: Long) = "edit_transaction/$id"
    }

    object TransactionDetails : Screen("transaction_details/{transactionId}") {
        fun createRoute(id: Long) = "transaction_details/$id"
    }

    object Reports : Screen("reports")
    object PaymentMethods : Screen("payment_methods")
    object CashBoxes : Screen("cash_boxes")
    object Sessions : Screen("sessions")
    object Debts : Screen("debts")
    object Settings : Screen("settings")
    object Backup : Screen("backup")
    object Chat : Screen("chat")
    object DayTransactions : Screen("day_transactions/{dateMillis}") {
        fun createRoute(dateMillis: Long) = "day_transactions/$dateMillis"
    }

    // ── v2 — المخزن ──────────────────────────────────────────────
    object Inventory : Screen("inventory")
    object AddProduct : Screen("add_product?barcode={barcode}") {
        fun createRoute(barcode: String? = null) =
            if (barcode != null) "add_product?barcode=${encodeRouteValue(barcode)}" else "add_product?barcode="
    }

    object EditProduct : Screen("edit_product/{productId}") {
        fun createRoute(productId: String) = "edit_product/${encodeRouteValue(productId)}"
    }

    object ProductDetail : Screen("product_detail/{productId}") {
        fun createRoute(productId: String) = "product_detail/${encodeRouteValue(productId)}"
    }

    object InventorySession : Screen("inventory_session")
    object InvoiceItems : Screen("invoice_items/{customerName}") {
        fun createRoute(customerName: String) =
            "invoice_items/${encodeRouteValue(customerName)}"
    }

    object StockReports : Screen("stock_reports")

    // ── مرتجعات ───────────────────────────────────────────────
    object ReturnProcess : Screen("return_process/{transactionId}") {
        fun createRoute(transactionId: Long) = "return_process/$transactionId"
    }

    // ── Phase 4.3 — RBAC / Employees ──────────────────────────
    object EmployeeManagement : Screen("employee_management")
}

/**
 * Percent-encodes [value] for a route, exactly like Android's `Uri.encode`, so that a barcode or a name cannot become
 * another path segment or parameter. Navigation decodes it once.
 */
internal fun encodeRouteValue(value: String): String = buildString {
    for (byte in value.encodeToByteArray()) {
        val code = byte.toInt() and 0xFF
        val char = code.toChar()
        if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "_-!.~'()*") {
            append(char)
        } else {
            append('%').append(HEX[code shr 4]).append(HEX[code and 0xF])
        }
    }
}

private const val HEX = "0123456789ABCDEF"
