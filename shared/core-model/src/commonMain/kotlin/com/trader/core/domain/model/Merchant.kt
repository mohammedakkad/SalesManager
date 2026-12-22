package com.trader.core.domain.model

data class Merchant(
    val id: String = "",
    val name: String = "",
    val phone: String = "",
    val activationCode: String = "",
    val status: MerchantStatus = MerchantStatus.ACTIVE,
    val tier: MerchantTier = MerchantTier.FREE,  // ← NEW
    val isPermanent: Boolean = true,
    val isSelfRegistered: Boolean = false,
    val deviceId: String? = null,// ← NEW: free sign-up
    /** Times are epoch milliseconds. */
    val expiryDate: Long? = null,
    val createdAt: Long? = null,
    val lastSeen: Long? = null,
    val planName: String? = null,
    val paymentMethod: String? = null
)
