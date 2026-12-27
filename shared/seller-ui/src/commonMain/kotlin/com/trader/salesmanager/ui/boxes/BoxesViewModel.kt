package com.trader.salesmanager.ui.boxes

import com.trader.core.util.format.DigitText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trader.core.domain.model.AdjustmentReason
import com.trader.core.domain.model.CashBox
import com.trader.core.domain.model.CashBoxMovement
import com.trader.core.domain.model.PaymentType
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.boxes_reason_correction
import com.trader.salesmanager.sharedui.resources.boxes_reason_count
import com.trader.salesmanager.sharedui.resources.boxes_reason_other
import com.trader.salesmanager.sharedui.resources.boxes_reason_transfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** The screen turns it into text. */
sealed interface BoxesError {
    data object InvalidAmount : BoxesError
    data class Failed(val message: String) : BoxesError
}

val AdjustmentReason.label: StringResource
    get() = when (this) {
        AdjustmentReason.CORRECTION -> Res.string.boxes_reason_correction
        AdjustmentReason.COUNT -> Res.string.boxes_reason_count
        AdjustmentReason.TRANSFER -> Res.string.boxes_reason_transfer
        AdjustmentReason.OTHER -> Res.string.boxes_reason_other
    }

data class BoxesUiState(
    val boxes: List<CashBox> = emptyList(),
    val movements: List<CashBoxMovement> = emptyList(),
    val paymentTypes: Map<Long, PaymentType> = emptyMap(),
    val expandedBoxId: String? = null,
    val isLoading: Boolean = true,
    val error: BoxesError? = null,
    val isSaving: Boolean = false
) {
    val totalBalance: Double get() = boxes.filter { it.isInitialized }.sumOf { it.currentBalance }
    val initializedCount: Int get() = boxes.count { it.isInitialized }

    fun movementsForBox(boxId: String): List<CashBoxMovement> =
        movements.filter { it.cashBoxId == boxId }
}

class BoxesViewModel(
    private val cashBoxRepo: CashBoxRepository,
    paymentMethodRepo: PaymentMethodRepository,
    /** The text saved in front of the movement's note. */
    private val reasonText: suspend (AdjustmentReason) -> String = { getString(it.label) }
) : ViewModel() {

    private val _uiState = MutableStateFlow(BoxesUiState())
    val uiState: StateFlow<BoxesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                cashBoxRepo.getAllBoxes(),
                paymentMethodRepo.getAllPaymentMethods(),
                cashBoxRepo.getAllMovements()
            ) { boxes, methods, movements ->
                Triple(boxes, methods.associate { it.id to it.type }, movements)
            }.collect { (boxes, types, movements) ->
                _uiState.update {
                    it.copy(
                        boxes = boxes,
                        paymentTypes = types,
                        movements = movements,
                        isLoading = false
                    )
                }
            }
        }
        viewModelScope.launch {
            runCatching { cashBoxRepo.syncPendingBoxes() }
        }
    }

    fun toggleBoxExpanded(boxId: String) {
        _uiState.update { state ->
            state.copy(
                expandedBoxId = if (state.expandedBoxId == boxId) null else boxId
            )
        }
    }

    fun setInitialBalance(boxId: String, amountText: String, onSaved: () -> Unit = {}) {
        if (_uiState.value.isSaving) return
        val amount = amountText.let(DigitText::normalizeDigits).toDoubleOrNull()
        if (amount == null || !amount.isFinite() || amount < 0) {
            _uiState.update {
                it.copy(error = BoxesError.InvalidAmount)
            }
            return
        }
        submit(onSaved) { cashBoxRepo.setInitialBalance(boxId, amount) }
    }

    fun adjustBalance(
        boxId: String,
        amountText: String,
        note: String?,
        reason: AdjustmentReason,
        onSaved: () -> Unit = {}
    ) {
        if (_uiState.value.isSaving) return
        val amount = amountText.let(DigitText::normalizeDigits).toDoubleOrNull()
        if (amount == null || !amount.isFinite() || amount < 0) {
            _uiState.update {
                it.copy(error = BoxesError.InvalidAmount)
            }
            return
        }
        submit(onSaved) {
            val fullNote = buildString {
                append(reasonText(reason))
                if (!note.isNullOrBlank()) {
                    append(": ")
                    append(note.trim())
                }
            }
            cashBoxRepo.adjustBalance(boxId, amount, fullNote, reason)
        }
    }

    private fun submit(onSaved: () -> Unit, action: suspend () -> Unit) {
        // Claim synchronously: another tap must observe the in-progress operation.
        while (true) {
            val current = _uiState.value
            if (current.isSaving) return
            if (_uiState.compareAndSet(current, current.copy(isSaving = true, error = null))) break
        }
        viewModelScope.launch {
            val saved = try {
                action()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = BoxesError.Failed(e.message ?: ""))
                }
                false
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
            // UI observer failures must not be reported as a failed monetary mutation.
            if (saved) onSaved()
        }
    }

    fun clearError() = _uiState.update { it.copy(error = null) }
}
