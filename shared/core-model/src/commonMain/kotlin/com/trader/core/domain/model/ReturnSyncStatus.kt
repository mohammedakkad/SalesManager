package com.trader.core.domain.model

// ── حالة مزامنة الإرجاع — مستقلة عن SyncStatus العام ────────────
enum class ReturnSyncStatus {
    PENDING,
    SYNCED
}
