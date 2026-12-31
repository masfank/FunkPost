package com.gabut.autopost.service

import android.util.Log
import com.gabut.autopost.network.DiscordGateway
import com.gabut.autopost.network.GatewayEvent
import com.gabut.autopost.network.GatewayPayloads
import com.gabut.autopost.network.PresenceConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** What the foreground service and DB need to know about a presence session. */
sealed interface PresenceEvent {
    val tokenId: Long

    data class Connected(override val tokenId: Long) : PresenceEvent

    data class AuthFailed(override val tokenId: Long, val code: Int) : PresenceEvent

    data class Reconnecting(override val tokenId: Long, val reason: String?) : PresenceEvent
}

/**
 * Keeps one Discord gateway session alive per configured account so its status dot, custom
 * status and Rich Presence stay visible.
 *
 * Presence is a live gateway state: REST `/users/@me/settings` alone cannot make an account show
 * as online or carry an activity. The loop reconnects with capped backoff and stops on close 4004
 * (dead token), mirroring [VerifierEngine]'s safety rule.
 */
class PresenceController(
    private val gateway: DiscordGateway,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {

    data class Config(
        val tokenId: Long,
        val token: String,
        val presence: PresenceConfig
    )

    private val events = MutableSharedFlow<PresenceEvent>(extraBufferCapacity = 32)
    val eventFlow: SharedFlow<PresenceEvent> = events

    private val mutex = Mutex()
    private val jobs = mutableMapOf<Long, Job>()

    /** Elapsed-time anchor per token so reconnects do not restart the RPC timer. */
    private val startedAt = ConcurrentHashMap<Long, Long>()

    suspend fun runningIds(): Set<Long> = mutex.withLock {
        jobs.filterValues { it.isActive }.keys.toSet()
    }

    suspend fun isRunning(tokenId: Long): Boolean = mutex.withLock {
        jobs[tokenId]?.isActive == true
    }

    /** Starts or replaces the session for [config]'s token. */
    suspend fun start(config: Config) {
        val previous = mutex.withLock { jobs.remove(config.tokenId) }
        previous?.cancel()
        previous?.let { runCatching { it.join() } }
        startedAt.putIfAbsent(config.tokenId, clock())
        val job = scope.launch { runLoop(config) }
        mutex.withLock { jobs[config.tokenId] = job }
    }

    suspend fun stop(tokenId: Long) {
        val job = mutex.withLock {
            jobs.remove(tokenId).also { startedAt.remove(tokenId) }
        }
        job?.cancel()
        job?.let { runCatching { it.join() } }
    }

    suspend fun stopAll() {
        val all = mutex.withLock {
            jobs.values.toList().also {
                jobs.clear()
                startedAt.clear()
            }
        }
        all.forEach { it.cancel() }
        all.forEach { runCatching { it.join() } }
    }

    private suspend fun runLoop(config: Config) {
        var attempt = 0

        while (currentCoroutineContext().isActive) {
            val anchor = startedAt[config.tokenId] ?: clock()
            var closeCode = 0
            var failureReason: String? = null

            try {
                val presence = GatewayPayloads.presencePayload(config.presence, anchor)
                gateway.connect(config.token, presence).collect { event ->
                    when (event) {
                        is GatewayEvent.Ready -> {
                            attempt = 0
                            Log.i(TAG, "presence ${config.tokenId} ready as ${event.userId}")
                            events.emit(PresenceEvent.Connected(config.tokenId))
                        }

                        is GatewayEvent.Closed -> closeCode = event.code

                        is GatewayEvent.Failed -> failureReason = event.reason

                        else -> Unit
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (unexpected: Exception) {
                Log.w(TAG, "presence ${config.tokenId} loop error: ${unexpected.message}")
                failureReason = unexpected.message
            }

            if (!currentCoroutineContext().isActive) break

            // 4004 means Discord rejected the token; reconnecting only burns the ban budget.
            if (closeCode == GatewayPayloads.CLOSE_AUTH_FAILED) {
                events.emit(PresenceEvent.AuthFailed(config.tokenId, closeCode))
                return
            }

            attempt += 1
            events.emit(PresenceEvent.Reconnecting(config.tokenId, failureReason))
            sleep(backoffFor(attempt))
        }
    }

    private fun backoffFor(attempt: Int): Long {
        val shift = (attempt - 1).coerceIn(0, 5)
        return (BASE_BACKOFF_MS shl shift).coerceAtMost(MAX_BACKOFF_MS)
    }

    private companion object {
        const val TAG = "PresenceController"
        const val BASE_BACKOFF_MS = 2_000L
        const val MAX_BACKOFF_MS = 60_000L
    }
}
