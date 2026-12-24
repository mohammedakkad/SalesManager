package com.trader.salesmanager.ui.settings.backup

import com.trader.core.util.format.AppNumberFormat
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.backup_never
import com.trader.salesmanager.sharedui.resources.backup_time_days
import com.trader.salesmanager.sharedui.resources.backup_time_hours
import com.trader.salesmanager.sharedui.resources.backup_time_minutes
import com.trader.salesmanager.sharedui.resources.backup_time_now
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

@Composable
fun formatLastBackupRelative(timestamp: Long?): String {
    if (timestamp == null) return stringResource(Res.string.backup_never)
    val diff = System.currentTimeMillis() - timestamp
    return when {
        diff < TimeUnit.MINUTES.toMillis(1) -> stringResource(Res.string.backup_time_now)
        diff < TimeUnit.HOURS.toMillis(1) -> {
            val minutes = TimeUnit.MILLISECONDS.toMinutes(diff).toInt()
            stringResource(Res.string.backup_time_minutes, AppNumberFormat.number(minutes, "%d"))
        }
        diff < TimeUnit.DAYS.toMillis(1) -> {
            val hours = TimeUnit.MILLISECONDS.toHours(diff).toInt()
            stringResource(Res.string.backup_time_hours, AppNumberFormat.number(hours, "%d"))
        }
        diff < TimeUnit.DAYS.toMillis(7) -> {
            val days = TimeUnit.MILLISECONDS.toDays(diff).toInt()
            stringResource(Res.string.backup_time_days, AppNumberFormat.number(days, "%d"))
        }
        else -> AppNumberFormat.formatDate("dd/MM/yyyy", Date(timestamp))
    }
}
