package com.trader.core.data.remote.contract

import kotlinx.coroutines.cancelAndJoin
import com.trader.core.data.local.entity.TransactionEntity
import com.trader.core.domain.model.AdjustmentReason
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.MovementType
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.ProductUnit
import com.trader.core.domain.model.ReturnInvoice
import com.trader.core.domain.model.ReturnItem
import com.trader.core.domain.model.ReturnType
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.model.UnitType
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.SaleActions
import com.trader.core.domain.repository.StockRepository
import com.trader.core.sync.SendingOrder
import java.io.File
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Three devices of one shop work at the same time at random, on connections that break at random, also in the middle of
 * sending. Afterwards all of them show the same shop, and the money and the stock follow from the sales in it.
 */
class ManyDevicesContractTest {
    private val root = createTempDirectory("many-devices").toFile()
    private lateinit var code: String

    @AfterTest fun clean() { root.deleteRecursively() }

    /** What was attempted, by the note of the sale: its number can change until it is sent. */
    private class Book {
        val versions = ConcurrentHashMap<String, MutableSet<String>>()
        val counted = ConcurrentHashMap<String, Double>()
        val done = TreeMap<String, Int>()
        private val numbers = AtomicInteger()
        fun number() = numbers.incrementAndGet()
        fun did(what: String) = synchronized(done) { done.merge(what, 1, Int::plus) }
    }

    private inner class Seller(var device: ShopDevice, private val random: Random, private val book: Book) {
        private val sales get() = device.graph.get<SaleActions>()
        private fun <T> List<T>.any(): T = this[random.nextInt(size)]

        private suspend fun lines(): List<InvoiceItem> = device.database.productDao().getAllWithUnitsOnce().flatMap { it.units }.filter { it.quantityInStock >= 5 }.shuffled(random).take(random.nextInt(0, 4)).map {
            val quantity = random.nextInt(1, 5).toDouble()
            InvoiceItem(id = "l${book.number()}", productId = it.productId, productName = "صنف", unitId = it.id, unitLabel = "وحدة", quantity = quantity, pricePerUnit = it.price, totalPrice = quantity * it.price, merchantId = code)
        }

        /** Mostly one of the newest, which the other devices are likely to choose as well. */
        private suspend fun some(): TransactionEntity? = device.database.transactionDao().getAllOnce().sortedBy { it.note.drop(1).toInt() }
            .let { if (random.nextInt(4) > 0) it.takeLast(6) else it }.ifEmpty { null }?.any()

        /** Another device can win; then the shop goes back to what it was, and that was written down before as well. */
        private suspend fun note(sale: String) {
            val row = device.database.transactionDao().getAllOnce().firstOrNull { it.note == sale } ?: return
            book.versions.getOrPut(sale) { ConcurrentHashMap.newKeySet() } += version(device, row)
        }

        suspend fun act() {
            val what = random.nextInt(100)
            val name = try {
                when {
                    what < 45 -> sell()
                    what < 58 -> change()
                    what < 68 -> giveBack()
                    what < 76 -> remove()
                    what < 84 -> countStock()
                    what < 88 -> countMoney()
                    what < 92 -> changePrice()
                    what < 96 -> addProduct()
                    else -> addCustomer()
                }
            } catch (_: IllegalArgumentException) { "refused" } catch (_: IllegalStateException) { "refused" } // the sale was changed or sold out in this moment
            book.did(name)
        }

        private suspend fun sell(): String {
            val lines = lines()
            val paid = random.nextInt(3) > 0
            val sale = "s${book.number()}"
            sales.create("op-$sale", code, Transaction(customerId = device.database.customerDao().getAllOnce().map { it.id }.any(), amount = lines.sumOf { it.totalPrice } + if (lines.isEmpty()) random.nextInt(1, 90).toDouble() else 0.0,
                isPaid = paid, paymentMethodId = if (paid) random.nextLong(1, 3) else null, date = 1_000, note = sale), lines)
            note(sale)
            return "sale"
        }

        private suspend fun change(): String {
            val expected = some()?.toDomain() ?: return "nothing"
            val lines = if (random.nextBoolean()) lines().map { it.copy(transactionId = expected.id) } else null
            val paid = random.nextInt(3) > 0
            val gross = lines?.sumOf { it.totalPrice }?.takeIf { it > 0 } ?: (expected.originalAmount + random.nextInt(0, 9))
            sales.edit("op-e${book.number()}", code, expected, expected.copy(amount = gross, isPaid = paid, paymentMethodId = if (paid) random.nextLong(1, 3) else null), lines)
            note(expected.note)
            return "change"
        }

        private suspend fun giveBack(): String {
            val lines = device.database.invoiceItemDao().getAllOnce().ifEmpty { return "nothing" }
            val line = lines.any()
            val sale = device.database.transactionDao().getTransactionById(line.transactionId) ?: return "nothing"
            val number = "r${book.number()}"
            device.graph.get<ReturnRepository>().processReturn(
                ReturnInvoice(id = number, originalTransactionId = sale.id, merchantId = code, returnType = ReturnType.PARTIAL, totalRefund = line.pricePerUnit),
                listOf(ReturnItem(id = "$number-1", returnInvoiceId = number, productId = line.productId, productName = line.productName, unitId = line.unitId, unitLabel = line.unitLabel,
                    originalQuantity = line.quantity, returnedQuantity = 1.0, pricePerUnit = line.pricePerUnit, totalRefund = line.pricePerUnit)))
            return "return"
        }

        private suspend fun remove(): String {
            val expected = some()?.toDomain() ?: return "nothing"
            sales.delete("op-d${book.number()}", code, expected)
            return "sale removed"
        }

        private suspend fun countStock(): String {
            val unit = device.database.productDao().getAllWithUnitsOnce().flatMap { it.units }.any()
            val more = random.nextInt(-3, 20).toDouble()
            if (more == 0.0 || unit.quantityInStock + more < 0) return "nothing"
            device.graph.get<StockRepository>().manualAdjust(unit.productId, unit.id, more, if (more < 0) MovementType.MANUAL_OUT else MovementType.MANUAL_IN, "صنف", "وحدة")
            book.counted.merge(unit.id, more, Double::plus)
            return "stock counted"
        }

        private suspend fun countMoney(): String {
            device.graph.get<CashBoxRepository>().adjustBalance("${random.nextInt(1, 3)}", random.nextInt(0, 5_000).toDouble(), null, AdjustmentReason.CORRECTION)
            return "money counted"
        }

        private suspend fun changePrice(): String {
            val catalog = device.graph.get<ProductRepository>()
            val found = catalog.getProductById(device.database.productDao().getAllWithUnitsOnce().any().product.id)!!
            catalog.saveProduct(found.product, found.units.map { it.copy(price = random.nextInt(1, 60).toDouble()) }, emptySet())
            return "price changed"
        }

        private suspend fun addProduct(): String {
            val unit = "u${book.number()}"
            device.graph.get<ProductRepository>().saveProduct(Product(name = unit, category = "", merchantId = code),
                listOf(ProductUnit(id = unit, productId = "", unitType = UnitType.PIECE, unitLabel = "وحدة", price = 3.0, costPrice = 1.0, quantityInStock = 100.0, isDefault = true)), emptySet())
            return "product"
        }

        private suspend fun addCustomer(): String {
            device.graph.get<CustomerRepository>().insertCustomer(Customer(name = "c${book.number()}", phone = ""))
            return "customer"
        }

        /** Not in the middle of sending a sale, unless [anywhere]. False: a sale is being sent. */
        private suspend fun cut(): Boolean {
            if (anywhere) return true.also { device.connection.cut() }
            return withTimeoutOrNull(500) { device.graph.get<SendingOrder>().alone { device.connection.cut(); true } } ?: false
        }

        suspend fun work(steps: Int) = coroutineScope {
            var connected = true
            var sending = launch { }
            repeat(steps) {
                act()
                if (random.nextInt(4) == 0 && !sending.isActive) sending = launch(Dispatchers.IO) { device.sendNow() }
                if (random.nextInt(9) == 0) {
                    if (connected) connected = !cut() else { device.connection.restore(); connected = true }
                }
                if (random.nextInt(40) == 0) {
                    // The application is closed and started again.
                    // Without a connection nothing gets to the server that could be sent once more.
                    val whileSending = anywhere || !connected
                    if (whileSending) sending.cancelAndJoin()
                    device = device.restart(whileSending)
                    book.did("application started again")
                }
                delay(random.nextLong(PAUSE))
            }
            device.connection.restore()
            sending.join()
        }
    }

