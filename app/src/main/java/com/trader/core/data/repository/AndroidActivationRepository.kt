package com.trader.core.data.repository

import android.content.Context
import com.trader.core.data.local.appDataStore
import com.trader.core.data.local.dao.*
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.domain.repository.MerchantDataGate

/** The shared sign-in on Android's settings store. */
@Suppress("FunctionName")
fun ActivationRepositoryImpl(
    context: Context,
    firebaseService: FirebaseSyncService,
    customerDao: CustomerDao,
    transactionDao: TransactionDao,
    paymentMethodDao: PaymentMethodDao,
    productDao: ProductDao,
    productFirestoreService: ProductFirestoreService,
    returnDao: ReturnDao,
    invoiceItemDao: InvoiceItemDao,
    cashBoxDao: CashBoxDao,
    cashBoxMovementDao: CashBoxMovementDao,
    outboxDatabase: AppDatabase? = null,
    dataGate: MerchantDataGate = MerchantDataGate.SingleDatabase,
) = ActivationRepositoryImpl(
    context.appDataStore, firebaseService, customerDao, transactionDao, paymentMethodDao, productDao,
    productFirestoreService, returnDao, invoiceItemDao, cashBoxDao, cashBoxMovementDao, outboxDatabase, dataGate
)
