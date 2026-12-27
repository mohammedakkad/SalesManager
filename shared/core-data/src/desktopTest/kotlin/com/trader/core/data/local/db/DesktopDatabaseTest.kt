package com.trader.core.data.local.db

import com.trader.core.data.local.entity.CustomerEntity
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class DesktopDatabaseTest {
    private val root = kotlin.io.path.createTempDirectory("desktop-db").toFile()
    private val file = File(root, "nested/$DESKTOP_DB_FILE")

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    @Test fun firstRunCreatesTheFileWithTheInitialRows() = runBlocking {
        val db = openDesktopDatabase(file)
        try {
            assertEquals(listOf("بنك", "كاش", "محفظة"), db.paymentMethodDao().getAllPaymentMethods().first().map { it.name }.sorted())
            assertEquals("زبون زائر", db.customerDao().getCustomerById(-1)?.name)
            assertTrue(file.isFile)
        } finally {
            db.close()
        }
    }

    @Test fun dataSurvivesCloseAndReopenWithoutDuplicatingTheInitialRows() = runBlocking {
        val first = openDesktopDatabase(file)
        val id = first.customerDao().insertCustomer(CustomerEntity(name = "عميل"))
        first.close()
        val second = openDesktopDatabase(file)
        try {
            assertEquals("عميل", second.customerDao().getCustomerById(id)?.name)
            assertEquals(3, second.paymentMethodDao().getAllPaymentMethods().first().size)
        } finally {
            second.close()
        }
    }

    @Test fun dataDirectoryFollowsTheOperatingSystemConvention() {
        val windows = desktopDataDirectory({ if (it == "APPDATA") "C:/Users/u/AppData/Roaming" else null }, "C:/Users/u")
        assertEquals(File("C:/Users/u/AppData/Roaming", "SalesManager"), windows)
        assertEquals(File("/data", "SalesManager"), desktopDataDirectory({ if (it == "XDG_DATA_HOME") "/data" else null }, "/home/u"))
        assertEquals(File(File("/home/u", ".local/share"), "SalesManager"), desktopDataDirectory({ null }, "/home/u"))
    }
}
