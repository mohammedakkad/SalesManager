package com.trader.core.data.remote.contract

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.FirebaseOptions
import com.google.firebase.FirebasePlatform
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.initialize
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

private const val PROJECT = "demo-contract"
private const val NAMESPACE = "demo-contract-default-rtdb"
private const val RTDB = 19000
private const val FIRESTORE = 18080
private const val RTDB_RELAY = 19100
private const val FIRESTORE_RELAY = 18180

/** A TCP relay between the SDK and an emulator: [cut] is a lost network, the server keeps its data. */
class Relay(private val port: Int, private val target: Int) {
    private val open = CopyOnWriteArrayList<Socket>()
    private var server: ServerSocket? = null

    fun restore() {
        if (server != null) return
        val socket = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress("127.0.0.1", port)) }
        server = socket
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                val upstream = runCatching { Socket("127.0.0.1", target) }.getOrElse { client.close(); null } ?: continue
                open += client; open += upstream
                pump(client, upstream, rewrite = false)
                pump(upstream, client, rewrite = target == RTDB)
            }
        }
    }

    fun cut() {
        server?.close(); server = null
        open.forEach { runCatching { it.close() } }; open.clear()
    }

    private fun pump(from: Socket, to: Socket, rewrite: Boolean) = thread(isDaemon = true) {
        try {
            val buffer = ByteArray(16384)
            while (true) {
                val count = from.getInputStream().read(buffer)
                if (count < 0) break
                // The RTDB handshake names the emulator's own port; without this the SDK reconnects around the relay.
                if (rewrite) {
                    val at = String(buffer, 0, count, Charsets.ISO_8859_1).indexOf("127.0.0.1:$RTDB")
                    if (at >= 0) "$RTDB_RELAY".toByteArray().copyInto(buffer, at + "127.0.0.1:".length)
                }
                to.getOutputStream().write(buffer, 0, count)
                to.getOutputStream().flush()
            }
        } catch (_: Exception) {
        } finally {
            runCatching { from.close() }; runCatching { to.close() }
        }
    }
}

/** The "other device": talks to the emulators directly as their administrator, bypassing relay and rules. */
object Emulator {
    private val http = HttpClient.newHttpClient()
    val rtdbRelay = Relay(RTDB_RELAY, RTDB)
    val firestoreRelay = Relay(FIRESTORE_RELAY, FIRESTORE)

    private fun call(method: String, url: String, body: String? = null): String {
        val publisher = body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody()
        val request = HttpRequest.newBuilder(URI(url)).header("Authorization", "Bearer owner")
            .header("Content-Type", "application/json").method(method, publisher).build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        return if (response.statusCode() < 300) response.body() else "HTTP ${response.statusCode()}"
    }

    fun rtdb(path: String) = call("GET", "http://127.0.0.1:$RTDB/$path.json?ns=$NAMESPACE")
    fun rtdbPut(path: String, json: String) = call("PUT", "http://127.0.0.1:$RTDB/$path.json?ns=$NAMESPACE", json)
    private fun documents(path: String) =
        "http://127.0.0.1:$FIRESTORE/v1/projects/$PROJECT/databases/(default)/documents/$path"
    fun document(path: String) = call("GET", documents(path))
    fun documentPatch(path: String, fields: String) = call("PATCH", documents(path), """{"fields":$fields}""")

    /** Empties both emulators and seeds merchant CODE-A (active) and CODE-B (disabled). */
    fun reset() {
        rtdbPut("activation_codes", """{"CODE-A":{"status":"ACTIVE","isPermanent":true},"CODE-B":{"status":"DISABLED"}}""")
        rtdbPut("merchants", """{"CODE-A":{"customers":{"1":{"id":1,"name":"Ali"}}},"CODE-B":{"customers":{"9":{"id":9,"name":"secret"}}}}""")
        call("DELETE", "http://127.0.0.1:$FIRESTORE/emulator/v1/projects/$PROJECT/databases/(default)/documents")
        documentPatch("merchants/CODE-A/products/p1", """{"name":{"stringValue":"Tea"},"merchantId":{"stringValue":"CODE-A"}}""")
        documentPatch(
            "merchants/CODE-A/products/p1/units/u1",
            """{"productId":{"stringValue":"p1"},"quantityInStock":{"doubleValue":10},"price":{"doubleValue":2.5}}""",
        )
        documentPatch("merchants/CODE-B/products/p9", """{"name":{"stringValue":"secret"}}""")
    }

    private var started = false

    /** Starts the SDK once per JVM, through the relays, keeping everything it persists under [directory]. */
    fun startSdk(directory: File) {
        if (started) return
        started = true
        rtdbRelay.restore(); firestoreRelay.restore()
        directory.mkdirs()
        val preferences = File(directory, "platform.properties")
        val values = Properties().apply { if (preferences.exists()) preferences.inputStream().use(::load) }
        fun save() = preferences.outputStream().use { values.store(it, null) }
        FirebasePlatform.initializeFirebasePlatform(object : FirebasePlatform() {
            override fun store(key: String, value: String) = synchronized(values) { values.setProperty(key, value); save() }
            override fun retrieve(key: String): String? = values.getProperty(key)
            override fun clear(key: String) = synchronized(values) { values.remove(key); save() }
            override fun log(msg: String) = Unit
            override fun getDatabasePath(name: String) = File(directory, name)
            override fun getFilesDir() = File(directory, "files")
        })
        Firebase.initialize(
            Application(),
            FirebaseOptions.Builder().setProjectId(PROJECT).setApplicationId("1:1:android:1").setApiKey("fake-key")
                // The address must be in the URL: a later getInstance() ignores useEmulator (ADR-0002, finding 5).
                .setDatabaseUrl("http://127.0.0.1:$RTDB_RELAY?ns=$NAMESPACE").build(),
        )
        FirebaseDatabase.getInstance().setPersistenceEnabled(true)
        FirebaseFirestore.getInstance().useEmulator("127.0.0.1", FIRESTORE_RELAY)
    }
}
