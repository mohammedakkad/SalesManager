package com.trader.core.domain.model

import androidx.annotation.Keep

@Keep // ✅ حماية الـ Enum أيضاً لكي لا يتغير اسمه ويسبب مشاكل في التحويل
enum class SubscriptionStatus {
    PENDING,
    APPROVED,
    REJECTED
}
