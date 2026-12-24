# TingDong 聽懂 — Offline English ⇄ Mandarin Translator

**TingDong 聽懂 means "understand by listening."** It is an Android app
for everyday English ⇄ Mandarin conversation in Taiwan, built to keep
working with no internet connection at all — including in airplane mode.

## Why I built it

I'm Josh, from Bacolod City in the Philippines. I moved to Kaohsiung,
Taiwan as an INTENSE program scholar studying semiconductor equipment
engineering, and I arrived as a beginner in Mandarin. Daily life here —
ordering food, asking for directions, talking with classmates and
neighbors — runs on Mandarin, and the moments I most need help
understanding someone are often the moments with no signal, no Wi-Fi, or
no time to wait for a cloud translator. So I built TingDong: a translator
that lives entirely on the phone, speaks and listens in both languages,
and shows Chinese in the Traditional characters people in Taiwan read.

## What it does today

- **Translates English ⇄ Mandarin fully on-device** (Google ML Kit
  Translation). After a one-time model download, translation needs no
  internet and works in airplane mode.
- **Shows Traditional characters.** ML Kit's Chinese model is generic, so
  TingDong converts its output to Traditional characters on the device.
- **Speaks the translation aloud** with text-to-speech (a zh-TW voice for
  Mandarin, en-US for English), with an optional auto-speak switch.
- **Listens in Mandarin offline.** The app carries its own Mandarin
  listening pack (Vosk speech recognition, recognized entirely on the
  phone), so speaking Mandarin into the mic works even on phones that
  offer no downloadable Mandarin offline speech pack — and in airplane
  mode. Your words appear as you talk, then translate and speak
  automatically when you stop.
- **Listens in English** using the phone's on-device speech recognizer.
- **Patient listening (v0.7.3):** brief mid-sentence pauses don't cut
  you off — TingDong waits for an obvious stop (about 3 seconds of
  silence) and supports longer speech, up to two minutes, in both
  languages. A live elapsed clock and mic-level wave show it is still
  hearing you, and tapping the mic stops anytime.
- **Keeps input and output side by side** in a compact layout — no
  scrolling to see the translation — with a segmented direction switch,
  copy buttons, recent translations for the current session, example
  sentences to try, and light/dark themes that follow your phone.
- **Your account, then offline forever:** create an account once with
  Google or email/password (Firebase Authentication), then translation,
  listening, and speaking work fully offline — your session stays signed
  in on the phone, including in airplane mode. Account profile data
  (name, email, sign-up and last-active dates) is stored in Firebase so
  the developer knows his users; your translations and voice never leave
  the phone, there is no cloud translation fallback, and recent
  translations live only in memory for the current session. You can
  delete your account from inside the app.
- **Crash diagnostics:** if the app ever crashes, a redacted crash log
  (stack trace only, no translation text) is saved on the phone and can
  be viewed or shared from your profile, so bugs get fixed from evidence
  instead of guesses.

## Install

TingDong is currently a **prototype** (v0.7.3), shared as a
**debug-signed APK** rather than through the Play Store. It runs on
Android 8.0 (API 26) and newer; a real phone is recommended because the
translation models are delivered through Google Play services.

1. Download the APK from this repository's **Releases** page on your
   Android phone.
2. Tap the downloaded file. Because it comes from your browser instead of
   an app store, Android asks for permission first: allow
   **"install unknown apps"** for your browser when prompted, then tap
   **Install**. Play Protect may also show a warning for apps it doesn't
   recognize — that is expected for a debug-signed prototype. Only
   install copies you downloaded from this repository.
3. Open **TingDong 聽懂**, create your account with Google or
   email/password (needs internet once), then do the one-time downloads
   on Wi-Fi:
   - **Translation models** — tap **Download models** (about 30 MB per
     language, English and Chinese).
   - **Mandarin listening pack** — tap **Download Mandarin listening
     pack (42 MB)**. The download can pause and resume, and the file is
     integrity-checked (SHA-256) before it is unpacked into the app's
     private storage.
   - Speaking uses your phone's text-to-speech voices; if a voice is
     missing, the app offers an **Install voice** button for a one-time
     voice-data download. English listening uses your phone's English
     offline speech pack where installed.
4. After those downloads, you're done with the internet: translation,
   Mandarin listening, and speaking all work **fully offline, including
   in airplane mode**.

Updating: install a newer APK over the existing app (don't uninstall
first) and your downloaded models and listening pack stay in place.
Uninstalling removes them, and they would need to download again.

## Try it

English → Mandarin:

- "Where is the nearest MRT station?"
- "I would like a beef noodle soup, not spicy, please."
- "How much is this? Can I pay by card?"
- "Sorry, I don't understand. Please speak slowly."

Mandarin → English (type or speak):

- 請問捷運站在哪裡？
- 我要一碗牛肉麵，不要辣，謝謝。
- 這個多少錢？可以刷卡嗎？
- 不好意思，我聽不懂，請說慢一點。

## Honest limitations

- This is a working prototype, not a polished store release: it is
  debug-signed, and rough edges are possible.
- ML Kit has no Taiwan-specific (zh-TW) translation model. TingDong
  converts the script to Traditional characters and fixes a few everyday
  terms, but word choice can still occasionally sound non-local, and the
  conversion does not guarantee zero Simplified characters slipping
  through.
- The Mandarin listening model is a small on-device model. Everyday
  phrases work well, but expect occasional character errors, especially
  in noise.
- Translation models are downloaded and managed by ML Kit / Google Play
  services. When the phone is online, ML Kit may contact Google for
  model updates and performance metrics; Google states that input text
  and translation output are not sent. See `THIRD_PARTY_NOTICES.md`.

## Build from source

Open the project in Android Studio and run it on a physical Android
phone (API 26+), or build from the command line with JDK 17 and the
Android SDK installed:

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Toolchain: JDK 17, Gradle 8.9, Android Gradle Plugin 8.7.3, Kotlin
2.0.21, Jetpack Compose (BOM 2024.12.01), compile/target SDK 35,
min SDK 26, ML Kit Translate 17.0.3, Vosk Android 0.3.75,
Firebase Authentication + Firestore (REST), Android Credential Manager
for Google sign-in. Accounts need a `firebase-config.json` in
`app/src/main/assets/` — see `firebase-config.json.example`; the real
config is not part of this repository.

> Note: the shared prototype APK was produced with a local manual build
> pipeline, which is not part of this repository. This repository
> contains the standard Gradle project; the app source is the same.

## Third-party notices

See `THIRD_PARTY_NOTICES.md`. Translation results are shown with
"Powered by Google Translate" attribution, per Google's ML Kit terms.

---

TingDong is young, and it already carries me through real conversations
here in Kaohsiung. There's more ahead.
