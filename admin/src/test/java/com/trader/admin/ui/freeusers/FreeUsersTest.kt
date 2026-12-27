package com.trader.admin.ui.freeusers

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.trader.admin.ui.AdminTestActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.trader.core.data.remote.FreeUserService
import com.trader.core.domain.free.FreeUser
import com.trader.salesmanager.sales.dayKey
import io.mockk.every
import io.mockk.mockk
import java.util.Calendar
import java.util.GregorianCalendar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class FreeUsersTest {
    @get:Rule(order = 0) val registerActivity = AdminTestActivity.rule()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()
    private val now = GregorianCalendar(2026, Calendar.DECEMBER, 26, 12, 0)
    private val today = Calendar.getInstance().dayKey()

    private fun show(users: Flow<List<FreeUser>>) {
        val service = mockk<FreeUserService> { every { observeAll() } returns users }
        val model = FreeUsersViewModel(service)
        ui.setContent { FreeUsersScreen({}, model) }
        ui.waitForIdle()
    }

    @Test fun whoReachedALimitComesFirstAndWhoHasACodeLast() {
        val rows = rowsAt(now, listOf(
            FreeUser("a", days = mapOf("2026-12-26" to 2, "2026-11-30" to 9), lastSeenAt = 30),
            FreeUser("b", days = mapOf("2026-12-26" to 10), activatedAt = 50, lastSeenAt = 90),
            FreeUser("c", days = mapOf("2026-12-26" to 10), lastSeenAt = 10),
            FreeUser("d", lastSeenAt = 40),
        ))
        assertEquals(listOf("c", "d", "a", "b"), rows.map { it.user.device })
        assertEquals(11, rows[2].total)
        assertEquals(2, rows[2].usage.month)
    }

    @Test fun aUserIsShownWithTheDeviceAndTheCounts() {
        show(flowOf(listOf(
            FreeUser("a", shop = "مخبز", days = mapOf(today to 2), lastSeenAt = 30, startedAt = 1),
            FreeUser("b", shop = "صيدلية", days = mapOf(today to 10), activatedAt = 50, lastSeenAt = 90),
            FreeUser("c", days = mapOf(today to 10), model = "Pixel 8", platform = "Android 14", appVersion = "1.3.3", lastSeenAt = 10),
        )))
        ui.onNodeWithText("2 يستخدمون التطبيق الآن، و1 أدخلوا كودًا").assertIsDisplayed()
        ui.onNodeWithText("محل بلا اسم").assertIsDisplayed()
        ui.onNodeWithText("Pixel 8، Android 14، 1.3.3").assertIsDisplayed()
        ui.onNodeWithText("بلغ حد اليوم").assertIsDisplayed()
        ui.onNodeWithText("أدخل كودًا").assertIsDisplayed()
    }

    @Test fun aRefusedReadSaysWhatToDo() {
        show(flow { throw SecurityException("Permission denied") })
        ui.onNodeWithText("أضف مسار free_users", substring = true).assertIsDisplayed()
    }

    @Test fun anEmptyRegisterSaysWhenItFills() {
        show(flowOf(emptyList()))
        ui.onNodeWithText("لم يبدأ أحد الاستخدام المجاني بعد", substring = true).assertIsDisplayed()
    }
}
