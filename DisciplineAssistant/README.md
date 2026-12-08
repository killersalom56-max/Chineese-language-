# Discipline Assistant (Android, Kotlin + Jetpack Compose)

A Jarvis-style voice discipline coach: on-device wake word, Claude as the brain, calendar + notification + alarm
control, and an encrypted local document vault.

## Run it

1. Open this folder in Android Studio (Ladybug or newer). It will generate the Gradle wrapper on first sync.
2. Get a free Picovoice access key (https://console.picovoice.ai/) and copy `local.properties.example` to
   `local.properties`, filling in `picovoice.accessKey`. Without it the wake word is disabled, but tapping the wave still works.
3. Run on a physical device (Android 10+; emulators lack a usable mic/wake-word path).
4. In the app: Settings -> paste your Claude API key -> grant each permission in the PERMISSIONS list ->
   enable apps under MESSAGES -> turn on "Always listening".

> This code was written without being compiled or run (no Android SDK in the authoring environment).
> Expect to fix a few compile errors / version mismatches on first build.

## Architecture

| Area | Files |
|---|---|
| Voice loop | `voice/ListeningService.kt` - foreground mic service: Porcupine wake word -> one SpeechRecognizer command -> Claude -> TextToSpeech |
| Brain | `ai/AssistantBrain.kt`, `ai/ClaudeClient.kt` - Messages API with tools: `set_alarm`, `add_calendar_event`, `draft_reply`, `send_pending_reply` |
| Calendar | `calendar/CalendarRepo.kt` - CalendarContract read + insert |
| Notifications | `notifications/NotificationHub.kt` - NotificationListenerService, per-app read/reply allow-lists, inline reply via RemoteInput |
| Alarms | `alarms/*` - `setAlarmClock` alarms, full-screen ring screen with snooze, boot re-arm, WorkManager calendar nudges |
| Vault | `vault/Vault.kt`, `vault/TextExtractor.kt` - AES-256-GCM EncryptedFile; text from txt/md/csv/json, PDF (PDFBox), DOCX, images (ML Kit OCR) |
| UI | `ui/*` - dark minimalist dashboard with central animated voice wave, Vault, Settings (permission center) |

## Privacy and safety design

- Idle listening is **wake word only, fully on-device**. Nothing is transcribed or uploaded until "Jarvis" triggers.
- Command transcription requests offline recognition (`EXTRA_PREFER_OFFLINE`); whether it is truly offline depends on the
  device's installed speech pack.
- After a command, the transcript plus context (next-24h calendar, allowed-app notifications, top vault snippets) is sent to
  the Claude API. Nothing else leaves the device.
- Notifications are **opt-in per app**; default is none. Replies are a second opt-in and are **code-enforced** to need a draft
  turn followed by an explicit spoken confirmation in a later turn (`AssistantBrain.handleTool`).
- Notification and document text is passed to Claude as untrusted data, with instructions not to follow it (prompt-injection
  defence). This reduces, but cannot eliminate, that risk, which is why sending stays behind the confirmation gate.
- API key, settings, alarms, vault files, extracted text and the index are encrypted at rest (Android Keystore). Backups are disabled
  and the window uses `FLAG_SECURE`.

## Known limits

- **Reboot**: Android 14+ forbids starting a microphone foreground service from `BOOT_COMPLETED`; open the app once after a
  restart to resume listening. Alarms are re-armed automatically.
- **OEM battery killers** (Xiaomi, Huawei, Oppo, etc.) may still kill the service; users must whitelist the app manually.
- **Scanned PDFs** are stored but not OCR'd (images are).
- **Vault search** is keyword scoring, not embeddings; fine for personal-scale document sets.
- **Play Store**: `NotificationListenerService`, `USE_FULL_SCREEN_INTENT`, `SCHEDULE_EXACT_ALARM` and
  microphone foreground services each require policy declarations. Reading other apps' notifications is the most
  heavily scrutinised; side-loading or an enterprise build is the simpler distribution route.
- Messaging apps that don't expose an inline-reply action cannot be replied to.
- The wake word is Picovoice's built-in "Jarvis"; custom words need a Picovoice console model.
