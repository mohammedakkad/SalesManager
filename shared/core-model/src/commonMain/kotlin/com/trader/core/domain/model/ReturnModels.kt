package com.trader.core.domain.model


// ── فاتورة الإرجاع ────────────────────────────────────────────────
data class ReturnInvoice(
    val id: String = randomUuidString(),
    val originalTransactionId: Long,
    val merchantId: String = "",
    val returnType: ReturnType = ReturnType.PARTIAL,
    val totalRefund: Double = 0.0,
    val note: String = "",
    val createdAt: Long = currentTimeMillis(),
    // ✅ دمج: يستخدم SyncStatus العام للتوافق مع ReturnRepositoryImpl
    val syncStatus: SyncStatus = SyncStatus.PENDING
)

// ── صنف واحد ضمن فاتورة الإرجاع ─────────────────────────────────
data class ReturnItem(
    val id: String = randomUuidString(),
    val returnInvoiceId: String = "",
    val productId: String = "",
    val productName: String = "",
    val unitId: String = "",
    val unitLabel: String = "",
    val originalQuantity: Double = 0.0,
    val returnedQuantity: Double = 0.0,
    val pricePerUnit: Double = 0.0,
    val costPricePerUnit: Double = 0.0,
    val totalRefund: Double = returnedQuantity * pricePerUnit,
    // ✅ الربح الضائع — 0 إذا لم يُحدَّد سعر الشراء (لا نُجبر التاجر)
    val lostProfit: Double =
        if (costPricePerUnit > 0) returnedQuantity * (pricePerUnit - costPricePerUnit) else 0.0
) {
    /** التحقق من صحة البيانات قبل الحفظ — منع Double Return أو إرجاع سالب */
    fun validate(): Result<Unit> = when {
        !returnedQuantity.isFinite() || !originalQuantity.isFinite() ||
            !pricePerUnit.isFinite() || !costPricePerUnit.isFinite() ||
            !totalRefund.isFinite() || !lostProfit.isFinite() ->
            Result.failure(IllegalArgumentException("قيم الإرجاع يجب أن تكون أرقاماً محدودة"))
        originalQuantity <= 0 || pricePerUnit < 0 || costPricePerUnit < 0 ->
            Result.failure(IllegalArgumentException("كمية أو سعر الإرجاع غير صالح"))
        returnedQuantity <= 0 ->
            Result.failure(IllegalArgumentException("الكمية المرجعة يجب أن تكون أكبر من صفر"))
        returnedQuantity > originalQuantity ->
            Result.failure(IllegalArgumentException("الكمية المرجعة (${returnedQuantity}) تتجاوز الأصلية (${originalQuantity})"))
        productId.isBlank() ->
            Result.failure(IllegalArgumentException("معرف الصنف مطلوب"))
        unitId.isBlank() ->
            Result.failure(IllegalArgumentException("معرف الوحدة مطلوب"))
        else -> Result.success(Unit)
    }
}

// ── ملخص الإرجاع (للعرض في شاشة التفاصيل) ──────────────────────
data class ReturnSummary(
    val returnStatus: TransactionReturnStatus,
    val totalRefunded: Double,
    val returnedByUnit: Map<String, Double>
) {
    companion object {
        val NONE = ReturnSummary(TransactionReturnStatus.NONE, 0.0, emptyMap())
    }
}

// ── حالة UI — للـ ReturnViewModel ────────────────────────────────
sealed class ReturnUiState {
    /** لا توجد عملية إرجاع جارية */
    object Idle : ReturnUiState()
    /** جارٍ المعالجة */
    object Loading : ReturnUiState()
    /** نجح الإرجاع */
    data class Success(val returnInvoice: ReturnInvoice) : ReturnUiState()
    /** فشل — مع رسالة واضحة للتاجر */
    data class Error(val message: String) : ReturnUiState()
}

/**
 * What of a sale was given back. The same unit can be on several lines of an invoice, so its lines count together:
 * three of two and three pieces are not everything. The tolerance is that of the refunds, for weights returned in parts.
 */
fun returnStatusOf(sold: List<InvoiceItem>, returnedByUnit: Map<String, Double>): TransactionReturnStatus = when {
    returnedByUnit.values.none { it > 0 } -> TransactionReturnStatus.NONE
    sold.isNotEmpty() && sold.groupBy { it.unitId }.all { (unit, lines) -> (returnedByUnit[unit] ?: 0.0) >= lines.sumOf { it.quantity } - 0.000001 } ->
        TransactionReturnStatus.FULLY_RETURNED
    else -> TransactionReturnStatus.PARTIALLY_RETURNED
}
