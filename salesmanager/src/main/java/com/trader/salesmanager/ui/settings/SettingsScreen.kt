package com.trader.salesmanager.ui.settings

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.appDataStore
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import com.trader.core.data.repository.STORE_NAME_PREFERENCE
import com.trader.core.data.repository.StoreSettingsImpl
import com.trader.core.domain.repository.LowStockSettingsRepository
import com.trader.salesmanager.update.AppUpdateViewModel
import com.trader.salesmanager.worker.LowStockCheckWorker
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

val STORE_NAME_KEY = STORE_NAME_PREFERENCE
val MERCHANT_CODE_KEY = stringPreferencesKey(MERCHANT_CODE_PREFERENCE)

/** The shared settings with the parts of Android: WorkManager, a toast, and updating through an APK. */
@Composable
fun SettingsScreen(
    onNavigateUp: () -> Unit,
    onNavigateToPaymentMethods: () -> Unit,
    onNavigateToCashBoxes: () -> Unit = {},
    onNavigateToChat: () -> Unit = {},
    onNavigateToBackup: () -> Unit = {},
    updateViewModel: AppUpdateViewModel = koinViewModel(),
    lowStockSettingsRepository: LowStockSettingsRepository = koinInject()
) {
    val context = LocalContext.current
    SettingsContent(
        storeSettings = remember(context) { StoreSettingsImpl(context.appDataStore) },
        lowStockSettingsRepository = lowStockSettingsRepository,
        onNavigateUp = onNavigateUp,
        onNavigateToPaymentMethods = onNavigateToPaymentMethods,
        onNavigateToCashBoxes = onNavigateToCashBoxes,
        onNavigateToChat = onNavigateToChat,
        onNavigateToBackup = onNavigateToBackup,
        onMerchantCodeCopied = { Toast.makeText(context, "تم نسخ الكود", Toast.LENGTH_SHORT).show() },
        scheduleLowStockCheck = { hour ->
            if (hour != null) LowStockCheckWorker.schedule(context.applicationContext, hour, replaceExisting = true)
            else LowStockCheckWorker.cancel(context.applicationContext)
        },
        appUpdateItem = { AppUpdateSettingItem(updateViewModel) }
    )
}
