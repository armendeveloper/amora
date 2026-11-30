# Amora — your AI companion (Android, Kotlin)

A personal Android app: an affectionate AI girlfriend you can talk to by voice or by text.
She answers in the chat and out loud, remembers what you tell her, speaks Armenian by default,
and is drawn as an animated woman whose face follows her mood.

- **Brain:** Claude Opus 5.5 (Anthropic API), streamed, with her own memory tools.
- **Ears:** your phone's speech recognition (Google's service is preferred on Samsung).
- **Voice:** your phone's built-in voice, or a natural ElevenLabs voice if you add a key.
- **Privacy:** chat, memories, settings and keys stay on the phone; keys are encrypted with
  the Android Keystore. Messages are sent only to Anthropic (and to ElevenLabs for speech).

## Install on your Samsung

1. Build (or use the APK already built at `app/build/outputs/apk/debug/app-debug.apk`):

   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```

2. On the phone: *Settings → About phone → Software information*, tap **Build number** 7 times,
   then *Developer options → USB debugging* on. Connect the phone by USB and allow the PC.
3. Install:

   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
   ```

   (Or copy the APK to the phone and open it; allow "install unknown apps" for your file manager.)

## First start

1. Open **Amora → ⚙ Settings → Her brain** and paste your Anthropic API key
   (from console.anthropic.com). Each message costs a small amount.
2. Set her name, your name, her personality and hair colour.
3. **Voice language** is Armenian by default. If the screen says your phone has no Armenian
   voice, she will answer in text only until you either:
   - add an **ElevenLabs** key, tap **Load my voices**, and pick a voice (model *v4 Turbo* or
     *v4* — both speak Armenian), or
   - install an Armenian voice in *Phone text-to-speech settings* (if your engine offers one).
4. Make sure the **Google app** is installed and up to date: it provides the Armenian speech
   recognition.

## Using it

- **Type** and send, or tap the **mic** and talk.
- **∞ (hands-free):** she listens again after every reply; the screen stays on. It stops after
  two silences in a row, or when you tap ∞ again.
- **Tap her** (or the stop button) to make her stop talking.
- **🔊** turns spoken replies on or off.
- **Settings → Memories** shows what she remembers; you can delete any of it.

## Cost

Her brain is billed by Anthropic per token. Requests are laid out for prompt caching: her
personality and the recent chat are reused from cache (at 5% of the normal price) and only the
newest message and her reply are billed in full. Expect roughly **$0.01–0.02 per message** in a
long Armenian chat (more if a chat pauses for over 5 minutes, when the cache expires). Set a
monthly spending limit in the Anthropic Console to stay in budget. ElevenLabs is billed separately
by characters; the phone's own speech recognition and voice are free.

## For developers

- `core/` — plain Kotlin, all logic and tests: `.\gradlew.bat :core:test`
- `app/` — Android shell: voice adapters, Keystore, Compose UI (`ui/AnimatedWoman.kt` draws her).
- Design: `docs/superpowers/specs/2026-11-30-ai-companion-design.md`;
  plan: `docs/superpowers/plans/2026-11-30-amora-companion.md`.
