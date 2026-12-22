package com.trader.core.domain.model

enum class MovementType {
    SALE_OUT,           // خصم من بيع
    RETURN_IN,          // رجوع بعد إلغاء عملية
    MANUAL_IN,          // إضافة يدوية
    MANUAL_OUT,         // خصم يدوي
    INVENTORY_ADJUST    // تعديل جرد
}
