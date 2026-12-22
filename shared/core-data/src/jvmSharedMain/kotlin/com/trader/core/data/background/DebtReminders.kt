package com.trader.core.data.background

import com.trader.core.data.local.db.AppDatabase
import com.trader.core.util.format.AppNumberFormat

/** A transaction must be unpaid for this long to be reminded of, and reminders are this far apart. */
const val DEBT_REMINDER_HOURS = 8L

/** One notification per customer with overdue unpaid transactions. */
data class DebtReminder(val customerId: Long, val title: String, val body: String)

suspend fun debtReminders(database: AppDatabase, now: Long): List<DebtReminder> =
    database.transactionDao().getUnpaidOlderThan(now - DEBT_REMINDER_HOURS * 3_600_000L)
        .groupBy { it.customerId }
        .map { (customerId, transactions) ->
            val name = database.customerDao().getCustomerById(customerId)?.name ?: "زبون"
            val total = AppNumberFormat.number(transactions.sumOf { it.amount }, "%,.0f")
            val body = if (transactions.size == 1) "لم يسدد فاتورة بقيمة ₪$total حتى الآن"
            else "لديه ${transactions.size} فواتير غير مسددة بإجمالي ₪$total"
            DebtReminder(customerId, "💰 تذكير: $name", body)
        }
