package com.trader.core.data.remote.contract

import com.google.gson.JsonParser
import com.trader.core.data.local.entity.toEntity
import com.trader.core.domain.model.AdjustmentReason
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.MovementType
import com.trader.core.domain.model.PaymentMethod
import com.trader.core.domain.model.ReturnInvoice
import com.trader.core.domain.model.ReturnItem
import com.trader.core.domain.model.ReturnType
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.SaleActions
import com.trader.core.domain.repository.StockRepository
import com.trader.salesmanager.sales.outbox.OutboxTransport
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * The phone and the computer of one shop at work at the same time. Each has its own SDK, its own connection and its own
 * database. Afterwards both have to show the same shop, with what was done on both in it.
 */
class SharedShopContractTest {
    private val root = createTempDirectory("shared-shop").toFile()
    private val code = "SHOP-${shops.incrementAndGet()}"
    private lateinit var phone: ShopDevice
    private lateinit var computer: ShopDevice
    private val both get() = listOf(phone, computer)

    @AfterTest fun clean() { root.deleteRecursively() }

    /** Both devices are signed in and show 100 boxes of tea. */
    private fun shared(test: suspend () -> Unit) = runBlocking { withTimeout(200_000) {
        Emulator.startSdk(File(root, "sdk")); Emulator.first.restore(); Emulator.second.restore(); Emulator.reset()
        Emulator.rtdbPut("activation_codes/$code", """{"status":"ACTIVE"}""")
        phone = ShopDevice(root, "phone", code, Emulator.first); computer = ShopDevice(root, "computer", code, Emulator.second)
        phone.signIn(); phone.addTea()
        settled(phone)
        computer.signIn()
        until("The shop did not arrive") { (computer.shop() to phone.shop()).let { (here, there) -> if (here["units"] == there["units"] && here["boxes"] == there["boxes"]) null else "$here" } }
        try { test() } finally { both.forEach { it.close() } }
    } }

    private suspend fun settled(vararg devices: ShopDevice) = until("Not sent", 30) {
        devices.forEach { it.send() }
        devices.flatMap { device -> device.waiting().map { "$device: $it" } }.takeIf { it.isNotEmpty() }?.toString()
    }

    /** Neither hears of the other until both are done. */
    private suspend fun apart(work: suspend () -> Unit) {
        both.forEach { it.connection.cut() }
        try { work() } finally { both.forEach { it.connection.restore() } }
    }

    /** Everything was sent, and both devices show the same shop. The list of old stock movements stays on the device that made them. */
    private suspend fun theSameShop(seconds: Int = 75): Map<String, Set<String>> {
        until("The devices differ", seconds) {
            both.forEach { it.send() }
            val left = both.flatMap { device -> device.waiting().map { "$device: $it" } }
            val (here, there) = both.map { it.shop() - "stock movements" }
            (left + here.keys.filter { here[it] != there[it] }.map { "$it: phone ${here.getValue(it) - there.getValue(it)}, computer ${there.getValue(it) - here.getValue(it)}" })
                .takeIf { it.isNotEmpty() }?.toString()
        }
        return phone.shop()
    }

    private suspend fun ShopDevice.sale(id: Long) = database.transactionDao().getTransactionById(id)!!.toDomain()
    private suspend fun ShopDevice.arrived(id: Long) = until("Sale $id did not arrive on $this", 30) {
        if (database.transactionDao().getTransactionById(id) != null && database.invoiceItemDao().getForTransactionOnce(id).isNotEmpty()) null else shop().getValue("sales").toString()
    }
    private suspend fun ShopDevice.giveOneBack(id: Long) {
        val line = database.invoiceItemDao().getForTransactionOnce(id).single()
        graph.get<ReturnRepository>().processReturn(
            ReturnInvoice(id = "back", originalTransactionId = id, merchantId = code, returnType = ReturnType.PARTIAL, totalRefund = 10.0),
            listOf(ReturnItem(id = "back-1", returnInvoiceId = "back", productId = line.productId, productName = line.productName, unitId = "tea", unitLabel = line.unitLabel,
                originalQuantity = 3.0, returnedQuantity = 1.0, pricePerUnit = 10.0, totalRefund = 10.0)))
    }
    private val sales get() = { device: ShopDevice -> device.graph.get<SaleActions>() }

    @Test fun bothSellTheSameProductWithoutAConnection() = shared {
        apart { phone.sell("a", 3.0); computer.sell("b", 2.0) }
        val shop = theSameShop()
        assertEquals(setOf("tea: 95.000 at 10.0, cost 6.0"), shop["units"])
        assertEquals(2, shop.getValue("sales").size)
        assertEquals(true, "1: 50.000" in shop.getValue("boxes"))
    }

