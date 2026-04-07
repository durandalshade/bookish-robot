package com.bookishrobot.idle.core.events

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterIsInstance

/**
 * Marker for anything that can travel on the bus. Each system defines its own
 * event subtypes; the bus stays untyped so systems don't need to know about
 * each other.
 */
interface GameEvent

/**
 * Decoupled pub/sub. Producers call [publish]; consumers call [events] or
 * [subscribeOf] to filter by concrete type.
 *
 * Replay is intentionally zero — events are fire-and-forget. State that needs
 * to persist belongs in the owning system's StateFlow, not on the bus.
 */
class EventBus {

    private val _events = MutableSharedFlow<GameEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val events: SharedFlow<GameEvent> = _events.asSharedFlow()

    fun publish(event: GameEvent) {
        _events.tryEmit(event)
    }

    inline fun <reified T : GameEvent> subscribeOf(): Flow<T> =
        events.filterIsInstance<T>()
}
