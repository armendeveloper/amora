package amora.app.ui

import android.content.Intent
import amora.app.AppGraph
import amora.app.security.ApiKey
import amora.core.model.Depth
import amora.core.model.HairColor
import amora.core.model.Personality
import amora.core.voice.VoiceInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val Languages = listOf("hy-AM" to "Armenian", "en-US" to "English", "ru-RU" to "Russian")

private fun sampleFor(tag: String) = when (tag.substringBefore('-')) {
    "hy" -> "Բարև, սիրելիս։ Ես այստեղ եմ քեզ համար։"
    "ru" -> "Привет! Я здесь, рядом с тобой."
    else -> "Hi love, I'm right here with you."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(graph: AppGraph, onBack: () -> Unit, onOpenMemories: () -> Unit) {
    val s by graph.settings.settings.collectAsState()
    val keysVersion by graph.keys.version.collectAsState()
    val memories by graph.memories.memories.collectAsState()
    val ttsReady by graph.systemSpeaker.ready.collectAsState()
    val elevenProblem by graph.elevenSpeaker.problem.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun update(f: (amora.core.model.Settings) -> amora.core.model.Settings) = graph.settings.update(f)

    var confirmClear by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .systemBarsPadding()
            .imePadding(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("Her brain (Claude)") {
                KeyField(
                    label = "Anthropic API key",
                    saved = remember(keysVersion) { graph.keys.get(ApiKey.ANTHROPIC) },
                    onSave = { graph.keys.set(ApiKey.ANTHROPIC, it) },
                )
                Text("Thinking", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(s.depth == Depth.FAST, { update { it.copy(depth = Depth.FAST) } }, { Text("Fast replies") })
                    FilterChip(s.depth == Depth.DEEP, { update { it.copy(depth = Depth.DEEP) } }, { Text("Deeper, slower") })
                }
            }

            Section("Her") {
                OutlinedTextField(s.herName, { v -> update { it.copy(herName = v) } }, Modifier.fillMaxWidth(), label = { Text("Her name") }, singleLine = true)
                OutlinedTextField(s.userName, { v -> update { it.copy(userName = v) } }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
                Text("Personality", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Personality.SWEET to "Sweet & caring",
                        Personality.PLAYFUL to "Playful & teasing",
                        Personality.CALM to "Calm & supportive",
                        Personality.CUSTOM to "Custom",
                    ).forEach { (p, label) ->
                        FilterChip(s.personality == p, { update { it.copy(personality = p) } }, { Text(label) })
                    }
                }
                if (s.personality == Personality.CUSTOM) {
                    OutlinedTextField(
                        s.customPersonality, { v -> update { it.copy(customPersonality = v) } },
                        Modifier.fillMaxWidth(), label = { Text("Describe her personality") }, minLines = 3,
                    )
                }
                Text("Hair colour", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HairColor.entries.forEach { h ->
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(hairColorOf(h))
                                .border(if (s.hair == h) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline), CircleShape)
                                .clickable { update { it.copy(hair = h) } },
                        )
                    }
                }
            }

            Section("Voice") {
                Text("Language you speak to her in", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Languages.forEach { (tag, name) ->
                        FilterChip(s.voiceLanguage == tag, { update { it.copy(voiceLanguage = tag, systemVoiceName = null) } }, { Text(name) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Speak her replies out loud", Modifier.weight(1f))
                    Switch(s.voiceReplies, { v -> update { it.copy(voiceReplies = v) } })
                }
                val supported = remember(s.voiceLanguage, ttsReady) { graph.systemSpeaker.supports(s.voiceLanguage) }
                val usesNatural = remember(keysVersion, s.elevenVoiceId) { graph.speaker.usesNaturalVoice() }
                Text(
                    when {
                        usesNatural -> "Using her natural ElevenLabs voice ✓"
                        supported -> "Using your phone's built-in voice ✓"
                        else -> "Your phone has no ${Languages.firstOrNull { it.first == s.voiceLanguage }?.second ?: s.voiceLanguage} voice. Add an ElevenLabs key below, or install a voice in your phone's text-to-speech settings."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (usesNatural || supported) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
                if (!usesNatural) {
                    val voices = remember(s.voiceLanguage, ttsReady) { graph.systemSpeaker.voices(s.voiceLanguage).map { it.name } }
                    if (voices.isNotEmpty()) {
                        Picker(
                            label = "Phone voice",
                            current = s.systemVoiceName ?: "Automatic",
                            options = listOf("Automatic") + voices,
                            onPick = { index -> update { it.copy(systemVoiceName = if (index == 0) null else voices[index - 1]) } },
                        )
                    }
                    Text("Pitch: ${"%.1f".format(s.pitch)}", style = MaterialTheme.typography.labelLarge)
                    Slider(s.pitch, { v -> update { it.copy(pitch = v) } }, valueRange = 0.7f..1.5f)
                    Text("Speed: ${"%.1f".format(s.speechRate)}", style = MaterialTheme.typography.labelLarge)
                    Slider(s.speechRate, { v -> update { it.copy(speechRate = v) } }, valueRange = 0.6f..1.6f)
                    OutlinedButton(onClick = { context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                        Text("Phone text-to-speech settings")
                    }
                }
                Button(onClick = {
                    graph.speaker.stop()
                    if (graph.speaker.canSpeak()) graph.speaker.speak(sampleFor(s.voiceLanguage))
                }) { Text("Test her voice") }
            }

            Section("Natural voice (ElevenLabs, optional)") {
                Text(
                    "Add an ElevenLabs key and pick a voice to make her sound human. Armenian works with the v4 and v3 models. The free plan can't use Voice Library voices through the API.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                KeyField(
                    label = "ElevenLabs API key",
                    saved = remember(keysVersion) { graph.keys.get(ApiKey.ELEVENLABS) },
                    onSave = { graph.keys.set(ApiKey.ELEVENLABS, it) },
                )
                var voices by remember { mutableStateOf<List<VoiceInfo>>(emptyList()) }
                var loadMessage by remember { mutableStateOf<String?>(null) }
                OutlinedButton(onClick = {
                    loadMessage = "Loading…"
                    scope.launch {
                        runCatching { graph.eleven.voices() }
                            .onSuccess { voices = it; loadMessage = if (it.isEmpty()) "No voices in your account." else null }
                            .onFailure { loadMessage = "Couldn't load voices: ${it.message}" }
                    }
                }) { Text("Load my voices") }
                loadMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (voices.isNotEmpty()) {
                    Picker(
                        label = "Her voice",
                        current = s.elevenVoiceName.ifBlank { "Choose…" },
                        options = voices.map { if (it.description.isBlank()) it.name else "${it.name} (${it.description})" },
                        onPick = { index ->
                            val v = voices[index]
                            update { it.copy(elevenVoiceId = v.id, elevenVoiceName = v.name) }
                        },
                    )
                }
                OutlinedTextField(
                    s.elevenVoiceId, { v -> update { it.copy(elevenVoiceId = v.trim(), elevenVoiceName = "") } },
                    Modifier.fillMaxWidth(), label = { Text("Voice ID") }, singleLine = true,
                    supportingText = { if (s.elevenVoiceName.isNotBlank()) Text(s.elevenVoiceName) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(s.elevenModel == "eleven_v4_turbo", { update { it.copy(elevenModel = "eleven_v4_turbo") } }, { Text("v4 Turbo (fast)") })
                    FilterChip(s.elevenModel == "eleven_v4", { update { it.copy(elevenModel = "eleven_v4") } }, { Text("v4 (most expressive)") })
                }
                elevenProblem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }

            Section("Memories") {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onOpenMemories).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("What she remembers about you (${memories.size})", Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }

            Section("Chat") {
                OutlinedButton(onClick = { confirmClear = true }) { Text("Clear chat history") }
                Text("Her memories are kept when you clear the chat.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the chat?") },
            text = { Text("All messages will be deleted from this phone. This can't be undone. Her memories stay.") },
            confirmButton = { TextButton(onClick = { graph.conversation.clearChat(); confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

/** A key field that never shows the saved key, only its last 4 characters. */
@Composable
private fun KeyField(label: String, saved: String?, onSave: (String?) -> Unit) {
    var input by remember { mutableStateOf("") }
    if (!saved.isNullOrBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(" $label saved (…${saved.takeLast(4)})", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { onSave(null) }) { Text("Remove") }
        }
    } else {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(label) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Button(onClick = { onSave(input); input = "" }, enabled = input.isNotBlank()) { Text("Save key") }
    }
}

@Composable
private fun Picker(label: String, current: String, options: List<String>, onPick: (index: Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: $current", Modifier.weight(1f), maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { onPick(i); open = false })
            }
        }
    }
}
