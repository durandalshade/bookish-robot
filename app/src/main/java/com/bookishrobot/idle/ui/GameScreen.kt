package com.bookishrobot.idle.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookishrobot.idle.core.dialogue.DialogueSystem
import com.bookishrobot.idle.core.grid.GridCoord
import com.bookishrobot.idle.game.GameViewModel

/**
 * Top-level screen. Composes a HUD, the build palette, the placement grid,
 * and an overlay dialogue panel. Each panel reads its own slice of state so
 * the UI stays modular.
 */
@Composable
fun GameScreen(vm: GameViewModel) {
    val balances by vm.balances.collectAsStateWithLifecycle()
    val defs by vm.definitions.collectAsStateWithLifecycle()
    val grid by vm.grid.collectAsStateWithLifecycle()
    val dialogue by vm.dialogue.collectAsStateWithLifecycle()
    val selected by vm.selectedDefId.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CurrencyHud(balances, defs)
            BuildPalette(
                defs = grid.definitions.values.toList(),
                selectedId = selected,
                onSelect = vm::selectDef,
            )
            GridView(
                width = grid.width,
                height = grid.height,
                placements = grid.placements,
                onTap = vm::onCellTapped,
            )
        }

        val playing = dialogue as? DialogueSystem.DialogueState.Playing
        if (playing != null) {
            DialoguePanel(
                playing = playing,
                onAdvance = vm::advanceDialogue,
                onChoose = vm::chooseDialogue,
            )
        }
    }
}

@Composable
private fun CurrencyHud(
    balances: Map<com.bookishrobot.idle.core.currency.CurrencyId, Double>,
    defs: Map<com.bookishrobot.idle.core.currency.CurrencyId, com.bookishrobot.idle.core.currency.CurrencyDef>,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        defs.values.forEach { def ->
            val amt = balances[def.id] ?: 0.0
            Card {
                Column(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(def.symbol + " " + def.displayName, style = MaterialTheme.typography.labelMedium)
                    Text(formatAmount(amt), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun BuildPalette(
    defs: List<com.bookishrobot.idle.core.grid.GeneratorDef>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(defs) { def ->
            val isSelected = def.id == selectedId
            ElevatedCard(
                onClick = { onSelect(def.id) },
                colors = CardDefaults.elevatedCardColors(
                    containerColor = if (isSelected)
                        MaterialTheme.colorScheme.primaryContainer
                    else
                        MaterialTheme.colorScheme.surface
                ),
            ) {
                Column(Modifier.padding(8.dp)) {
                    Text(def.displayName, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Cost: " + def.cost.entries.joinToString { "${it.value.toInt()} ${it.key.value}" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "+/s: " + def.ratePerSecond.entries.joinToString { "${it.value} ${it.key.value}" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun GridView(
    width: Int,
    height: Int,
    placements: Map<GridCoord, com.bookishrobot.idle.core.grid.PlacedGenerator>,
    onTap: (GridCoord) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (y in 0 until height) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (x in 0 until width) {
                    val coord = GridCoord(x, y)
                    val placed = placements[coord]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (placed != null)
                                    MaterialTheme.colorScheme.secondaryContainer
                                else
                                    MaterialTheme.colorScheme.surfaceVariant
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { onTap(coord) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (placed != null) {
                            Text(
                                placed.def.displayName,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialoguePanel(
    playing: DialogueSystem.DialogueState.Playing,
    onAdvance: () -> Unit,
    onChoose: (String) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Card(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                playing.current.speaker?.let {
                    Text(it.displayName, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                }
                Text(playing.current.text)
                Spacer(Modifier.height(12.dp))
                if (playing.current.choices.isEmpty()) {
                    Button(onClick = onAdvance) { Text("Continue") }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        playing.current.choices.forEach { c ->
                            Button(
                                onClick = { onChoose(c.id) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(c.label) }
                        }
                    }
                }
            }
        }
    }
}

private fun formatAmount(amount: Double): String {
    if (amount >= 1000) return String.format("%.1fk", amount / 1000.0)
    return String.format("%.1f", amount)
}
