package com.trader.core.data.repository

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseException
import com.google.firebase.firestore.FirebaseFirestore
import com.trader.core.data.remote.CloudinaryUploader
import com.trader.core.domain.model.SubscriptionRequest
import com.trader.core.domain.model.SubscriptionStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The admin's list of requests is written by applications that did not sign in. */
class SubscriptionRequestsTest {
    @Before fun firebase() { mockkStatic(FirebaseFirestore::class); every { FirebaseFirestore.getInstance() } returns mockk() }
    @After fun clean() = unmockkStatic(FirebaseFirestore::class)

    private fun merchant(code: String, vararg rows: () -> SubscriptionRequest?): DataSnapshot = mockk {
        every { key } returns code
        every { children } returns rows.map { row -> mockk<DataSnapshot> { every { getValue(SubscriptionRequest::class.java) } answers { row() } } }
    }

    @Test fun oneUnreadableRowDoesNotHideTheRequestsOfTheOthers() {
        val all = mockk<DataSnapshot> { every { children } returns listOf(
            merchant("BROKEN", { throw DatabaseException("Can't convert object of type java.lang.String") }, { null }),
            merchant("SHOP-A", { SubscriptionRequest(merchantCode = "SHOP-A", requestedAt = 5) }, { SubscriptionRequest(merchantCode = "SHOP-A", status = SubscriptionStatus.APPROVED.name) }),
            merchant("SHOP-B", { SubscriptionRequest(merchantCode = "SHOP-B", requestedAt = 9) }),
        ) }
        assertEquals(listOf("SHOP-B", "SHOP-A"), FirebaseSubscriptionRepositoryImpl(mockk()).pendingRequests(all).map { it.merchantCode })
    }

    @Test fun aRequestCannotNameAnotherMerchant() {
        val all = mockk<DataSnapshot> { every { children } returns listOf(merchant("SHOP-A", { SubscriptionRequest(merchantCode = "SHOP-B", requestedAt = 5) })) }
        assertTrue(FirebaseSubscriptionRepositoryImpl(mockk()).pendingRequests(all).isEmpty())
    }

    @Test fun onlyReceiptsThatTheApplicationUploadedAreOpened() {
        assertTrue(CloudinaryUploader.isReceipt("https://res.cloudinary.com/degdkjohf/image/upload/v1/receipts/a.jpg"))
        listOf("", "http://res.cloudinary.com/degdkjohf/image/upload/a.jpg", "https://res.cloudinary.com/other/image/upload/a.jpg", "https://example.com/a.jpg",
            "https://res.cloudinary.com@example.com/degdkjohf/image/upload/a.jpg", "file:///data/data/x", "content://x",
            "https://res.cloudinary.com/degdkjohf/image/upload/../../../other/image/upload/a.jpg", "https://res.cloudinary.com/degdkjohf/image/upload/%2e%2e/fetch/a.jpg",
            "https://res.cloudinary.com/degdkjohf/image/upload/l_fetch:aHR0cHM6Ly9leGFtcGxlLmNvbQ/a.jpg", "https://res.cloudinary.com/degdkjohf/image/upload/a.jpg?x=1").forEach { assertFalse(it, CloudinaryUploader.isReceipt(it)) }
    }
}
