package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.repository.LAST_BACKUP_AT_PREFERENCE
import com.trader.core.data.repository.LowStockSettingsRepositoryImpl
import com.trader.core.data.repository.StoreSettingsImpl
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.settings.SettingsContent
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The settings with the real storage of the desktop. */
class SettingsScreenTest : ScreenTest() {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "test.preferences_pb") } }
    private val settings by lazy { StoreSettingsImpl(store) }
    private val schedule = mutableListOf<Int?>()
    private var opened = ""
    private var copied = 0

    @After fun closeStore() = scope.cancel()

    private fun openSettings() = open {
        SettingsContent(
            storeSettings = settings,
            lowStockSettingsRepository = LowStockSettingsRepositoryImpl(store),
            onNavigateUp = { opened = "up" },
            onNavigateToPaymentMethods = { opened = "payments" },
            onNavigateToCashBoxes = { opened = "boxes" },
            onNavigateToChat = { opened = "chat" },
            onNavigateToBackup = { opened = "backup" },
            onMerchantCodeCopied = { copied++ },
            scheduleLowStockCheck = { schedule += it },
            appUpdateItem = {},
        )
    }

    @Test fun opensFromRightToLeftAndLeadsToEveryPage() {
        openSettings()
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithText("الإعدادات"))
        ui.onNodeWithContentDescription("نسخ كود التاجر").assertIsNotEnabled()
        for ((title, page) in listOf("طرق الدفع" to "payments", "الصناديق" to "boxes", "النسخ الاحتياطي" to "backup", "الدعم الفني" to "chat")) {
            ui.onNodeWithText(title).performScrollTo().performClick()
            assertEquals(page, opened)
        }
        ui.onNodeWithText("آخر نسخة: لم تُنشأ بعد").assertExists()
        picture("settings")
    }

    @Test fun keepsTheStoreNameTheDigitsAndTheAlertHour() {
        openSettings()
        ui.onNodeWithText("اسم المحل").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("  متجر سطح المكتب ")
        ui.onNodeWithText("حفظ").performClick()
        ui.waitUntil(5_000) { runBlocking { settings.storeName.first() } == "متجر سطح المكتب" }

        ui.onNodeWithText("مساءً").performScrollTo().performClick()
        ui.waitUntil(5_000) { schedule == listOf<Int?>(18) }
        ui.onNode(isToggleable() and isOn()).performScrollTo().performClick()
        ui.waitUntil(5_000) { schedule == listOf(18, null) }

        ui.onNodeWithText("١٢٣", substring = true).performScrollTo().performClick()
        ui.waitUntil(5_000) { AppNumberFormat.digits == AppNumberFormat.DigitSystem.ARABIC_INDIC }
    }

    @Test fun showsTheMerchantCodeAndTheAgeOfTheBackup() {
        runBlocking {
            store.edit {
                it[stringPreferencesKey("merchant_code")] = "CODE-1"
                it[LAST_BACKUP_AT_PREFERENCE] = System.currentTimeMillis() - 5 * 60_000 - 1_000
            }
        }
        openSettings()
        ui.waitUntil(5_000) { ui.onAllNodes(hasText("CODE-1")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("آخر نسخة: منذ 5 دقيقة").assertExists()
        ui.onNodeWithContentDescription("نسخ كود التاجر").assertIsEnabled().performClick()
        assertEquals(1, copied)
    }
}
