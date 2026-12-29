package com.aiconference.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiconference.app.relay.DiscussionFiles
import com.aiconference.app.relay.EndedDiscussion
import com.aiconference.app.relay.RelayMessage
import com.aiconference.app.relay.RelayThread
import com.aiconference.app.tiles.AiService

/** Home. One message goes to everyone who is switched on, and every answer lands in the same thread. */
@Composable
fun ChatScreen(
    people: List<Person>,
    messages: List<RelayMessage>,
    busy: Boolean,
    talking: Boolean,
    queued: String,
    ended: EndedDiscussion?,
    onResume: () -> Unit,
    onShare: (EndedDiscussion) -> Unit,
    draft: MutableState<String>,
    onSend: (String) -> Boolean,
    onTalking: (Boolean) -> Unit,
    onTogglePerson: (AiService) -> Unit,
    onPeople: () -> Unit,
    onCall: () -> Unit,
    onNewChat: () -> Unit,
    onEnd: () -> Unit,
    onNote: () -> Unit,
    onRead: (RelayMessage) -> Unit,
    onLetThemReply: (Long) -> Unit,
) {
    Screen(background = Look.Paper, content = Look.Ink) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("AI Con Call", style = Look.heading(boxedText(24.sp, 25.dp)), maxLines = 1, modifier = Modifier.weight(1f))
            RoundButton(Icons.Filled.AddComment, "New chat", onNewChat, enabled = messages.isNotEmpty())
            RoundButton(Icons.Filled.EditNote, "Edit the group note", onNote)
            Pill("Call", onCall, fill = Look.Ink, ink = Color.White, icon = Icons.Filled.Call)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            people.forEach { person ->
                NameTag(
                    person = person,
                    onClick = {
                        if (person.presence == Presence.SIGNED_OUT) onPeople() else onTogglePerson(person.service)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Look.Ground)) {
            if (messages.isEmpty()) {
                EmptyChat(people, onPeople)
            } else {
                Thread(people, messages, busy, talking && ended == null, queued, onRead, onLetThemReply)
            }
        }
        if (ended != null) {
            Ended(ended, onResume, onShare, onNewChat)
            return@Screen
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (messages.isEmpty()) {
                Spacer(Modifier)
            } else {
                Text(
                    "End discussion",
                    color = Look.Stop,
                    fontSize = boxedText(14.sp, 17.dp),
                    maxLines = 1,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onEnd)
                        .heightIn(min = 44.dp)
                        .wrapContentHeight()
                        .padding(horizontal = 12.dp),
                )
            }
            TalkSwitch(talking, onTalking)
        }
        Composer(
            hint = composerHint(people),
            enabled = people.any { it.listening },
            draft = draft,
            onSend = onSend,
        )
    }
}

@Composable
private fun TalkSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 44.dp)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Talk to each other", color = Look.Quiet, fontSize = boxedText(13.sp, 15.dp), maxLines = 1)
        Box(
            modifier = Modifier
                .requiredSize(30.dp, 18.dp)
                .background(if (on) Look.Ink else Look.Outline, CircleShape)
                .padding(3.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(12.dp).background(Color.White, CircleShape))
        }
    }
}

