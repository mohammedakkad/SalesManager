package com.trader.salesmanager

import com.trader.salesmanager.ui.theme.LocalDarkTheme
import com.trader.salesmanager.ui.start.LocalDarkTop
import androidx.core.view.WindowCompat
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.trader.salesmanager.service.NotificationService
import com.trader.core.ui.WideScreenContainer
import com.trader.salesmanager.ui.locale.AppLocale
import com.trader.salesmanager.ui.locale.wrap
import com.trader.salesmanager.ui.navigation.AppNavigation
import com.trader.salesmanager.ui.navigation.PendingNavigation
import com.trader.salesmanager.ui.theme.SalesManagerTheme
import com.trader.salesmanager.update.AppUpdateViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {

    private val updateViewModel: AppUpdateViewModel by viewModel()

    private var pendingNavigation by mutableStateOf<String?>(null)
    private val darkTop = mutableIntStateOf(0)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or denied */ }

    private lateinit var systemContext: Context

    override fun attachBaseContext(newBase: Context) {
        systemContext = newBase
        // Arabic + RTL regardless of the device language (single switch: AppLocale).
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    // Android prints only for an activity, and the Arabic context does not know that it belongs to one.
    override fun getSystemService(name: String): Any? =
        if (name == PRINT_SERVICE) systemContext.getSystemService(name) else super.getSystemService(name)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) letLaunchMarkFinish(darkTop)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        NotificationService.createChannels(this)
        requestNotificationPermission()
        handleUpdateIntent(intent)

        setContent {
            SalesManagerTheme(context = this@MainActivity) {
                val dark = LocalDarkTheme.current
                // The appearance is chosen in the application, so the system cannot know what lies under its icons.
                LaunchedEffect(dark, darkTop.intValue > 0) {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark && darkTop.intValue == 0
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                CompositionLocalProvider(LocalDarkTop provides darkTop) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        WideScreenContainer {
                            AppNavigation(
                                pendingNavigation = pendingNavigation,
                                onNavigationHandled = { pendingNavigation = null }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateIntent(intent)
        pendingNavigation = intent.getStringExtra(EXTRA_NAVIGATE_TO)
    }

    private fun handleUpdateIntent(intent: Intent?) {
        if (intent == null) return

        pendingNavigation = intent.getStringExtra(EXTRA_NAVIGATE_TO)

        if (intent.getBooleanExtra(EXTRA_INSTALL_UPDATE, false)) {
            updateViewModel.markReadyToInstallFromBackground()
            updateViewModel.installUpdate()
        } else if (pendingNavigation == NAV_SETTINGS) {
            updateViewModel.checkForUpdate()
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_NAVIGATE_TO = "navigate_to"
        const val EXTRA_INSTALL_UPDATE = "install_update"
        const val NAV_SETTINGS = PendingNavigation.SETTINGS
        const val NAV_LOW_STOCK = PendingNavigation.LOW_STOCK
    }
}
