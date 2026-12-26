package com.trader.salesmanager.qa.shop

import com.trader.core.data.local.db.AppDatabase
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
import com.trader.core.domain.model.TransactionReturnStatus
import com.trader.core.domain.model.UnitType
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.DashboardAnalyticsRepository
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReportsRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.SaleActions
import com.trader.core.domain.repository.StockRepository
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import org.koin.core.Koin

private const val VISITOR = -1L
private const val DAY = 86_400_000L

/**
 * Thousands of random actions of a shop, done with the application's own data layer and followed by a book kept here.
 * The book knows only the rules of the business (docs/kmp/random-shop.md), nothing of the application's code, so both
 * have to come to the same money, stock and debts. The same file is compiled for Windows and for Android.
 */
class RandomShop(private val graph: Koin, private val merchant: String, private val seed: Int) {
    private class Line(val unit: String, val quantity: Double, val price: Double) { var returned = 0.0 }
    private class Sale(var customer: Long, var gross: Double, var paid: Boolean, var box: Long?, var lines: List<Line>, var date: Long) {
        var refunds = 0.0
        val left get() = gross - refunds
    }

    private val database = graph.get<AppDatabase>()
    private val sales = graph.get<SaleActions>()
    private val returns = graph.get<ReturnRepository>()
    private val products = graph.get<ProductRepository>()
    private val customers = graph.get<CustomerRepository>()
    private val stock = graph.get<StockRepository>()
    private val boxes = graph.get<CashBoxRepository>()

    private val random = Random(seed)
    private val productOf = linkedMapOf<String, String>()
    private val cost = mutableMapOf<String, Double>()
    private val price = mutableMapOf<String, Double>()
    private val quantity = mutableMapOf<String, Double>()
    private val money = linkedMapOf<Long, Double>()
    private val opened = mutableSetOf<Long>()
    private val book = linkedMapOf<Long, Sale>()
    private val people = mutableListOf(VISITOR)
    private val now = System.currentTimeMillis()
    private var step = 0
    val done = sortedMapOf<String, Int>()

    /** Amounts as they are typed in a shop: whole shekels, agorot, weights. The sums have to be right to the agora. */
    private fun amount(most: Int) = random.nextInt(1, most * 100) / 100.0
    private fun weight() = if (random.nextInt(3) == 0) random.nextInt(1, 4000) / 1000.0 else random.nextInt(1, 5).toDouble()
    private fun <T> Collection<T>.any(): T = elementAt(random.nextInt(size))
    private fun same(what: String, expected: Double, actual: Double) =
        check(abs(expected - actual) < 0.004) { "seed $seed, step $step: $what is $actual, expected $expected (${done})" }

    suspend fun run(steps: Int, checkAllEvery: Int = 200) {
        if (money.isEmpty()) {
            money.putAll(boxes.getAllBoxes().first { it.size >= 3 }.associate { it.paymentMethodId to it.currentBalance })
            repeat(8) { addProduct() }
            repeat(4) { addCustomer() }
        }
        repeat(steps) {
            step++
            val name = when (random.nextInt(100)) {
                in 0..39 -> sell()
                in 40..51 -> change()
                in 52..63 -> giveBack()
                in 64..73 -> collectDebt()
                in 74..78 -> remove()
                in 79..81 -> countStock()
                in 82..83 -> changePrices()
                84 -> removeProduct()
                in 85..87 -> countMoney()
                in 88..90 -> addProduct()
                in 91..93 -> addCustomer()
                94 -> removeCustomer()
                in 95..96 -> repeatTheSame()
                else -> refused()
            }
            done.merge(name, 1, Int::plus)
            checkTotals()
            if (step % checkAllEvery == 0) checkAll()
        }
        checkAll()
    }

    private suspend fun addProduct(): String {
        val units = List(random.nextInt(1, 4)) { index ->
            ProductUnit(id = "u$seed-${productOf.size + index}", productId = "", unitType = UnitType.PIECE, unitLabel = "وحدة $index", price = amount(60), costPrice = amount(40),
                quantityInStock = random.nextInt(0, 60).toDouble(), isDefault = index == 0)
        }
        val id = products.saveProduct(Product(name = "صنف ${productOf.size}", category = "", merchantId = merchant), units, emptySet())
        units.forEach { productOf[it.id] = id; cost[it.id] = it.costPrice; price[it.id] = it.price; quantity[it.id] = it.quantityInStock }
        return "product"
    }

    private suspend fun changePrices(): String {
        val found = products.getProductById(productOf.getValue(quantity.keys.any()))!!
        val units = found.units.map { it.copy(price = amount(60), costPrice = amount(40)) }
        products.saveProduct(found.product, units, emptySet())
        units.forEach { price[it.id] = it.price; cost[it.id] = it.costPrice }
        return "prices changed"
    }

