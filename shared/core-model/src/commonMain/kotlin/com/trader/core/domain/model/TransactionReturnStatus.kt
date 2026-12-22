package com.trader.core.domain.model

// ── حالة الإرجاع على مستوى العملية ──────────────────────────────
enum class TransactionReturnStatus {
    NONE,
    PARTIALLY_RETURNED,
    FULLY_RETURNED
}