/** Takes the place of the text box once the discussion is over. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Ended(
    ended: EndedDiscussion,
    onResume: () -> Unit,
    onShare: (EndedDiscussion) -> Unit,
    onNewChat: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (ended.name == null) "Discussion ended, but not saved" else "Discussion ended and saved", fontWeight = FontWeight.Bold)
        Text(
            when {
                ended.name == null -> "The file couldn’t be written. Tap Go on, then end it again to retry. New chat clears it."
                ended.uri == null -> ended.name
                else -> "Downloads › ${DiscussionFiles.FOLDER} › ${ended.name}"
            },
            color = Look.Quiet,
            fontSize = 14.sp,
        )
        // Wraps onto a second line when the phone's text is set large.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill("Go on", onResume)
            if (ended.uri != null) Pill("Share", { onShare(ended) })
            Pill("New chat", onNewChat, fill = Look.Ink, ink = Color.White)
        }
    }
}

@Composable
private fun NameTag(person: Person, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val service = person.service
    val ready = person.presence == Presence.READY
    val said = service.label + when {
        person.presence == Presence.SIGNED_OUT -> ", not signed in"
        person.presence == Presence.CHECKING -> ", getting ready"
        person.on -> ", gets your message"
        else -> ", left out"
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (person.listening) service.accent else Look.Paper,
        contentColor = when {
            person.listening -> Color.White
            ready -> service.accent
            else -> Look.Quiet
        },
        border = BorderStroke(2.dp, if (ready) service.accent else Look.Ground),
        modifier = modifier.semantics {
            contentDescription = said
            selected = person.listening
        },
    ) {
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Text(service.label, fontSize = boxedText(14.sp, 16.dp), fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyChat(people: List<Person>, onPeople: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ask once, hear from everyone", style = Look.heading(28.sp))
        Text(
            "Your message goes to every name lit up above. Tap a name to leave someone out.",
            color = Look.Quiet,
            fontSize = 17.sp,
            lineHeight = 24.sp,
        )
        val missing = people.filter { it.presence == Presence.SIGNED_OUT }.map { it.service.label }
        if (missing.isNotEmpty()) {
            Pill("Sign in to " + missing.joinToString(", "), onPeople, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Thread(
    people: List<Person>,
    messages: List<RelayMessage>,
    busy: Boolean,
    talking: Boolean,
    queued: String,
    onRead: (RelayMessage) -> Unit,
    onLetThemReply: (Long) -> Unit,
) {
    val list = rememberLazyListState()
    val last = messages.last()
    val listening = people.filter { it.listening }.map { it.service }
    val answers = RelayThread.answers(RelayThread.roundOf(messages, last.id)).filterKeys { it in listening }
    val canReply = talking && !busy && RelayThread.crossTalk(answers, listening).isNotEmpty()

    LaunchedEffect(messages.size, queued) {
        list.animateScrollToItem(messages.lastIndex + if (queued.isNotBlank()) 1 else 0)
    }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(messages, key = { it.id }) { message ->
            val from = message.from
            when {
                message.auto -> Text(
                    message.text,
                    color = Look.Quiet,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                from == null -> MyBubble(message.text)
                message.passed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Badge(from)
                    Text(
                        "${from.label} has nothing to add",
                        color = Look.Quiet,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                message.pending -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Badge(from)
                    Text(
                        "${from.label} is writing…",
                        color = Look.Quiet,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                message.failed -> Reply(from, "See why", message.text) {
                    onRead(message)
                }
                else -> Reply(from, "Open", message.text) { onRead(message) }
            }
        }
        if (queued.isNotBlank()) {
            item(key = "queued") {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MyBubble(queued)
                    Text("Goes out when they finish this round", color = Look.Quiet, fontSize = 14.sp)
                }
            }
        }
        if (canReply) {
            item(key = "reply") {
                Pill("Keep talking", { onLetThemReply(last.id) }, Modifier.padding(start = 46.dp))
            }
        }
    }
}

@Composable
private fun MyBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(color = Look.Ink, contentColor = Color.White, shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)) {
            SelectionContainer {
                Text(text, modifier = Modifier.widthIn(max = 280.dp).padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}

@Composable
private fun Reply(from: AiService, action: String, text: String, onClick: () -> Unit) {
    var cut by remember(text) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Badge(from)
        Surface(
            onClick = onClick,
            color = Look.Paper,
            contentColor = Look.Ink,
            shape = RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp),
            modifier = Modifier.weight(1f),
        ) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(from.label, color = from.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (cut) "Read all" else action, color = Look.Quiet, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                Text(text, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 10, overflow = TextOverflow.Ellipsis, onTextLayout = { cut = it.hasVisualOverflow })
            }
        }
    }
}

/** One answer at full length, with the rest of its round a tap away. */
@Composable
fun AnswerScreen(
    round: List<RelayMessage>,
    startWith: AiService,
    busy: Boolean,
    onBack: () -> Unit,
    onOpenPage: (AiService) -> Unit,
    onAskOthers: (RelayMessage) -> Unit,
    onReply: (AiService, String) -> Boolean,
) {
    var who by rememberSaveable { mutableStateOf(startWith) }
    val question = round.firstOrNull { it.from == null }?.text.orEmpty()
    val replies = round.filter { it.from != null }
    val shown = replies.firstOrNull { it.from == who }

    Screen(background = Look.Paper, content = Look.Ink) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to chat", onBack)
            Text(question, color = Look.Quiet, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            replies.mapNotNull { it.from }.forEach { service ->
                val on = service == who
                Surface(
                    onClick = { who = service },
                    shape = RoundedCornerShape(12.dp),
                    color = if (on) service.accent else Look.Ground,
                    contentColor = if (on) Color.White else service.accent,
                    modifier = Modifier.weight(1f).semantics { selected = on },
                ) {
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(service.label, fontSize = boxedText(14.sp, 16.dp), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
        key(who) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(who.label, style = Look.heading(28.sp), color = who.accent)
                SelectionContainer {
                    Text(
                        when {
                            shown == null || shown.pending -> "${who.label} is still writing…"
                            shown.failed -> shown.text
                            else -> shown.text
                        },
                        fontSize = 18.sp,
                        lineHeight = 27.sp,
                    )
                }
                Pill("Open ${who.label}’s own page", { onOpenPage(who) })
                if (shown?.details?.isNotEmpty() == true) {
                    val clipboard = LocalClipboardManager.current
                    Pill("Copy details for a fix", { clipboard.setText(AnnotatedString(shown.details)) })
                }
            }
        }
        if (shown != null && !shown.pending && !shown.failed && !shown.passed) {
            Pill(
                "Ask the others what they think of this",
                { onAskOthers(shown) },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                enabled = !busy,
            )
        }
        Composer("Reply to ${who.label}", !busy, rememberSaveable { mutableStateOf("") }, onSend = { onReply(who, it) })
    }
}

@Composable
private fun Composer(hint: String, enabled: Boolean, draft: MutableState<String>, onSend: (String) -> Boolean) {
    var text by draft
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f).semantics { contentDescription = hint },
            textStyle = TextStyle(fontFamily = Look.Body, fontSize = 16.sp, lineHeight = 22.sp, color = Look.Ink),
            cursorBrush = SolidColor(Look.Ink),
            maxLines = 5,
            decorationBox = { field ->
                Box(
                    modifier = Modifier
                        .heightIn(min = 50.dp)
                        .border(1.dp, Look.Outline, RoundedCornerShape(25.dp))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (text.isEmpty()) Text(hint, color = Look.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            },
        )
        RoundButton(
            icon = Icons.Filled.ArrowUpward,
            description = "Send",
            onClick = { if (onSend(text.trim())) text = "" },
            size = 50.dp,
            fill = if (enabled && text.isNotBlank()) Look.Ink else Look.Outline,
            ink = Color.White,
            enabled = enabled && text.isNotBlank(),
        )
    }
}
