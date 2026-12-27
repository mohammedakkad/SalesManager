package com.trader.salesmanager.ui.settings.backup

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.trader.core.data.local.db.AppDatabase
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** `desktop-backup-fixture.smbk` was exported by the desktop build of the shared backup code. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],manifest=Config.NONE,application=Application::class)
class DesktopBackupRestoreTest {
    private val context:Context=ApplicationProvider.getApplicationContext()
    private lateinit var db:AppDatabase
    @Before fun open() { db=Room.inMemoryDatabaseBuilder(context,AppDatabase::class.java).allowMainThreadQueries().build() }
    @After fun close() { db.close() }

    @Test fun aDesktopBackupRestoresOnAndroid()=runTest {
        val bytes=checkNotNull(javaClass.getResourceAsStream("/desktop-backup-fixture.smbk")).use { it.readBytes() }
        val manager=BackupManager(context,db,"fixture")
        manager.restorePayload(manager.parseBackupFromBytes(bytes,"fixture-password".toCharArray()))

        assertEquals("عميل تجريبي",db.customerDao().getCustomerById(7)?.name)
        val sale=db.transactionDao().getTransactionById(8)!!
        assertEquals(75.5,sale.amount,0.0);assertEquals(100.0,sale.originalAmount!!,0.0)
        assertEquals("PARTIALLY_RETURNED",sale.returnStatus)
        assertEquals(10.25,db.productDao().getAllWithUnitsOnce().single().units.single().price,0.0)
        assertEquals(75.0,db.invoiceItemDao().getAllOnce().single().totalPrice,0.0)
        assertEquals(50L,db.saleOperationDao().allForMerchant("fixture").single().transactionId)
    }
}
