package com.bookishrobot.idle.core.grid

import com.bookishrobot.idle.core.currency.CurrencyId
import com.bookishrobot.idle.core.currency.CurrencySystem
import com.bookishrobot.idle.core.events.EventBus
import com.bookishrobot.idle.core.events.GameEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class GridCoord(val x: Int, val y: Int)

/**
 * Static definition of a placeable object. Generators are pure data — content
 * registers them once and the grid spawns instances from them.
 *
 * @param ratePerSecond  Map of currency -> emission rate while placed.
 * @param cost           Currencies required to place (atomic).
 */
data class GeneratorDef(
    val id: String,
    val displayName: String,
    val ratePerSecond: Map<CurrencyId, Double>,
    val cost: Map<CurrencyId, Double> = emptyMap(),
)

data class PlacedGenerator(
    val instanceId: Long,
    val def: GeneratorDef,
    val coord: GridCoord,
    /** Multiplier applied on top of the def's base rate (upgrades, buffs). */
    val multiplier: Double = 1.0,
)

/** Events emitted by the grid for other systems to react to. */
sealed interface GridEvent : GameEvent {
    data class Placed(val placed: PlacedGenerator) : GridEvent
    data class Removed(val placed: PlacedGenerator) : GridEvent
    data class PlacementRejected(val reason: String) : GridEvent
}

/**
 * Owns a fixed-size grid of placeable currency generators.
 *
 * Inputs  : [registerDef], [place], [remove], [setMultiplier], [tick]
 * Outputs : [state] StateFlow<GridState>, plus [GridEvent] on the bus.
 *
 * The system depends on [CurrencySystem] only through its public surface
 * (trySpend / credit) and on [EventBus] for fire-and-forget notifications.
 * Either dependency can be swapped or stubbed in tests.
 */
class GridSystem(
    val width: Int,
    val height: Int,
    private val currencies: CurrencySystem,
    private val bus: EventBus,
) {

    data class GridState(
        val width: Int,
        val height: Int,
        val placements: Map<GridCoord, PlacedGenerator>,
        val definitions: Map<String, GeneratorDef>,
    )

    private var nextInstanceId: Long = 1
    private val _state = MutableStateFlow(
        GridState(width, height, emptyMap(), emptyMap())
    )
    val state: StateFlow<GridState> = _state.asStateFlow()

    fun registerDef(def: GeneratorDef) {
        _state.update { it.copy(definitions = it.definitions + (def.id to def)) }
    }

    fun place(defId: String, coord: GridCoord): Boolean {
        val current = _state.value
        val def = current.definitions[defId] ?: run {
            bus.publish(GridEvent.PlacementRejected("unknown def: $defId"))
            return false
        }
        if (!inBounds(coord)) {
            bus.publish(GridEvent.PlacementRejected("out of bounds"))
            return false
        }
        if (current.placements.containsKey(coord)) {
            bus.publish(GridEvent.PlacementRejected("cell occupied"))
            return false
        }
        if (!currencies.trySpend(def.cost)) {
            bus.publish(GridEvent.PlacementRejected("insufficient funds"))
            return false
        }
        val placed = PlacedGenerator(nextInstanceId++, def, coord)
        _state.update { it.copy(placements = it.placements + (coord to placed)) }
        bus.publish(GridEvent.Placed(placed))
        return true
    }

    fun remove(coord: GridCoord): Boolean {
        val current = _state.value
        val placed = current.placements[coord] ?: return false
        _state.update { it.copy(placements = it.placements - coord) }
        bus.publish(GridEvent.Removed(placed))
        return true
    }

    fun setMultiplier(coord: GridCoord, multiplier: Double) {
        _state.update { s ->
            val p = s.placements[coord] ?: return@update s
            s.copy(placements = s.placements + (coord to p.copy(multiplier = multiplier)))
        }
    }

    /**
     * Advance generators by [deltaSeconds] and credit their output to the
     * currency system. Pure side-effect-by-injection — the grid never knows
     * how the currency is stored.
     */
    fun tick(deltaSeconds: Double) {
        if (deltaSeconds <= 0.0) return
        val placements = _state.value.placements.values
        if (placements.isEmpty()) return

        val totals = HashMap<CurrencyId, Double>()
        for (p in placements) {
            val mult = p.multiplier
            for ((id, rate) in p.def.ratePerSecond) {
                totals.merge(id, rate * mult * deltaSeconds, Double::plus)
            }
        }
        for ((id, amt) in totals) currencies.credit(id, amt)
    }

    /** Aggregate output rate across the whole grid for HUD display. */
    fun currentRates(): Map<CurrencyId, Double> {
        val totals = HashMap<CurrencyId, Double>()
        for (p in _state.value.placements.values) {
            for ((id, rate) in p.def.ratePerSecond) {
                totals.merge(id, rate * p.multiplier, Double::plus)
            }
        }
        return totals
    }

    private fun inBounds(c: GridCoord) =
        c.x in 0 until width && c.y in 0 until height
}
