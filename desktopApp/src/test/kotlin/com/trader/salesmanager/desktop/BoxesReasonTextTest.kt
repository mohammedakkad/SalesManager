package com.trader.salesmanager.desktop

import com.trader.core.domain.model.AdjustmentReason
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.salesmanager.ui.boxes.BoxesViewModel
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The saved note starts with the shared Arabic text, read from the packaged resources on desktop too. */
@OptIn(ExperimentalCoroutinesApi::class)
class BoxesReasonTextTest {
    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun theNoteStartsWithTheReason() = runBlocking {
        val cash = mockk<CashBoxRepository>(relaxed = true)
        val methods = mockk<PaymentMethodRepository>()
        every { cash.getAllBoxes() } returns flowOf(emptyList())
        every { cash.getAllMovements() } returns flowOf(emptyList())
        every { methods.getAllPaymentMethods() } returns flowOf(emptyList())
        val vm = BoxesViewModel(cash, methods)
        val expected = mapOf(
            AdjustmentReason.CORRECTION to "تصحيح", AdjustmentReason.COUNT to "جرد",
            AdjustmentReason.TRANSFER to "تحويل", AdjustmentReason.OTHER to "أخرى",
        )
        for ((reason, text) in expected) {
            vm.adjustBalance("1", "5", " x ", reason)
            coVerify(timeout = 5_000) { cash.adjustBalance("1", 5.0, "$text: x", reason) }
            withTimeout(5_000) { vm.uiState.first { !it.isSaving } }
        }
    }
}
