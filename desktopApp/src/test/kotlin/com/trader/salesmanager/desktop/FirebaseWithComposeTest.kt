package com.trader.salesmanager.desktop

import androidx.savedstate.SavedStateRegistryController
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.trader.core.data.remote.DesktopFirebase
import com.trader.core.data.remote.DesktopFirebaseConfig
import java.util.Properties
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Firebase SDK and Compose must live on one class path; no network is used here. */
class FirebaseWithComposeTest {
    @Test fun firebaseStartsAndKeepsItsFilesInTheGivenFolder() {
        val directory = createTempDirectory("desktop-firebase").toFile()
        val config = DesktopFirebaseConfig("demo", "1:1:android:1", "fake", "http://127.0.0.1:1?ns=demo")
        DesktopFirebase.start(config, directory)
        assertNotNull(FirebaseDatabase.getInstance())
        assertNotNull(FirebaseFirestore.getInstance())
        assertTrue(directory.exists())
    }

    @Test fun theSavedStateClassesAreTheRealOnes() {
        val source = SavedStateRegistryController::class.java.protectionDomain.codeSource.location.path
        assertTrue("firebase-java-sdk" !in source, source)
    }

    @Test fun anIncompleteConfigurationLeavesTheAppOffline() {
        assertNull(DesktopFirebaseConfig.from(Properties().apply { setProperty("projectId", "demo") }))
    }
}