    @Test fun bothSellTheSameProductInTurn() = shared {
        repeat(4) { round -> phone.sell("a$round", 3.0); phone.send(); computer.sell("b$round", 2.0); computer.send() }
        val shop = theSameShop(30)
        assertEquals(setOf("tea: 80.000 at 10.0, cost 6.0"), shop["units"])
        assertEquals(true, "1: 200.000" in shop.getValue("boxes"))
    }

    @Test fun oneSellsWhileTheOtherCountsAndChangesThePrice() = shared {
        apart {
            phone.sell("a", 3.0)
            val product = computer.database.productDao().getAllWithUnitsOnce().single().product.id
            computer.graph.get<StockRepository>().manualAdjust(product, "tea", -10.0, MovementType.MANUAL_OUT, "شاي", "علبة")
            val catalog = computer.graph.get<ProductRepository>()
            val found = catalog.getProductById(product)!!
            catalog.saveProduct(found.product, found.units.map { it.copy(price = 12.0) }, emptySet())
        }
        assertEquals(setOf("tea: 87.000 at 12.0, cost 6.0"), theSameShop()["units"])
    }

    @Test fun oneCountsTheMoneyWhileTheOtherSells() = shared {
        phone.graph.get<CashBoxRepository>().setInitialBalance("1", 500.0)
        theSameShop(30)
        apart {
            phone.graph.get<CashBoxRepository>().adjustBalance("1", 480.0, null, AdjustmentReason.CORRECTION)
            computer.sell("b", 2.0); computer.sell("c", 1.0)
        }
        assertEquals(true, "1: 510.000" in theSameShop().getValue("boxes"))
    }

    /** The connection breaks after the money of a sale has reached its box, and the other device sells before this one asks again. */
    @Test fun aSaleSentAgainAfterTheOtherSoldIsCountedOnce() = shared {
        phone.sell("a", 3.0); phone.send()
        val event = phone.database.saleOutboxDao().all().last()
        // The receipt is written after the boxes.
        Emulator.rtdbPut("merchants/$code/_sale_events/${event.eventId}", "null")
        computer.sell("b", 2.0); computer.send()
        phone.graph.get<OutboxTransport>().deliver(event.copy(retryCount = 2))
        assertEquals(true, "1: 50.000" in theSameShop(30).getValue("boxes"))
        // One place for each device, however much it sells.
        phone.sell("c", 1.0); phone.send()
        assertEquals(true, "1: 60.000" in theSameShop(30).getValue("boxes"))
        assertEquals(2, JsonParser.parseString(Emulator.rtdb("merchants/$code/cash_boxes/1/_applied")).asJsonObject.size())
    }

    @Test fun oneChangesTheSaleOfTheOther() = shared {
        val id = phone.sell("a", 3.0, paid = false); phone.send()
        computer.arrived(id)
        val expected = computer.sale(id)
        sales(computer).edit("change", code, expected, expected.copy(amount = 50.0, isPaid = true, paymentMethodId = 1), listOf(computer.tea(5.0, "line-new").copy(transactionId = id)))
        val shop = theSameShop(30)
        assertEquals(setOf("$id of -1: 50.000 of 50.000 true 1 1000 NONE true"), shop["sales"])
        assertEquals(setOf("line-new of $id: tea 5.000 x 10.0"), shop["lines"])
        assertEquals(setOf("tea: 95.000 at 10.0, cost 6.0"), shop["units"])
        assertEquals(true, "1: 50.000" in shop.getValue("boxes"))
    }

    @Test fun oneRemovesTheSaleOfTheOther() = shared {
        val id = phone.sell("a", 3.0); phone.send()
        computer.arrived(id)
        sales(computer).delete("remove", code, computer.sale(id))
        val shop = theSameShop(30)
        assertEquals(emptySet(), shop["sales"]); assertEquals(emptySet(), shop["lines"])
        assertEquals(setOf("tea: 100.000 at 10.0, cost 6.0"), shop["units"])
        assertEquals(true, "1: 0.000" in shop.getValue("boxes"))
    }

    /** The list of lines and the list of sales arrive on their own, and an older one can bring back a line of a removed sale. */
    @Test fun aLineWithoutASaleGoesWithTheNextList() = shared {
        computer.database.invoiceItemDao().insertAll(listOf(computer.tea(1.0, "old").copy(transactionId = 999).toEntity().copy(syncStatus = "SYNCED")))
        phone.sell("a", 3.0)
        assertEquals(1, theSameShop().getValue("lines").size)
    }

    @Test fun oneTakesBackWhatTheOtherSold() = shared {
        val id = phone.sell("a", 3.0); phone.send()
        computer.arrived(id)
        computer.giveOneBack(id)
        val shop = theSameShop(30)
        assertEquals(setOf("back of $id: 10.000"), shop["returns"])
        assertEquals(setOf("$id of -1: 20.000 of 30.000 true 1 1000 PARTIALLY_RETURNED true"), shop["sales"])
        assertEquals(setOf("tea: 98.000 at 10.0, cost 6.0"), shop["units"])
        assertEquals(true, "1: 20.000" in shop.getValue("boxes"))
    }

