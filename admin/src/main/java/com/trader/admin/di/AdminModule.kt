package com.trader.admin.di

import com.google.firebase.database.FirebaseDatabase
import com.trader.core.data.remote.ChatService
import com.trader.core.data.remote.FreeUserService
import com.trader.core.data.remote.MerchantAdminService
import com.trader.core.data.repository.ChatRepositoryImpl
import com.trader.core.data.repository.MerchantAdminRepositoryImpl
import com.trader.core.domain.repository.ChatRepository
import com.trader.core.domain.repository.MerchantAdminRepository
import com.trader.admin.ui.auth.AuthViewModel
import com.trader.admin.ui.dashboard.DashboardViewModel
import com.trader.admin.ui.freeusers.FreeUsersViewModel
import com.trader.admin.ui.merchants.list.MerchantsViewModel
import com.trader.admin.ui.merchants.add.AddMerchantViewModel
import com.trader.admin.ui.merchants.detail.MerchantDetailViewModel
import com.trader.admin.ui.chat.list.ChatListViewModel
import com.trader.admin.ui.chat.detail.ChatDetailViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import com.trader.admin.ui.notifications.NotificationsViewModel
import com.trader.admin.ui.requests.AdminRequestsViewModel
import com.trader.admin.ui.subscriptionsettings.AdminSubscriptionViewModel
import com.trader.core.data.repository.AdminSubscriptionSettingsRepositoryImpl
import com.trader.core.data.repository.FirebaseSubscriptionRepositoryImpl
import com.trader.core.domain.repository.AdminSubscriptionSettingsRepository
import com.trader.core.domain.repository.SubscriptionRepository

val adminModule = module {
    // Services
    single { MerchantAdminService() }
    single { ChatService() }
    single { FreeUserService() }

    // Repositories
    single<MerchantAdminRepository> { MerchantAdminRepositoryImpl(get()) }
    single<ChatRepository>          { ChatRepositoryImpl(get()) }
    single<AdminSubscriptionSettingsRepository> { AdminSubscriptionSettingsRepositoryImpl(get()) }

    // ViewModels
    viewModel { AuthViewModel() }
    viewModel { DashboardViewModel(get()) }
    viewModel { MerchantsViewModel(get()) }
    viewModel { AddMerchantViewModel(get()) }
    viewModel { FreeUsersViewModel(get<FreeUserService>()) }
    viewModel { params -> MerchantDetailViewModel(get(), params.get()) }
    viewModel { ChatListViewModel(get(), get()) }
    viewModel { params -> ChatDetailViewModel(get(), params.get()) }
    viewModel { AdminSubscriptionViewModel(get()) }

    viewModel { NotificationsViewModel(get()) }
    single { FirebaseDatabase.getInstance() }
    viewModel {
        AdminRequestsViewModel(get())
    }
    single<SubscriptionRepository> {
        FirebaseSubscriptionRepositoryImpl(get())
    }
}
