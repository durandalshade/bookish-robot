package com.bookishrobot.idle.core

import com.bookishrobot.idle.core.currency.CurrencyDef
import com.bookishrobot.idle.core.currency.CurrencyId
import com.bookishrobot.idle.core.currency.CurrencySystem
import com.bookishrobot.idle.core.dialogue.DialogueChoice
import com.bookishrobot.idle.core.dialogue.DialogueEvent
import com.bookishrobot.idle.core.dialogue.DialogueLine
import com.bookishrobot.idle.core.dialogue.DialogueScript
import com.bookishrobot.idle.core.dialogue.DialogueSystem
import com.bookishrobot.idle.core.dialogue.Speaker
import com.bookishrobot.idle.core.events.EventBus
import com.bookishrobot.idle.core.grid.GeneratorDef
import com.bookishrobot.idle.core.grid.GridCoord
import com.bookishrobot.idle.core.grid.GridSystem
import com.bookishrobot.idle.core.worldevents.EventCondition
import com.bookishrobot.idle.core.worldevents.WorldEventBusEvent
import com.bookishrobot.idle.core.worldevents.WorldEventDef
import com.bookishrobot.idle.core.worldevents.WorldEventSystem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoreSystemsTest {

    private val gold = CurrencyId("gold")
    private val gear = CurrencyId("gear")

    private fun newCurrencies() = CurrencySystem().apply {
        register(CurrencyDef(gold, "Gold", "g"))
        register(CurrencyDef(gear, "Gear", "⚙"))
    }

    @Test
    fun `currency credit and debit update balance`() {
        val c = newCurrencies()
        c.credit(gold, 10.0)
        c.credit(gold, 5.5)
        c.debit(gold, 4.0)
        assertEquals(11.5, c.balanceOf(gold), 1e-9)
    }

    @Test
    fun `trySpend is atomic and rejects when insufficient`() {
        val c = newCurrencies()
        c.credit(gold, 5.0)
        c.credit(gear, 1.0)

        val ok = c.trySpend(mapOf(gold to 5.0, gear to 2.0))
        assertFalse(ok)
        // Nothing should have been deducted.
        assertEquals(5.0, c.balanceOf(gold), 1e-9)
        assertEquals(1.0, c.balanceOf(gear), 1e-9)

        c.credit(gear, 5.0)
        assertTrue(c.trySpend(mapOf(gold to 5.0, gear to 2.0)))
        assertEquals(0.0, c.balanceOf(gold), 1e-9)
        assertEquals(4.0, c.balanceOf(gear), 1e-9)
    }

    @Test
    fun `grid place spends cost and tick credits output`() {
        val bus = EventBus()
        val c = newCurrencies()
        c.credit(gold, 100.0)
        val grid = GridSystem(3, 3, c, bus)
        grid.registerDef(
            GeneratorDef(
                id = "press",
                displayName = "Press",
                ratePerSecond = mapOf(gold to 2.0),
                cost = mapOf(gold to 10.0),
            )
        )

        assertTrue(grid.place("press", GridCoord(0, 0)))
        assertEquals(90.0, c.balanceOf(gold), 1e-9)

        grid.tick(1.5) // 2/s * 1.5s = 3.0
        assertEquals(93.0, c.balanceOf(gold), 1e-9)
    }

    @Test
    fun `grid rejects out-of-bounds and occupied placement`() {
        val bus = EventBus()
        val c = newCurrencies().apply { credit(gold, 100.0) }
        val grid = GridSystem(2, 2, c, bus)
        grid.registerDef(
            GeneratorDef("p", "P", emptyMap(), cost = mapOf(gold to 1.0))
        )
        assertFalse(grid.place("p", GridCoord(5, 5)))
        assertTrue(grid.place("p", GridCoord(0, 0)))
        assertFalse(grid.place("p", GridCoord(0, 0)))
    }

    @Test
    fun `dialogue advances and finishes`() = runTest {
        val bus = EventBus()
        val ds = DialogueSystem(bus)
        val script = DialogueScript(
            id = "s",
            lines = listOf(
                DialogueLine("a", Speaker("x", "X"), "hi"),
                DialogueLine("b", Speaker("x", "X"), "bye"),
            ),
        )
        ds.start(script)
        assertTrue(ds.state.value is DialogueSystem.DialogueState.Playing)
        ds.advance()
        ds.advance() // off the end -> finish
        assertEquals(DialogueSystem.DialogueState.Idle, ds.state.value)
    }

    @Test
    fun `dialogue choice publishes event`() = runTest {
        val bus = EventBus()
        val ds = DialogueSystem(bus)
        val script = DialogueScript(
            id = "s",
            lines = listOf(
                DialogueLine(
                    "a", Speaker("x", "X"), "pick",
                    choices = listOf(DialogueChoice("c1", "one", effect = "give:gold:5")),
                ),
                DialogueLine("b", Speaker("x", "X"), "ok"),
            ),
        )

        val received = mutableListOf<DialogueEvent.ChoiceMade>()
        val job = launch {
            bus.subscribeOf<DialogueEvent.ChoiceMade>().collect { received += it }
        }

        ds.start(script)
        ds.choose("c1")
        kotlinx.coroutines.yield()

        assertEquals(1, received.size)
        assertEquals("give:gold:5", received[0].choice.effect)
        job.cancel()
    }

    @Test
    fun `world event fires when condition met and respects once-only`() = runTest {
        val bus = EventBus()
        val we = WorldEventSystem(bus)
        var armed = false
        we.register(
            WorldEventDef(
                id = "e",
                displayName = "E",
                description = "",
                condition = EventCondition { _ -> armed },
                repeatable = false,
            )
        )

        val received = mutableListOf<WorldEventBusEvent.Triggered>()
        val job = launch {
            bus.subscribeOf<WorldEventBusEvent.Triggered>().collect { received += it }
        }

        we.tick(1.0)
        kotlinx.coroutines.yield()
        assertTrue(received.isEmpty())

        armed = true
        we.tick(1.0)
        kotlinx.coroutines.yield()
        assertEquals(1, received.size)

        // Should not fire again because not repeatable.
        we.tick(1.0)
        kotlinx.coroutines.yield()
        assertEquals(1, received.size)

        job.cancel()
    }
}
