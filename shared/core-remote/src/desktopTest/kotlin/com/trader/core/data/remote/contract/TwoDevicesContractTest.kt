package com.trader.core.data.remote.contract

import com.google.firebase.database.FirebaseDatabase
import com.trader.core.domain.model.Customer
import com.trader.core.domain.repository.CustomerRepository
import com.trader.salesmanager.qa.shop.RandomShop
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** One account on several devices, each with the application's own data layer, against the emulators. */
class TwoDevicesContractTest {
    private val root = createTempDirectory("two-devices").toFile()
    /** An account for each test: the SDK of this process remembers what it read, and the server is emptied in between. */
    private val code = "SHOP-${shops.incrementAndGet()}"

    private fun device(name: String) = ShopDevice(root, name, code)

    @AfterTest fun clean() { root.deleteRecursively() }

    private fun inTime(test: suspend () -> Unit) = runBlocking { withTimeout(450_000) { test() } }

    private fun begin() {
        Emulator.startSdk(File(root, "sdk")); Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore(); Emulator.reset()
        Emulator.rtdbPut("activation_codes/$code", """{"status":"ACTIVE"}""")
    }

    /**
     * What the shop sells, changes, returns and corrects, partly without a connection, reaches the server completely:
     * the device that signs in next shows the same shop. docs/kmp/random-shop.md
     */
    private fun aShopWithAnUnreliableConnection(seed: Int) = inTime {
        begin()
        val phone = device("phone-$seed")
        phone.signIn()
        val shop = RandomShop(phone.graph, code, seed)
        val random = Random(seed)
        repeat(ROUNDS) { round ->
            if (random.nextBoolean()) { Emulator.rtdbRelay.cut(); Emulator.firestoreRelay.cut() }
            shop.run(25)
            Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
            until("Not sent after round $round of seed $seed") { phone.send(); phone.waiting().takeIf { it.isNotEmpty() }?.toString() }
        }
        println(shop.summary())
        val next = device("next-$seed")
        next.signIn()
        val expected = phone.shop() - "stock movements" // the list of old movements stays on the device that made them
        until("The next device differs, seed $seed") {
            val found = next.shop()
            expected.mapNotNull { (what, rows) -> found.getValue(what).let { if (it == rows) null else "$what: missing ${(rows - it).take(3)}, too many ${(it - rows).take(3)}" } }
                .takeIf { it.isNotEmpty() }?.toString()
        }
        phone.close(); next.close()
    }

    @Test fun nothingIsLostOnAnUnreliableConnection() = aShopWithAnUnreliableConnection(7)
    @Test fun nothingIsLostOnAnUnreliableConnectionWithOtherActions() = aShopWithAnUnreliableConnection(8)

    @Test fun oneSaleOfAMissingCustomerDoesNotEmptyTheNextDevice() = inTime {
        begin()
        val phone = device("older"); phone.signIn()
        val customers = phone.graph.get<CustomerRepository>()
        val removed = customers.insertCustomer(Customer(name = "سامر", phone = "")); customers.insertCustomer(Customer(name = "ليلى", phone = ""))
        phone.addTea()
        phone.sell("credit", 3.0, paid = false, customer = removed)
        until("Not sent") { phone.send(); phone.waiting().takeIf { it.isNotEmpty() }?.toString() }
        // What an older version left behind: the customer is gone, the sale still names them.
        FirebaseDatabase.getInstance().getReference("merchants/$code/customers/$removed").removeValue().await()

        val next = device("newer"); next.signIn()
        until("The shop did not arrive") { next.shop().let { if (it.getValue("sales").size == 1 && it.getValue("units").size == 1 && it.getValue("customers").size == 2) null else it.toString() } }
        assertEquals(-1, next.database.transactionDao().getAllOnce().single().customerId)
        until("The server still names them") { Emulator.rtdb("merchants/$code/transactions/1/customerId").takeIf { it != "-1" } }
        phone.close(); next.close()
    }

    @Test fun theComputerShowsWhatThePhoneSells() = inTime {
        begin()
        val phone = device("selling"); val computer = device("watching")
        phone.signIn(); phone.addTea()
        until("Not sent") { phone.waiting().takeIf { it.isNotEmpty() }?.toString() }
        computer.signIn()
        until("The product did not arrive") { if (computer.shop().getValue("units").size == 1) null else "no product" }
        phone.sell("first", 3.0, paid = false); phone.sell("second", 2.0); phone.send()
        until("The sales did not arrive") {
            val here = computer.shop(); val there = phone.shop()
            listOf("sales", "boxes", "box movements").filter { here[it] != there[it] }.takeIf { it.isNotEmpty() }?.toString()
        }
        phone.close(); computer.close()
    }

    private companion object {
        const val ROUNDS = 5
        val shops = AtomicInteger()
    }
}
