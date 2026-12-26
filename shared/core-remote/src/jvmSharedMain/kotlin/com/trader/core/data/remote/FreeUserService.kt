package com.trader.core.data.remote

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.trader.core.domain.free.DeviceIdentity
import com.trader.core.domain.free.FreeUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** The register of free use: free_users/{device} in the Realtime Database, one [FreeUser] each. */
class FreeUserService {
    private val users = FirebaseDatabase.getInstance().reference.child("free_users")

    /** What the server knows of [device], or null for a new one. Throws [Refused], or another exception when offline. */
    suspend fun find(device: String): FreeUser? = asking {
        users.child(device).get().await().takeIf { it.exists() }?.toFreeUser()
    }

    /** [days] replaces the counts of those days only. Without a connection it is sent later. */
    suspend fun report(device: DeviceIdentity, shop: String, days: Map<String, Int>, isNew: Boolean) = asking {
        val row = mutableMapOf<String, Any?>(
            "platform" to device.platform, "model" to device.model, "appVersion" to device.appVersion,
            "shop" to shop.take(200), "lastSeenAt" to ServerValue.TIMESTAMP, "activatedAt" to null,
        )
        if (isNew) row["startedAt"] = ServerValue.TIMESTAMP
        days.forEach { (day, count) -> row["days/$day"] = count }
        users.child(device.key).updateChildren(row).await()
        Unit
    }

    /** A code replaced free use on this device. Which code it was is not said. */
    suspend fun reportActivated(device: String) = asking {
        users.child(device).updateChildren(mapOf<String, Any>("activatedAt" to ServerValue.TIMESTAMP)).await()
        Unit
    }

    /** For the administration application. */
    fun observeAll(): Flow<List<FreeUser>> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) { trySend(snapshot.children.map { it.toFreeUser() }) }
            override fun onCancelled(error: DatabaseError) { close(error.toException()) }
        }
        users.addValueEventListener(listener)
        awaitClose { users.removeEventListener(listener) }
    }

    /** The rules of the server do not let this application use the register. */
    class Refused(cause: Exception) : Exception("The register of free use is closed", cause)

    private suspend fun <T> asking(block: suspend () -> T): T =
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { throw if ("denied" in error.message.orEmpty().lowercase()) Refused(error) else error }

    private fun DataSnapshot.toFreeUser() = FreeUser(
        device = key.orEmpty(),
        shop = text("shop"), platform = text("platform"), model = text("model"), appVersion = text("appVersion"),
        startedAt = child("startedAt").value as? Long,
        lastSeenAt = child("lastSeenAt").value as? Long,
        days = child("days").children.associate { it.key.orEmpty() to ((it.value as? Long)?.toInt() ?: 0) },
        activatedAt = child("activatedAt").value as? Long,
    )

    private fun DataSnapshot.text(name: String) = child(name).value as? String ?: ""
}
