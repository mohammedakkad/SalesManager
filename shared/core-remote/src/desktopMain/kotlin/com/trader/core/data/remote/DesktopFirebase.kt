package com.trader.core.data.remote

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.FirebaseOptions
import com.google.firebase.FirebasePlatform
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.initialize
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Properties

/** The identifiers of the Firebase project. Not a data class, so the API key is never printed by accident. */
class DesktopFirebaseConfig(
    val projectId: String,
    val applicationId: String,
    val apiKey: String,
    val databaseUrl: String,
) {
    companion object {
        /** Null unless all four values are present, so a build without configuration simply stays offline. */
        fun from(properties: Properties): DesktopFirebaseConfig? {
            fun value(key: String) = properties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
            return DesktopFirebaseConfig(
                value("projectId") ?: return null,
                value("applicationId") ?: return null,
                value("apiKey") ?: return null,
                value("databaseUrl") ?: return null,
            )
        }
    }
}

/** Starts firebase-java-sdk so that the shared remote classes work on desktop (ADR-0002). */
object DesktopFirebase {
    private var started = false

    /**
     * Call once, before any remote class is created. Everything the SDK persists, including writes queued while
     * offline, is kept under [directory] (the SDK's default is the temporary folder).
     * [firestoreEmulator] is for tests; the Realtime Database emulator goes in [DesktopFirebaseConfig.databaseUrl].
     */
    @Synchronized
    fun start(config: DesktopFirebaseConfig, directory: File, firestoreEmulator: Pair<String, Int>? = null) {
        if (started) return
        Files.createDirectories(directory.toPath())
        FirebasePlatform.initializeFirebasePlatform(PersistentPlatform(directory))
        Firebase.initialize(
            Application(),
            FirebaseOptions.Builder()
                .setProjectId(config.projectId)
                .setApplicationId(config.applicationId)
                .setApiKey(config.apiKey)
                .setDatabaseUrl(config.databaseUrl)
                .build(),
        )
        // Unofficial on the JVM; RemoteWriteJournal does not depend on it.
        FirebaseDatabase.getInstance().setPersistenceEnabled(true)
        firestoreEmulator?.let { (host, port) -> FirebaseFirestore.getInstance().useEmulator(host, port) }
        started = true
    }

    private class PersistentPlatform(private val directory: File) : FirebasePlatform() {
        private val file = File(directory, "platform.properties")
        private val values = Properties().apply { if (file.exists()) file.inputStream().use(::load) }

        @Synchronized override fun store(key: String, value: String) { values.setProperty(key, value); save() }
        @Synchronized override fun retrieve(key: String): String? = values.getProperty(key)
        @Synchronized override fun clear(key: String) { values.remove(key); save() }
        override fun log(msg: String) = Unit // SDK messages can carry paths and tokens
        override fun getDatabasePath(name: String) = File(directory, name)
        override fun getFilesDir() = File(directory, "files")

        /** Written aside and moved into place, so a power cut leaves the old file or the new one. */
        private fun save() {
            val next = File(directory, "platform.properties.tmp")
            next.outputStream().use { values.store(it, null) }
            Files.move(next.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        }
    }
}