    private suspend fun version(device: ShopDevice, row: TransactionEntity) = "${row.originalAmount ?: row.amount} ${row.isPaid} ${row.paymentMethodId} " +
        device.database.invoiceItemDao().getForTransactionOnce(row.id).map { "${it.unitId} ${it.quantity}" }.sorted()

    private fun manyDevices(seed: Int, steps: Int) = runBlocking(Dispatchers.Default) { withTimeout(450_000) {
        code = "SHOP-${shops.incrementAndGet()}"
        val root = File(root, code)
        Emulator.startSdk(File(root.parentFile, "sdk"))
        val connections = listOf(Emulator.first, Emulator.second, Emulator.third).onEach { it.restore() }
        Emulator.reset(); Emulator.rtdbPut("activation_codes/$code", """{"status":"ACTIVE"}""")
        val opened = connections.mapIndexed { index, connection -> ShopDevice(root, "device-$index", code, connection) }
        opened.first().run {
            signIn(); addTea()
            graph.get<CashBoxRepository>().setInitialBalance("1", 500.0)
            until("Not sent") { send(); waiting().takeIf { it.isNotEmpty() }?.toString() }
        }
        opened.drop(1).forEach { it.signIn() }
        until("The shop did not arrive") { opened.map { it.shop().let { shop -> shop.getValue("units") to shop.getValue("boxes") } }.takeIf { it.distinct().size > 1 }?.toString() }

        val book = Book()
        val random = Random(seed)
        val sellers = opened.map { Seller(it, Random(random.nextInt()), book) }
        sellers.map { async { it.work(steps) } }.awaitAll()
        val devices = sellers.map { it.device }
        val main = devices.first()

        until("The devices differ, seed $seed ${book.done}", 150) {
            devices.map { async { it.sendNow() } }.awaitAll()
            val left = devices.flatMap { device -> device.waiting().map { "$device: $it" } }
            val shops = devices.map { it.shop() - "stock movements" }
            (left + shops.first().keys.filter { key -> shops.any { it[key] != shops.first()[key] } }.map { key ->
                val common = shops.map { it.getValue(key) }.reduce { all, next -> all intersect next }
                "$key: ${shops.mapIndexed { index, shop -> "$index ${(shop.getValue(key) - common).take(4)}" }}"
            }).takeIf { it.isNotEmpty() }?.toString()
        }

        val superseded = devices.sumOf { device -> device.database.saleOutboxDao().all().count { it.lastError.orEmpty().startsWith("SUPERSEDED") } }
        println("seed $seed: ${book.done}, $superseded changes gave way to another device")
        check(main, devices, book)
        val next = ShopDevice(root, "next", code, Emulator.second)
        devices[1].stop(); next.signIn()
        until("The next device differs, seed $seed") {
            val here = next.shop(); val there = main.shop() - "stock movements"
            there.filter { (key, rows) -> here[key] != rows }.map { (key, rows) -> "$key: missing ${(rows - here.getValue(key)).take(4)}, too many ${(here.getValue(key) - rows).take(4)}" }.takeIf { it.isNotEmpty() }?.toString()
        }
        (devices - devices[1] + next).forEach { it.stop() }
    } }

