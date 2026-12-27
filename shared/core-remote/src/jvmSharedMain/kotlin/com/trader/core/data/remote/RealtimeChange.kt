package com.trader.core.data.remote

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Changes one place of the Realtime Database, compared with the server and repeated until nobody was faster. Returns what
 * the server has afterwards. [update] first sees what this device knows, which may be nothing. Once [open] is false the
 * change is not made any more, however late the SDK comes back to it.
 */
internal suspend fun DatabaseReference.change(open: AtomicBoolean = AtomicBoolean(true), update: (MutableData) -> Unit): DataSnapshot =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { open.set(false) }
        runTransaction(object : Transaction.Handler {
            override fun doTransaction(data: MutableData): Transaction.Result {
                if (!open.get()) return Transaction.abort()
                update(data)
                return Transaction.success(data)
            }
            override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                if (!continuation.isActive) return
                when {
                    error != null -> continuation.resumeWithException(error.toException())
                    !committed || snapshot == null -> continuation.resumeWithException(IOException("Given up"))
                    else -> continuation.resume(snapshot)
                }
            }
        }, false)
    }
