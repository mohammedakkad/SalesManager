package com.trader.core.data.local.db

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.appDataStore
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.repository.MerchantDataGate
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Chooses the database file of the signed-in merchant. See [merchantDatabaseName]. */
class MerchantDatabaseSelector(
    context: Context,
    private val restart: (Context) -> Unit = ::restartApplication,
) : MerchantDataGate, FreeDatabase {
    private val context = context.applicationContext

    override fun open(): AppDatabase? {
        val name = merchantDatabaseName(FreeUse.MERCHANT, preferences(context).getString(OWNER, null))
        if (name == openedName(context) || !context.getDatabasePath(name).exists()) return null
        return AppDatabase.build(context, name)
    }

    override fun isOpenFor(code: String): Boolean =
        merchantDatabaseName(code, preferences(context).getString(OWNER, null)) == openedName(context)

    override fun select(code: String): Boolean {
        val opened = openedName(context)
        val preferences = preferences(context)
        // The first merchant to sign in on an unclaimed database keeps it.
        val owner = legacyOwnerAfter(code, preferences.getString(OWNER, null), context in firstStarts)
        preferences.edit().putString(OWNER, owner).putString(SELECTED, code).commit()
        return merchantDatabaseName(code, owner) != opened
    }

    override fun restartToContinue(code: String) {
        preferences(context).edit().putString(PENDING, code).commit()
        restart(context)
    }

    override fun takePendingCode(): String? {
        val preferences = preferences(context)
        val code = preferences.getString(PENDING, null) ?: return null
        preferences.edit().remove(PENDING).commit()
        return code
    }

    companion object {
        private const val OWNER = "legacy_owner"
        private const val SELECTED = "selected"
        private const val PENDING = "pending_sign_in"
        private val MERCHANT_TABLES = listOf(
            "products", "stock_movements", "invoice_items", "inventory_sessions", "return_invoices",
            "employees", "cash_boxes", "cash_box_movements", "sale_outbox", "sale_operations",
        )
        private val opened = WeakHashMap<Context, String>()
        private val firstStarts = Collections.newSetFromMap(WeakHashMap<Context, Boolean>())

        private fun preferences(context: Context): SharedPreferences =
            context.getSharedPreferences("merchant_database", Context.MODE_PRIVATE)

        /** The file this process works on. Fixed at the first call, so every opener agrees until a restart. */
        @Synchronized
        fun openedName(context: Context): String {
            val application = context.applicationContext
            return opened.getOrPut(application) {
                val preferences = preferences(application)
                if (!application.getDatabasePath(AppDatabase.DB_NAME).exists()) firstStarts.add(application)
                if (!preferences.contains(OWNER)) claimExisting(application, preferences)
                merchantDatabaseName(preferences.getString(SELECTED, null), preferences.getString(OWNER, null))
            }
        }

        /**
         * First start with this rule: the existing database belongs to the signed-in merchant, or, when signed
         * out, to the only merchant its rows name. Otherwise the next merchant to sign in claims it.
         */
        private fun claimExisting(context: Context, preferences: SharedPreferences) {
            val signedIn = runBlocking {
                context.appDataStore.data.first()[stringPreferencesKey(MERCHANT_CODE_PREFERENCE)]
            }.orEmpty()
            // Free use never owns rows it did not write: while nobody is known to own these it works beside them.
            val owner = signedIn.takeUnless { it.isBlank() || FreeUse.isFree(it) } ?: onlyMerchantIn(context) ?: return
            preferences.edit().putString(OWNER, owner).putString(SELECTED, preferences.getString(SELECTED, null) ?: owner).commit()
        }

        private fun onlyMerchantIn(context: Context): String? {
            val file = context.getDatabasePath(AppDatabase.DB_NAME)
            if (!file.exists()) return null
            // A table missing from an old schema, or an unreadable file, simply names nobody.
            return runCatching {
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
                    MERCHANT_TABLES.flatMap { table ->
                        runCatching {
                            database.rawQuery("SELECT DISTINCT merchantId FROM $table WHERE merchantId != ''", null)
                                .use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }
                        }.getOrDefault(emptyList())
                    }.toSet().singleOrNull()
                }
            }.getOrNull()
        }

        private fun restartApplication(context: Context) {
            val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
            context.startActivity(Intent.makeRestartActivityTask(launch.component))
            Runtime.getRuntime().exit(0)
        }
    }
}
