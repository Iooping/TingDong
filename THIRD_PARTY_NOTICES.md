# Third-Party Notices

## Google ML Kit Translation

This app uses Google ML Kit Translation for on-device translation.

- Dependency: `com.google.mlkit:translate:17.0.3`
- Attribution shown in the app near translation results:
  **"Powered by Google Translate"**, per Google's ML Kit translation
  usage guidelines.
- Terms: https://developers.google.com/ml-kit/terms
- Translation usage guidelines:
  https://developers.google.com/ml-kit/language/translation/translation-terms
- Android data disclosure:
  https://developers.google.com/ml-kit/android-data-disclosure

Translation models are downloaded and managed by ML Kit / Google Play
services and are not redistributed with this app. ML Kit may contact
Google servers for model updates, configuration, and performance /
utilization metrics when the device is online. Google states that input
text and translation output are not sent to Google.

## AndroidX / Jetpack Compose / Kotlin

- AndroidX Core, Activity, Compose UI/Material3 — Apache License 2.0
  (Google / Android Open Source Project).
- Kotlin standard library and kotlinx-coroutines — Apache License 2.0
  (JetBrains).
- JUnit (tests only) — Eclipse Public License 1.0.

## Script conversion

- Device ICU transliteration (`android.icu.text.Transliterator`) is part
  of Android / Unicode ICU.
- The bundled Simplified→Traditional mapping in `ScriptConverter.kt` is
  original prototype code for this project.
- Production TODO: OpenCC (Apache-2.0, https://github.com/BYVoid/OpenCC)
  via a maintained Android build; add its notices here when adopted.

## Vosk speech recognition (Mandarin hearing, v0.4)

This app uses Vosk for fully on-device Mandarin speech recognition,
because the target phone offers no downloadable zh-TW offline speech
pack.

- Dependency: `com.alphacephei:vosk-android:0.3.75` (Apache License 2.0,
  Alpha Cephei Inc.) — https://alphacephei.com/vosk/
- JNA: `net.java.dev.jna:jna:5.18.1` (Apache License 2.0 / LGPL 2.1+;
  used under Apache 2.0).
- Model: `vosk-model-small-cn-0.22` ("Chinese Vosk model for mobile"),
  downloaded at runtime from the official URL
  https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip
  (43,898,754 bytes; SHA-256
  `3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba`,
  verified by the app before unpacking). Vosk models are distributed
  under Apache License 2.0. The model is stored only in the app's
  private storage on the user's phone; it is not redistributed inside
  the APK. Audio is recognized on-device and never sent anywhere.
