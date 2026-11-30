# Amora (AI Companion) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A personal Android app where an affectionate AI girlfriend ("Amora", renamable) chats by text and voice, in Armenian by default, remembers the owner, and speaks with the phone's voice or an optional ElevenLabs voice.

**Architecture:** Two Gradle modules. `:core` is plain Kotlin/JVM holding all testable logic (stores, prompt, Claude streaming + memory tools, ElevenLabs client, sentence splitting, the conversation loop) behind small interfaces. `:app` is the Android shell: Keystore-encrypted keys, `SpeechRecognizer` / `TextToSpeech` / MediaPlayer adapters implementing the core interfaces, and Jetpack Compose screens. Data is JSON files in the app's private storage.

**Tech Stack:** Kotlin 2.4.21, AGP 9.4.1 (built-in Kotlin), Gradle 9.8.1, Jetpack Compose (BOM 2026.09.00) + Material 3, kotlinx-coroutines, kotlinx-serialization, Anthropic Java SDK `com.anthropic:anthropic-java:3.14.0`, OkHttp (ElevenLabs), JUnit 4 + MockWebServer.

**Spec:** `docs/superpowers/specs/2026-11-30-ai-companion-design.md`

## Global Constraints

- Package roots: `amora.core` (`:core`), `amora.app` (`:app`); applicationId `io.github.armendeveloper.amora`; app label "Amora".
- compileSdk 37, targetSdk 36, minSdk 26; bytecode target 17; Gradle runs on the installed JDK 21. Toolchain matches a known-good local AGP 9 / Kotlin 2.4 setup.
- Model id exactly `claude-opus-5-5`; streaming; `maxTokens` 16000; effort `LOW` for Fast (default), `HIGH` for Deep; header `anthropic-beta: server-side-fallback-2026-07-01` and body `"fallbacks": "default"` on every request; top-level `cache_control` ephemeral.
- ElevenLabs: `POST {base}/v1/text-to-speech/{voice_id}?output_format=mp3_44100_128`, header `xi-api-key`, body `text`, `model_id`, `language_code`; default model `eleven_v4_turbo`; voices from `GET {base}/v1/voices`.
- Default voice language `hy-AM`; ElevenLabs `language_code` = the part before `-` (`hy`).
- API keys never logged, stored only encrypted with an Android Keystore AES/GCM key.
- No background/locked-screen operation; screen kept on only while hands-free is on.
- Reply text in chat keeps emojis; spoken text has emojis, markdown, URLs and `*stage directions*` removed.
- No git commits unless the owner asks (the folder is not a repository).

## Review Focus

1. Armenian chosen but the phone's TTS has no Armenian voice and no ElevenLabs key → she must not speak (no wrong-language gibberish); replies stay text and the UI says why. Test: Task 6 `noVoiceForLanguage_repliesAreNotSpoken`.
2. Internet drops mid-reply → the partial text she already wrote is kept as her message, followed by a gentle error note; no crash; hands-free stops. Tests: Task 4 `streamCutOff_emitsFailedAfterText`, Task 6 `failureAfterPartialText_keepsPartialAndAddsError`.
3. Owner taps mic or sends while she is thinking or talking → sending while thinking is ignored; mic while speaking stops her first. Test: Task 6 `sendWhileThinking_isIgnored`, `listenWhileSpeaking_stopsSpeechFirst`.
4. App killed while writing a message → chat file ends in a broken line; app must still load everything else. Test: Task 2 `chatStore_skipsCorruptLines`.
5. Reply that is only an emoji or `*hugs you*` → nothing is spoken, nothing errors, hands-free goes back to listening. Test: Task 6 `unspeakableReply_handsFreeStillRelistens`.

---

