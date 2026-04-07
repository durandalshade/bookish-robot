package com.bookishrobot.idle.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bookishrobot.idle.core.currency.CurrencyId
import com.bookishrobot.idle.core.dialogue.DialogueEvent
import com.bookishrobot.idle.core.grid.GridCoord
import com.bookishrobot.idle.core.worldevents.WorldEventBusEvent
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Thin host that wires the [GameContainer] to the UI lifecycle. The view
 * model deliberately holds no game logic — it just relays state and turns
 * UI gestures into system commands.
 */
class GameViewModel : ViewModel() {

    val container = GameContainer(viewModelScope)

    val balances = container.currencies.balances
    val definitions = container.currencies.definitions
    val grid = container.grid.state
    val dialogue = container.dialogue.state
    val generatorDefs get() = container.grid.state.value.definitions

    private val _selectedDefId = MutableStateFlow<String?>("coin_press")
    val selectedDefId: StateFlow<String?> = _selectedDefId.asStateFlow()

    init {
        container.start()

        // Reaction: world event triggers a dialogue script.
        viewModelScope.launch {
            container.bus.subscribeOf<WorldEventBusEvent.Triggered>().collect { evt ->
                if (evt.def.payload == "script:intro") {
                    container.dialogue.start(container.introScript())
                }
            }
        }

        // Reaction: dialogue choice grants currency.
        viewModelScope.launch {
            container.bus.subscribeOf<DialogueEvent.ChoiceMade>().collect { evt ->
                val effect = evt.choice.effect ?: return@collect
                val parts = effect.split(":")
                if (parts.size == 3 && parts[0] == "give") {
                    val id = CurrencyId(parts[1])
                    val amt = parts[2].toDoubleOrNull() ?: return@collect
                    container.currencies.credit(id, amt)
                }
            }
        }
    }

    fun selectDef(id: String) {
        _selectedDefId.value = id
    }

    fun onCellTapped(coord: GridCoord) {
        val state = container.grid.state.value
        val occupant = state.placements[coord]
        if (occupant != null) {
            container.grid.remove(coord)
            return
        }
        val defId = _selectedDefId.value ?: return
        container.grid.place(defId, coord)
    }

    fun advanceDialogue() = container.dialogue.advance()
    fun chooseDialogue(choiceId: String) = container.dialogue.choose(choiceId)

    override fun onCleared() {
        container.stop()
        super.onCleared()
    }
}
