package com.trader.core.data.remote.contract

import com.google.firebase.database.FirebaseDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Product
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.system.exitProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** The shop PC is switched off while offline: queued writes must survive in the files the SDK keeps. */
class KilledProcessContractTest {
    @Test fun writesQueuedOfflineSurviveAKilledProcess() {
        Emulator.reset()
        // The child processes open the relays on the same ports, so this JVM must let go of them.
        Emulator.rtdbRelay.cut(); Emulator.firestoreRelay.cut()
        val directory = createTempDirectory("firebase-killed").toFile()
        runApp("write-offline-and-die", directory)
        assertEquals("null", Emulator.rtdb("merchants/CODE-A/customers/70"), "The write reached the server before the kill")
        assertTrue("HTTP 404" in Emulator.document("merchants/CODE-A/products/killed"))

        runApp("restart", directory)
        assertTrue("killed-c" in Emulator.rtdb("merchants/CODE-A/customers/70"), "RTDB write lost")
        assertTrue("killed-p" in Emulator.document("merchants/CODE-A/products/killed"), "Firestore write lost")
    }

    /** A second JVM, because a process cannot kill and restart its own SDK. */
    private fun runApp(phase: String, directory: File) {
        val log = File(directory, "$phase.log")
        // An argument file: the class path is too long for a Windows command line.
        val arguments = File(directory, "$phase.args")
        val classPath = System.getProperty("java.class.path").replace('\\', '/')
        arguments.writeText("-cp \"$classPath\"\n")
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(
            java, "@${arguments.path}", "com.trader.core.data.remote.contract.KilledProcessContractTestKt",
            phase, File(directory, "data").path,
        ).redirectErrorStream(true).redirectOutput(log).start()
        val finished = process.waitFor(120, TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly()
        assertTrue(finished && process.exitValue() == 0, "$phase failed:\n${log.readText().takeLast(4000)}")
    }
}

fun main(arguments: Array<String>) {
    val (phase, directory) = arguments
    Emulator.startSdk(File(directory))
    runBlocking {
        withTimeout(90_000) {
            val customers = FirebaseDatabase.getInstance().getReference("merchants/CODE-A/customers")
            val products = ProductFirestoreService()
            if (phase == "write-offline-and-die") {
                products.fetchAllProducts("CODE-A")
                customers.get().await()
                Emulator.rtdbRelay.cut(); Emulator.firestoreRelay.cut()
                CoroutineScope(Dispatchers.Default).launch {
                    FirebaseSyncService().pushCustomer("CODE-A", Customer(id = 70, name = "killed-c", phone = ""))
                }
                CoroutineScope(Dispatchers.Default).launch {
                    products.uploadProduct("CODE-A", Product(id = "killed", name = "killed-p", merchantId = "CODE-A"))
                }
                // Visible locally means queued; then give the SDK a moment to write it to disk.
                products.observeProducts("CODE-A").first { list -> list.any { it.id == "killed" } }
                delay(3_000)
                Runtime.getRuntime().halt(0)
            } else {
                // Using each database is what makes its SDK send what it queued.
                customers.get()
                products.fetchAllProducts("CODE-A")
                eventually {
                    "killed-c" in Emulator.rtdb("merchants/CODE-A/customers/70") &&
                        "killed-p" in Emulator.document("merchants/CODE-A/products/killed")
                }
            }
        }
    }
    exitProcess(0)
}
