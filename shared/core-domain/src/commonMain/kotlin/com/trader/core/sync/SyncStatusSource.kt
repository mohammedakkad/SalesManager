package com.trader.core.sync

import kotlinx.coroutines.flow.Flow

/** What has not reached the server yet. */
interface SyncStatusSource {
    val globalSyncState: Flow<GlobalSyncState>
    val unsyncedItems: Flow<List<UnsyncedItem>>
}

/** Starts sending everything that is pending. */
interface PendingSync {
    suspend fun syncAll()
}
