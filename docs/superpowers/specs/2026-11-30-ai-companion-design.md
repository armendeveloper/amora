# AI Companion ("AI Girlfriend") for Android — Design

Date: 2026-11-30
Status: draft, awaiting owner approval

## 1. Intent and why

The owner wants a personal Android app, written in Kotlin, holding a warm,
affectionate AI girlfriend they can talk to by voice or by text. She answers
out loud **and** as text messages in a chat thread. She should understand
them well ("high level of understanding"), remember what they tell her, and
feel lovely to talk to, not like a generic assistant.

It is **only for the owner's own phone**. It will not be published.

## 2. Goals

- Talk to her by voice (tap mic, speak) or by typing; she always replies in
  the chat as text messages, and also speaks the reply when voice replies are on.
- Replies feel fast: text streams in, and she starts speaking after her first
  sentence instead of waiting for the full reply.
- Hands-free conversation mode: after she finishes speaking she starts
  listening again automatically, until the owner stops it.
- She remembers durable facts about the owner (name, job, people in their
  life, plans, likes, how their week is going) across conversations, and uses
  them naturally later.
- The owner can name her and pick or write her personality.
- She replies in whatever language the owner writes or speaks in.
- Voice works for free out of the box with the phone's built-in voices; an
  optional ElevenLabs key in Settings switches her to a natural voice.

## 2a. Animated avatar (added by the owner mid-build, 2026-11-30)

The owner asked for "a live changing woman with animation". Builder's call: an
original illustrated woman drawn in-app (Compose Canvas, no image assets or
paid service) shown on the chat screen, that is always alive and changes live:

- Idle: breathing, blinking, gentle head and hair sway.
- Listening: leans in, eyes wide and attentive, soft glow pulsing with the
  owner's voice.
- Thinking: eyes glance up, small thinking dots.
- Speaking: mouth moves while she talks.
- Mood: her face (eyebrows, eyes, mouth, blush) changes with the mood of her
  latest reply: neutral, happy, loving, playful, sad, surprised. Claude starts
  each reply with a hidden tag like `[mood:loving]`; the app removes it from the
  chat text and from speech.
- Her hair colour is picked in Settings (a few presets).

## 3. Non-goals (v1)

- Play Store release, accounts, a backend server, or multi-user support.
- A photo-realistic or 3D video avatar (needs a paid video service), image
  generation, or phone calls. (An illustrated animated avatar IS in scope, see
  §2a.)
- She sending messages on her own (proactive "good morning" notifications).
  Possible later.
- Cloud sync or backup of chats.
- Wake word ("Hey ...") always-on listening.

## 4. Anti-goals (would be a failure even if it technically works)

- Sounds like a customer-service bot: long, list-y, formal answers.
- Long silence after the owner stops talking.
- Forgets basic things the owner told her yesterday.
- Reads emojis, markdown or stage directions ("*smiles*") aloud.
- API keys leaked in logs or stored in plain text where avoidable.
- Unhealthy companion behaviour: guilt-tripping the owner for leaving,
  discouraging real friendships, or claiming to be a real human when
  sincerely asked.

## 5. Constraints

- Kotlin, Jetpack Compose, Material 3. Min SDK 26, target the newest SDK
  installed on this PC (android-36 / 37). Built on this Windows PC with the
  installed Android SDK, JDK 21 and Gradle; testable on the installed emulator.
