package com.aiconference.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.aiconference.app.tiles.TileManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TurnOrderSheet(manager: TileManager, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF1A1A20)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Who speaks, in order", color = Color.White)
            Text("Long-press a row and drag it. The next speaker waits until this reply goes quiet.", color = Color(0xFF9A9AA5))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Random order each round", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = manager.turnRandom, onCheckedChange = { manager.updateTurnRandom(it) })
            }
            val order = manager.turnSnapshot().also { manager.turnRevision }
            order.forEachIndexed { index, service ->
                var dragged by remember(service) { mutableFloatStateOf(0f) }
                var from by remember(service) { mutableIntStateOf(index) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF101014))
                        .pointerInput(index, manager.turnSnapshot()) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { from = index; dragged = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragged += amount.y
                                    val step = (dragged / 56f).toInt()
                                    if (step != 0) {
                                        val target = (from + step).coerceIn(0, manager.turnSnapshot().lastIndex)
                                        if (target != from) {
                                            manager.moveTurn(from, target)
                                            from = target
                                            dragged = 0f
                                        }
                                    }
                                },
                            )
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${index + 1}", color = service.accent, modifier = Modifier.padding(end = 12.dp))
                    Text(service.label, color = Color.White, modifier = Modifier.weight(1f))
                    TextButton(onClick = { manager.moveTurn(index, (index - 1).coerceAtLeast(0)) }) { Text("Up") }
                    TextButton(onClick = {
                        manager.moveTurn(index, (index + 1).coerceAtMost(manager.turnSnapshot().lastIndex))
                    }) { Text("Down") }
                }
            }
        }
    }
}
