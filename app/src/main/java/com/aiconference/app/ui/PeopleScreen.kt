package com.aiconference.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiconference.app.tiles.AiService

/** Who is signed in, and the way in for whoever is not. */
@Composable
fun PeopleScreen(people: List<Person>, onSignIn: (AiService) -> Unit, onStart: () -> Unit) {
    Screen(background = Look.Ground, content = Look.Ink) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Get everyone in the room",
                style = Look.heading(34.sp),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 36.dp),
            )
            Text(
                "Sign in with Google once. After that, each one is just a tap on your account.",
                color = Look.Quiet,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp),
            )
            people.forEach { PersonRow(it) { onSignIn(it.service) } }
        }
        val ready = people.count { it.presence == Presence.READY }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Pill(startLabel(people), onStart, Modifier.fillMaxWidth(), Look.Ink, Color.White, enabled = ready > 0)
            if (ready in 1..3) Text("You can add the others later.", color = Look.Quiet, fontSize = 15.sp)
        }
    }
}

@Composable
private fun PersonRow(person: Person, onSignIn: () -> Unit) {
    Surface(color = Look.Paper, contentColor = Look.Ink, shape = RoundedCornerShape(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Badge(person.service, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(person.service.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    when (person.presence) {
                        Presence.CHECKING -> "Checking…"
                        Presence.SIGNED_OUT -> "Not signed in"
                        Presence.READY -> "Ready"
                    },
                    color = Look.Quiet,
                    fontSize = 15.sp,
                )
            }
            when (person.presence) {
                Presence.SIGNED_OUT -> Pill("Sign in", onSignIn, fill = Look.Ink, ink = Color.White)
                Presence.READY -> Icon(Icons.Filled.Check, null, tint = Look.Ready)
                Presence.CHECKING -> Unit
            }
        }
    }
}
