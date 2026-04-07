package com.bookishrobot.idle.core.dialogue

import com.bookishrobot.idle.core.events.EventBus
import com.bookishrobot.idle.core.events.GameEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class Speaker(
    val id: String,
    val displayName: String,
    val portrait: String? = null,
)

/**
 * One unit of dialogue. Inspired by VN scripts: a line of text plus an
 * optional list of branching choices. If [choices] is empty, the line is
 * advanced linearly via [DialogueSystem.advance].
 */
data class DialogueLine(
    val id: String,
    val speaker: Speaker?,
    val text: String,
    val choices: List<DialogueChoice> = emptyList(),
)

data class DialogueChoice(
    val id: String,
    val label: String,
    /** Free-form tag the host can use to react (e.g. "give:gold:5"). */
    val effect: String? = null,
)

/**
 * A self-contained, replayable script. Lines are addressed by id so branches
 * (via [DialogueChoice.effect] handled outside) and jumps remain easy.
 */
data class DialogueScript(
    val id: String,
    val lines: List<DialogueLine>,
    val startLineId: String = lines.first().id,
)

sealed interface DialogueEvent : GameEvent {
    data class Started(val scriptId: String) : DialogueEvent
    data class LineShown(val scriptId: String, val line: DialogueLine) : DialogueEvent
    data class ChoiceMade(
        val scriptId: String,
        val line: DialogueLine,
        val choice: DialogueChoice,
    ) : DialogueEvent
    data class Finished(val scriptId: String) : DialogueEvent
}

/**
 * Plays VN-style scripts one line at a time.
 *
 * Inputs  : [start], [advance], [choose], [stop]
 * Outputs : [state] StateFlow<DialogueState>, plus [DialogueEvent] on the bus.
 *
 * Effects of choices are *not* applied here. The system publishes a
 * ChoiceMade event and any number of other systems can listen and react —
 * keeping dialogue free of game-rule coupling.
 */
class DialogueSystem(private val bus: EventBus) {

    sealed interface DialogueState {
        data object Idle : DialogueState
        data class Playing(
            val script: DialogueScript,
            val current: DialogueLine,
        ) : DialogueState
    }

    private val _state = MutableStateFlow<DialogueState>(DialogueState.Idle)
    val state: StateFlow<DialogueState> = _state.asStateFlow()

    fun start(script: DialogueScript) {
        val first = script.lines.firstOrNull { it.id == script.startLineId }
            ?: error("script ${script.id} has no startLineId ${script.startLineId}")
        _state.value = DialogueState.Playing(script, first)
        bus.publish(DialogueEvent.Started(script.id))
        bus.publish(DialogueEvent.LineShown(script.id, first))
    }

    /** Advance linearly. No-op if the current line has choices. */
    fun advance() {
        val playing = _state.value as? DialogueState.Playing ?: return
        if (playing.current.choices.isNotEmpty()) return
        val idx = playing.script.lines.indexOf(playing.current)
        val next = playing.script.lines.getOrNull(idx + 1)
        if (next == null) {
            finish(playing.script.id)
        } else {
            _state.value = playing.copy(current = next)
            bus.publish(DialogueEvent.LineShown(playing.script.id, next))
        }
    }

    /**
     * Pick a choice on the current line. Publishes a ChoiceMade event so
     * external systems can apply effects, then advances to the next line.
     */
    fun choose(choiceId: String) {
        val playing = _state.value as? DialogueState.Playing ?: return
        val choice = playing.current.choices.firstOrNull { it.id == choiceId } ?: return
        bus.publish(DialogueEvent.ChoiceMade(playing.script.id, playing.current, choice))
        val idx = playing.script.lines.indexOf(playing.current)
        val next = playing.script.lines.getOrNull(idx + 1)
        if (next == null) {
            finish(playing.script.id)
        } else {
            _state.value = playing.copy(current = next)
            bus.publish(DialogueEvent.LineShown(playing.script.id, next))
        }
    }

    fun stop() {
        val playing = _state.value as? DialogueState.Playing ?: return
        finish(playing.script.id)
    }

    private fun finish(scriptId: String) {
        _state.value = DialogueState.Idle
        bus.publish(DialogueEvent.Finished(scriptId))
    }
}