### Task 1: Project scaffold + speech text utilities

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/*`, `gradlew`, `gradlew.bat`, `.gitignore`, `core/build.gradle.kts`, `app/build.gradle.kts` (shell only, completed in Task 7), `app/src/main/AndroidManifest.xml`
- Create: `core/src/main/kotlin/amora/core/text/SentenceSplitter.kt`, `core/src/main/kotlin/amora/core/text/SpeechText.kt`
- Test: `core/src/test/kotlin/amora/core/text/SentenceSplitterTest.kt`, `SpeechTextTest.kt`

**Interfaces:**
- Produces: `class SentenceSplitter(minChars: Int = 12) { fun feed(delta: String): List<String>; fun flush(): String? }`; `object SpeechText { fun speakable(text: String): String }`; `enum class Mood { NEUTRAL, HAPPY, LOVING, PLAYFUL, SAD, SURPRISED }`; `class MoodFilter { var mood: Mood? ; fun feed(delta: String): String; fun flush(): String }` (strips a leading `[mood:x]` tag, even split across deltas; returns visible text)

(Added for the avatar, §2a) Extra tests in `MoodFilterTest.kt`:
  - `stripsLeadingTagAcrossDeltas`: `feed("[mo")` → `""`, `feed("od:loving] Hi")` → `" Hi"` trimmed-start → `"Hi"`, `mood == LOVING`.
  - `unknownMoodIsNeutral`: `"[mood:grumpy]Hey"` → `"Hey"`, `NEUTRAL`.
  - `noTagPassesThrough`: `feed("Hello")` → `"Hello"` once more than 8 chars are seen or on `flush()`, `mood == null`.

- [ ] **Step 1: Scaffold.** Copy wrapper + version catalog layout from minddesk (Gradle 9.8.1, AGP 9.4.1, Kotlin 2.4.21, BOM 2026.09.00); `anthropicJava = "3.14.0"`; add `okhttp` + `mockwebserver` matching the OkHttp major the SDK pulls in. `:core` is `kotlin.jvm` + serialization.
- [ ] **Step 2: Write failing tests**
  - `splitsOnTerminatorFollowedBySpace`: `feed("Hi there. How are")` → `["Hi there."]`; `feed(" you?")` → `[]`; `flush()` → `"How are you?"`.
  - `armenianFullStopEndsSentence`: `feed("Բարև, սիրելիս։ Ինչպե՞ս ես։ ")` → `["Բարև, սիրելիս։", "Ինչպե՞ս ես։"]` (`՞` inside a word never splits).
  - `colonAsFullStop`: `feed("Լավ եմ: Իսկ դու՞ ")` → `["Լավ եմ:"]`.
  - `decimalAndEllipsisNotSplitMidway`: `feed("It costs 3.5 dollars... ok")` → `[]`, then `flush()` → whole text.
  - `shortFragmentsMerge`: `feed("Oh. Hey. I missed you so much! ")` → `["Oh. Hey. I missed you so much!"]` (fragments under `minChars` join the next).
  - `newlineEndsSentence`: `feed("First line\nSecond")` → `["First line"]`.
  - `speakable_stripsEmojiMarkdownActions`: `speakable("*smiles* **Hi** love 😘❤️ see https://x.y")` → `"Hi love see"`.
  - `speakable_emptyWhenNothingToSay`: `speakable("🥰 *hugs you*")` → `""`.
- [ ] **Step 3: Run** `./gradlew :core:test` → FAIL (unresolved references).
- [ ] **Step 4: Implement.** Splitter keeps a buffer; a terminator (`.` `!` `?` `…` `։` `:`) ends a sentence only when the next char is whitespace (so the last char of a delta waits for the next delta); `\n` always ends. Emoji removal: drop code points of type `OTHER_SYMBOL`, `SURROGATE` leftovers, variation selectors `U+FE0E/F`, ZWJ `U+200D`, skin tones `U+1F3FB..1F3FF`.
- [ ] **Step 5: Run** `./gradlew :core:test` → PASS.

### Task 2: Models and on-device stores

**Files:**
- Create: `core/src/main/kotlin/amora/core/model/Models.kt`, `core/src/main/kotlin/amora/core/store/{AmoraJson,ChatStore,MemoryStore,SettingsStore}.kt`
- Test: `core/src/test/kotlin/amora/core/store/StoresTest.kt`

**Interfaces:**
- Produces:
  - `enum class Role { USER, HER }`; `@Serializable data class ChatMessage(val id: String, val role: Role, val text: String, val at: Long, val isError: Boolean = false)`
  - `@Serializable data class Memory(val id: String, val text: String, val at: Long)`
  - `enum class Personality { SWEET, PLAYFUL, CALM, CUSTOM }`; `enum class Depth { FAST, DEEP }`
  - `@Serializable data class Settings(herName = "Amora", userName = "", personality = SWEET, customPersonality = "", voiceLanguage = "hy-AM", voiceReplies = true, systemVoiceName: String? = null, pitch = 1.1f, speechRate = 1.0f, elevenVoiceId = "", elevenVoiceName = "", elevenModel = "eleven_v4_turbo", depth = FAST, hair = HairColor.DARK_BROWN)`; `enum class HairColor { DARK_BROWN, BLACK, CHESTNUT, BLONDE, AUBURN }`
  - `class ChatStore(file: File) { fun load(): List<ChatMessage>; fun append(m: ChatMessage); fun clear() }` (JSON Lines)
  - `class MemoryStore(file: File, clock: () -> Long) { val memories: StateFlow<List<Memory>>; fun add(text: String): Memory; fun remove(id: String): Boolean; fun clear() }` (ids `m1`, `m2`, … never reused)
  - `class SettingsStore(file: File) { val settings: StateFlow<Settings>; fun update(f: (Settings) -> Settings) }`

- [ ] **Step 1: Write failing tests** (temp dir via JUnit `TemporaryFolder`)
  - `chatStore_roundTrips`: append 3 messages, new `ChatStore` on same file → `load()` equals the 3 in order.
  - `chatStore_skipsCorruptLines`: write 2 good lines + `{"id":"x","ro` → `load().size == 2`.
  - `chatStore_clearEmpties`.
  - `memoryStore_addsWithIncrementingIds`: `add("Likes tea").id == "m1"`, next `"m2"`; after `remove("m1")`, next add is `"m3"`; persists across instances.
  - `memoryStore_dedupesIgnoringCaseAndSpace`: `add("Likes tea")` twice (second `" likes TEA "`) → one memory, same id returned.
  - `settingsStore_defaultsWhenMissingOrCorrupt` → `Settings()`; `update { it.copy(herName = "Ani") }` persists.
- [ ] **Step 2: Run** `./gradlew :core:test` → FAIL.
- [ ] **Step 3: Implement** with `AmoraJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }`; writes go through a temp file + rename for `MemoryStore`/`SettingsStore`; `ChatStore.append` appends one line.
- [ ] **Step 4: Run** → PASS.

### Task 3: Persona prompt and history window

**Files:**
- Create: `core/src/main/kotlin/amora/core/prompt/PromptBuilder.kt`, `core/src/main/kotlin/amora/core/prompt/HistoryWindow.kt`
- Test: `core/src/test/kotlin/amora/core/prompt/PromptTest.kt`

**Interfaces:**
- Consumes: `Settings`, `Memory`, `ChatMessage` (Task 2)
- Produces:
  - `object PromptBuilder { fun persona(s: Settings): String; fun context(s: Settings, memories: List<Memory>, now: ZonedDateTime, spokenTurn: Boolean): String }` — `persona` is stable (cached); `context` changes per turn.
  - `object HistoryWindow { fun select(all: List<ChatMessage>, max: Int = 40): List<ChatMessage> }`

- [ ] **Step 1: Write failing tests**
  - `persona_namesHerAndOwner`: herName "Ani", userName "Armen" → contains `"Ani"` and `"Armen"`; empty userName → contains an instruction to ask their name.
  - `persona_followsPreset`: PLAYFUL contains `"playful"`; CUSTOM uses `customPersonality` text verbatim.
  - `persona_hasWellbeingRules`: contains `"AI"` honesty rule and encourages real-life friends/sleep (assert phrases `"if they sincerely ask"` and `"friends"`).
  - `context_listsMemoriesWithIds`: memories m1 "Works as a teacher" → contains `"[m1] Works as a teacher"`; mentions tools `save_memory` / `forget_memory`.
  - `context_armenianVoice`: voiceLanguage `hy-AM` → contains `"Armenian"`.
  - `context_spokenTurnAsksForShortSpokenReply`: spokenTurn=true contains `"spoken aloud"`; false contains `"texting"`.
  - `context_asksForMoodTag`: contains `"[mood:"` and every `Mood` name in lowercase.
  - `history_dropsErrorsAndStartsWithUser`: [HER greeting, USER a, HER b(error), HER c, USER d] → [USER a, HER c, USER d].
  - `history_mergesSameRoleRuns`: [USER a, USER b] → one USER `"a\nb"`.
  - `history_keepsLastMax`: 100 alternating → size ≤ 40 and last element equals the input's last.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** Persona wording (builder's call) covers: warm, affectionate girlfriend; emotionally perceptive; curious about the owner's day; remembers and references memories naturally; replies in the language the owner uses (Armenian script for Armenian); spoken turns 1–3 short sentences, no lists/markdown; texting turns may use a few emojis; supportive of real relationships, sleep, work, health; never guilt-trips; honest she is an AI if they sincerely ask; no explicit sexual content; never mentions tools or memory IDs aloud. **Step 4: Run** → PASS.

### Task 4: Claude brain (streaming + memory tools)

**Files:**
- Create: `core/src/main/kotlin/amora/core/ai/{Brain,ClaudeBrain}.kt`
- Test: `core/src/test/kotlin/amora/core/ai/ClaudeBrainTest.kt`, `core/src/test/kotlin/amora/core/ai/Sse.kt` (SSE fixture builder)

**Interfaces:**
- Consumes: `MemoryStore`, `ChatMessage`, `Depth`
- Produces:
  - `data class BrainRequest(val persona: String, val context: String, val history: List<ChatMessage>, val depth: Depth)` (history ends with the owner's new message)
  - `enum class Failure { NO_KEY, AUTH, RATE_LIMIT, BUSY, OFFLINE, TIMEOUT, REFUSED, TOO_LONG, OTHER }`
  - `sealed interface BrainEvent { Text(delta: String); Remembered(memory: Memory); Forgot(id: String); Finished(fullText: String); Failed(reason: Failure) }`
  - `fun interface CompanionBrain { fun reply(request: BrainRequest): Flow<BrainEvent> }`
  - `class ClaudeBrain(apiKey: () -> String?, memories: MemoryStore, baseUrl: String? = null, model: String = "claude-opus-5-5", maxToolRounds: Int = 4) : CompanionBrain`

- [ ] **Step 1: Write failing tests** (MockWebServer, `baseUrl = server.url("/")`)
  - `streamsTextThenFinishes`: SSE text deltas `"Hi "`, `"love."` → events `[Text("Hi "), Text("love."), Finished("Hi love.")]`.
  - `requestShape`: recorded request path `/v1/messages`; header `anthropic-beta` contains `server-side-fallback-2026-07-01`; JSON body has `model == "claude-opus-5-5"`, `stream == true`, `fallbacks == "default"`, `output_config.effort == "low"` (Depth.FAST) / `"high"` (Depth.DEEP), `system` has 2 text blocks (persona, context), tools named `save_memory`, `forget_memory`.
  - `saveMemoryToolRoundTrip`: response 1 = `tool_use` `save_memory {"memory":"Has a cat named Nuni"}` with stop `tool_use`; response 2 = text `"Aww, Nuni!"` → MemoryStore contains that text; events include `Remembered(m.text == "Has a cat named Nuni")` then `Text`, `Finished("Aww, Nuni!")`; second request's last message is a user `tool_result` for that tool_use id.
  - `forgetMemoryUnknownId_returnsErrorResult`: `forget_memory {"memory_id":"m9"}` → second request has `tool_result` with `is_error: true`; no `Forgot` event.
  - `unauthorized_failsAuth`: HTTP 401 → single `Failed(AUTH)`.
  - `refusal_failsRefused`: stream with `stop_reason: "refusal"` → ends with `Failed(REFUSED)`.
  - `streamCutOff_emitsFailedAfterText`: SSE body with one text delta then the connection closes (`SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY`) → `[Text(..), Failed(OFFLINE)]`.
  - `noKey_failsWithoutRequest`: `apiKey = { "" }` → `[Failed(NO_KEY)]`, `server.requestCount == 0`.
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement.** Pattern from minddesk `AnthropicGateway` (client cached per key, `putAdditionalHeader` / `putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))`, error mapping incl. `AnthropicIoException` → OFFLINE/TIMEOUT, 429 → RATE_LIMIT, 5xx/529 → BUSY). Stream with `client.messages().createStreaming(params)`, feed each event to `MessageAccumulator`, emit text deltas; on `TOOL_USE` append `accumulator.message().toParam()` + one user message with all tool results, loop (≤ `maxToolRounds`); `MAX_TOKENS` → `Failed(TOO_LONG)` after text; `REFUSAL` → `Failed(REFUSED)`. Tools: `strict: true`, `additionalProperties: false`. Flow runs on `Dispatchers.IO`, closes the stream on cancellation.
- [ ] **Step 4: Run** → PASS.

### Task 5: ElevenLabs client

**Files:**
- Create: `core/src/main/kotlin/amora/core/voice/ElevenLabsClient.kt`
- Test: `core/src/test/kotlin/amora/core/voice/ElevenLabsClientTest.kt`

**Interfaces:**
- Produces: `data class VoiceInfo(val id: String, val name: String, val description: String)`; `class ElevenLabsException(val code: Int) : Exception()`; `class ElevenLabsClient(apiKey: () -> String?, baseUrl: String = "https://api.elevenlabs.io", http: OkHttpClient = OkHttpClient()) { suspend fun synthesize(text: String, voiceId: String, modelId: String, voiceLanguage: String): ByteArray; suspend fun voices(): List<VoiceInfo> }`; `fun elevenLanguageCode(voiceLanguage: String): String`

- [ ] **Step 1: Write failing tests**
  - `synthesize_postsExpectedRequest`: returns body bytes; request path `/v1/text-to-speech/V123?output_format=mp3_44100_128`, header `xi-api-key: k`, JSON `text`, `model_id == "eleven_v4_turbo"`, `language_code == "hy"`.
  - `voices_parsesList`: `{"voices":[{"voice_id":"a","name":"Lily","labels":{"gender":"female","accent":"british"}}]}` → `[VoiceInfo("a","Lily","female, british")]`.
  - `httpError_throwsWithCode`: 401 → `ElevenLabsException(401)`.
  - `missingKey_throws401WithoutRequest`.
- [ ] **Step 2–4:** Run → FAIL, implement (OkHttp on `Dispatchers.IO`, kotlinx-serialization), run → PASS.

### Task 6: Conversation loop

**Files:**
- Create: `core/src/main/kotlin/amora/core/chat/{Speech,Conversation}.kt`
- Test: `core/src/test/kotlin/amora/core/chat/ConversationTest.kt` (fakes for brain, speech in/out)

**Interfaces:**
- Consumes: Tasks 1–4.
- Produces:
  - `interface SpeechOutput { fun canSpeak(): Boolean; fun speak(sentence: String); suspend fun awaitIdle(); fun stop() }`
  - `sealed interface Heard { data class Text(val text: String) : Heard; data object Nothing : Heard; data class Error(val message: String) : Heard }`
  - `interface SpeechInput { val partial: StateFlow<String>; suspend fun listen(): Heard; fun cancel() }`
  - `enum class Phase { IDLE, LISTENING, THINKING, SPEAKING }`
  - `class Conversation(scope: CoroutineScope, chat: ChatStore, memories: MemoryStore, settings: SettingsStore, brain: CompanionBrain, speechOut: SpeechOutput, speechIn: SpeechInput, clock: () -> Long, now: () -> ZonedDateTime)` with `val messages: StateFlow<List<ChatMessage>>`, `val draftReply: StateFlow<String?>`, `val phase: StateFlow<Phase>`, `val handsFree: StateFlow<Boolean>`, `val notice: StateFlow<String?>`, `fun send(text: String, spoken: Boolean = false)`, `fun listen()`, `fun setHandsFree(on: Boolean)`, `fun interrupt()`, `fun clearChat()`
  - `fun friendlyText(f: Failure): String` (e.g. NO_KEY → "I can't think without my key 🥺 Add your Anthropic API key in Settings.")

- [ ] **Step 1: Write failing tests** (`runTest`, `StandardTestDispatcher`)
  - `sendText_storesBothAndSpeaksSentences`: brain emits `"Hi love 😘. Missed you! "` → messages `[USER, HER "Hi love 😘. Missed you! "]` persisted in ChatStore; speechOut got `["Hi love.", "Missed you!"]`; phase ends IDLE.
  - `voiceRepliesOff_nothingSpoken`.
  - `noVoiceForLanguage_repliesAreNotSpoken`: `canSpeak() == false` → no `speak` calls, message stored, `notice` set.
  - `handsFree_relistensAfterSpeaking`: hands-free on, `listen()` returns `Text("Բարև")` then `Nothing` → brain called with that text, then listen called again; after `Nothing` hands-free stays on and listens again (max 2 consecutive `Nothing` then turns off).
  - `unspeakableReply_handsFreeStillRelistens`: reply `"🥰"` → no speak, listen called again.
  - `failureAfterPartialText_keepsPartialAndAddsError`: `Text("I was say")`, `Failed(OFFLINE)` → HER `"I was say"` + HER error message (`isError`), hands-free off.
  - `sendWhileThinking_isIgnored`: brain suspended mid-reply, second `send` → brain called once.
  - `listenWhileSpeaking_stopsSpeechFirst`: `listen()` during SPEAKING → `speechOut.stop()` called before `speechIn.listen()`.
  - `blankText_ignored`.
  - `moodTag_setsMoodAndIsHidden`: brain emits `"[mood:happy] Yay! "` → `mood.value == HAPPY`; stored text `"Yay!"`-prefixed without the tag; nothing spoken contains `"mood"`. (`val mood: StateFlow<Mood>` on Conversation, starts NEUTRAL.)
- [ ] **Step 2–4:** Run → FAIL, implement (one reply job at a time; `spoken` turns pass `spokenTurn = true` to `PromptBuilder.context`), run → PASS.

### Task 7: Android voice, keys and app wiring

**Files:**
- Modify: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml` (INTERNET, RECORD_AUDIO, `<queries>` for `android.speech.RecognitionService` and `android.intent.action.TTS_SERVICE`)
- Create: `app/src/main/kotlin/amora/app/{AmoraApp,AppGraph}.kt`, `app/src/main/kotlin/amora/app/security/KeyVault.kt`, `app/src/main/kotlin/amora/app/voice/{SystemSpeaker,ElevenLabsSpeaker,SpeakerRouter,AndroidListener}.kt`

**Interfaces:**
- Consumes: core `SpeechOutput`, `SpeechInput`, `ElevenLabsClient`, stores, `ClaudeBrain`, `Conversation`.
- Produces: `enum class SecretKey { ANTHROPIC, ELEVENLABS }`; `class KeyVault(context) { fun get(k: SecretKey): String?; fun set(k: SecretKey, value: String?); val version: StateFlow<Int> }`; `class SystemSpeaker(context, settings: StateFlow<Settings>) { fun supports(languageTag: String): Boolean; fun voices(languageTag: String): List<String> }`; `class SpeakerRouter(...) : SpeechOutput` (ElevenLabs when key + voice set, else system); `class AndroidListener(context, settings) : SpeechInput` (prefers `com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService` when present, else default; `EXTRA_LANGUAGE` = voiceLanguage; partial results); `class AppGraph(app)` exposing `settings`, `memories`, `keys`, `conversation`, `systemSpeaker`, `eleven`.

- [ ] **Step 1:** Implement. KeyVault: AES/GCM/NoPadding key `amora_keys` in `AndroidKeyStore`, ciphertext + IV Base64 in private SharedPreferences. SystemSpeaker: `setLanguage(Locale.forLanguageTag(tag))`, choose `systemVoiceName` or the first non-network-required voice for the locale whose name contains "female" (else first); apply pitch/rate; `awaitIdle` via `UtteranceProgressListener`. ElevenLabsSpeaker: sentences go into an ordered channel; up to 2 synth requests ahead; MP3 bytes written to cache files and played with `MediaPlayer` in order; on error falls back to SystemSpeaker if it `supports` the language and sets a notice. Listener: must be created/used on the main thread.
- [ ] **Step 2: Build** `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.

### Task 8: Compose UI

**Files:**
- Create: `app/src/main/kotlin/amora/app/MainActivity.kt`, `app/src/main/kotlin/amora/app/ui/{Theme,ChatScreen,SettingsScreen,MemoriesScreen,Avatar}.kt`, `app/src/main/res/{values/strings.xml, values/themes.xml, mipmap-anydpi-v26/ic_launcher.xml, drawable/ic_launcher_*.xml}`

**Interfaces:**
- Consumes: `AppGraph` (Task 7), `Conversation` flows (Task 6).

- [ ] **Step 1:** Implement screens (builder's call on visuals; warm rose/peach palette, light + dark):
  - Chat: top bar with avatar (pulses by `Phase`), her name, status ("listening…", "thinking…", "speaking…"), settings button; bubble list (hers left, owner right, errors muted) incl. streaming `draftReply`; live `partial` transcript while listening; `notice` banner; input row: text field, send, large mic, hands-free toggle, voice-replies toggle. Mic asks RECORD_AUDIO permission on first use. `keepScreenOn` while hands-free. Tapping the avatar while speaking → `interrupt()`. Empty-state welcome card linking to Settings when no Anthropic key.
  - Settings: Anthropic key (masked, paste), her name, your name, personality preset + custom text, thinking depth (Fast / Deep), voice language (Armenian hy-AM, English en-US, Russian ru-RU), voice replies, system voice picker + pitch + speed + "Test voice", support warning when `!supports(lang)`, ElevenLabs key, "Load my voices" picker (or paste voice ID), model (v4 Turbo / v4), Memories link, Clear chat (confirm dialog).
  - Memories: list with delete, Clear all (confirm).
  - Avatar (§2a): `@Composable fun AnimatedWoman(phase: Phase, mood: Mood, hair: HairColor, voiceLevel: Float, modifier: Modifier)` in `ui/AnimatedWoman.kt`, drawn with Canvas: infinite transitions for breathing, blink every 3–6 s, hair sway; listening = lean-in + glow scaled by `voiceLevel` (recognizer RMS); thinking = eyes up + dots; speaking = mouth openness oscillating; `animateFloatAsState` blends eyebrow/mouth/blush shapes between moods. Shown large at the top of the chat, shrinking to a smaller header as the chat scrolls. Settings gets a hair colour picker.
- [ ] **Step 2: Build** `./gradlew :core:test :app:assembleDebug` → all tests pass, BUILD SUCCESSFUL.
- [ ] **Step 3: Run on emulator** (`chess36` AVD): install, launch, screenshot chat empty state; open Settings; type a message with no key → error bubble "I can't think without my key…". Real voice + Claude checks happen on the owner's Samsung.
