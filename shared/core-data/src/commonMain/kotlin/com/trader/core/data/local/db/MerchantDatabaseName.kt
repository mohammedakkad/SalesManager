package com.trader.core.data.local.db

/** The preference key, in the app's settings store, of the signed-in merchant code. */
const val MERCHANT_CODE_PREFERENCE = "merchant_code"

/**
 * One database file per merchant, so that no table needs to know about other accounts.
 * The file that existed before this rule, [AppDatabase.DB_NAME], keeps belonging to [legacyOwner].
 */
fun merchantDatabaseName(code: String?, legacyOwner: String?): String {
    if (code.isNullOrBlank() || legacyOwner == null || code == legacyOwner) return AppDatabase.DB_NAME
    // Codes are letters and digits; anything else is encoded so that it cannot escape the file name.
    val safe = if (code.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }) code
    else "x" + code.encodeToByteArray().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    return "sales_manager_$safe.db"
}
