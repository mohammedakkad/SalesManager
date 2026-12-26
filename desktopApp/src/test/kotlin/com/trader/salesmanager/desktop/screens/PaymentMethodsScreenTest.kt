package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.trader.core.domain.model.PaymentMethod
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.salesmanager.ui.payments.PaymentMethodsScreen
import com.trader.salesmanager.ui.payments.PaymentMethodsViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class PaymentMethodsScreenTest : ScreenTest() {
    private val methods = MutableStateFlow(listOf(PaymentMethod(id = 1, name = "نقد")))
    private val repository = mockk<PaymentMethodRepository> {
        every { getAllPaymentMethods() } returns methods
        coEvery { insertPaymentMethod(any()) } answers { methods.value += firstArg<PaymentMethod>().copy(id = 2); 2L }
        coEvery { deletePaymentMethod(any()) } answers { methods.value -= firstArg<PaymentMethod>() }
    }

    @Test fun addsAndDeletesAMethodFromRightToLeft() {
        val viewModel = PaymentMethodsViewModel(repository)
        open { PaymentMethodsScreen({}, viewModel) }
        assertRightOf(ui.onNodeWithText("نقد"), ui.onNodeWithContentDescription("حذف طريقة الدفع"))

        ui.onNodeWithContentDescription("إضافة طريقة دفع").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("بنك")
        ui.onNodeWithText("إضافة").performClick()
        ui.onNodeWithText("بنك").assertExists()
        picture("payment-methods")

        ui.runOnIdle { viewModel.deleteMethod(methods.value.first()) }
        ui.onNodeWithText("نقد").assertDoesNotExist()
    }
}
