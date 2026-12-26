package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.trader.salesmanager.ui.navigation.BlockedScreen
import com.trader.salesmanager.ui.navigation.SplashCheckScreen
import com.trader.core.domain.model.Employee
import com.trader.core.domain.model.EmployeeRole
import com.trader.core.domain.model.Session
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.EmployeeRepository
import com.trader.core.domain.repository.MerchantContext
import com.trader.core.domain.repository.SessionRepository
import com.trader.core.data.remote.ValidationResult
import com.trader.salesmanager.ui.activation.ActivationScreen
import com.trader.salesmanager.ui.activation.ActivationViewModel
import com.trader.salesmanager.ui.employees.EmployeeManagementScreen
import com.trader.salesmanager.ui.employees.EmployeeManagementViewModel
import com.trader.salesmanager.ui.settings.sessions.SessionsScreen
import com.trader.salesmanager.ui.settings.sessions.SessionsViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class AccountScreensTest : ScreenTest() {
    @Test fun aWrongCodeIsExplainedAndNothingIsActivated() {
        val account = mockk<ActivationRepository>(relaxed = true) {
            every { observeMerchantStatus() } returns MutableStateFlow(null)
            coEvery { validateCodeDetailed(any()) } returns ValidationResult.NotFound
        }
        val viewModel = ActivationViewModel(account)
        var activated = 0
        open { ActivationScreen({ activated++ }, {}, viewModel) }
        ui.onNode(hasSetTextAction()).performTextInput("0000")
        picture("activation")
        ui.onNodeWithText("تفعيل التطبيق").performClick()
        ui.onNodeWithText("كود التفعيل غير صحيح.").assertExists()
        coVerify(exactly = 0) { account.saveActivationStatus(any(), any()) }
        assertEquals(0, activated)
    }

    @Test fun anEmployeeIsAddedWithTheirPin() {
        val employees = mockk<EmployeeRepository>(relaxed = true) {
            every { observeEmployees() } returns MutableStateFlow(listOf(Employee(id = "1", name = "المدير", pinCode = "1234", role = EmployeeRole.ADMIN)))
            coEvery { getByPin(any()) } returns null
        }
        val viewModel = EmployeeManagementViewModel(employees)
        open { EmployeeManagementScreen({}, viewModel) }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithText("إدارة الموظفين"))
        picture("employees")
        ui.onNodeWithText("إضافة موظف", useUnmergedTree = true).performClick()
        ui.waitForIdle()
        ui.onNode(hasSetTextAction() and hasText("اسم الموظف")).performTextInput("سامر")
        ui.onNode(hasSetTextAction() and hasText("رمز PIN (4 أرقام)")).performTextInput("4321")
        ui.onNodeWithText("حفظ").performClick()
        coVerify(exactly = 1, timeout = 5_000) { employees.addOrUpdate(match { it.name == "سامر" && it.pinCode == "4321" }) }
    }

    @Test fun aSignedInDeviceIsEnded() {
        val device = Session(id = "s-1", deviceId = "d", deviceName = "Samsung Galaxy A54", loginDate = 1767225600000L, lastActive = 1767225600000L)
        val sessions = mockk<SessionRepository>(relaxed = true) { every { observeSessions() } returns MutableStateFlow(listOf(device)) }
        val merchant = mockk<MerchantContext> { coEvery { currentCode() } returns "M-1" }
        val viewModel = SessionsViewModel(sessions, merchant)
        open { SessionsScreen({}, viewModel) }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithText("الأجهزة النشطة"))
        ui.onNodeWithText("Samsung Galaxy A54").assertExists()
        picture("sessions")
        ui.onNode(hasText("إنهاء الجلسة") or hasContentDescription("إنهاء الجلسة")).performClick()
        coVerify(exactly = 1, timeout = 5_000) { sessions.revoke("M-1", "s-1") }
    }
}

class StartScreensTest : ScreenTest() {
    @Test fun aBlockedStoreCanTryAgain() {
        var retries = 0
        open { BlockedScreen("السبب\nالتفاصيل", canRetry = true, onRetry = { retries++ }) }
        picture("blocked")
        ui.onNodeWithText("الوصول محظور").assertExists()
        ui.onNodeWithText("إعادة المحاولة").performClick()
        kotlin.test.assertEquals(1, retries)
    }

    @Test fun theSplashShowsTheAccountCheck() {
        ui.mainClock.autoAdvance = false // its pulse never ends
        ui.setContent { SplashCheckScreen() }
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText("جاري التحقق من الحساب...").assertExists()
    }
}
