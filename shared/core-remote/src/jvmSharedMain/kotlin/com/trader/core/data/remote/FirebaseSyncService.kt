package com.trader.core.data.remote

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.channels.ProducerScope
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import com.google.firebase.database.ValueEventListener
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.PaymentMethod
import com.trader.core.domain.model.PaymentType
import com.trader.core.domain.model.Transaction as AppTransaction
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.SubscriptionStatus
import com.trader.core.domain.model.ReturnInvoice
import com.trader.core.domain.model.ReturnItem
import com.trader.core.domain.model.ReturnType
import com.trader.core.domain.model.TransactionReturnStatus
import com.trader.core.domain.model.Employee
import com.trader.core.domain.model.EmployeeRole
import com.trader.core.domain.model.CashBox
import com.trader.core.domain.model.CashBoxMovement
import com.trader.core.domain.model.CashBoxMovementType
import com.trader.core.domain.model.SyncStatus
import com.trader.salesmanager.ui.settings.backup.BackupPayload
import java.util.UUID

class FirebaseSyncService(private val db: FirebaseDatabase = FirebaseDatabase.getInstance()) : ActivationRemote, SyncRemote {

    /** What each listener heard last. */
    private val newest = ConcurrentHashMap<ProducerScope<*>, List<*>>()

    private fun <T> ProducerScope<List<T>>.sendNewest(list: List<T>) {
        newest[this] = list
        trySend(list)
    }

    /** The listener that sent [list] has heard something newer, which is on its way. */
    fun isOutdated(list: List<*>): Boolean = newest.values.none { it === list }

    private fun Any?.asLong(): Long? = when (this) {
        is Long -> this; is Int -> toLong(); is Double -> toLong(); is String -> toLongOrNull(); else -> null
    }

    private fun Any?.asDouble(): Double? = when (this) {
        is Double -> this; is Long -> toDouble(); is Int -> toDouble(); is String -> toDoubleOrNull(); else -> null
    }

    private class NonfiniteFinancialSnapshot : IllegalArgumentException("Nonfinite financial snapshot")

    private fun Map<*, *>.requireFiniteFields(fields: Set<String>) {
        for (field in fields) {
            // Preserve absent optional fields and existing legacy coercions. A parsed
            // NaN/Infinity must never enter a monetary or quantity replacement batch.
            val number = this[field].asDouble()
            if (number != null && !number.isFinite()) throw NonfiniteFinancialSnapshot()
        }
    }

    private fun DataSnapshot.requireFiniteFinancials(fields: Set<String>, nestedReturns: Boolean = false): DataSnapshot {
        for (child in children) {
            val row = child.value as? Map<*, *> ?: continue
            row.requireFiniteFields(fields)
            if (nestedReturns) {
                val items = when (val raw = row["items"]) {
                    is Map<*, *> -> raw.values
                    is List<*> -> raw
                    else -> emptyList<Any>()
                }
                for (raw in items) (raw as? Map<*, *>)?.requireFiniteFields(RETURN_ITEM_FINANCIAL_FIELDS)
            }
        }
        return this
    }

    /** Cached Tasks can complete without suspension, so check both sides of the read. */
    private suspend fun Query.snapshotWhileActive(): DataSnapshot {
        currentCoroutineContext().ensureActive()
        val snapshot = answered(LIST_MILLIS) { get().await() }
        currentCoroutineContext().ensureActive()
        return snapshot
    }

    override suspend fun validateCodeDetailed(code: String): ValidationResult {
        if (FreeUse.isFree(code)) return ValidationResult.NotFound
        return try {
            val snap = withTimeoutOrNull(8_000) {
                db.reference.child(PATH_ACTIVATION_CODES).child(code).snapshotWhileActive()
            } ?: return ValidationResult.NetworkError

            if (!snap.exists()) return ValidationResult.NotFound

            val status = snap.codeStatus() ?: return ValidationResult.NotFound

            when (status) {
                "ACTIVE" -> ValidationResult.Active
                "DISABLED" -> ValidationResult.Disabled
                "EXPIRED" -> ValidationResult.Expired
                else -> ValidationResult.NotFound
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            ValidationResult.NetworkError
        }
    }

    override fun observeSubscriptionRequestStatus(merchantCode: String): Flow<SubscriptionStatus> = listenTo(merchantCode) {
        val nodeReference = db.getReference(PATH_SUBSCRIPTION_REQUESTS).child(merchantCode)

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val latestRequest = snapshot.children.lastOrNull()
                val statusString = latestRequest?.child(KEY_STATUS)?.getValue(String::class.java)

                val status = runCatching {
                    SubscriptionStatus.valueOf(statusString ?: "")
                }.getOrDefault(SubscriptionStatus.PENDING)

                trySend(status)
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        nodeReference.addValueEventListener(listener)
        awaitClose {
            nodeReference.removeEventListener(listener)
        }
    }

    override fun observeCurrentSession(merchantCode: String, sessionId: String): Flow<Boolean> = listenTo(merchantCode) {
        val ref = db.reference
            .child("merchants")
            .child(merchantCode)
            .child("sessions")
            .child(sessionId)

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.exists())
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        runCatching { ref.addValueEventListener(listener) }
            .onFailure { close(it) }

        awaitClose {
            runCatching { ref.removeEventListener(listener) }
        }
    }

