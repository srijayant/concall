package com.aiconference.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiconference.app.tiles.AiService

/** Everything the call shows. [order] is who speaks, in order, when taking turns. */
data class CallState(
    val people: List<Person>,
    val takingTurns: Boolean,
    val order: List<AiService>,
    /** Whose turn it is. Only meaningful when taking turns. */
    val turn: AiService,
    val speaking: AiService?,
    val status: String,
    val micOpen: Boolean,
    val speakerOn: Boolean,
    val cameraOn: Boolean,
) {
    val onStage: AiService? get() = if (takingTurns) turn else speaking

    /** Who comes after the current turn. Someone not signed in is passed over. */
    val upNext: List<AiService>
        get() {
            val at = order.indexOf(turn).coerceAtLeast(0)
            return (order.drop(at + 1) + order.take(at)).filter { signedIn(it) }
        }

    fun signedIn(service: AiService): Boolean =
        people.firstOrNull { it.service == service }?.presence != Presence.SIGNED_OUT

    /** The words beside a name. */
    fun note(service: AiService): String = when {
        !signedIn(service) -> "Not signed in"
        service == AiService.GEMINI -> "No voice on its website"
        service == onStage -> "On now"
        !takingTurns -> "Listening"
        upNext.indexOf(service) == 0 -> "Next"
        else -> "Then"
    }
}

class CallActions(
    val onMode: (takeTurns: Boolean) -> Unit,
    val onOrder: () -> Unit,
    val onSkip: () -> Unit,
    val onOpenPage: (AiService) -> Unit,
    val onMic: () -> Unit,
    val onCamera: () -> Unit,
    val onSpeaker: () -> Unit,
    val onLeave: () -> Unit,
)

/** The voice call. The pages doing the talking run underneath; tapping a name brings one up. */
@Composable
fun CallScreen(state: CallState, actions: CallActions, camera: @Composable () -> Unit) {
    Screen(background = Look.Ink, content = Color.White, lightBars = false) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Leave the call", actions.onLeave, ink = Color.White)
            Text("On the call", style = Look.heading(22.sp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Look.InkRaised)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Choice("Take turns", state.takingTurns, Modifier.weight(1f)) { actions.onMode(true) }
            Choice("Everyone at once", !state.takingTurns, Modifier.weight(1f)) { actions.onMode(false) }
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Stage(state, camera)
            val listed = state.people.map { it.service }.filter { it != state.onStage }
                .sortedBy { service ->
                    val place = if (state.takingTurns) state.upNext.indexOf(service) else 0
                    if (place < 0) Int.MAX_VALUE else place
                }
            listed.forEach { service ->
                CallRow(service, state.note(service)) { actions.onOpenPage(service) }
            }
            if (state.takingTurns) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Change order", actions.onOrder, Modifier.weight(1f), ink = Color.White)
                    val next = state.upNext.firstOrNull()
                    if (next != null) {
                        Pill("Skip to ${next.label}", actions.onSkip, Modifier.weight(1f), fill = Color.White)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            CallButton(
                if (state.micOpen) Icons.Filled.Mic else Icons.Filled.MicOff,
                if (state.micOpen) "Mute me" else "Unmute me",
                !state.micOpen,
                actions.onMic,
            )
            CallButton(
                if (state.cameraOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                if (state.cameraOn) "Hide me" else "Show me",
                state.cameraOn,
                actions.onCamera,
            )
            CallButton(
                if (state.speakerOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.PhoneInTalk,
                if (state.speakerOn) "Speaker" else "Earpiece",
                state.speakerOn,
                actions.onSpeaker,
            )
            CallButton(Icons.Filled.CallEnd, "Leave", false, actions.onLeave, fill = Look.Stop)
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (on) Color.White else Color.Transparent,
        contentColor = if (on) Look.Ink else Color.White,
        modifier = modifier.semantics { selected = on },
    ) {
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Text(label, fontSize = boxedText(15.sp, 17.dp), fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** The big card: whoever has the floor, and the person's own camera when it is on. */
@Composable
private fun Stage(state: CallState, camera: @Composable () -> Unit) {
    val who = state.onStage
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(who?.accent ?: Look.InkRaised),
    ) {
        Column(
            modifier = Modifier.padding(24.dp).padding(end = if (state.cameraOn) 100.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(who?.label ?: "Just talk", style = Look.heading(40.sp))
            Bars(moving = state.speaking != null)
            Text(state.status, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
        }
        if (state.cameraOn) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(96.dp, 128.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Look.Ink),
            ) { camera() }
        }
    }
}

@Composable
private fun Bars(moving: Boolean) {
    val heights = listOf(18, 34, 52, 30, 60, 42, 24, 46, 20)
    val swing = if (moving) {
        val beat = rememberInfiniteTransition(label = "voice")
        beat.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
            label = "voice",
        ).value
    } else {
        0f
    }
    Row(
        modifier = Modifier.height(60.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        heights.forEachIndexed { index, tall ->
            val share = if (!moving) 0f else if (index % 2 == 0) swing else 1.45f - swing
            Box(
                Modifier
                    .width(8.dp)
                    .height((tall * share).coerceAtLeast(8f).dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
private fun CallRow(service: AiService, note: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = Color.Transparent, contentColor = Color.White, shape = RoundedCornerShape(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Badge(service, 40.dp)
            Text(service.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                note,
                fontSize = 15.sp,
                color = Look.QuietOnInk,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CallButton(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    fill: Color? = null,
) {
    Column(
        modifier = Modifier.width(80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RoundButton(
            icon = icon,
            description = label,
            onClick = onClick,
            size = 60.dp,
            fill = fill ?: if (on) Color.White else Look.InkRaised,
            ink = if (on && fill == null) Look.Ink else Color.White,
        )
        Text(label, fontSize = boxedText(14.sp, 15.dp), maxLines = 1)
    }
}
