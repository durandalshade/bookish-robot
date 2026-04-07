package com.bookishrobot.idle.core.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Anything that wants to be ticked by the game loop. Implementations should
 * be cheap and idempotent for a given [deltaSeconds].
 */
fun interface Tickable {
    fun tick(deltaSeconds: Double)
}

/**
 * A coroutine-based fixed-step game loop. Owns no game state — it just calls
 * registered [Tickable]s on a cadence. Systems wire themselves in via
 * [register] and the host controls lifetime via [start] / [stop].
 *
 * @param tickIntervalMs  How often to wake up. Defaults to 100ms which is
 *                        plenty for an idle game and easy on battery.
 */
class GameLoop(
    private val scope: CoroutineScope,
    private val tickIntervalMs: Long = 100L,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val tickables = mutableListOf<Tickable>()
    private var job: Job? = null

    fun register(tickable: Tickable) {
        tickables += tickable
    }

    fun unregister(tickable: Tickable) {
        tickables -= tickable
    }

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            var last = nowMs()
            while (isActive) {
                delay(tickIntervalMs)
                val current = nowMs()
                val delta = (current - last) / 1000.0
                last = current
                // Snapshot to allow registration during a tick.
                val snapshot = tickables.toList()
                for (t in snapshot) t.tick(delta)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
