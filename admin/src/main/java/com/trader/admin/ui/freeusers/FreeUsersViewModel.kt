package com.trader.admin.ui.freeusers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trader.core.data.remote.FreeUserService
import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeUsage
import com.trader.core.domain.free.FreeUser
import com.trader.salesmanager.sales.usageAt
import java.util.Calendar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class FreeUserRow(val user: FreeUser, val usage: FreeUsage) {
    /** Someone who reached a limit is the one to offer a code to. */
    val isAtLimit: Boolean get() = user.activatedAt == null && usage.reached != null
    val total: Int get() = user.days.values.sum()
}

data class FreeUsersState(val rows: List<FreeUserRow> = emptyList(), val isLoading: Boolean = true, val failed: Boolean = false) {
    val inUse: Int get() = rows.count { it.user.activatedAt == null }
    val activated: Int get() = rows.size - inUse
}

/** Those at a limit first, then whoever was seen last; the ones with a code are at the end. */
internal fun rowsAt(now: Calendar, users: List<FreeUser>): List<FreeUserRow> = users.map { FreeUserRow(it, it.days.usageAt(now)) }.sortedWith(
    compareBy<FreeUserRow> { it.user.activatedAt != null }.thenByDescending { it.isAtLimit }.thenByDescending { it.user.lastSeenAt ?: 0 }
)

class FreeUsersViewModel(service: FreeUserService) : ViewModel() {
    val state: StateFlow<FreeUsersState> = service.observeAll()
        .map { FreeUsersState(rowsAt(Calendar.getInstance(), it), isLoading = false) }
        .catch { emit(FreeUsersState(isLoading = false, failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FreeUsersState())
}

internal fun limitText(usage: FreeUsage): String? = when (usage.reached) {
    FreePeriod.DAY -> "بلغ حد اليوم"
    FreePeriod.WEEK -> "بلغ حد الأسبوع"
    FreePeriod.MONTH -> "بلغ حد الشهر"
    null -> null
}
