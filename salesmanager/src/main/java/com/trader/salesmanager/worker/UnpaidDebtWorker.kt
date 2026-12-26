package com.trader.salesmanager.worker

import com.trader.core.data.local.db.build
import com.trader.core.data.background.DEBT_REMINDER_HOURS
import com.trader.core.data.background.DebtReminder
import com.trader.core.data.background.debtReminders
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.trader.core.data.local.db.AppDatabase
import com.trader.salesmanager.MainActivity
import com.trader.salesmanager.worker.UnpaidDebtWorker.Companion.HOURS_THRESHOLD
import java.util.concurrent.TimeUnit

/**
 * Periodic worker — runs every 8 hours.
 *
 * Checks for unpaid transactions that are at least [HOURS_THRESHOLD] old.
 * Groups them by customer and shows one notification per customer.
 *
 * Firebase DB structure used:
 *   Reads directly from local Room DB — no network needed.
 *   This way it works offline too.
 */
class UnpaidDebtWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val channelId = "debt_reminder_channel"
    private val db by lazy { AppDatabase.build(applicationContext) }

    override suspend fun doWork(): Result {
        val reminders = debtReminders(db, System.currentTimeMillis())
        if (reminders.isEmpty()) return Result.success()

        ensureChannel()
        reminders.forEachIndexed { index, reminder -> showDebtNotification(DEBT_NOTIF_BASE_ID + index, reminder) }
        return Result.success()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    "تذكير الديون",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "تذكير بالعملاء الذين لم يسددوا"
                }
            )
        }
    }

    private fun showDebtNotification(
        notifId: Int,
        reminder: DebtReminder
    ) {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("navigate_to", "customer_details")
            putExtra("customer_id", reminder.customerId)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(reminder.title)
            .setContentText(reminder.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(applicationContext).notify(notifId, notif)
        } catch (e: SecurityException) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            nm.notify(notifId, notif)
        }
    }

    companion object {
        const val HOURS_THRESHOLD     = DEBT_REMINDER_HOURS
        const val WORK_NAME           = "unpaid_debt_reminder"
        const val DEBT_NOTIF_BASE_ID  = 4000

        /**
         * Schedule the worker to run every [HOURS_THRESHOLD] hours.
         * Call from SalesManagerApp.onCreate() after activation.
         */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UnpaidDebtWorker>(
                repeatInterval         = HOURS_THRESHOLD,
                repeatIntervalTimeUnit = TimeUnit.HOURS
            )
            .setInitialDelay(HOURS_THRESHOLD, TimeUnit.HOURS)  // first run after 8h
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(false)
                    .build()
            )
            .build()

            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,   // don't reset if already scheduled
                    request
                )
        }

        fun cancel(context: Context) =
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}
