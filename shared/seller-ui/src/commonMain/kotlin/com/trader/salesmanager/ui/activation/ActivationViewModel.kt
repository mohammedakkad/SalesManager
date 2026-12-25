package com.trader.salesmanager.ui.activation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trader.core.data.remote.ValidationResult
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.MerchantStatus
import com.trader.core.domain.model.StartupStatus
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.ConfirmedAccount
import com.trader.core.domain.repository.MerchantDataGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed class StartupState {
    object Checking : StartupState()
    object Proceed : StartupState()
    object ProceedFree : StartupState()
    object NeedActivation : StartupState()
    data class Blocked(val message: String, val canRetry: Boolean = false) : StartupState()
}

class ActivationViewModel(
    private val repo: ActivationRepository,
    private val dataGate: MerchantDataGate = MerchantDataGate.SingleDatabase,
    private val confirmed: ConfirmedAccount = ConfirmedAccount.Never,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ActivationUiState())
    val uiState: StateFlow<ActivationUiState> = _uiState.asStateFlow()

    private val _startupState = MutableStateFlow<StartupState>(StartupState.Checking)
    val startupState: StateFlow<StartupState> = _startupState.asStateFlow()

    val merchantStatus: StateFlow<MerchantStatus?> = repo.observeMerchantStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        checkStartup()
    }

    /**
     * An account that the server confirmed recently opens at once and is asked about meanwhile; it is only closed by an
     * answer that says so, not by a missing connection. Any other start waits for the answer.
     */
    fun checkStartup() {
        _startupState.value = StartupState.Checking
        viewModelScope.launch {
            val open = confirmed.isConfirmed()
            if (open) _startupState.value = StartupState.Proceed
            val code = repo.getMerchantCode()
            val result = repo.verifyStatusOnStartup()
            when (result) {
                StartupStatus.ACTIVE -> confirmed.confirm(code)
                StartupStatus.OFFLINE -> if (open) return@launch
                else -> confirmed.forget()
            }
            _startupState.value = stateFor(result)
        }
    }

    private fun stateFor(result: StartupStatus): StartupState = when (result) {
        StartupStatus.ACTIVE -> StartupState.Proceed
        StartupStatus.FREE -> StartupState.ProceedFree
        StartupStatus.NOT_ACTIVATED -> StartupState.NeedActivation
        StartupStatus.DISABLED -> StartupState.Blocked("الحساب معطل من قِبل الإدارة", canRetry = false)
        StartupStatus.OFFLINE -> StartupState.NeedActivation
        else -> StartupState.Blocked("انتهى الاشتراك", canRetry = false)
    }

    /**
     * Continues a sign-in that needed a restart to open its merchant's database. Called by the activation
     * screen, so that the instance it observes is the one that reports success.
     */
    fun resumeInterruptedSignIn() {
        val code = dataGate.takePendingCode() ?: return
        if (FreeUse.isFree(code)) startFree() else { updateCode(code); activate() }
    }

    /** Works without an account and without a connection, on a database of its own. */
    fun startFree() {
        viewModelScope.launch {
            if (dataGate.select(FreeUse.MERCHANT)) {
                dataGate.restartToContinue(FreeUse.MERCHANT)
                return@launch
            }
            repo.registerFree()
            _uiState.update { it.copy(isSuccess = true) }
            checkStartup()
        }
    }

    fun updateCode(code: String) = _uiState.update {
        it.copy(code = code, error = null)
    }

    fun activate() {
        val code = _uiState.value.code.trim()
        if (code.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, error = null, showNoInternetSnackbar = false)
            }
            when (repo.validateCodeDetailed(code)) {
                ValidationResult.Active -> {
                    if (dataGate.select(code)) {
                        // Free use ends here. Its data waits in its own database.
                        if (repo.isSelfRegistered()) repo.deactivate()
                        dataGate.restartToContinue(code)
                        return@launch
                    }
                    repo.saveActivationStatus(activated = true, code = code)
                    confirmed.confirm(code)
                    _uiState.update {
                        it.copy(isLoading = false, isSuccess = true)
                    }
                }

                ValidationResult.Disabled -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = "هذا الحساب معطّل. تواصل مع الإدارة."
                        )
                    }
                }

                ValidationResult.Expired -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = "انتهت مدة الاشتراك. تواصل مع الإدارة للتجديد."
                        )
                    }
                }

                ValidationResult.NotFound -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = "كود التفعيل غير صحيح."
                        )
                    }
                }

                ValidationResult.NetworkError -> {
                    _uiState.update {
                        it.copy(isLoading = false, showNoInternetSnackbar = true)
                    }
                }
            }
        }
    }

    fun onSnackbarShown() = _uiState.update {
        it.copy(error = null, showNoInternetSnackbar = false)
    }

    fun deactivate() {
        viewModelScope.launch {
            repo.deactivate()
            confirmed.forget()
            _startupState.value = StartupState.NeedActivation
        }
    }
}
