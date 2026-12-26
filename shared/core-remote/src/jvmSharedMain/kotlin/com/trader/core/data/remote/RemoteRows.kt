package com.trader.core.data.remote

import com.trader.core.domain.model.CashBox
import com.trader.core.domain.model.CashBoxMovement
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Employee
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.PaymentMethod
import com.trader.core.domain.model.ReturnInvoice
import com.trader.core.domain.model.ReturnItem
import com.trader.core.domain.model.Transaction

// The shape of each row under merchants/{code} in the Realtime Database.

internal fun Customer.toRemote() = mapOf("id" to id, "name" to name, "phone" to phone, "createdAt" to createdAt)

internal fun PaymentMethod.toRemote() = mapOf("id" to id, "name" to name, "type" to type.name)

internal fun Transaction.toRemote() = mapOf(
    "id" to id, "customerId" to customerId, "amount" to amount,
    "originalAmount" to originalAmount, "returnStatus" to returnStatus.name,
    "isPaid" to isPaid, "paymentType" to paymentType.name, "paymentMethodId" to paymentMethodId,
    "note" to note, "date" to date, "paidAt" to paidAt,
    "hasItems" to hasItems,
    "dueDate" to dueDate,
    "reminderEnabled" to reminderEnabled
)

internal fun InvoiceItem.toRemote() = mapOf(
    "id" to id,
    "transactionId" to transactionId,
    "productId" to productId,
    "productName" to productName,
    "unitId" to unitId,
    "unitLabel" to unitLabel,
    "quantity" to quantity,
    "pricePerUnit" to pricePerUnit,
    "totalPrice" to totalPrice
)

internal fun ReturnInvoice.toRemote(merchantCode: String, items: List<ReturnItem>) = mapOf(
    "id" to id,
    "originalTransactionId" to originalTransactionId,
    "returnType" to returnType.name,
    "totalRefund" to totalRefund,
    "note" to note,
    "createdAt" to createdAt,
    "merchantId" to merchantCode,
    "items" to items.associate {
        it.id to mapOf(
            "id" to it.id,
            "productId" to it.productId,
            "productName" to it.productName,
            "unitId" to it.unitId,
            "unitLabel" to it.unitLabel,
            "originalQuantity" to it.originalQuantity,
            "returnedQty" to it.returnedQuantity,
            "pricePerUnit" to it.pricePerUnit,
            "costPricePerUnit" to it.costPricePerUnit,
            "totalRefund" to it.totalRefund,
            "lostProfit" to it.lostProfit
        )
    }
)

internal fun CashBox.toRemote() = mapOf(
    "id" to id,
    "paymentMethodId" to paymentMethodId,
    "paymentMethodName" to paymentMethodName,
    "currentBalance" to currentBalance,
    "initialBalance" to initialBalance,
    "initialBalanceSetAt" to initialBalanceSetAt,
    "updatedAt" to updatedAt
)

internal fun CashBoxMovement.toRemote() = mapOf(
    "id" to id,
    "cashBoxId" to cashBoxId,
    "paymentMethodName" to paymentMethodName,
    "type" to type.name,
    "amountDelta" to amountDelta,
    "balanceAfter" to balanceAfter,
    "note" to note,
    "relatedTransactionId" to relatedTransactionId,
    "createdAt" to createdAt
)

internal fun Employee.toRemote() = mapOf(
    "id" to id,
    "name" to name,
    "pinCode" to pinCode,
    "role" to role.name,
    "createdAt" to createdAt
)