    /** The new amount of the sale is here, and the return it comes from is still on the way. */
    @Test fun aChangeWithoutTheReturnOfTheOtherIsGivenUp() = shared {
        val id = phone.sell("a", 3.0, paid = false); phone.send()
        phone.giveOneBack(id); theSameShop(30)
        computer.database.returnDao().deleteForTransaction(id)
        computer.sale(id).let { sales(computer).edit("computer", code, it, it.copy(amount = 30.0, isPaid = true, paymentMethodId = 1), null) }
        val shop = theSameShop(30)
        assertEquals(setOf("$id of -1: 20.000 of 30.000 false null 1000 PARTIALLY_RETURNED true"), shop["sales"])
        assertEquals(setOf("back of $id: 10.000"), shop["returns"])
        assertEquals(true, "1: 0.000" in shop.getValue("boxes"))
    }

    /** The same with the lines. */
    @Test fun aChangeWithoutTheLinesOfTheOtherIsGivenUp() = shared {
        val id = phone.sell("a", 3.0); phone.send()
        computer.arrived(id)
        computer.database.invoiceItemDao().deleteForTransaction(id)
        computer.sale(id).let { sales(computer).edit("computer", code, it, it.copy(amount = 50.0), listOf(computer.tea(5.0, "new"))) }
        val shop = theSameShop(30)
        assertEquals(setOf("line-a of $id: tea 3.000 x 10.0"), shop["lines"])
        assertEquals(setOf("tea: 97.000 at 10.0, cost 6.0"), shop["units"])
        assertEquals(true, "1: 30.000" in shop.getValue("boxes"))
    }

    @Test fun newCustomersAndPaymentMethodsOfBothStay() = shared {
        val ids = mutableListOf<Long>()
        apart {
            ids += phone.graph.get<CustomerRepository>().insertCustomer(Customer(name = "سامر", phone = ""))
            ids += computer.graph.get<CustomerRepository>().insertCustomer(Customer(name = "ليلى", phone = ""))
            phone.sell("a", 1.0, paid = false, customer = ids[0]); computer.sell("b", 2.0, paid = false, customer = ids[1])
            phone.graph.get<PaymentMethodRepository>().insertPaymentMethod(PaymentMethod(name = "بطاقة"))
            computer.graph.get<PaymentMethodRepository>().insertPaymentMethod(PaymentMethod(name = "شيك"))
        }
        val shop = theSameShop()
        assertEquals(true, shop.getValue("customers").containsAll(setOf("${ids[0]} سامر", "${ids[1]} ليلى")), shop["customers"].toString())
        assertEquals(setOf(ids[0], ids[1]), phone.database.transactionDao().getAllOnce().map { it.customerId }.toSet())
        until("Payment methods", 30) {
            both.map { device -> device.graph.get<PaymentMethodRepository>().getAllPaymentMethods().first().map { it.name }.toSet() }.takeIf { names -> names.any { !it.containsAll(setOf("بطاقة", "شيك")) } }?.toString()
        }
    }

    /** Whoever reaches the server first is right. The other device learns that, and goes on sending. */
    @Test fun bothChangeTheSameSale() = shared {
        val id = phone.sell("a", 3.0, paid = false); phone.send()
        computer.arrived(id)
        apart {
            phone.sale(id).let { sales(phone).edit("phone", code, it, it.copy(amount = 40.0), null) }
            computer.sale(id).let { sales(computer).edit("computer", code, it, it.copy(amount = 60.0, isPaid = true, paymentMethodId = 1), null) }
            computer.sell("later", 1.0)
        }
        val shop = theSameShop()
        val amount = shop.getValue("sales").single { it.startsWith("$id ") }
        assertEquals(true, amount == "$id of -1: 40.000 of 40.000 false null 1000 NONE true" || amount == "$id of -1: 60.000 of 60.000 true 1 1000 NONE true", amount)
        assertEquals(true, "1: ${if ("60.000" in amount) "70.000" else "10.000"}" in shop.getValue("boxes"), shop["boxes"].toString())
        assertEquals(2, shop.getValue("sales").size)
        assertEquals(setOf("tea: 96.000 at 10.0, cost 6.0"), shop["units"])
    }

    /** Both have the last one on their screen. Two were sold, so one is missing, and both devices show it. */
    @Test fun bothSellTheLastOne() = shared {
        phone.sell("many", 99.0); theSameShop(30)
        apart { phone.sell("a", 1.0); computer.sell("b", 1.0) }
        val shop = theSameShop()
        assertEquals(setOf("tea: -1.000 at 10.0, cost 6.0"), shop["units"])
        assertEquals(3, shop.getValue("sales").size)
    }

    private companion object { val shops = AtomicInteger(500) }
}
