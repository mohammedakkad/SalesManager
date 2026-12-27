package com.trader.salesmanager.ui.coverage

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.core.domain.model.Customer
import com.trader.core.domain.repository.ProductRepository
import com.trader.salesmanager.ui.customers.list.*
import com.trader.salesmanager.ui.inventory.addedit.*
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The application draws behind the system bars, so a docked button has to keep clear of them and of the keyboard itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33])
class DockedActionInsetsUiTest:OfflineSellerUiTest() {
    private fun composeView(view:View):View?=if(view is ViewRootForTest) view else
        (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { composeView(group.getChildAt(it)) } }
    private fun system(buttons:Int,keyboard:Int) {
        ui.runOnUiThread {
            val insets=WindowInsetsCompat.Builder()
                .setInsets(Type.navigationBars(),Insets.of(0,0,0,buttons)).setVisible(Type.navigationBars(),true)
                .setInsets(Type.ime(),Insets.of(0,0,0,keyboard)).setVisible(Type.ime(),keyboard>0).build()
            ViewCompat.dispatchApplyWindowInsets(checkNotNull(composeView(activity.window.decorView)),insets)
        }
        ui.waitForIdle()
    }
    /** Pixels between the bottom of the node and the bottom of the window. */
    private fun room(node:SemanticsNodeInteraction)=
        ui.onRoot().fetchSemanticsNode().boundsInRoot.bottom-node.fetchSemanticsNode().boundsInRoot.bottom

    @Test fun theSaveButtonOfTheProductFormMovesAboveTheSystemButtonsAndTheKeyboard() {
        val repo=mockk<ProductRepository>(relaxed=true);coEvery { repo.saveProduct(any(),any(),any()) } returns "saved"
        val vm=owned(AddEditProductViewModel(repo))
        show { AddEditProductScreen(onNavigateUp={},viewModel=vm) }
        ui.onNode(hasSetTextAction() and hasText("اسم الصنف *")).performTextReplacement("قهوة")
        ui.runOnIdle { vm.updateUnitPrice(0,"25.5") }
        val save=ui.onNode(hasText("إضافة الصنف") and hasClickAction())
        val plain=room(save)
        system(buttons=48,keyboard=0);assertEquals(plain+48,room(save),1f)
        system(buttons=48,keyboard=200);assertEquals(plain+200,room(save),1f)
        save.assertIsDisplayed().performClick();coVerify(exactly=1) { repo.saveProduct(any(),any(),any()) }
        system(buttons=48,keyboard=0);assertEquals(plain+48,room(save),1f)
    }
    @Test fun theFloatingAddButtonStaysAboveTheSystemButtonsAndTheKeyboard() {
        val vm=mockk<CustomersViewModel>(relaxed=true);var adds=0
        every { vm.uiState } returns MutableStateFlow(CustomersUiState(customers=listOf(Customer(7,"ليلى"))))
        every { vm.deleteConfirm } returns MutableStateFlow(null)
        show { CustomersScreen({},{},{adds++},viewModel=vm) }
        val add=ui.onNodeWithContentDescription("إضافة زبون")
        val plain=room(add)
        system(buttons=48,keyboard=0);assertEquals(plain+48,room(add),1f)
        system(buttons=48,keyboard=200);assertEquals(plain+200,room(add),1f)
        add.assertIsDisplayed().performClick();assertEquals(1,adds)
    }
    @Test fun spaceAlreadyKeptByThePageIsNotAddedTwice() {
        show {
            Box(Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom=48.dp)).imePadding(),contentAlignment=Alignment.BottomCenter) {
                BottomActionBar { Text("حفظ") }
            }
        }
        val label=ui.onNodeWithText("حفظ");val plain=room(label)
        val density=activity.resources.displayMetrics.density
        system(buttons=(48*density).toInt(),keyboard=0);assertEquals(plain,room(label),1f)
        system(buttons=(48*density).toInt(),keyboard=(200*density).toInt());assertEquals(plain+152*density,room(label),1f)
    }
}
