package com.trader.core.data.local.db

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlinx.coroutines.Dispatchers

/**
 * The desktop database. It starts at the current schema version, so it needs none of the Android migrations;
 * it gets the same initial rows as a fresh Android install. A future schema change must add a desktop migration.
 */
fun openDesktopDatabase(file: File = File(desktopDataDirectory(), DESKTOP_DB_FILE)): AppDatabase {
    file.absoluteFile.parentFile.mkdirs()
    return Room.databaseBuilder<AppDatabase>(name = file.absolutePath)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(connection: SQLiteConnection) {
                connection.execSQL(INSERT_GUEST_CUSTOMER)
                INSERT_DEFAULT_PAYMENT_METHODS.forEach(connection::execSQL)
            }

            override fun onOpen(connection: SQLiteConnection) {
                connection.execSQL(INSERT_GUEST_CUSTOMER)
            }
        })
        .build()
}

const val DESKTOP_DB_FILE = "salesmanager.db"

/** `%APPDATA%\SalesManager` on Windows; `$XDG_DATA_HOME` or `~/.local/share` elsewhere. */
fun desktopDataDirectory(
    env: (String) -> String? = System::getenv,
    userHome: String = System.getProperty("user.home"),
): File {
    val base = env("APPDATA")?.takeIf { it.isNotBlank() }
        ?: env("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
        ?: File(userHome, ".local/share").path
    return File(base, "SalesManager")
}
