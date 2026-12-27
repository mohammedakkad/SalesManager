package com.trader.core.data.repository

/** What the merchant corrects in one go, such as a whole count of the stock, reaches the server in one piece. */
interface CorrectionGroup {
    suspend fun <T> together(merchantId: String, correct: suspend () -> T): T
}