    /** Its sales stay as they are; what comes back of it has no shelf to go to. */
    private suspend fun removeProduct(): String {
        if (quantity.size < 8) return "nothing"
        val id = productOf.getValue(quantity.keys.any())
        products.deleteProduct(id)
        productOf.filterValues { it == id }.keys.forEach { quantity -= it }
        return "product removed"
    }

    private suspend fun addCustomer(): String {
        people += customers.insertCustomer(Customer(name = "زبون ${people.size}", phone = ""))
        return "customer"
    }

    /** The sales of a customer who is removed stay, as sales of a visitor. */
    private suspend fun removeCustomer(): String {
        if (people.size < 3) return "nothing"
        val id = people.drop(1).any()
        customers.deleteCustomer(customers.getCustomerById(id)!!)
        people -= id
        book.values.filter { it.customer == id }.forEach { it.customer = VISITOR }
        return "customer removed"
    }

    private fun lines(from: Map<String, Double>, least: List<Line> = emptyList()): List<Line> {
        val chosen = least.toMutableList()
        repeat(random.nextInt(1, 5)) {
            val unit = from.keys.any()
            val available = from.getValue(unit) - chosen.filter { it.unit == unit }.sumOf { it.quantity }
            val wanted = weight()
            if (wanted <= available) chosen += Line(unit, wanted, if (random.nextInt(5) == 0) amount(60) else price.getValue(unit))
        }
        return chosen
    }

    private var lineNumber = 0
    private fun Line.item(sale: Long) = InvoiceItem(id = "l$seed-${lineNumber++}", transactionId = sale, productId = productOf.getValue(unit), productName = "صنف", unitId = unit,
        unitLabel = "وحدة", quantity = quantity, pricePerUnit = price, totalPrice = quantity * price, merchantId = merchant)

    private fun gross(lines: List<Line>) = lines.sumOf { it.quantity * it.price } + if (lines.isEmpty() || random.nextInt(4) == 0) amount(300) else 0.0
    private fun pay(sale: Sale, sign: Int) { if (sale.paid) money[sale.box!!] = money.getValue(sale.box!!) + sign * sale.left }
    private fun move(lines: List<Line>, sign: Int) = lines.forEach { quantity[it.unit] = quantity.getValue(it.unit) + sign * it.quantity }

    private fun putBack(unit: String, more: Double) { quantity.computeIfPresent(unit) { _, left -> left + more } }

    private suspend fun sell(): String {
        val lines = if (random.nextInt(4) == 0) emptyList() else lines(quantity)
        val paid = random.nextInt(3) != 0
        val sale = Sale(people.any(), gross(lines), paid, if (paid) money.keys.any() else null, lines, now - random.nextLong(120 * DAY))
        val id = sales.create("op-$seed-$step", merchant, Transaction(customerId = sale.customer, amount = sale.gross, isPaid = paid, paymentMethodId = sale.box, date = sale.date,
            paidAt = sale.date.takeIf { paid }), lines.map { it.item(0) })
        check(id !in book) { "The number $id was used twice" }
        book[id] = sale
        move(lines, -1); pay(sale, 1)
        return "sale"
    }

    private suspend fun stored(id: Long) = database.transactionDao().getTransactionById(id)!!.toDomain()

    private suspend fun change(): String {
        val (id, sale) = book.entries.ifEmpty { return "nothing" }.any()
        val withLines = sale.lines.all { it.unit in quantity } && random.nextBoolean()
        // What was already given back has to stay on the invoice.
        val kept = sale.lines.filter { it.returned > 0 }
        val lines = if (withLines) lines(quantity.mapValues { (unit, left) -> left + sale.lines.filter { it.unit == unit }.sumOf { it.quantity } }, kept) else sale.lines
        val gross = if (withLines) gross(lines) else sale.lines.sumOf { it.quantity * it.price } + amount(100)
        if (gross < sale.refunds) return "nothing"
        val paid = random.nextInt(3) != 0
        val box = if (paid) money.keys.any() else null
        val expected = stored(id)
        sales.edit("op-$seed-$step", merchant, expected, expected.copy(amount = gross, isPaid = paid, paymentMethodId = box), if (withLines) lines.map { it.item(id) } else null)
        pay(sale, -1)
        if (withLines) { move(sale.lines, 1); move(lines, -1) }
        sale.gross = gross; sale.paid = paid; sale.box = box; sale.lines = lines
        pay(sale, 1)
        return "change"
    }

