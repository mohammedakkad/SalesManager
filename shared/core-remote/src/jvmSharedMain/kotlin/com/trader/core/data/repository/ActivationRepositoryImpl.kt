package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import com.trader.core.data.local.db.inTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.datastore.preferences.core.*
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.trader.core.data.local.dao.*
import com.trader.core.data.local.entity.*
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.MerchantData
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.domain.model.MerchantStatus
import com.trader.core.domain.repository.ActivationRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import com.trader.core.domain.model.StartupStatus
import com.trader.core.data.remote.ValidationResult
import com.trader.core.domain.model.SyncStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi

class ActivationRepositoryImpl(
    private val store: DataStore<Preferences>,
    private val firebaseService: FirebaseSyncService,
    private val customerDao: CustomerDao,
    private val transactionDao: TransactionDao,
    private val paymentMethodDao: PaymentMethodDao,
    private val productDao: ProductDao,
    private val productFirestoreService: ProductFirestoreService,
    private val returnDao: ReturnDao,
    private val invoiceItemDao: InvoiceItemDao,
    private val cashBoxDao: CashBoxDao,
    private val cashBoxMovementDao: CashBoxMovementDao,
    private val outboxDatabase: com.trader.core.data.local.db.AppDatabase? = null,
    private val dataGate: MerchantDataGate = MerchantDataGate.SingleDatabase,
) : ActivationRepository {

    private val realtimeDb = FirebaseDatabase.getInstance().reference

    override suspend fun validateCode(code: String) = firebaseService.validateCode(code)

    override suspend fun validateCodeDetailed(code: String): ValidationResult =
        firebaseService.validateCodeDetailed(code)

    override suspend fun isActivated() =
        store.data.map {
            it[IS_ACTIVATED] ?: false
        }.first()

    override suspend fun getMerchantCode() =
        store.data.map {
            it[MERCHANT_CODE] ?: ""
        }.first()

    override fun observeMerchantCode(): Flow<String> =
        store.data.map {
            it[MERCHANT_CODE] ?: ""
        }.distinctUntilChanged()

    override suspend fun saveActivationStatus(activated: Boolean, code: String) {
        // Signing in while another merchant's database is open would write this merchant's data into it.
        if (activated && code.isNotEmpty()) check(dataGate.isOpenFor(code)) { "Restart before signing in" }
        var alreadyHere = false
        store.edit {
            it[IS_ACTIVATED] = activated
            it[MERCHANT_CODE] = code
            if (activated && code.isNotEmpty()) {
                alreadyHere = it[FreeDataMoveImpl.JUST_MOVED] == true
                it.remove(FreeDataMoveImpl.JUST_MOVED)
                it[FreeDataMoveImpl.FREE_USE_ENDED] = true
            }
        }
        if (activated && code.isNotEmpty() && !alreadyHere) {
            fetchAndStoreAllData(code)
        }
    }

    override suspend fun deactivate() {
        store.edit {
            it[IS_ACTIVATED] = false
            it[MERCHANT_CODE] = ""
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeMerchantStatus(): Flow<MerchantStatus?> =
        observeMerchantCode()
            .distinctUntilChanged()
            .flatMapLatest { code ->
                if (code.isBlank()) {
                    flowOf(null)
                } else if (FreeUse.isFree(code)) {
                    flowOf(MerchantStatus.ACTIVE)
                } else {
                    callbackFlow {
                        val ref = realtimeDb.child(PATH_ACTIVATION_CODES).child(code)
                        val listener = object : ValueEventListener {
                            override fun onDataChange(snapshot: DataSnapshot) {
                                if (!snapshot.exists()) {
                                    trySend(null)
                                    return
                                }
                                val statusStr = snapshot.child(FIELD_STATUS).getValue(String::class.java)
                                if (statusStr == null) {
                                    trySend(null)
                                    return
                                }
                                val status = when (statusStr.uppercase()) {
                                    STATUS_ACTIVE -> MerchantStatus.ACTIVE
                                    STATUS_DISABLED -> MerchantStatus.DISABLED
                                    STATUS_EXPIRED -> MerchantStatus.EXPIRED
                                    else -> null
                                }
                                trySend(status)
                            }

                            override fun onCancelled(error: DatabaseError) {}
                        }
                        ref.addValueEventListener(listener)
                        awaitClose { ref.removeEventListener(listener) }
                    }
                }
            }

    private suspend fun fetchAndStoreAllData(code: String) {
        outboxDatabase?.let {
            try { importSellerSnapshot(it,code) }
            catch(cancelled:CancellationException) { throw cancelled }
            catch(error:Exception) {
                // Preserve best-effort activation API behavior after the complete cache transaction rolls back.
                android.util.Log.w("SellerActivation","Snapshot import rolled back: ${error.javaClass.simpleName}")
            }
            return
        }

        // Unversioned bulk snapshots cannot supersede managed local sale history or tombstones.
        if (outboxDatabase?.saleOutboxDao()?.hasHistoryFor(code) == true) return
        val data = try {
            firebaseService.fetchAllData(code)
        } catch (e: Exception) {
            return
        }

        data.customers.forEach {
            runCatching {
                customerDao.insertCustomer(CustomerEntity.fromDomain(it))
            }
        }
        data.paymentMethods.forEach {
            runCatching {
                paymentMethodDao.insertPaymentMethod(PaymentMethodEntity.fromDomain(it))
            }
        }

        val transactionIdsWithItems = data.invoiceItems
            .map { it.transactionId }
            .toSet()

        data.transactions.forEach { transaction ->
            runCatching {
                val correctedTransaction = transaction.copy(
                    hasItems = transaction.id in transactionIdsWithItems
                )
                transactionDao.insertTransaction(TransactionEntity.fromDomain(correctedTransaction))
            }
        }

        fetchProductsAndUnits(code)

        data.invoiceItems.forEach { item ->
            runCatching {
                invoiceItemDao.insertInvoiceItem(
                    InvoiceItemEntity(
                        id = item.id,
                        transactionId = item.transactionId,
                        productId = item.productId,
                        productName = item.productName,
                        unitId = item.unitId,
                        unitLabel = item.unitLabel,
                        quantity = item.quantity,
                        pricePerUnit = item.pricePerUnit,
                        totalPrice = item.totalPrice,
                        merchantId = code,
                        syncStatus = "SYNCED"
                    )
                )
            }
        }

        data.returns.forEach { (invoice, items) ->
            runCatching {
                returnDao.insertReturnWithItems(
                    invoice.copy(syncStatus = SyncStatus.SYNCED).toEntity(),
                    items.map { it.toEntity() }
                )
            }
        }

        // ✅ الصناديق — تُجلب مرة واحدة عند التفعيل (نفس نمط باقي البيانات)
        data.cashBoxes.forEach { box ->
            runCatching {
                cashBoxDao.upsert(
                    CashBoxEntity.fromDomain(
                        box.copy(merchantId = code, syncStatus = SyncStatus.SYNCED)
                    )
                )
            }
        }

        data.cashBoxMovements.forEach { movement ->
            runCatching {
                cashBoxMovementDao.insert(
                    CashBoxMovementEntity.fromDomain(
                        movement.copy(merchantId = code, syncStatus = SyncStatus.SYNCED)
                    )
                )
            }
        }

        runCatching { transactionDao.recalculateHasItems() }
    }

    /** Seller only: stage network data first, then fence and commit the complete local snapshot. */
    private suspend fun importSellerSnapshot(db:com.trader.core.data.local.db.AppDatabase,code:String) {
        if(getMerchantCode()!=code || !isActivated() || db.saleOutboxDao().hasHistoryFor(code)) return
        val data:MerchantData
        val catalog:List<Pair<com.trader.core.domain.model.Product,List<com.trader.core.domain.model.ProductUnit>>>
        try {
            data=firebaseService.fetchAllData(code)
            catalog=productFirestoreService.fetchAllProducts(code).map { product ->
                product to productFirestoreService.fetchUnitsForProduct(code,product.id)
            }
        } catch(cancelled:CancellationException) { throw cancelled }
        catch(error:Exception) { return }
        db.inTransaction {
            // A sale, tombstone, logout or account switch may have committed while the network was pending.
            if(getMerchantCode()!=code || !isActivated() || db.saleOutboxDao().hasHistoryFor(code)) return@inTransaction
            data.customers.forEach { customerDao.insertCustomer(CustomerEntity.fromDomain(it)) }
            data.paymentMethods.forEach { paymentMethodDao.insertPaymentMethod(PaymentMethodEntity.fromDomain(it)) }
            val itemTransactions=data.invoiceItems.map { it.transactionId }.toSet()
            // Older versions removed a customer without telling the server that the sales moved to the visitor.
            // One such sale must not fail the import of the whole shop.
            val people=data.customers.map { it.id }.toSet()+VISITOR
            data.transactions.forEach { sale ->
                val known=if(sale.customerId in people) sale else sale.copy(customerId=VISITOR,syncStatus=SyncStatus.PENDING)
                transactionDao.insertTransaction(TransactionEntity.fromDomain(known.copy(hasItems=sale.id in itemTransactions)))
            }
            catalog.forEach { (product,units) ->
                productDao.insertProduct(product.toEntity());productDao.insertUnits(units.map { it.toEntity() })
            }
            data.invoiceItems.forEach { item ->
                invoiceItemDao.insertInvoiceItem(InvoiceItemEntity(item.id,item.transactionId,item.productId,item.productName,
                    item.unitId,item.unitLabel,item.quantity,item.pricePerUnit,item.totalPrice,code,"SYNCED"))
            }
            data.returns.forEach { (invoice,items) ->
                returnDao.insertReturnWithItems(invoice.copy(syncStatus=SyncStatus.SYNCED).toEntity(),items.map { it.toEntity() })
            }
            data.cashBoxes.forEach { cashBoxDao.upsert(CashBoxEntity.fromDomain(it.copy(merchantId=code,syncStatus=SyncStatus.SYNCED))) }
            data.cashBoxMovements.forEach { cashBoxMovementDao.insert(CashBoxMovementEntity.fromDomain(it.copy(merchantId=code,syncStatus=SyncStatus.SYNCED))) }
            transactionDao.recalculateHasItems()
            check(getMerchantCode()==code && isActivated()) { "Activation changed during local import" }
            currentCoroutineContext().ensureActive()
        }
    }

    private suspend fun fetchProductsAndUnits(code: String) = runCatching {
        productFirestoreService.fetchAllProducts(code).forEach { product ->
            val units = productFirestoreService.fetchUnitsForProduct(code, product.id)
            productDao.insertProduct(product.toEntity())
            productDao.insertUnits(units.map { it.toEntity() })
        }
    }

    override suspend fun verifyStatusOnStartup(): StartupStatus {
        val code = getMerchantCode()
        if (code.isBlank() || !isActivated()) {
            return StartupStatus.NOT_ACTIVATED
        }
        if (FreeUse.isFree(code)) return StartupStatus.FREE

        return when (firebaseService.validateCodeDetailed(code)) {
            ValidationResult.Active -> StartupStatus.ACTIVE
            ValidationResult.Disabled -> StartupStatus.DISABLED
            ValidationResult.Expired -> StartupStatus.EXPIRED
            ValidationResult.NotFound -> StartupStatus.DELETED
            ValidationResult.NetworkError -> StartupStatus.OFFLINE
        }
    }

    override suspend fun isSelfRegistered(): Boolean = FreeUse.isFree(getMerchantCode())

    override suspend fun registerFree() {
        check(dataGate.isOpenFor(FreeUse.MERCHANT)) { "Restart before starting free use" }
        store.edit {
            it[IS_ACTIVATED] = true
            it[MERCHANT_CODE] = FreeUse.MERCHANT
            it.remove(FreeDataMoveImpl.FREE_USE_ENDED)
        }
    }

    companion object {
        private const val VISITOR = -1L
        private const val PATH_ACTIVATION_CODES = "activation_codes"
        private const val FIELD_STATUS = "status"
        private const val STATUS_ACTIVE = "ACTIVE"
        private const val STATUS_DISABLED = "DISABLED"
        private const val STATUS_EXPIRED = "EXPIRED"

        private val MERCHANT_CODE = stringPreferencesKey(MERCHANT_CODE_PREFERENCE)
        private val IS_ACTIVATED = booleanPreferencesKey("is_activated")
    }
}
