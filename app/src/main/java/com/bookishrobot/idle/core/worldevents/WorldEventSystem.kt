package com.bookishrobot.idle.core.worldevents

import com.bookishrobot.idle.core.events.EventBus
import com.bookishrobot.idle.core.events.GameEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A condition that decides when an event should fire. Returns true to trigger.
 * Conditions are pure-ish lambdas so any system (currency, grid, dialogue,
 * even the clock) can drive a trigger without the world-event system needing
 * to know about it.
 */
fun interface EventCondition {
    fun check(now: Double): Boolean
}

/**
 * Static definition of a world event. Effects are deferred to a callback the
 * host registers, so this module never imports gameplay code.
 */
data class WorldEventDef(
    val id: String,
    val displayName: String,
    val description: String,
    val condition: EventCondition,
    /** If true, this event can fire repeatedly. Otherwise it fires once. */
    val repeatable: Boolean = false,
    /** Cooldown in seconds before a repeatable event can fire again. */
    val cooldownSeconds: Double = 0.0,
    /** Optional payload tag the host uses to apply effects. */
    val payload: String? = null,
)

sealed interface WorldEventBusEvent : GameEvent {
    data class Triggered(val def: WorldEventDef, val at: Double) : WorldEventBusEvent
}

/**
 * Drives time- and condition-based events.
 *
 * Inputs  : [register], [unregister], [tick]
 * Outputs : [state] StateFlow<WorldEventState>, plus [WorldEventBusEvent].
 *
 * The system is dumb on purpose — it just evaluates conditions every tick
 * and publishes a typed event when one fires. Reactions live elsewhere.
 */
class WorldEventSystem(private val bus: EventBus) {

    data class WorldEventState(
        val now: Double,
        val registered: Map<String, WorldEventDef>,
        val firedAt: Map<String, Double>,
    )

    private val _state = MutableStateFlow(
        WorldEventState(now = 0.0, registered = emptyMap(), firedAt = emptyMap())
    )
    val state: StateFlow<WorldEventState> = _state.asStateFlow()

    fun register(def: WorldEventDef) {
        _state.update { it.copy(registered = it.registered + (def.id to def)) }
    }

    fun unregister(id: String) {
        _state.update { it.copy(registered = it.registered - id) }
    }

    fun tick(deltaSeconds: Double) {
        if (deltaSeconds <= 0.0) return
        val snapshot = _state.value
        val now = snapshot.now + deltaSeconds
        val firedAt = snapshot.firedAt.toMutableMap()

        for ((id, def) in snapshot.registered) {
            val last = firedAt[id]
            if (last != null) {
                if (!def.repeatable) continue
                if (now - last < def.cooldownSeconds) continue
            }
            if (def.condition.check(now)) {
                firedAt[id] = now
                bus.publish(WorldEventBusEvent.Triggered(def, now))
            }
        }
        _state.value = snapshot.copy(now = now, firedAt = firedAt)
    }
}