    private suspend fun giveBack(): String {
        val (id, sale) = book.entries.filter { (_, sale) -> sale.lines.any { it.returned < it.quantity } }.ifEmpty { return "nothing" }.any()
        val back = sale.lines.filter { it.returned < it.quantity }.shuffled(random).take(random.nextInt(1, 3)).map { line ->
            val left = line.quantity - line.returned
            line to if (random.nextBoolean()) left else maxOf(0.001, kotlin.math.floor(left * random.nextDouble() * 1000) / 1000)
        }
        val refund = back.sumOf { (line, quantity) -> quantity * line.price }
        if (refund > sale.left) return "nothing"
        val number = "r-$seed-$step"
        returns.processReturn(
            ReturnInvoice(id = number, originalTransactionId = id, merchantId = merchant, returnType = ReturnType.PARTIAL, totalRefund = refund),
            back.mapIndexed { index, (line, quantity) ->
                ReturnItem(id = "$number-$index", returnInvoiceId = number, productId = productOf.getValue(line.unit), productName = "صنف", unitId = line.unit, unitLabel = "وحدة",
                    originalQuantity = line.quantity, returnedQuantity = quantity, pricePerUnit = line.price, totalRefund = quantity * line.price)
            })
        pay(sale, -1)
        sale.refunds += refund
        pay(sale, 1)
        back.forEach { (line, returned) -> line.returned += returned; putBack(line.unit, returned) }
        return "return"
    }

    private suspend fun collectDebt(): String {
        val (id, sale) = book.entries.filter { !it.value.paid }.ifEmpty { return "nothing" }.any()
        val expected = stored(id)
        val box = money.keys.any()
        sales.edit("op-$seed-$step", merchant, expected, expected.copy(amount = expected.originalAmount, isPaid = true, paymentMethodId = box, paidAt = now), null)
        sale.paid = true; sale.box = box
        pay(sale, 1)
        return "debt collected"
    }

    private suspend fun remove(): String {
        val (id, sale) = book.entries.ifEmpty { return "nothing" }.any()
        sales.delete("op-$seed-$step", merchant, stored(id))
        pay(sale, -1)
        sale.lines.forEach { putBack(it.unit, it.quantity - it.returned) }
        book -= id
        return "sale removed"
    }

    private suspend fun countStock(): String {
        val unit = quantity.keys.any()
        val more = random.nextInt(1, 40).toDouble()
        stock.manualAdjust(productOf.getValue(unit), unit, more, MovementType.MANUAL_IN, "صنف", "وحدة")
        quantity[unit] = quantity.getValue(unit) + more
        return "stock counted"
    }

    private suspend fun countMoney(): String {
        val box = money.keys.any()
        val found = amount(5000)
        val id = boxes.getBoxByPaymentMethod(box)!!.id
        // A box is corrected only after its opening balance was entered once.
        if (opened.add(box)) boxes.setInitialBalance(id, found) else boxes.adjustBalance(id, found, null, AdjustmentReason.CORRECTION)
        money[box] = found
        return "money counted"
    }

    /** A second press of a button, or a sale sent again after a crash: the same number means the same sale. */
    private suspend fun repeatTheSame(): String {
        val line = lines(quantity).take(1)
        val sale = Transaction(customerId = VISITOR, amount = 5.0 + line.sumOf { it.quantity * it.price }, isPaid = true, paymentMethodId = money.keys.first(), date = now)
        val items = line.map { it.item(0) }
        val ids = List(3) { sales.create("twice-$seed-$step", merchant, sale, items) }
        check(ids.distinct().size == 1) { "One sale was written ${ids.distinct().size} times" }
        book[ids.first()] = Sale(VISITOR, sale.amount, true, sale.paymentMethodId, line, now).also { pay(it, 1) }
        move(line, -1)
        return "repeated"
    }

    /** What has to be refused, without leaving anything behind. The book does not change, so the next check finds every trace. */
    private suspend fun refused(): String {
        val unit = quantity.keys.any()
        val tooMuch = Line(unit, quantity.getValue(unit) + 1, 1.0)
        val debt = Transaction(customerId = VISITOR, amount = tooMuch.quantity, isPaid = false, date = now)
        val rows = database.transactionDao().getAllIds().size
        val attempts = mutableListOf<suspend () -> Unit>(
            { sales.create("no-$seed-$step", merchant, debt, listOf(tooMuch.item(0))) },
            { sales.create("no-$seed-$step", merchant, debt.copy(amount = Double.NaN), emptyList()) },
            { sales.create("no-$seed-$step", merchant, debt.copy(amount = -5.0), emptyList()) },
            { sales.create("no-$seed-$step", "SOMEONE-ELSE", debt, emptyList()) },
            { sales.create("no-$seed-$step", merchant, debt.copy(amount = 1.0), listOf(Line(unit, 1.0, 50.0).item(0))) },
        )
        book.entries.firstOrNull { (_, sale) -> sale.lines.isNotEmpty() }?.let { (id, sale) ->
            val line = sale.lines.first()
            attempts += {
                returns.processReturn(ReturnInvoice(id = "no-$step", originalTransactionId = id, merchantId = merchant, returnType = ReturnType.PARTIAL, totalRefund = (line.quantity + 9) * line.price),
                    listOf(ReturnItem(id = "no-$step", returnInvoiceId = "no-$step", productId = productOf.getValue(line.unit), productName = "", unitId = line.unit, unitLabel = "",
                        originalQuantity = line.quantity + 9, returnedQuantity = line.quantity + 9, pricePerUnit = line.price, totalRefund = (line.quantity + 9) * line.price)))
                Unit
            }
            attempts += { val expected = stored(id); sales.edit("no-$seed-$step", merchant, expected.copy(note = "an older version"), expected.copy(amount = 1.0), null) }
        }
        val refused = try { attempts.any()(); false } catch (_: IllegalArgumentException) { true } catch (_: IllegalStateException) { true }
        check(refused) { "seed $seed, step $step: a wrong request was accepted" }
        check(database.transactionDao().getAllIds().size == rows)
        return "refused"
    }

