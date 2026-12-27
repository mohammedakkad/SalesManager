package com.trader.core.data.local.entity

import com.trader.core.domain.model.currentTimeMillis
import androidx.room.*
import com.trader.core.domain.model.PaymentType
import com.trader.core.domain.model.SyncStatus
import com.trader.core.domain.model.TransactionReturnStatus
import com.trader.core.domain.model.Transaction

@Entity(
    tableName = "transactions",
    foreignKeys = [ForeignKey(
        entity = CustomerEntity::class,
        parentColumns = ["id"],
        childColumns = ["customerId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index("customerId"),
        Index("date"),
        Index(value = ["isPaid", "customerId"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val amount: Double,
    val isPaid: Boolean,
    val paymentMethodId: Long? = null,
    val note: String = "",
    val date: Long = currentTimeMillis(),
    val paidAt: Long? = null,
    val paymentType: String = PaymentType.DEBT.name,
    val hasItems: Boolean = false,
    val dueDate: Long? = null,
    val reminderEnabled: Boolean = true,
    val syncStatus: String = SyncStatus.SYNCED.name,
    val originalAmount: Double? = null,
    val returnStatus: String? = null
) {
    fun toDomain(customerName: String = "", paymentMethodName: String = "") = Transaction(
        id = id, customerId = customerId, customerName = customerName,
        amount = amount, isPaid = isPaid,
        originalAmount = originalAmount ?: amount,
        returnStatus = runCatching { TransactionReturnStatus.valueOf(returnStatus ?: "NONE") }.getOrDefault(TransactionReturnStatus.NONE),
        paymentMethodId = paymentMethodId, paymentMethodName = paymentMethodName,
        paymentType = runCatching {
            PaymentType.valueOf(paymentType)
        }.getOrDefault(PaymentType.DEBT),
        note = note, date = date, paidAt = paidAt, hasItems = hasItems,
        dueDate = dueDate, reminderEnabled = reminderEnabled,
        syncStatus = runCatching {
            SyncStatus.valueOf(syncStatus)
        }.getOrDefault(SyncStatus.SYNCED)
    )
    companion object {
        fun fromDomain(t: Transaction) = TransactionEntity(
            id = t.id, customerId = t.customerId, amount = t.amount,
            isPaid = t.isPaid, paymentMethodId = t.paymentMethodId,
            note = t.note, date = t.date, paidAt = t.paidAt,
            paymentType = t.paymentType.name, hasItems = t.hasItems,
            dueDate = t.dueDate, reminderEnabled = t.reminderEnabled,
            syncStatus = t.syncStatus.name,
            originalAmount = t.originalAmount, returnStatus = t.returnStatus.name
        )
    }
}
