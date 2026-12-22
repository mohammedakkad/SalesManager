package com.trader.core.domain.model

enum class MessageStatus {
    SENDING,    // pending في الـ local (لم يُرفع بعد)
    SENT,       // وصلت لـ Firestore          ✓ رمادي
    READ        // قرأها الطرف الثاني         ✓✓ ملون
}