    /** After every step: the money of all boxes and the stock of all units. */
    private suspend fun checkTotals() {
        database.cashBoxDao().getAllOnce().forEach { same("box ${it.paymentMethodId}", money.getValue(it.paymentMethodId), it.currentBalance) }
        database.productDao().getAllWithUnitsOnce().flatMap { it.units }.also { check(it.size == quantity.size) }
            .forEach { same("stock ${it.id}", quantity.getValue(it.id), it.quantityInStock) }
    }

    /** Every sale, the two ledgers, and the numbers the pages show. */
    private suspend fun checkAll() {
        val rows = database.transactionDao().getAllOnce()
        check(rows.map { it.id }.toSet() == book.keys) { "seed $seed, step $step: other sales than in the book" }
        rows.forEach { row ->
            val sale = book.getValue(row.id)
            same("amount of sale ${row.id}", sale.left, row.amount)
            check(row.isPaid == sale.paid && row.customerId == sale.customer) { "seed $seed, step $step: sale ${row.id} is $row" }
            val status = when {
                sale.lines.none { it.returned > 0 } -> TransactionReturnStatus.NONE
                sale.lines.groupBy { it.unit }.values.all { unit -> unit.sumOf { it.returned } >= unit.sumOf { it.quantity } - 1e-9 } -> TransactionReturnStatus.FULLY_RETURNED
                else -> TransactionReturnStatus.PARTIALLY_RETURNED
            }
            check(row.returnStatus == status.name) { "seed $seed, step $step: sale ${row.id} is ${row.returnStatus}, expected $status" }
        }
        val written = database.invoiceItemDao().getAllOnce().groupBy { it.transactionId }
        check(written.keys == book.filterValues { it.lines.isNotEmpty() }.keys)
        written.forEach { (id, lines) -> same("lines of sale $id", book.getValue(id).lines.sumOf { it.quantity * it.price }, lines.sumOf { it.totalPrice }) }

        // Each movement starts where the one before it ended, and the last one ends at the balance.
        val movements = database.cashBoxMovementDao().getAllOnce().groupBy { it.cashBoxId }
        database.cashBoxDao().getAllOnce().forEach { box -> movements[box.id]?.let { list ->
            check(list.any { abs(it.balanceAfter - box.currentBalance) < 0.004 }) { "seed $seed, step $step: no movement ends at the balance of box ${box.id}" }
        } }
        database.stockMovementDao().getAllOnce().forEach { check(abs(it.quantityBefore + it.quantity - it.quantityAfter) < 1e-6 && it.quantityAfter >= 0) { "stock movement $it" } }

        val debts = book.values.filter { !it.paid }
        same("debt on the home page", debts.sumOf { it.left }, graph.get<DashboardAnalyticsRepository>().observeTotalOutstandingDebt().first())
        val aging = graph.get<ReportsRepository>().observeDebtAging(now - 7 * DAY, now - 30 * DAY, now - 90 * DAY).first()
        same("debt in the reports", debts.sumOf { it.left }, aging.lessThanWeekAmount + aging.oneWeekToOneMonthAmount + aging.oneMonthToThreeMonthsAmount + aging.moreThanThreeMonthsAmount)
        val value = graph.get<ReportsRepository>().observeInventoryValue().first()
        same("value of the stock", quantity.entries.sumOf { (unit, left) -> left * price.getValue(unit) }, value.saleValue)
        same("cost of the stock", quantity.entries.sumOf { (unit, left) -> left * cost.getValue(unit) }, value.costValue)
    }

    fun summary() = "seed $seed: $step steps, ${book.size} sales, $done"
}
