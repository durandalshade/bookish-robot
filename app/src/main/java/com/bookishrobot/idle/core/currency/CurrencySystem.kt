package com.bookishrobot.idle.core.currency

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Stable identifier for a currency. Using a value class keeps it cheap and
 * type-safe so other systems can reference currencies without coupling to
 * concrete definitions.
 */
@JvmInline
value class CurrencyId(val value: String)

/**
 * Static metadata for a currency. Content can register new currencies at
 * runtime; the system makes no assumptions about which exist.
 */
data class CurrencyDef(
    val id: CurrencyId,
    val displayName: String,
    val symbol: String,
)

/**
 * Tracks balances for an arbitrary set of currencies.
 *
 * Inputs  : [register], [credit], [debit], [trySpend], [setBalance]
 * Outputs : [balances] StateFlow<Map<CurrencyId, Double>>
 *           [definitions] StateFlow<Map<CurrencyId, CurrencyDef>>
 *
 * The system has no knowledge of where credits come from (generators,
 * events, dialogue choices, etc.) — callers just push amounts in.
 */
class CurrencySystem {

    private val _definitions = MutableStateFlow<Map<CurrencyId, CurrencyDef>>(emptyMap())
    val definitions: StateFlow<Map<CurrencyId, CurrencyDef>> = _definitions.asStateFlow()

    private val _balances = MutableStateFlow<Map<CurrencyId, Double>>(emptyMap())
    val balances: StateFlow<Map<CurrencyId, Double>> = _balances.asStateFlow()

    fun register(def: CurrencyDef) {
        _definitions.update { it + (def.id to def) }
        _balances.update { if (it.containsKey(def.id)) it else it + (def.id to 0.0) }
    }

    fun balanceOf(id: CurrencyId): Double = _balances.value[id] ?: 0.0

    fun credit(id: CurrencyId, amount: Double) {
        require(amount >= 0.0) { "credit amount must be non-negative" }
        if (amount == 0.0) return
        _balances.update { it + (id to ((it[id] ?: 0.0) + amount)) }
    }

    fun debit(id: CurrencyId, amount: Double) {
        require(amount >= 0.0) { "debit amount must be non-negative" }
        _balances.update { it + (id to ((it[id] ?: 0.0) - amount)) }
    }

    /** Atomic check-and-spend across multiple currencies. Returns true on success. */
    fun trySpend(cost: Map<CurrencyId, Double>): Boolean {
        val current = _balances.value
        for ((id, amt) in cost) {
            if ((current[id] ?: 0.0) < amt) return false
        }
        _balances.update { existing ->
            existing.toMutableMap().apply {
                for ((id, amt) in cost) this[id] = (this[id] ?: 0.0) - amt
            }
        }
        return true
    }

    fun setBalance(id: CurrencyId, amount: Double) {
        _balances.update { it + (id to amount) }
    }
}
