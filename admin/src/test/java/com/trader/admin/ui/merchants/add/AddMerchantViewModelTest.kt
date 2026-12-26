package com.trader.admin.ui.merchants.add

import android.app.Application
import com.google.android.gms.tasks.Tasks
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.trader.core.domain.repository.MerchantAdminRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AddMerchantViewModelTest {
    private val written = mutableMapOf<String, Any?>()

    private fun node(path: String): DatabaseReference = mockk {
        every { child(any()) } answers { node("$path/${firstArg<String>()}") }
        every { setValue(any()) } answers { written[path] = firstArg(); Tasks.forResult(null) }
    }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(FirebaseDatabase::class)
        val root = node("")
        every { FirebaseDatabase.getInstance() } returns mockk { every { reference } returns root }
    }

    @After fun tearDown() { unmockkStatic(FirebaseDatabase::class); Dispatchers.resetMain() }

    /** The seller application signs in with this entry, and reads its status. */
    @Test fun theCodeOfANewMerchantIsActive() {
        val repository = mockk<MerchantAdminRepository> { coEvery { addMerchant(any()) } returns "id" }
        val model = AddMerchantViewModel(repository)
        model.updateName("مخبز السلام"); model.updatePhone("0590000000"); model.save()
        val code = model.state.value.generatedCode
        assertTrue(model.state.value.isSaved)
        assertEquals(mapOf<String, Any?>("/activation_codes/$code" to mapOf("status" to "ACTIVE")), written)
    }
}
