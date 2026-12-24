package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.trader.salesmanager.ui.settings.backup.BackupContent
import com.trader.salesmanager.ui.settings.backup.ExportPasswordDialog
import com.trader.salesmanager.ui.settings.backup.ImportConfirmDialog
import kotlin.test.assertEquals
import org.junit.Test

class BackupScreenTest : ScreenTest() {
    @Test fun thePageHandsTheFileToThePlatform() {
        val done = mutableListOf<String>()
        open { BackupContent({}, null, isExporting = false, isImporting = false, onExport = { done += "export" }, onImport = { done += "import" }) }
        assertRightOf(ui.onNodeWithContentDescription("رجوع"), ui.onNodeWithText("النسخ الاحتياطي"))
        picture("backup")
        ui.onNodeWithText("تصدير نسخة احتياطية").performClick()
        ui.onNodeWithText("استيراد نسخة احتياطية").performClick()
        assertEquals(listOf("export", "import"), done)
    }

    @Test fun aBackupNeedsAPassword() {
        val given = mutableListOf<Pair<String, String>>()
        open { ExportPasswordDialog({ password, again -> given += password to again }, {}) }
        ui.onNodeWithText("تصدير ومشاركة").assertIsNotEnabled()
        ui.onNode(hasSetTextAction() and hasText("كلمة المرور")).performTextInput("fixture-pass")
        ui.onNode(hasSetTextAction() and hasText("تأكيد كلمة المرور")).performTextInput("fixture-pass")
        ui.onNodeWithText("تصدير ومشاركة").assertIsEnabled().performClick()
        assertEquals(listOf("fixture-pass" to "fixture-pass"), given)
    }

    @Test fun restoringIsConfirmed() {
        var restored = 0
        open { ImportConfirmDialog({ restored++ }, {}) }
        ui.onNodeWithText("نعم، استبدال البيانات").performClick()
        assertEquals(1, restored)
    }
}
