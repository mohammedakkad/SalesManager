package com.trader.core.data.background

import com.trader.core.data.remote.ActivationRemote
import com.trader.core.data.repository.ActivationState
import com.trader.core.data.repository.blockedAccountNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Shows a short message to the user while the application runs. */
fun interface DesktopNotifier {
    fun notify(title: String, body: String)
}

/**
 * What StatusCheckWorker does on Android, while the desktop application runs: every 30 minutes, sign out an
 * account the server reports as disabled, expired or deleted, and say why.
 */
class DesktopStatusJob(
    private val activation: ActivationState,
    private val remote: ActivationRemote,
    private val notifier: DesktopNotifier,
    private val periodMillis: Long = 30 * 60_000L,
    private val retryMillis: Long = 60_000L,
) {
    suspend fun run(): Unit = activation.observeCode().collectLatest { code ->
        if (code.isBlank()) return@collectLatest
        while (true) delay(if (check(code)) periodMillis else retryMillis)
    }

    /** False when the server could not be asked. */
    suspend fun check(code: String): Boolean {
        val status = try {
            remote.getCodeStatus(code)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return false
        val (title, body) = blockedAccountNotice(status) ?: return true
        // Notify before signing out: signing out restarts this collection and cancels what follows.
        if (activation.currentCode() == code) {
            notifier.notify(title, body)
            activation.signOutIfCurrent(code)
        }
        return true
    }
}
