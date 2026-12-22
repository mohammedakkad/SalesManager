package com.trader.core.data.remote

sealed class ValidationResult {
    object Active : ValidationResult()
    object Disabled : ValidationResult()
    object Expired : ValidationResult()
    object NotFound : ValidationResult()
    object NetworkError : ValidationResult()
}
