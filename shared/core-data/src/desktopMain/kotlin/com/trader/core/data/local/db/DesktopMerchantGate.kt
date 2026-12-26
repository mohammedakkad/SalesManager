package com.trader.core.data.local.db

import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.repository.MerchantDataGate
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Properties

/**
 * Chooses the database file of the signed-in merchant, by the same rule as Android ([merchantDatabaseName]).
 * The choice is made once, when the application starts; create it before the database.
 */
class DesktopMerchantGate(
    private val directory: File = desktopDataDirectory(),
    private val restart: () -> Unit,
) : MerchantDataGate, FreeDatabase {
    private val file = File(directory, "merchant.properties")
    private val firstStart = !File(directory, DESKTOP_DB_FILE).exists()
    private val values = Properties().apply { if (file.exists()) file.inputStream().use(::load) }
    private val opened = merchantDatabaseName(values.getProperty(SELECTED), values.getProperty(OWNER))

    /** The database this process works on. */
    val databaseFile: File get() = fileOf(opened)

    private fun fileOf(name: String) = File(directory, if (name == AppDatabase.DB_NAME) DESKTOP_DB_FILE else name)

    @Synchronized
    override fun open(): AppDatabase? {
        val name = merchantDatabaseName(FreeUse.MERCHANT, values.getProperty(OWNER))
        return fileOf(name).takeIf { name != opened && it.exists() }?.let(::openDesktopDatabase)
    }

    @Synchronized
    override fun isOpenFor(code: String) = merchantDatabaseName(code, values.getProperty(OWNER)) == opened

    @Synchronized
    override fun select(code: String): Boolean {
        // The first merchant to sign in on this computer keeps the first database.
        val owner = legacyOwnerAfter(code, values.getProperty(OWNER), firstStart)
        if (owner != null) values.setProperty(OWNER, owner)
        values.setProperty(SELECTED, code)
        save()
        return merchantDatabaseName(code, owner) != opened
    }

    override fun restartToContinue(code: String) {
        synchronized(this) { values.setProperty(PENDING, code); save() }
        restart()
    }

    @Synchronized
    override fun takePendingCode(): String? = (values.remove(PENDING) as String?)?.also { save() }

    /** Written aside and moved into place, so a power cut leaves the old file or the new one. */
    private fun save() {
        directory.mkdirs()
        val next = File(directory, "merchant.properties.tmp")
        next.outputStream().use { values.store(it, null) }
        Files.move(next.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private companion object {
        const val OWNER = "legacy_owner"
        const val SELECTED = "selected"
        const val PENDING = "pending_sign_in"
    }
}