    suspend fun fetchMerchantActivationData(merchantCode: String): DataSnapshot {
        return answered { db.getReference(PATH_ACTIVATION_CODES).child(merchantCode).get().await() }
    }

    override suspend fun validateCode(code: String): Boolean =
        validateCodeDetailed(code) == ValidationResult.Active

    override suspend fun getCodeStatus(code: String): String? {
        if (FreeUse.isFree(code)) return "ACTIVE" // nobody can close it
        return try {
            val snap = withTimeoutOrNull(8_000) {
                db.reference.child(PATH_ACTIVATION_CODES).child(code).snapshotWhileActive()
            } ?: return null

            if (!snap.exists()) return "DELETED"

            val status = snap.codeStatus() ?: return "DELETED"

            when (status) {
                "ACTIVE" -> "ACTIVE"
                "DISABLED" -> "DISABLED"
                "EXPIRED" -> "EXPIRED"
                else -> "DELETED"
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun fetchAllData(merchantCode: String): MerchantData {
        if (FreeUse.isFree(merchantCode)) return MerchantData(emptyList(), emptyList(), emptyList())
        val root = db.reference.child("merchants").child(merchantCode)

        val customers = try {
            root.child("customers").snapshotWhileActive().children.mapNotNull { snap ->
                val m = snap.value as? Map<*, *> ?: return@mapNotNull null
                Customer(
                    id = m["id"].asLong() ?: snap.key?.toLongOrNull() ?: return@mapNotNull null,
                    name = m["name"] as? String ?: return@mapNotNull null,
                    phone = m["phone"] as? String ?: "",
                    createdAt = m["createdAt"].asLong() ?: System.currentTimeMillis()
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emptyList()
        }

        val paymentMethods = try {
            root.child("payment_methods").snapshotWhileActive().children.mapNotNull { snap ->
                val m = snap.value as? Map<*, *> ?: return@mapNotNull null
                PaymentMethod(
                    id = m["id"].asLong() ?: snap.key?.toLongOrNull() ?: return@mapNotNull null,
                    name = m["name"] as? String ?: return@mapNotNull null,
                    type = runCatching {
                        PaymentType.valueOf(m["type"] as? String ?: "")
                    }.getOrDefault(PaymentType.OTHER)
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emptyList()
        }

        val transactions = try {
            root.child("transactions").snapshotWhileActive().requireFiniteFinancials(TRANSACTION_FINANCIAL_FIELDS).children.mapNotNull { snap ->
                val m = snap.value as? Map<*, *> ?: return@mapNotNull null
                AppTransaction(
                    id = m["id"].asLong() ?: snap.key?.toLongOrNull() ?: return@mapNotNull null,
                    customerId = m["customerId"].asLong() ?: return@mapNotNull null,
                    amount = m["amount"].asDouble() ?: return@mapNotNull null,
                    originalAmount = m["originalAmount"].asDouble() ?: m["amount"].asDouble() ?: 0.0,
                    returnStatus = runCatching {
                        TransactionReturnStatus.valueOf(m["returnStatus"] as? String ?: "NONE")
                    }.getOrDefault(TransactionReturnStatus.NONE),
                    isPaid = m["isPaid"] as? Boolean ?: false,
                    paymentType = runCatching { PaymentType.valueOf(m["paymentType"] as? String ?: "DEBT") }.getOrDefault(PaymentType.DEBT),
                    paymentMethodId = m["paymentMethodId"].asLong(),
                    note = m["note"] as? String ?: "",
                    date = m["date"].asLong() ?: System.currentTimeMillis(),
                    paidAt = m["paidAt"].asLong(),
                    hasItems = m["hasItems"] as? Boolean ?: false,
                    dueDate = m["dueDate"].asLong(),
                    reminderEnabled = m["reminderEnabled"] as? Boolean ?: true
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (invalid: NonfiniteFinancialSnapshot) {
            // Reject the complete staged download; never turn rejected money into
            // an empty family which a repository could interpret as deletion.
            throw invalid
        } catch (e: Exception) {
            emptyList()
        }

        val invoiceItems = try {
            root.child("invoice_items").snapshotWhileActive().requireFiniteFinancials(INVOICE_FINANCIAL_FIELDS).children.mapNotNull { snap ->
                val m = snap.value as? Map<*, *> ?: return@mapNotNull null
                InvoiceItem(
                    id = m["id"] as? String ?: return@mapNotNull null,
                    transactionId = m["transactionId"].asLong() ?: return@mapNotNull null,
                    productId = m["productId"] as? String ?: "",
                    productName = m["productName"] as? String ?: "",
                    unitId = m["unitId"] as? String ?: "",
                    unitLabel = m["unitLabel"] as? String ?: "",
                    quantity = m["quantity"].asDouble() ?: 0.0,
                    pricePerUnit = m["pricePerUnit"].asDouble() ?: 0.0,
                    totalPrice = m["totalPrice"].asDouble() ?: 0.0,
                    merchantId = merchantCode
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (invalid: NonfiniteFinancialSnapshot) {
            // Reject the complete staged download; never turn rejected money into
            // an empty family which a repository could interpret as deletion.
            throw invalid
        } catch (e: Exception) {
            emptyList()
        }

        val returns = try {
            root.child("return_invoices").snapshotWhileActive().requireFiniteFinancials(RETURN_FINANCIAL_FIELDS, nestedReturns = true).children.mapNotNull { snap ->
                val m = snap.value as? Map<*, *> ?: return@mapNotNull null
                val invoiceId = m["id"] as? String ?: snap.key ?: return@mapNotNull null
                val originalTxId = m["originalTransactionId"].asLong() ?: m["transactionId"].asLong() ?: return@mapNotNull null

                val invoice = ReturnInvoice(
                    id = invoiceId,
                    originalTransactionId = originalTxId,
                    merchantId = merchantCode,
                    returnType = runCatching {
                        ReturnType.valueOf(m["returnType"] as? String ?: "")
                    }.getOrDefault(ReturnType.PARTIAL),
                    totalRefund = m["totalRefund"].asDouble() ?: 0.0,
                    note = m["note"] as? String ?: "",
                    createdAt = m["createdAt"].asLong() ?: System.currentTimeMillis()
                )

                val itemsRaw = m["items"]
                val itemsIterable = when (itemsRaw) {
                    is Map<*, *> -> itemsRaw.values
                    is List<*> -> itemsRaw.filterNotNull()
                    else -> emptyList<Any>()
                }

                val items = itemsIterable.mapNotNull { itemRaw ->
                    val im = itemRaw as? Map<*, *> ?: return@mapNotNull null
                    val pId = im["productId"] as? String ?: ""

                    val matchedInvoiceItem = invoiceItems.firstOrNull {
                        it.transactionId == originalTxId && it.productId == pId
                    }

                    val fallbackUnitId = matchedInvoiceItem?.unitId ?: ""
                    val finalUnitId = im["unitId"] as? String ?: fallbackUnitId

                    val fallbackOrigQty = matchedInvoiceItem?.quantity ?: 0.0
                    val finalOrigQty = im["originalQuantity"].asDouble() ?: fallbackOrigQty

                    if (finalUnitId.isEmpty()) return@mapNotNull null

                    ReturnItem(
                        id = im["id"] as? String ?: UUID.randomUUID().toString(),
                        returnInvoiceId = invoiceId,
                        productId = pId,
                        productName = im["productName"] as? String ?: matchedInvoiceItem?.productName ?: "",
                        unitId = finalUnitId,
                        unitLabel = im["unitLabel"] as? String ?: matchedInvoiceItem?.unitLabel ?: "",
                        originalQuantity = finalOrigQty,
                        returnedQuantity = im["returnedQty"].asDouble() ?: im["returnedQuantity"].asDouble() ?: 0.0,
                        costPricePerUnit = im["costPricePerUnit"].asDouble() ?: 0.0,
                        lostProfit = im["lostProfit"].asDouble() ?: 0.0,
                        pricePerUnit = im["pricePerUnit"].asDouble() ?: matchedInvoiceItem?.pricePerUnit ?: 0.0,
                        totalRefund = im["totalRefund"].asDouble() ?: 0.0
                    )
                }
                Pair(invoice, items)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (invalid: NonfiniteFinancialSnapshot) {
            // Reject the complete staged download; never turn rejected money into
            // an empty family which a repository could interpret as deletion.
            throw invalid
        } catch (e: Exception) {
            emptyList()
        }

        val cashBoxes = try {
            root.child("cash_boxes").snapshotWhileActive().requireFiniteFinancials(CASH_FINANCIAL_FIELDS).children.mapNotNull { snap ->
                snap.toCashBox(merchantCode)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (invalid: NonfiniteFinancialSnapshot) {
            // Reject the complete staged download; never turn rejected money into
            // an empty family which a repository could interpret as deletion.
            throw invalid
        } catch (e: Exception) {
            emptyList()
        }

        val cashBoxMovements = try {
            root.child("cash_box_movements").snapshotWhileActive().requireFiniteFinancials(CASH_MOVEMENT_FINANCIAL_FIELDS).children.mapNotNull { snap ->
                snap.toCashBoxMovement(merchantCode)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (invalid: NonfiniteFinancialSnapshot) {
            // Reject the complete staged download; never turn rejected money into
            // an empty family which a repository could interpret as deletion.
            throw invalid
        } catch (e: Exception) {
            emptyList()
        }

        currentCoroutineContext().ensureActive()
        return MerchantData(customers, transactions, paymentMethods, returns, invoiceItems, cashBoxes, cashBoxMovements)
    }

    private fun DataSnapshot.toCashBoxMovement(merchantCode: String): CashBoxMovement? {
        val m = value as? Map<*, *> ?: return null
        return CashBoxMovement(
            id = m["id"] as? String ?: key ?: return null,
            cashBoxId = m["cashBoxId"] as? String ?: return null,
            paymentMethodName = m["paymentMethodName"] as? String ?: "",
            type = runCatching {
                CashBoxMovementType.valueOf(m["type"] as? String ?: "")
            }.getOrDefault(CashBoxMovementType.MANUAL_ADJUSTMENT),
            amountDelta = m["amountDelta"].asDouble() ?: 0.0,
            balanceAfter = m["balanceAfter"].asDouble() ?: 0.0,
            note = m["note"] as? String ?: "",
            relatedTransactionId = m["relatedTransactionId"].asLong(),
            createdAt = m["createdAt"].asLong() ?: System.currentTimeMillis(),
            merchantId = merchantCode,
            syncStatus = SyncStatus.SYNCED
        )
    }

    private fun DataSnapshot.toCashBox(merchantCode: String): CashBox? {
        val m = value as? Map<*, *> ?: return null
        val paymentMethodId = m["paymentMethodId"].asLong() ?: key?.toLongOrNull() ?: return null
        return CashBox(
            id = m["id"] as? String ?: key ?: return null,
            paymentMethodId = paymentMethodId,
            paymentMethodName = m["paymentMethodName"] as? String ?: "",
            currentBalance = m["currentBalance"].asDouble() ?: 0.0,
            initialBalance = m["initialBalance"].asDouble() ?: 0.0,
            initialBalanceSetAt = m["initialBalanceSetAt"].asLong(),
            merchantId = merchantCode,
            updatedAt = m["updatedAt"].asLong() ?: System.currentTimeMillis(),
            syncStatus = SyncStatus.SYNCED
        )
    }

    override fun observeCashBoxes(merchantCode: String): Flow<List<CashBox>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("cash_boxes")
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                try {
                    snap.requireFiniteFinancials(CASH_FINANCIAL_FIELDS)
                } catch (invalid: NonfiniteFinancialSnapshot) {
                    close(SellerRealtimeException(DatabaseError.OPERATION_FAILED, invalid))
                    return
                }
                sendNewest(snap.children.mapNotNull { child ->
                    runCatching { child.toCashBox(merchantCode) }.getOrNull()
                })
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    /** قراءة صندوق واحد — تُستخدم قبل الإنشاء التلقائي حتى لا نمسح رصيداً موجوداً عن بُعد */
    override suspend fun fetchCashBox(merchantCode: String, boxId: String): CashBox? {
        if (FreeUse.isFree(merchantCode)) return null
        val row = db.reference.child("merchants").child(merchantCode).child("cash_boxes").child(boxId)
        val snap = answered { row.get().await() }
        return snap.toCashBox(merchantCode)
    }

    override suspend fun pushCashBox(merchantCode: String, box: CashBox) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("cash_boxes")
            .child(box.id)
            .let { answered { it.setValue(box.toRemote()).await() } }
    }

    /**
     * Adds a box that the server does not have. Of any other only the name is changed: its money belongs to every device of
     * the shop, and arrives with the sales and corrections. Returns what the server has.
     */
    suspend fun uploadCashBox(merchantCode: String, box: CashBox): CashBox {
        if (FreeUse.isFree(merchantCode)) return box
        val row = db.reference.child("merchants").child(merchantCode).child("cash_boxes").child(box.id)
        return answered {
            row.change { data -> if (data.value == null) data.value = box.toRemote() else data.child("paymentMethodName").value = box.paymentMethodName }
        }.toCashBox(merchantCode) ?: box
    }

    /** Another device deleted this sale. Without a trace of that nobody knows why the server does not have it. */
    suspend fun isDeletedSale(merchantCode: String, id: Long): Boolean {
        if (FreeUse.isFree(merchantCode)) return false
        val shop = db.reference.child("merchants").child(merchantCode)
        return answered { shop.child("_sale_heads").child(id.toString()).get().await() }.exists() &&
            !answered { shop.child("transactions").child(id.toString()).get().await() }.exists()
    }

    /** Null: nobody knows, because the sale was sent before there was a queue, without a word about its lines. */
    suspend fun isSaleWithoutLines(merchantCode: String, id: Long): Boolean? {
        if (FreeUse.isFree(merchantCode)) return null
        val shop = db.reference.child("merchants").child(merchantCode)
        if (!answered { shop.child("_sale_heads").child(id.toString()).get().await() }.exists()) return null
        return answered { shop.child("transactions").child(id.toString()).get().await() }.child("hasItems").value == false
    }

    override suspend fun deleteCashBox(merchantCode: String, boxId: String) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("cash_boxes")
            .child(boxId).removeValue().await()
    }

    override fun observeCashBoxMovements(merchantCode: String): Flow<List<CashBoxMovement>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("cash_box_movements")
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                try {
                    snap.requireFiniteFinancials(CASH_MOVEMENT_FINANCIAL_FIELDS)
                } catch (invalid: NonfiniteFinancialSnapshot) {
                    close(SellerRealtimeException(DatabaseError.OPERATION_FAILED, invalid))
                    return
                }
                sendNewest(snap.children.mapNotNull { child ->
                    runCatching { child.toCashBoxMovement(merchantCode) }.getOrNull()
                })
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    override suspend fun pushCashBoxMovement(merchantCode: String, movement: CashBoxMovement) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("cash_box_movements")
            .child(movement.id)
            .let { answered { it.setValue(movement.toRemote()).await() } }
    }

    override suspend fun deleteCashBoxMovements(merchantCode: String, cashBoxId: String) {
        if (FreeUse.isFree(merchantCode)) return
        val ref = db.reference.child("merchants").child(merchantCode).child("cash_box_movements")
        val snap = answered(LIST_MILLIS) { ref.orderByChild("cashBoxId").equalTo(cashBoxId).get().await() }
        snap.children.forEach { it.ref.removeValue().await() }
    }

    override fun observeCustomers(merchantCode: String): Flow<List<Customer>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("customers")
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                sendNewest(snap.children.mapNotNull { child ->
                    val m = child.value as? Map<*, *> ?: return@mapNotNull null
                    runCatching {
                        Customer(
                            id = m["id"].asLong() ?: child.key?.toLongOrNull() ?: return@mapNotNull null,
                            name = m["name"] as? String ?: return@mapNotNull null,
                            phone = m["phone"] as? String ?: "",
                            createdAt = m["createdAt"].asLong() ?: System.currentTimeMillis()
                        )
                    }.getOrNull()
                })
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    override fun observeTransactions(merchantCode: String): Flow<List<AppTransaction>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("transactions")
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                try {
                    snap.requireFiniteFinancials(TRANSACTION_FINANCIAL_FIELDS)
                } catch (invalid: NonfiniteFinancialSnapshot) {
                    close(SellerRealtimeException(DatabaseError.OPERATION_FAILED, invalid))
                    return
                }
                sendNewest(snap.children.mapNotNull { child ->
                    val m = child.value as? Map<*, *> ?: return@mapNotNull null
                    runCatching {
                        AppTransaction(
                            id = m["id"].asLong() ?: child.key?.toLongOrNull() ?: return@mapNotNull null,
                            customerId = m["customerId"].asLong() ?: return@mapNotNull null,
                            amount = m["amount"].asDouble() ?: return@mapNotNull null,
                            originalAmount = m["originalAmount"].asDouble() ?: m["amount"].asDouble() ?: 0.0,
                            returnStatus = runCatching {
                                TransactionReturnStatus.valueOf(m["returnStatus"] as? String ?: "NONE")
                            }.getOrDefault(TransactionReturnStatus.NONE),
                            isPaid = m["isPaid"] as? Boolean ?: false,
                            paymentType = runCatching { PaymentType.valueOf(m["paymentType"] as? String ?: "DEBT") }.getOrDefault(PaymentType.DEBT),
                            paymentMethodId = m["paymentMethodId"].asLong(),
                            note = m["note"] as? String ?: "",
                            date = m["date"].asLong() ?: System.currentTimeMillis(),
                            paidAt = m["paidAt"].asLong(),
                            hasItems = m["hasItems"] as? Boolean ?: false,
                            dueDate = m["dueDate"].asLong(),
                            reminderEnabled = m["reminderEnabled"] as? Boolean ?: true
                        )
                    }.getOrNull()
                })
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    override fun observePaymentMethods(merchantCode: String): Flow<List<PaymentMethod>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("payment_methods")
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                sendNewest(snap.children.mapNotNull { child ->
                    val m = child.value as? Map<*, *> ?: return@mapNotNull null
                    runCatching {
                        PaymentMethod(
                            id = m["id"].asLong() ?: child.key?.toLongOrNull() ?: return@mapNotNull null,
                            name = m["name"] as? String ?: return@mapNotNull null,
                            type = runCatching {
                                PaymentType.valueOf(m["type"] as? String ?: "")
                            }.getOrDefault(PaymentType.OTHER)
                        )
                    }.getOrNull()
                })
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    override fun observeInvoiceItems(merchantCode: String): Flow<List<InvoiceItem>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("invoice_items")
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                try {
                    snap.requireFiniteFinancials(INVOICE_FINANCIAL_FIELDS)
                } catch (invalid: NonfiniteFinancialSnapshot) {
                    close(SellerRealtimeException(DatabaseError.OPERATION_FAILED, invalid))
                    return
                }
                sendNewest(snap.children.mapNotNull { child ->
                    val m = child.value as? Map<*, *> ?: return@mapNotNull null
                    runCatching {
                        InvoiceItem(
                            id = m["id"] as? String ?: return@mapNotNull null,
                            transactionId = m["transactionId"].asLong() ?: return@mapNotNull null,
                            productId = m["productId"] as? String ?: return@mapNotNull null,
                            productName = m["productName"] as? String ?: "",
                            unitId = m["unitId"] as? String ?: return@mapNotNull null,
                            unitLabel = m["unitLabel"] as? String ?: "",
                            quantity = m["quantity"].asDouble() ?: return@mapNotNull null,
                            pricePerUnit = m["pricePerUnit"].asDouble() ?: 0.0,
                            totalPrice = m["totalPrice"].asDouble() ?: 0.0,
                            merchantId = merchantCode
                        )
                    }.getOrNull()
                })
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    override fun observeReturnInvoices(merchantCode: String): Flow<List<Pair<ReturnInvoice, List<ReturnItem>>>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("return_invoices")
        val turns = AtomicInteger()
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                try {
                    snap.requireFiniteFinancials(RETURN_FINANCIAL_FIELDS, nestedReturns = true)
                } catch (invalid: NonfiniteFinancialSnapshot) {
                    close(SellerRealtimeException(DatabaseError.OPERATION_FAILED, invalid))
                    return
                }
                // The lines are read for each list, and a later answer may belong to an earlier list.
                val turn = turns.incrementAndGet()
                launch {
                    val invoiceItemsSnap = runCatching {
                        answered(LIST_MILLIS) { db.reference.child("merchants").child(merchantCode).child("invoice_items").get().await() }
                    }.getOrNull()
                    try {
                        invoiceItemsSnap?.requireFiniteFinancials(INVOICE_FINANCIAL_FIELDS)
                    } catch (invalid: NonfiniteFinancialSnapshot) {
                        close(SellerRealtimeException(DatabaseError.OPERATION_FAILED, invalid))
                        return@launch
                    }

                    val invoiceItems = invoiceItemsSnap?.children?.mapNotNull { itemSnap ->
                        val m = itemSnap.value as? Map<*, *> ?: return@mapNotNull null
                        InvoiceItem(
                            id = m["id"] as? String ?: return@mapNotNull null,
                            transactionId = m["transactionId"].asLong() ?: return@mapNotNull null,
                            productId = m["productId"] as? String ?: "",
                            productName = m["productName"] as? String ?: "",
                            unitId = m["unitId"] as? String ?: "",
                            unitLabel = m["unitLabel"] as? String ?: "",
                            quantity = m["quantity"].asDouble() ?: 0.0,
                            pricePerUnit = m["pricePerUnit"].asDouble() ?: 0.0,
                            totalPrice = m["totalPrice"].asDouble() ?: 0.0,
                            merchantId = merchantCode
                        )
                    } ?: emptyList()

                    val linesOf = invoiceItems.groupBy { it.transactionId }

                    val returns = snap.children.mapNotNull { child ->
                        val m = child.value as? Map<*, *> ?: return@mapNotNull null
                        val invoiceId = m["id"] as? String ?: child.key ?: return@mapNotNull null
                        val originalTxId = m["originalTransactionId"].asLong() ?: m["transactionId"].asLong() ?: return@mapNotNull null

                        val invoice = ReturnInvoice(
                            id = invoiceId,
                            originalTransactionId = originalTxId,
                            merchantId = merchantCode,
                            returnType = runCatching { ReturnType.valueOf(m["returnType"] as? String ?: "") }.getOrDefault(ReturnType.PARTIAL),
                            totalRefund = m["totalRefund"].asDouble() ?: 0.0,
                            note = m["note"] as? String ?: "",
                            createdAt = m["createdAt"].asLong() ?: System.currentTimeMillis()
                        )

                        val itemsRaw = m["items"]
                        val itemsIterable = when (itemsRaw) {
                            is Map<*, *> -> itemsRaw.values
                            is List<*> -> itemsRaw.filterNotNull()
                            else -> emptyList<Any>()
                        }

                        val items = itemsIterable.mapNotNull { itemRaw ->
                            val im = itemRaw as? Map<*, *> ?: return@mapNotNull null
                            val pId = im["productId"] as? String ?: ""

                            val matchedInvoiceItem = linesOf[originalTxId]?.firstOrNull { it.productId == pId }
                            val finalUnitId = im["unitId"] as? String ?: matchedInvoiceItem?.unitId ?: ""
                            val finalOrigQty = im["originalQuantity"].asDouble() ?: matchedInvoiceItem?.quantity ?: 0.0

                            if (finalUnitId.isEmpty()) return@mapNotNull null

                            ReturnItem(
                                id = im["id"] as? String ?: UUID.randomUUID().toString(),
                                returnInvoiceId = invoiceId,
                                productId = pId,
                                productName = im["productName"] as? String ?: matchedInvoiceItem?.productName ?: "",
                                unitId = finalUnitId,
                                unitLabel = im["unitLabel"] as? String ?: matchedInvoiceItem?.unitLabel ?: "",
                                originalQuantity = finalOrigQty,
                                returnedQuantity = im["returnedQty"].asDouble() ?: im["returnedQuantity"].asDouble() ?: 0.0,
                                costPricePerUnit = im["costPricePerUnit"].asDouble() ?: 0.0,
                                lostProfit = im["lostProfit"].asDouble() ?: 0.0,
                                pricePerUnit = im["pricePerUnit"].asDouble() ?: matchedInvoiceItem?.pricePerUnit ?: 0.0,
                                totalRefund = im["totalRefund"].asDouble() ?: 0.0
                            )
                        }
                        Pair(invoice, items)
                    }
                    if (turn == turns.get()) sendNewest(returns)
                }
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    override suspend fun pushCustomer(merchantCode: String, c: Customer) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("customers")
            .child(c.id.toString())
            .setValue(c.toRemote()).await()
    }

    override suspend fun deleteCustomer(merchantCode: String, id: Long) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("customers").child(id.toString()).removeValue().await()
    }

    override suspend fun pushTransaction(merchantCode: String, t: AppTransaction) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("transactions")
            .child(t.id.toString())
            .setValue(t.toRemote()).await()
    }

    /** Only the customer of a sale that the server has; everything else of it belongs to the queue of the sales. */
    suspend fun pushSaleCustomer(merchantCode: String, saleId: Long, customerId: Long) {
        if (FreeUse.isFree(merchantCode)) return
        val sale = db.reference.child("merchants").child(merchantCode).child("transactions").child(saleId.toString())
        if (answered { sale.get().await() }.exists()) answered { sale.child("customerId").setValue(customerId).await() }
    }

    override suspend fun pushReturnInvoice(merchantCode: String, returnInvoice: ReturnInvoice, items: List<ReturnItem>) {
        if (FreeUse.isFree(merchantCode)) return
        withTimeout(8_000) {
            val ref = db.reference.child("merchants").child(merchantCode).child("return_invoices").child(returnInvoice.id)
            ref.setValue(returnInvoice.toRemote(merchantCode, items)).await()
        }
    }

    override suspend fun deleteTransaction(merchantCode: String, id: Long) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("transactions").child(id.toString()).removeValue().await()
    }

    override suspend fun pushPaymentMethod(merchantCode: String, m: PaymentMethod) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("payment_methods")
            .child(m.id.toString()).setValue(m.toRemote()).await()
    }

    override suspend fun deletePaymentMethod(merchantCode: String, id: Long) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference.child("merchants").child(merchantCode).child("payment_methods").child(id.toString()).removeValue().await()
    }

    override suspend fun pushInvoiceItems(merchantCode: String, items: List<InvoiceItem>) {
        if (FreeUse.isFree(merchantCode)) return
        val ref = db.reference.child("merchants").child(merchantCode).child("invoice_items")
        items.forEach { item ->
            ref.child(item.id).setValue(item.toRemote()).await()
        }
    }

    override suspend fun deleteInvoiceItemsForTransaction(merchantCode: String, transactionId: Long) {
        if (FreeUse.isFree(merchantCode)) return
        val ref = db.reference.child("merchants").child(merchantCode).child("invoice_items")
        val snap = answered(LIST_MILLIS) { ref.orderByChild("transactionId").equalTo(transactionId.toDouble()).get().await() }
        snap.children.forEach {
            it.ref.removeValue().await()
        }
    }

    override suspend fun revokeSession(merchantCode: String, sessionId: String) {
        if (FreeUse.isFree(merchantCode)) return
        db.reference
            .child("merchants")
            .child(merchantCode)
            .child("sessions")
            .child(sessionId)
            .removeValue()
            .await()
    }

    override fun observeEmployees(merchantCode: String): Flow<List<Employee>> = listenTo(merchantCode) {
        val ref = db.reference.child("merchants").child(merchantCode).child("employees")
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                sendNewest(snap.children.mapNotNull { child ->
                    val m = child.value as? Map<*, *> ?: return@mapNotNull null
                    runCatching {
                        Employee(
                            id = m["id"] as? String ?: child.key ?: return@mapNotNull null,
                            merchantId = merchantCode,
                            name = m["name"] as? String ?: return@mapNotNull null,
                            pinCode = m["pinCode"] as? String ?: return@mapNotNull null,
                            role = runCatching {
                                EmployeeRole.valueOf(m["role"] as? String ?: "")
                            }.getOrDefault(EmployeeRole.CASHIER),
                            createdAt = m["createdAt"].asLong() ?: System.currentTimeMillis()
                        )
                    }.getOrNull()
                })
            }
            override fun onCancelled(error: DatabaseError) {
                close(SellerRealtimeException(error.code, error.toException()))
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener); newest.remove(this) }
    }

    override suspend fun pushEmployee(merchantCode: String, e: Employee) {
        if (FreeUse.isFree(merchantCode)) return
        runCatching {
            db.reference.child("merchants").child(merchantCode).child("employees")
                .child(e.id)
                .setValue(e.toRemote()).await()
        }
    }

    override suspend fun deleteEmployee(merchantCode: String, employeeId: String) {
        if (FreeUse.isFree(merchantCode)) return
        runCatching {
            db.reference.child("merchants").child(merchantCode).child("employees")
                .child(employeeId).removeValue().await()
        }
    }

    /**
     * True if nobody worked in this account yet. What every account starts with does not count: the visitor, the first
     * manager, the first payment methods and their unused boxes. Throws when the server does not answer.
     */
    suspend fun isEmptyAccount(merchantCode: String): Boolean {
        val root = db.reference.child("merchants").child(merchantCode)
        if (WORK_FAMILIES.any { root.child(it).limitToFirst(1).snapshotWhileActive().exists() }) return false
        return root.child("customers").limitToFirst(2).snapshotWhileActive().children.none { it.key != "-1" } &&
            root.child("employees").limitToFirst(2).snapshotWhileActive().children.none { it.key != "admin_$merchantCode" } &&
            root.child("payment_methods").snapshotWhileActive().children.none { it.child("name").value !in FIRST_PAYMENT_METHODS } &&
            root.child("cash_boxes").snapshotWhileActive().children.none {
                it.child("currentBalance").value.asDouble() != 0.0 || it.child("initialBalanceSetAt").value != null
            }
    }

    /** True if every sale of the account is one of [payload], as after an [uploadLedger] whose answer was lost. */
    suspend fun holdsOnly(merchantCode: String, payload: BackupPayload): Boolean {
        val ours = payload.transactions.associate { it.id to it.date }
        return db.reference.child("merchants").child(merchantCode).child("transactions").snapshotWhileActive().children
            .all { ours[it.key?.toLongOrNull()] == it.child("date").value.asLong() }
    }

    /** Writes everything but the catalogue in one step: the account gets all of it or nothing. */
    suspend fun uploadLedger(merchantCode: String, payload: BackupPayload) {
        val returned = payload.returnItems.map { it.toDomain() }.groupBy { it.returnInvoiceId }
        val rows = buildMap<String, Any> {
            payload.customers.filter { it.id != -1L }.forEach { put("customers/${it.id}", it.toDomain().toRemote()) }
            payload.paymentMethods.forEach { put("payment_methods/${it.id}", it.toDomain().toRemote()) }
            payload.transactions.forEach { put("transactions/${it.id}", it.toDomain().toRemote()) }
            payload.invoiceItems.forEach { put("invoice_items/${it.id}", it.toDomain().toRemote()) }
            payload.returnInvoices.forEach { put("return_invoices/${it.id}", it.toDomain().toRemote(merchantCode, returned[it.id].orEmpty())) }
            payload.cashBoxes.forEach { put("cash_boxes/${it.id}", it.toDomain().toRemote()) }
            payload.cashBoxMovements.forEach { put("cash_box_movements/${it.id}", it.toDomain().toRemote()) }
            payload.employees.forEach { put("employees/${it.id}", it.toDomain().toRemote()) }
        }
        db.reference.child("merchants").child(merchantCode).updateChildren(rows).await()
    }

    companion object {
        private val WORK_FAMILIES = listOf("transactions", "invoice_items", "return_invoices", "cash_box_movements")
        private val FIRST_PAYMENT_METHODS = setOf<Any?>("كاش", "بنك", "محفظة")
        private val TRANSACTION_FINANCIAL_FIELDS = setOf("amount", "originalAmount")
        private val INVOICE_FINANCIAL_FIELDS = setOf("quantity", "pricePerUnit", "totalPrice")
        private val RETURN_FINANCIAL_FIELDS = setOf("totalRefund")
        private val RETURN_ITEM_FINANCIAL_FIELDS = setOf("originalQuantity", "returnedQty", "returnedQuantity", "pricePerUnit", "costPricePerUnit", "lostProfit", "totalRefund")
        private val CASH_FINANCIAL_FIELDS = setOf("currentBalance", "initialBalance")
        private val CASH_MOVEMENT_FINANCIAL_FIELDS = setOf("amountDelta", "balanceAfter")

        private const val PATH_SUBSCRIPTION_REQUESTS = "subscription_requests"
        private const val PATH_ACTIVATION_CODES = "activation_codes"
        private const val KEY_STATUS = "status"
    }
}
