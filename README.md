# Bookish Robot Idle

A small Android idle game built around four independent, modular systems.
The goal isn't a polished game — it's a clean foundation that scales.

## Architecture

Every system lives in its own package, owns its state, and exposes:

- **Inputs**: explicit command methods (`place`, `credit`, `start`, `tick`, …)
- **Outputs**: a `StateFlow` for current state and (optionally) typed
  `GameEvent`s on a shared `EventBus`

Systems never call each other directly. They share two thin dependencies:

- `CurrencySystem` for moving balances around
- `EventBus` for fire-and-forget notifications

This means any system can be tested in isolation, swapped, or removed without
touching the others.

```
core/
  currency/    CurrencySystem      — multiple currencies, atomic spend
  grid/        GridSystem          — N×M placement of generators
  dialogue/    DialogueSystem      — VN-style scripts, lines, choices
  worldevents/ WorldEventSystem    — condition-driven triggers
  events/      EventBus            — typed pub/sub
  engine/      GameLoop, Tickable  — fixed-step coroutine loop
game/
  GameContainer    composition root: builds & wires every system
  GameViewModel    ties the container to Android lifecycle
ui/
  GameScreen       Compose UI: HUD, palette, grid, dialogue overlay
```

## How the systems compose

1. `GameLoop` ticks `GridSystem` and `WorldEventSystem` ~10× per second.
2. `GridSystem.tick` credits each placed generator's output into
   `CurrencySystem`.
3. `WorldEventSystem.tick` evaluates registered conditions; matches publish a
   `Triggered` event onto the bus.
4. The `GameViewModel` listens for `Triggered` events and starts a
   `DialogueScript` via `DialogueSystem`.
5. `DialogueSystem` publishes `ChoiceMade` events; the view model translates
   them back into `CurrencySystem.credit` calls.

No system imports another's internals. The only coupling is through the
shared bus and currency interface.

## Adding a new system

1. Create a new package under `core/`.
2. Define your inputs as plain methods, outputs as `StateFlow` and
   `GameEvent` subclasses.
3. Construct it in `GameContainer` and (if it needs a heartbeat) register it
   with the `GameLoop`.
4. Subscribe any cross-system reactions in `GameContainer` /
   `GameViewModel` — never inside the systems themselves.

## Building

Open in Android Studio (Giraffe+) or run:

```
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

minSdk 24 / targetSdk 34, Kotlin 2.0, Jetpack Compose, Material3.
