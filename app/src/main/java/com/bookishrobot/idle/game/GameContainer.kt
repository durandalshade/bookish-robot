package com.bookishrobot.idle.game

import com.bookishrobot.idle.core.currency.CurrencyDef
import com.bookishrobot.idle.core.currency.CurrencyId
import com.bookishrobot.idle.core.currency.CurrencySystem
import com.bookishrobot.idle.core.dialogue.DialogueChoice
import com.bookishrobot.idle.core.dialogue.DialogueLine
import com.bookishrobot.idle.core.dialogue.DialogueScript
import com.bookishrobot.idle.core.dialogue.DialogueSystem
import com.bookishrobot.idle.core.dialogue.Speaker
import com.bookishrobot.idle.core.engine.GameLoop
import com.bookishrobot.idle.core.engine.Tickable
import com.bookishrobot.idle.core.events.EventBus
import com.bookishrobot.idle.core.grid.GeneratorDef
import com.bookishrobot.idle.core.grid.GridSystem
import com.bookishrobot.idle.core.worldevents.EventCondition
import com.bookishrobot.idle.core.worldevents.WorldEventDef
import com.bookishrobot.idle.core.worldevents.WorldEventSystem
import kotlinx.coroutines.CoroutineScope

/**
 * Composition root. Builds every system, wires them together via shared
 * dependencies (bus, currencies), and seeds initial content.
 *
 * Nothing inside the systems knows about this class — they're all
 * constructed from the outside, which is what makes the project scale:
 * adding a new system is one new file plus a few lines here.
 */
class GameContainer(scope: CoroutineScope) {

    val bus = EventBus()
    val currencies = CurrencySystem()
    val grid = GridSystem(width = 4, height = 4, currencies = currencies, bus = bus)
    val dialogue = DialogueSystem(bus)
    val worldEvents = WorldEventSystem(bus)
    val loop = GameLoop(scope)

    init {
        seedCurrencies()
        seedGenerators()
        seedWorldEvents()

        loop.register(Tickable { delta -> grid.tick(delta) })
        loop.register(Tickable { delta -> worldEvents.tick(delta) })
    }

    fun start() = loop.start()
    fun stop() = loop.stop()

    private fun seedCurrencies() {
        currencies.register(CurrencyDef(GOLD, "Gold", "g"))
        currencies.register(CurrencyDef(GEAR, "Gears", "⚙"))
        currencies.register(CurrencyDef(SPARK, "Sparks", "✦"))
        // Starter pile so the player can place something immediately.
        currencies.setBalance(GOLD, 25.0)
    }

    private fun seedGenerators() {
        grid.registerDef(
            GeneratorDef(
                id = "coin_press",
                displayName = "Coin Press",
                ratePerSecond = mapOf(GOLD to 0.5),
                cost = mapOf(GOLD to 10.0),
            )
        )
        grid.registerDef(
            GeneratorDef(
                id = "gear_lathe",
                displayName = "Gear Lathe",
                ratePerSecond = mapOf(GEAR to 0.2, GOLD to 0.1),
                cost = mapOf(GOLD to 30.0),
            )
        )
        grid.registerDef(
            GeneratorDef(
                id = "spark_coil",
                displayName = "Spark Coil",
                ratePerSecond = mapOf(SPARK to 0.05),
                cost = mapOf(GOLD to 50.0, GEAR to 5.0),
            )
        )
    }

    private fun seedWorldEvents() {
        // First-purchase tutorial: when the player accumulates 50 gold, fire
        // an introduction dialogue. Once-only.
        worldEvents.register(
            WorldEventDef(
                id = "intro_dialogue",
                displayName = "A Visitor Arrives",
                description = "An old tinker stops by your workshop.",
                condition = EventCondition { _ -> currencies.balanceOf(GOLD) >= 50.0 },
                payload = "script:intro",
            )
        )

        // React to the trigger by starting a dialogue script.
        // (Subscriptions live here in the composition root, never inside
        // the systems themselves.)
        // Note: collection happens in the ViewModel scope; see GameViewModel.
    }

    fun introScript(): DialogueScript {
        val tinker = Speaker("tinker", "Old Tinker")
        return DialogueScript(
            id = "intro",
            lines = listOf(
                DialogueLine(
                    id = "l1",
                    speaker = tinker,
                    text = "So this is your little workshop, hm? Cozy."
                ),
                DialogueLine(
                    id = "l2",
                    speaker = tinker,
                    text = "I can offer you a gift to get started. What'll it be?",
                    choices = listOf(
                        DialogueChoice("c_gold", "A pouch of gold", effect = "give:gold:25"),
                        DialogueChoice("c_gears", "A handful of gears", effect = "give:gear:10"),
                    ),
                ),
                DialogueLine(
                    id = "l3",
                    speaker = tinker,
                    text = "Use it well. I'll be watching.",
                ),
            ),
        )
    }

    companion object {
        val GOLD = CurrencyId("gold")
        val GEAR = CurrencyId("gear")
        val SPARK = CurrencyId("spark")
    }
}
