package com.trader.salesmanager.ui.activation

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import com.trader.salesmanager.ui.start.ReceiptMark
import com.trader.salesmanager.ui.start.StartFrame
import com.trader.salesmanager.ui.start.StartGreen
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.free.FreeMove
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.free.FREE_START_NEEDS_CONNECTION
import com.trader.salesmanager.ui.free.LocalPlan
import com.trader.salesmanager.ui.free.digits
import com.trader.salesmanager.ui.theme.appColors

@Composable
fun ActivationScreen(
    onActivated: () -> Unit,
    onFreeUse: () -> Unit,
    viewModel: ActivationViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) { viewModel.resumeInterruptedSignIn() }

    LaunchedEffect(uiState.isSuccess) {
        if (uiState.isSuccess) onActivated()
    }

    LaunchedEffect(uiState.error, uiState.showNoInternetSnackbar, uiState.freeStart) {
        val message = when {
            uiState.showNoInternetSnackbar -> "لا يوجد اتصال بالإنترنت."
            uiState.freeStart == FreeStart.NEEDS_CONNECTION -> FREE_START_NEEDS_CONNECTION
            else -> uiState.error ?: return@LaunchedEffect
        }
        snackbarHostState.showSnackbar(message)
        viewModel.onSnackbarShown()
    }

    // The sheet moves with the keyboard; the mark gives up its room.
    Box(Modifier.fillMaxSize().background(StartGreen).imePadding()) {
        StartFrame(picture = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ReceiptMark({ 1f }, { 1f }, Modifier.size(104.dp))
                Spacer(Modifier.height(20.dp))
                Text("مدير المبيعات", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                Text("إدارة مبيعاتك بذكاء وسهولة", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(0.8f))
            }
        }) {
            uiState.move?.let { move ->
                MoveOutcome(move, viewModel::onMoveRead)
                return@StartFrame
            }
            Text("أدخل كود التفعيل", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "تحصل عليه من الإدارة، وتدخله مرة واحدة على هذا الجهاز.",
                style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = uiState.code,
                onValueChange = viewModel::updateCode,
                label = { Text("كود التفعيل") },
                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                singleLine = true,
                enabled = !uiState.isLoading,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.activate() }),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = viewModel::activate,
                enabled = !uiState.isLoading && uiState.code.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill, contentColor = Color.White)
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = appColors.textSecondary, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    when {
                        uiState.isOpening -> "جاري فتح حسابك..."
                        uiState.isLoading -> "جاري التحقق..."
                        else -> "تفعيل التطبيق"
                    }, style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onFreeUse,
                enabled = !uiState.isLoading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    if (LocalPlan.current.isFree) "العودة إلى الاستخدام المجاني" else "الاستخدام المجاني",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        // At the top: on a phone the button to try again is at the bottom.
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.TopCenter).safeDrawingPadding())
    }
}

/** The account is open; this says where the data of free use is now. */
@Composable
private fun ColumnScope.MoveOutcome(move: FreeMove, onRead: () -> Unit) {
    val moved = move as? FreeMove.Moved
    Text(
        if (moved != null) "انتقلت بياناتك إلى حسابك" else "في حسابك بيانات سابقة",
        style = MaterialTheme.typography.headlineMedium
    )
    Spacer(Modifier.height(4.dp))
    Text(
        if (moved != null) "كل ما كتبته في الاستخدام المجاني محفوظ الآن في حسابك على الخادم."
        else "لذلك لم نخلط بها بيانات الاستخدام المجاني. بقيت كما هي على هذا الجهاز، وتجدها إن سجّلت الخروج وعدت إلى الاستخدام المجاني.",
        style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary
    )
    Spacer(Modifier.height(20.dp))
    if (moved != null) {
        listOf("العمليات" to moved.sales, "الزبائن" to moved.customers, "الأصناف" to moved.products).forEach { (name, count) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(digits(count), style = MaterialTheme.typography.titleMedium)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    PrimaryButton("متابعة إلى حسابي", onRead, Modifier.fillMaxWidth())
}
