package com.trader.core.data.local.db

import com.trader.core.data.local.entity.CustomerEntity
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class DesktopTransactionTest {
    private val root = kotlin.io.path.createTempDirectory("desktop-tx").toFile()
    private val db = openDesktopDatabase(File(root, DESKTOP_DB_FILE))

    @AfterTest fun cleanUp() { db.close(); root.deleteRecursively() }

    @Test fun committedWorkIsVisibleAndTheResultIsReturned() = runBlocking {
        val id = db.inTransaction { db.customerDao().insertCustomer(CustomerEntity(name = "first")) }
        assertEquals("first", db.customerDao().getCustomerById(id)?.name)
    }

    @Test fun aFailureRollsBackEveryWriteOfTheBlock() = runBlocking {
        var id = 0L
        assertFailsWith<IllegalStateException> {
            db.inTransaction<Unit> {
                id = db.customerDao().insertCustomer(CustomerEntity(name = "lost"))
                error("boom")
            }
        }
        assertNull(db.customerDao().getCustomerById(id))
    }

    @Test fun aFailureInANestedTransactionRollsBackTheOuterOne() = runBlocking {
        var id = 0L
        assertFailsWith<IllegalStateException> {
            db.inTransaction<Unit> {
                id = db.customerDao().insertCustomer(CustomerEntity(name = "outer"))
                db.inTransaction<Unit> { error("inner") }
            }
        }
        assertNull(db.customerDao().getCustomerById(id))
    }
}
