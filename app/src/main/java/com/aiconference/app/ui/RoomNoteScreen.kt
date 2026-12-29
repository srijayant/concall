package com.aiconference.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiconference.app.relay.RoomNote

/** The note every AI gets before the first message. */
@Composable
fun RoomNoteScreen(saved: String, onBack: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(saved) }
    Screen(background = Look.Paper, content = Look.Ink) {
        PageHeader("Group note", onBack)
        Text(
            "Each AI reads this before your first message, and again if you change it or start a new chat. " +
                "${RoomNote.YOU} and ${RoomNote.OTHERS} turn into names. Leave it empty to send nothing.",
            color = Look.Quiet,
            fontSize = 15.sp,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .border(1.dp, Look.Outline, RoundedCornerShape(18.dp))
                .padding(16.dp)
                .semantics { contentDescription = "Group note" },
            textStyle = TextStyle(fontFamily = Look.Body, fontSize = 16.sp, lineHeight = 23.sp, color = Look.Ink),
            cursorBrush = SolidColor(Look.Ink),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Pill("Use the original", { text = RoomNote.DEFAULT }, Modifier.weight(1f), enabled = text != RoomNote.DEFAULT)
            Pill("Save", { onSave(text) }, Modifier.weight(1f), Look.Ink, Color.White, enabled = text.trim() != saved)
        }
    }
}
