package com.trader.salesmanager.ui.activation

import com.trader.core.domain.free.FreeDataMove
import com.trader.core.domain.free.FreeMove
import com.trader.core.domain.free.FreeRegistration
import com.trader.core.domain.free.FreeUse
import com.trader.core.data.remote.ValidationResult
import com.trader.core.domain.model.StartupStatus
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.MerchantDataGate
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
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

    @Test fun freeUseStartsAtOnceWhenNoOtherDataIsOpen() = runTest(dispatcher) {
        every { gate.select(FreeUse.MERCHANT) } returns false
        val model = ActivationViewModel(repo, gate); advanceUntilIdle()
        assertEquals(StartupState.NeedActivation, model.startupState.value)
        coEvery { repo.verifyStatusOnStartup() } returns StartupStatus.FREE
        model.startFree(); advanceUntilIdle()
        assertEquals(StartupState.ProceedFree, model.startupState.value)
        coVerify(exactly = 1) { repo.registerFree() }
        coVerify(exactly = 0) { repo.validateCodeDetailed(any()) }
        verify(exactly = 0) { gate.restartToContinue(any()) }
    }

    @Test fun freeUseStartsOnlyOnceTheServerKnowsTheDevice() = runTest(dispatcher) {
        every { gate.select(FreeUse.MERCHANT) } returns false
        val answers = Channel<Boolean>()
        val model = ActivationViewModel(repo, gate, registration = FreeRegistration { answers.receive() }); advanceUntilIdle()
        repeat(2) { model.startFree() }; advanceUntilIdle()
        assertEquals(FreeStart.WORKING, model.uiState.value.freeStart)
        answers.send(false); advanceUntilIdle()
        assertEquals(FreeStart.NEEDS_CONNECTION, model.uiState.value.freeStart)
        assertFalse(model.uiState.value.isSuccess)
        coVerify(exactly = 0) { repo.registerFree() }

        model.startFree(); advanceUntilIdle()
        assertEquals("the second tap asked nothing", FreeStart.WORKING, model.uiState.value.freeStart)
        answers.send(true); advanceUntilIdle()
        assertTrue(model.uiState.value.isSuccess)
        assertEquals(FreeStart.READY, model.uiState.value.freeStart)
        coVerify(exactly = 1) { repo.registerFree() }
    }

    @Test fun freeUseContinuesAfterTheRestartThatClosesAnAccount() = runTest(dispatcher) {
        every { gate.select(FreeUse.MERCHANT) } returns true
        ActivationViewModel(repo, gate).startFree(); advanceUntilIdle()
        verify(exactly = 1) { gate.restartToContinue(FreeUse.MERCHANT) }
        coVerify(exactly = 0) { repo.registerFree() }

        every { gate.select(FreeUse.MERCHANT) } returns false
        every { gate.takePendingCode() } returns FreeUse.MERCHANT
        val screen = ActivationViewModel(repo, gate)
        screen.resumeInterruptedSignIn(); advanceUntilIdle()
        assertTrue(screen.uiState.value.isSuccess)
        assertEquals("the field shows no code that nobody typed", "", screen.uiState.value.code)
        coVerify(exactly = 1) { repo.registerFree() }
        coVerify(exactly = 0) { repo.validateCodeDetailed(any()) }
    }

    @Test fun aCodeEndsFreeUseOnlyWhenTheServerAcceptsIt() = runTest(dispatcher) {
        coEvery { repo.isSelfRegistered() } returns true
        every { gate.select("C") } returns true
        coEvery { repo.validateCodeDetailed("C") } returns ValidationResult.NotFound
        val model = ActivationViewModel(repo, gate)
        model.updateCode("C"); model.activate(); advanceUntilIdle()
        coVerify(exactly = 0) { repo.deactivate() }
        coEvery { repo.validateCodeDetailed("C") } returns ValidationResult.Active
        model.activate(); advanceUntilIdle()
        coVerifyOrder { gate.select("C"); repo.deactivate(); gate.restartToContinue("C") }
    }

    private val freeData = mockk<FreeDataMove>()

    private fun TestScope.enterCode(): ActivationViewModel {
        every { gate.select("C") } returns false
        val model = ActivationViewModel(repo, gate, freeData = freeData)
        model.updateCode("C"); model.activate(); advanceUntilIdle()
        return model
    }

    @Test fun theDataOfFreeUseMovesBeforeTheAccountOpensAndIsShown() = runTest(dispatcher) {
        coEvery { freeData.moveInto("C") } returns FreeMove.Moved(sales = 12, customers = 5, products = 8)
        val model = enterCode()
        coVerifyOrder { freeData.moveInto("C"); repo.saveActivationStatus(true, "C") }
        assertEquals(FreeMove.Moved(12, 5, 8), model.uiState.value.move)
        assertFalse("the numbers are read first", model.uiState.value.isSuccess)
        model.onMoveRead()
        assertTrue(model.uiState.value.isSuccess)
    }

    @Test fun nothingToMoveOpensTheAccountAtOnce() = runTest(dispatcher) {
        coEvery { freeData.moveInto("C") } returns FreeMove.Nothing
        val model = enterCode()
        assertTrue(model.uiState.value.isSuccess)
        assertNull(model.uiState.value.move)
    }

    @Test fun aFailedMoveSignsNothingInAndCanBeRepeated() = runTest(dispatcher) {
        coEvery { freeData.moveInto("C") } throws IllegalStateException("offline")
        val model = enterCode()
        assertNotNull(model.uiState.value.error)
        assertFalse(model.uiState.value.isLoading)
        coVerify(exactly = 0) { repo.saveActivationStatus(any(), any()) }
        // The server took too long: this ends the attempt, not the page.
        coEvery { freeData.moveInto("C") } coAnswers { withTimeout(10) { awaitCancellation() } }
        model.activate(); advanceUntilIdle()
        assertNotNull(model.uiState.value.error)
        coEvery { freeData.moveInto("C") } returns FreeMove.Kept
        model.activate(); advanceUntilIdle()
        assertEquals(FreeMove.Kept, model.uiState.value.move)
        coVerify(exactly = 1) { repo.saveActivationStatus(true, "C") }
    }
}
