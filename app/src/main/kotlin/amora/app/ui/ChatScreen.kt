package amora.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import amora.app.AppGraph
import amora.app.security.ApiKey
import amora.core.chat.Phase
import amora.core.model.ChatMessage
import amora.core.model.Role
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(graph: AppGraph, onOpenSettings: () -> Unit) {
    val conversation = graph.conversation
    val messages by conversation.messages.collectAsState()
    val draft by conversation.draftReply.collectAsState()
    val phase by conversation.phase.collectAsState()
    val handsFree by conversation.handsFree.collectAsState()
    val notice by conversation.notice.collectAsState()
    val voiceProblem by graph.elevenSpeaker.problem.collectAsState()
    val mood by conversation.mood.collectAsState()
    val heard by conversation.heardPartial.collectAsState()
    val level by conversation.voiceLevel.collectAsState()
    val settings by graph.settings.settings.collectAsState()
    val keysVersion by graph.keys.version.collectAsState()
    val hasKey = remember(keysVersion) { graph.keys.has(ApiKey.ANTHROPIC) }

    val context = LocalContext.current
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingMicAction?.invoke()
        pendingMicAction = null
    }
    fun withMic(action: () -> Unit) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            pendingMicAction = action
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Keep the screen awake while talking hands-free.
    val view = LocalView.current
    DisposableEffect(handsFree) {
        view.keepScreenOn = handsFree
        onDispose { view.keepScreenOn = false }
    }

    val imeVisible = WindowInsets.isImeVisible
    val avatarHeight by animateDpAsState(if (imeVisible) 150.dp else 290.dp, tween(350), label = "avatarHeight")

    val listState = rememberLazyListState()
    val itemCount = messages.size + (if (draft != null) 1 else 0) + (if (phase == Phase.THINKING && draft.isNullOrEmpty()) 1 else 0)
    LaunchedEffect(itemCount, draft?.length) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    Box(Modifier.fillMaxSize().background(backgroundBrush())) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            // Header: her, alive.
            Box(Modifier.fillMaxWidth().height(avatarHeight)) {
                AnimatedWoman(
                    phase = phase,
                    mood = mood,
                    hair = settings.hair,
                    voiceLevel = level,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 8.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (phase == Phase.SPEAKING) conversation.interrupt()
                        },
                )
                IconButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(settings.herName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "  ·  " + statusText(phase, hasKey),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (phase == Phase.IDLE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
            }

            AnimatedVisibility(notice != null) {
                NoticeCard(notice.orEmpty(), onOpenSettings, onDismiss = conversation::dismissNotice)
            }
            AnimatedVisibility(voiceProblem != null) {
                NoticeCard(voiceProblem.orEmpty(), onOpenSettings, onDismiss = graph.elevenSpeaker::dismissProblem)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (messages.isEmpty() && draft == null) {
                    item { WelcomeCard(settings.herName, hasKey, onOpenSettings) }
                }
                items(messages, key = { it.id }) { Bubble(it) }
                if (phase == Phase.THINKING && draft.isNullOrEmpty()) {
                    item(key = "typing") { TypingBubble() }
                }
                if (!draft.isNullOrEmpty()) {
                    item(key = "draft") { Bubble(ChatMessage("draft", Role.HER, draft!!, 0)) }
                }
            }

            AnimatedVisibility(phase == Phase.LISTENING) {
                Text(
                    heard.ifBlank { "I'm listening… 💗" },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            InputBar(
                phase = phase,
                handsFree = handsFree,
                voiceReplies = settings.voiceReplies,
                onSend = { conversation.send(it) },
                onMic = { withMic { conversation.listen() } },
                onHandsFree = { on -> if (on) withMic { conversation.setHandsFree(true) } else conversation.setHandsFree(false) },
                onVoiceReplies = { on -> graph.settings.update { it.copy(voiceReplies = on) }; if (!on) conversation.interrupt() },
                onStop = conversation::interrupt,
                onCancel = conversation::cancelTurn,
            )
        }
    }
}

