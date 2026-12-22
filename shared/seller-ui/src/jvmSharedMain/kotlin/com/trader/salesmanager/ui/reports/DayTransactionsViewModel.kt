package com.trader.salesmanager.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.TransactionRepository
import java.util.Calendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DayTxUiState(
    val all: List<Transaction> = emptyList(),
    val query: String = "",
    val filterPaid: Boolean? = null,   // null=all, true=paid, false=unpaid
    val filterPaymentMethod: String = "",
    val paymentMethods: List<String> = emptyList(),
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val unpaidAmount: Double = 0.0,
    val isLoading: Boolean = true
) {
    val filtered: List<Transaction>
        get() = all.filter { tx ->
            val matchQuery = query.isEmpty() ||
                    tx.customerName.contains(query, ignoreCase = true)
            val matchPaid = filterPaid == null || tx.isPaid == filterPaid
            val matchMethod = filterPaymentMethod.isEmpty() ||
                    tx.paymentMethodName == filterPaymentMethod
            matchQuery && matchPaid && matchMethod
        }
}

class DayTransactionsViewModel(
    private val repo: TransactionRepository,
    private val dateMillis: Long
) : ViewModel() {

    private val startOfDay: Long
    private val endOfDay: Long

    init {
        val cal = Calendar.getInstance().apply { timeInMillis = dateMillis }
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(
            Calendar.SECOND,
            0
        ); cal.set(Calendar.MILLISECOND, 0)
        startOfDay = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59); cal.set(
            Calendar.SECOND,
            59
        ); cal.set(Calendar.MILLISECOND, 999)
        endOfDay = cal.timeInMillis
    }

    private val _query = MutableStateFlow("")
    private val _paid = MutableStateFlow<Boolean?>(null)
    private val _method = MutableStateFlow("")

    val uiState: StateFlow<DayTxUiState> = combine(
        repo.getTransactionsByDate(startOfDay, endOfDay),
        _query, _paid, _method
    ) { txs, q, paid, method ->
        val methods =
            txs.map { it.paymentMethodName }.filter { it.isNotEmpty() }.distinct().sorted()
        DayTxUiState(
            all = txs,
            query = q,
            filterPaid = paid,
            filterPaymentMethod = method,
            paymentMethods = methods,
            totalAmount = txs.sumOf { it.amount },
            paidAmount = txs.filter { it.isPaid }.sumOf { it.amount },
            unpaidAmount = txs.filter { !it.isPaid }.sumOf { it.amount },
            isLoading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DayTxUiState())

    fun setQuery(q: String) {
        _query.value = q
    }

    fun setFilterPaid(v: Boolean?) {
        _paid.value = v
    }

    fun setMethod(m: String) {
        _method.value = m
    }
}
