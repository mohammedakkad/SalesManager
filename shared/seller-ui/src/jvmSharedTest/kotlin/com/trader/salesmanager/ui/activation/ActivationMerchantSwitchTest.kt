package com.trader.salesmanager.ui.activation

import com.trader.core.data.remote.ValidationResult
import com.trader.core.domain.model.StartupStatus
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.MerchantDataGate
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class ActivationMerchantSwitchTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = mockk<ActivationRepository>(relaxed = true) {
        every { observeMerchantStatus() } returns emptyFlow()
        coEvery { verifyStatusOnStartup() } returns StartupStatus.NOT_ACTIVATED
        coEvery { validateCodeDetailed(any()) } returns ValidationResult.Active
    }
    private val gate = mockk<MerchantDataGate>(relaxUnitFun = true) { every { takePendingCode() } returns null }

    @Before fun main() = Dispatchers.setMain(dispatcher)
    @After fun reset() = Dispatchers.resetMain()

    @Test fun anotherMerchantRestartsBeforeAnythingIsSaved() = runTest(dispatcher) {
        every { gate.select("C") } returns true
        val model = ActivationViewModel(repo, gate)
        model.updateCode("C"); model.activate(); advanceUntilIdle()
        verify(exactly = 1) { gate.restartToContinue("C") }
        coVerify(exactly = 0) { repo.saveActivationStatus(any(), any()) }
    }

    @Test fun theSignInContinuesAfterTheRestart() = runTest(dispatcher) {
        every { gate.takePendingCode() } returns "C"
        every { gate.select("C") } returns false
        val navigation = ActivationViewModel(repo, gate) // other owners of the view model must not take the sign-in
        verify(exactly = 0) { gate.takePendingCode() }
        val screen = ActivationViewModel(repo, gate)
        screen.resumeInterruptedSignIn(); advanceUntilIdle()
        assertTrue(screen.uiState.value.isSuccess)
        assertFalse(navigation.uiState.value.isSuccess)
        coVerify(exactly = 1) { repo.saveActivationStatus(true, "C") }
        verify(exactly = 0) { gate.restartToContinue(any()) }
    }
}
