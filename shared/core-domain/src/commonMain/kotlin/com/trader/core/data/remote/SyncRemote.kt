package com.trader.core.data.remote

import com.trader.core.domain.model.CashBox
import com.trader.core.domain.model.CashBoxMovement
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Employee
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.PaymentMethod
import com.trader.core.domain.model.ReturnInvoice
import com.trader.core.domain.model.ReturnItem
import com.trader.core.domain.model.Transaction as AppTransaction
import kotlinx.coroutines.flow.Flow

/** One full read of a merchant's data, used by the first import. */
data class MerchantData(
    val customers: List<Customer>,
    val transactions: List<AppTransaction>,
    val paymentMethods: List<PaymentMethod>,
    val returns: List<Pair<ReturnInvoice, List<ReturnItem>>> = emptyList(),
    val invoiceItems: List<InvoiceItem> = emptyList(),
    val cashBoxes: List<CashBox> = emptyList(),
    val cashBoxMovements: List<CashBoxMovement> = emptyList()
)

/**
 * Merchant data that syncs live between devices. Every call is scoped to one [merchantCode].
 * A push or delete returns only after the server confirmed it, so it suspends while the device is offline.
 */
interface SyncRemote {
    suspend fun fetchAllData(merchantCode: String): MerchantData
    fun observeCustomers(merchantCode: String): Flow<List<Customer>>
    suspend fun pushCustomer(merchantCode: String, c: Customer)
    suspend fun deleteCustomer(merchantCode: String, id: Long)
    fun observeTransactions(merchantCode: String): Flow<List<AppTransaction>>
    suspend fun pushTransaction(merchantCode: String, t: AppTransaction)
    suspend fun deleteTransaction(merchantCode: String, id: Long)
    fun observePaymentMethods(merchantCode: String): Flow<List<PaymentMethod>>
    suspend fun pushPaymentMethod(merchantCode: String, m: PaymentMethod)
    suspend fun deletePaymentMethod(merchantCode: String, id: Long)
    fun observeInvoiceItems(merchantCode: String): Flow<List<InvoiceItem>>
    suspend fun pushInvoiceItems(merchantCode: String, items: List<InvoiceItem>)
    suspend fun deleteInvoiceItemsForTransaction(merchantCode: String, transactionId: Long)
    fun observeReturnInvoices(merchantCode: String): Flow<List<Pair<ReturnInvoice, List<ReturnItem>>>>
    suspend fun pushReturnInvoice(merchantCode: String, returnInvoice: ReturnInvoice, items: List<ReturnItem>)
    fun observeCashBoxes(merchantCode: String): Flow<List<CashBox>>
    suspend fun fetchCashBox(merchantCode: String, boxId: String): CashBox?
    suspend fun pushCashBox(merchantCode: String, box: CashBox)
    suspend fun deleteCashBox(merchantCode: String, boxId: String)
    fun observeCashBoxMovements(merchantCode: String): Flow<List<CashBoxMovement>>
    suspend fun pushCashBoxMovement(merchantCode: String, movement: CashBoxMovement)
    suspend fun deleteCashBoxMovements(merchantCode: String, cashBoxId: String)
    fun observeEmployees(merchantCode: String): Flow<List<Employee>>
    suspend fun pushEmployee(merchantCode: String, e: Employee)
    suspend fun deleteEmployee(merchantCode: String, employeeId: String)
}