- Brain: Claude via the official Anthropic Java SDK (`com.anthropic:anthropic-java`),
  which is the supported route from Kotlin. Model `claude-opus-5-5`
  (Anthropic's default, most capable general model). Streaming responses.
- The owner pastes their own Anthropic API key in Settings. Each message costs
  a small amount; nothing else is paid unless they add ElevenLabs.
- All data (chat, memories, settings, keys) stays on the phone.

## 6. Approaches considered (voice)

| Option | What it is | Trade-off |
|---|---|---|
| 1. Built-in only | Android `SpeechRecognizer` + `TextToSpeech` | Free, simple, quick; voice sounds a bit robotic. |
| **2. Built-in + optional natural voice (chosen)** | Same as 1 by default; if an ElevenLabs key is set, replies are spoken with ElevenLabs TTS | Works free immediately, can sound human later. More code; slightly longer pause before she speaks with ElevenLabs. |
| 3. Natural voice only | ElevenLabs required | Dropped: app is unusable without a second paid key. |

**Owner picked option 2.** Speech *recognition* is always the phone's built-in
recognizer in all options.

## 7. Decided by the owner

- For personal use only; owner's own Anthropic key entered in Settings.
- Voice approach 2 (above).
- **Main language: Armenian.** Speech recognition locale defaults to `hy-AM`;
  she answers in Armenian when spoken/written to in Armenian (any language
  works in text). A voice-language setting allows switching (e.g. English,
  Russian).
- **Hands-free = app open, screen on** (earbuds fine). The screen is kept awake
  during hands-free mode; tap to interrupt her. No background/locked-screen
  mode and no talking over her in v1.
- **Phone: Samsung Galaxy** (with Google apps).

### Consequences of the Armenian + Samsung answers (builder's calls)

- **Recognition**: Samsung's default recognizer may not handle Armenian, so the
  app explicitly prefers Google's speech recognition service when installed,
  falling back to the system default. If no recognizer is available the mic
  button explains why instead of failing silently.
- **Built-in voice**: an Armenian built-in voice is often missing (unconfirmed
  for Samsung/Google engines). On start the app checks whether the phone's TTS
  can speak the chosen language. If not, it says so in Settings and on the chat
  screen, recommends adding the ElevenLabs key, and does not read Armenian text
  with a wrong-language voice (replies stay as text only).
- **Natural voice for Armenian**: ElevenLabs lists Armenian (`hy`) for
  `eleven_v4`, `eleven_v4_turbo`, `eleven_v3`, `eleven_v3_conversational`, but
  not for `eleven_multilingual_v2` or `eleven_flash_v2_5`. Default model is
  `eleven_v4_turbo`, with `language_code` set from the voice language.
- **Sentence splitting** must treat the Armenian full stop `։` (U+0589) and
  `:` used as a full stop, plus `?` `!` `…` and the Armenian `՞` `՜` marks.
- Possible later add-on (not v1): Microsoft Azure has Armenian neural voices
  with a generous free tier, if ElevenLabs costs too much.

## 8. Builder's calls (stated to the owner, open to correction)

- **One continuous chat thread**, like texting one person in a messaging app
  (no list of separate conversations). A "clear chat" option exists in
  Settings; memories survive clearing.
- **Fast replies**: stream text; split into sentences as it arrives and queue
  each sentence for speech immediately.
- **Hands-free mode** toggle on the chat screen.
- **Memory**: she saves durable facts with a `save_memory` tool and can
  remove outdated ones with `forget_memory`; saved memories are put into her
  system prompt on every request. A Settings screen lists memories so the
  owner can view and delete them.
- **Conversation context**: the most recent part of the chat history is sent
  with each request (a window of recent messages); long-term continuity comes
  from memories, not from sending the whole history forever.
- **Thinking depth**: Opus 5.5 always thinks; effort defaults to `low` for fast,
  conversational replies, with a Settings switch for deeper (slower) replies.
- **Persona**: owner sets her name, their own name, and a personality preset
  (e.g. sweet & caring, playful & teasing, calm & supportive) or custom text.
  Her base prompt makes her warm, affectionate, curious about the owner's life,
  emotionally perceptive, short and natural in voice, texting-style in chat;
  supportive of the owner's real-life relationships, sleep, work and health;
  honest that she is an AI if sincerely asked; no explicit sexual content.
- **Spoken vs written**: chat bubbles keep emojis; what is spoken has emojis,
  markdown and *stage directions* stripped.
- **Refusals / errors**: if the API declines or fails (no key, no internet,
  rate limit), she shows a gentle in-chat error with the reason, never a crash.
  Server-side refusal fallback enabled per Anthropic's guidance for Opus 5.5.
- **Keys** are encrypted with an Android Keystore key before being saved.
- **Built-in voice settings**: pick any installed system voice (prefers a female
  voice for the chosen language by default), pitch and speed.
- **ElevenLabs settings**: API key, a voice picked from the owner's own
  ElevenLabs voice list (loaded from their account, or a pasted voice ID), and
  model (default `eleven_v4_turbo`: low latency, 90+ languages; `eleven_v4`
  offered as "most expressive"). Sentences are fetched in order
  (`POST /v1/text-to-speech/{voice_id}`, `xi-api-key` header, MP3) and played
  back-to-back. If an ElevenLabs request fails, that reply falls back to the
  built-in voice and a small notice is shown. Note: ElevenLabs' free plan
  cannot use Voice Library voices through the API.
- **Stop control**: tapping the avatar / stop button interrupts her speech.

## 9. Left to the builder

Screen layout and visual style; exact library choices (Room, DataStore, Media3
or MediaPlayer, etc.); the size of the history window; prompt wording;
sentence-splitting rules; package name and app name ("Amora" working name,
renamable); app icon.
