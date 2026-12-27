package com.trader.core.domain.model


data class Employee(
    val id: String = randomUuidString(),
    val merchantId: String = "",
    val name: String,
    val pinCode: String,
    val role: EmployeeRole = EmployeeRole.CASHIER,
    val createdAt: Long = currentTimeMillis(),
    val syncStatus: SyncStatus = SyncStatus.PENDING
)