    private suspend fun check(main: ShopDevice, devices: List<ShopDevice>, book: Book) {
        val sales = main.database.transactionDao().getAllOnce()
        val lines = main.database.invoiceItemDao().getAllOnce()
        val returns = main.database.returnDao().getAllInvoicesOnce()
        val items = main.database.returnDao().getAllItemsOnce()

        // Every sale is there once, unless one was removed; and it is one of its versions, with all its lines.
        assertEquals(sales.size, sales.map { it.note }.toSet().size)
        val removed = devices.flatMap { device -> device.database.saleOutboxDao().all() }.filter { it.eventType == "DELETE" && !it.lastError.orEmpty().startsWith("SUPERSEDED") }
        assertEquals(book.versions.size - removed.map { it.aggregateId }.distinct().size, sales.size, "sales")
        sales.forEach { assertEquals(true, version(main, it) in book.versions.getValue(it.note), "${it.note} is ${version(main, it)}, not one of ${book.versions[it.note]}") }

        // The money follows from the sales, their returns and what was counted.
        sales.forEach { sale -> same("sale ${sale.note}", (sale.originalAmount ?: sale.amount) - returns.filter { it.originalTransactionId == sale.id }.sumOf { it.totalRefund }, sale.amount) }
        val movements = main.database.cashBoxMovementDao().getAllOnce()
        main.database.cashBoxDao().getAllOnce().forEach { box ->
            same("movements of box ${box.id}", movements.filter { it.cashBoxId == box.id }.sumOf { it.amountDelta }, box.currentBalance)
            same("box ${box.id}", movements.filter { it.cashBoxId == box.id && it.relatedTransactionId == null }.sumOf { it.amountDelta } +
                sales.filter { it.isPaid && it.paymentMethodId == box.paymentMethodId }.sumOf { it.amount }, box.currentBalance)
        }

        // The stock follows from the sales, their returns and what was counted.
        main.database.productDao().getAllWithUnitsOnce().flatMap { it.units }.forEach { unit ->
            same("stock ${unit.id}", 100 + (book.counted[unit.id] ?: 0.0) - lines.filter { it.unitId == unit.id }.sumOf { it.quantity } +
                items.filter { it.unitId == unit.id }.sumOf { it.returnedQuantity }, unit.quantityInStock)
        }
        assertEquals(emptySet(), lines.map { it.transactionId }.toSet() - sales.map { it.id }.toSet(), "lines without a sale")
        assertEquals(emptySet(), returns.map { it.originalTransactionId }.toSet() - sales.map { it.id }.toSet(), "returns without a sale")
    }

    private fun same(what: String, expected: Double, actual: Double) = assertEquals(true, abs(expected - actual) < 0.004, "$what is $actual, expected $expected")

    @Test fun threeDevicesAtOnce() = seeds.forEach { manyDevices(it, steps) }

    private companion object {
        const val PAUSE = 300L
        val shops = AtomicInteger(700)
        val seeds = (System.getenv("MANY_DEVICES_SEEDS") ?: "1,2").split(",").map { it.trim().toInt() }
        /**
         * The boxes of the server do not say which sale they contain. If the answer to a sale is lost and another device changes
         * the same box before this one asks again, the money is counted twice. This finds that, and everything else around it.
         */
        val anywhere = System.getenv("MANY_DEVICES_BREAK") == "anywhere"
        val steps = System.getenv("MANY_DEVICES_STEPS")?.toInt() ?: 60
    }
}
