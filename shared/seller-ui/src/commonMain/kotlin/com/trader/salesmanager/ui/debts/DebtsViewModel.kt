package com.trader.salesmanager.ui.debts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.model.currentTimeMillis
import com.trader.core.domain.model.monthsBefore
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val DAY = 24 * 60 * 60 * 1000L

/** How long ago an unpaid sale was made. The limits are those of the reports. */
enum class DebtAge(val label: String) { WEEK("أقل من أسبوع"), MONTH("أسبوع إلى شهر"), QUARTER("شهر إلى 3 أشهر"), OLDER("أكثر من 3 أشهر") }

/** [debt] is what the customer owes; the rest describes the unpaid [sales] that it consists of. */
data class CustomerDebt(
    val customer: Customer,
    val debt: Double,
    val sales: Int = 0,
    /** Days since the oldest unpaid sale. */
    val oldestDays: Int? = null,
    val byAge: Map<DebtAge, Double> = emptyMap()
)

data class DebtsUiState(val debts: List<CustomerDebt> = emptyList(), val isLoading: Boolean = true) {
    val total: Double get() = debts.sumOf { it.debt }
    val sales: Int get() = debts.sumOf { it.sales }
    val byAge: Map<DebtAge, Double> get() = DebtAge.entries.associateWith { age -> debts.sumOf { it.byAge[age] ?: 0.0 } }
    val oldest: CustomerDebt? get() = debts.maxByOrNull { it.oldestDays ?: -1 }?.takeIf { it.oldestDays != null }
}

enum class DebtOrder(val label: String) { LARGEST("الأكبر"), OLDEST("الأقدم"), NAME("الاسم") }

/** The rows to show: of one [age] if it is given, and whose name or phone number contains [query]. */
fun List<CustomerDebt>.arranged(order: DebtOrder, age: DebtAge?, query: String): List<CustomerDebt> {
    val text = query.trim()
    val chosen = filter { row ->
        (age == null || (row.byAge[age] ?: 0.0) > 0) &&
            (text.isEmpty() || row.customer.name.contains(text, ignoreCase = true) || row.customer.phone.contains(text))
    }
    return when (order) {
        DebtOrder.LARGEST -> chosen.sortedByDescending { it.debt }
        DebtOrder.OLDEST -> chosen.sortedByDescending { it.oldestDays ?: -1 }
        DebtOrder.NAME -> chosen.sortedBy { it.customer.name }
    }
}

class DebtsViewModel(
    private val customerRepo: CustomerRepository,
    private val transactionRepo: TransactionRepository,
    private val now: () -> Long = ::currentTimeMillis
) : ViewModel() {
    private val _uiState = MutableStateFlow(DebtsUiState())
    val uiState: StateFlow<DebtsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(customerRepo.getAllCustomers(), transactionRepo.getAllTransactions(), ::Pair).collect { (customers, sales) ->
                val unpaid = sales.filter { !it.isPaid }.groupBy { it.customerId }
                val time = now()
                val debts = customers.mapNotNull { customer ->
                    val debt = transactionRepo.getUnpaidAmountByCustomer(customer.id)
                    if (debt > 0) describe(customer, debt, unpaid[customer.id].orEmpty(), time) else null
                }.sortedByDescending { it.debt }
                _uiState.value = DebtsUiState(debts = debts, isLoading = false)
            }
        }
    }

    private fun describe(customer: Customer, debt: Double, unpaid: List<Transaction>, time: Long): CustomerDebt {
        val month = monthsBefore(time, 1)
        val quarter = monthsBefore(time, 3)
        return CustomerDebt(
            customer, debt, unpaid.size,
            oldestDays = unpaid.minOfOrNull { it.date }?.let { ((time - it) / DAY).toInt().coerceAtLeast(0) },
            byAge = unpaid.groupBy {
                when {
                    it.date > time - 7 * DAY -> DebtAge.WEEK
                    it.date > month -> DebtAge.MONTH
                    it.date > quarter -> DebtAge.QUARTER
                    else -> DebtAge.OLDER
                }
            }.mapValues { (_, sales) -> sales.sumOf { it.amount } }
        )
    }
}