private fun statusText(phase: Phase, hasKey: Boolean) = when (phase) {
    Phase.LISTENING -> "listening…"
    Phase.THINKING -> "thinking…"
    Phase.SPEAKING -> "speaking… (tap her to stop)"
    Phase.IDLE -> if (hasKey) "online 💗" else "waiting for her key"
}

@Composable
private fun NoticeCard(text: String, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if ("Settings" in text) {
                IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Open settings") }
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Dismiss") }
        }
    }
}

@Composable
private fun WelcomeCard(herName: String, hasKey: Boolean, onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (hasKey) {
                Text("Say hi to $herName 👋", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Type a message, or tap the mic and talk. Tap ∞ for hands-free conversation.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text("Hi, I'm $herName 💕", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "To wake me up, add your Anthropic API key in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = onOpenSettings) { Text("Open Settings") }
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage) {
    val mine = m.role == Role.USER
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        val shape = RoundedCornerShape(
            topStart = 18.dp, topEnd = 18.dp,
            bottomStart = if (mine) 18.dp else 4.dp, bottomEnd = if (mine) 4.dp else 18.dp,
        )
        val background: Brush = when {
            m.isError -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surfaceVariant))
            mine -> Brush.linearGradient(listOf(Rose, RoseDeep))
            else -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface))
        }
        Box(
            Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .background(background)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            Text(
                m.text,
                color = when {
                    m.isError -> MaterialTheme.colorScheme.onSurfaceVariant
                    mine -> Color.White
                    else -> MaterialTheme.colorScheme.onSurface
                },
                fontStyle = if (m.isError) FontStyle.Italic else FontStyle.Normal,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            )
        }
    }
}

@Composable
private fun TypingBubble() {
    val t = rememberInfiniteTransition(label = "typing")
    Row(Modifier.fillMaxWidth()) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(3) { i ->
                    val a by t.animateFloat(
                        0.25f, 1f,
                        infiniteRepeatable(tween(500, delayMillis = i * 160), RepeatMode.Reverse),
                        label = "dot$i",
                    )
                    Box(Modifier.size(8.dp).alpha(a).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    phase: Phase,
    handsFree: Boolean,
    voiceReplies: Boolean,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    onHandsFree: (Boolean) -> Unit,
    onVoiceReplies: (Boolean) -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val canSend = text.isNotBlank() && phase != Phase.THINKING
    fun send() {
        if (!canSend) return
        onSend(text)
        text = ""
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconToggleButton(checked = voiceReplies, onCheckedChange = onVoiceReplies) {
            Icon(
                if (voiceReplies) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = if (voiceReplies) "Voice replies on" else "Voice replies off",
                tint = if (voiceReplies) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconToggleButton(checked = handsFree, onCheckedChange = onHandsFree) {
            Icon(
                Icons.Rounded.AllInclusive,
                contentDescription = if (handsFree) "Hands-free on" else "Hands-free off",
                tint = if (handsFree) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f),
            placeholder = { Text("Message…") },
            shape = RoundedCornerShape(24.dp),
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
        )
        Spacer(Modifier.size(6.dp))
        when {
            phase == Phase.THINKING -> FilledIconButton(onClick = onCancel, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.Stop, contentDescription = "Stop her reply")
            }
            text.isNotBlank() -> FilledIconButton(onClick = { send() }, enabled = canSend, modifier = Modifier.size(52.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
            }
            phase == Phase.SPEAKING -> FilledIconButton(onClick = onStop, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.Stop, contentDescription = "Stop speaking")
            }
            else -> {
                val pulse = rememberInfiniteTransition(label = "mic")
                val scale by pulse.animateFloat(1f, 1.12f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "micPulse")
                val listening = phase == Phase.LISTENING
                FilledIconButton(
                    onClick = onMic,
                    enabled = phase != Phase.THINKING,
                    modifier = Modifier.size(if (listening) (52 * scale).dp else 52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (listening) RoseDeep else MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = if (listening) "Stop listening" else "Talk")
                }
            }
        }
    }
}
