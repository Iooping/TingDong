package com.josh.translator

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Voice layer (v0.3): speak (Android TextToSpeech) and hear (Android
 * SpeechRecognizer). Both use the phone's own speech services and language
 * packs — nothing is bundled, so availability depends on the device.
 *
 * Offline expectations:
 * - TTS speaks offline once the voice data for the language is installed
 *   on the phone (en-US and zh-TW voices are separate downloads on many
 *   devices).
 * - Recognition prefers the on-device recognizer (Android 12+) with
 *   EXTRA_PREFER_OFFLINE, which works offline only if the offline speech
 *   pack for that language is installed. Otherwise the standard device
 *   recognizer is used and may need internet.
 *
 * Every failure is reported through callbacks as a friendly message;
 * nothing here throws into the UI.
 */

/** Locale candidates for TTS, best first, with a sensible fallback. */
fun ttsLocaleCandidates(speechTag: String): List<Locale> = when (speechTag) {
    "zh-TW" -> listOf(Locale.forLanguageTag("zh-TW"), Locale.forLanguageTag("zh"))
    "en-US" -> listOf(Locale.US, Locale.ENGLISH)
    else -> listOf(Locale.forLanguageTag(speechTag))
}

fun speechLanguageLabel(speechTag: String): String =
    if (speechTag.startsWith("zh")) "Mandarin (zh-TW)" else "English (en-US)"

/** Text-to-speech wrapper. Safe to construct; engine starts lazily. */
class Speaker(context: Context) {
    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ready = false
    @Volatile private var shutdown = false
    private var pending: PendingUtterance? = null

    /** Called (main thread) when speech starts/stops. */
    var onSpeakingChanged: ((Boolean) -> Unit)? = null

    /**
     * Called (main thread) on failure. Second argument is true when the
     * problem is missing voice data the user can install.
     */
    var onError: ((String, Boolean) -> Unit)? = null

    private data class PendingUtterance(
        val text: String,
        val candidates: List<Locale>,
        val languageLabel: String
    )

    fun speak(text: String, speechTag: String) {
        shutdown = false
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val utterance = PendingUtterance(
            trimmed,
            ttsLocaleCandidates(speechTag),
            speechLanguageLabel(speechTag)
        )
        runCatching {
            if (tts == null) {
                ready = false
                pending = utterance
                tts = TextToSpeech(appContext) { status -> onInit(status) }
            } else if (ready) {
                doSpeak(utterance)
            } else {
                // Engine still initializing; speak the latest request only.
                pending = utterance
            }
        }.onFailure { e ->
            reportError(
                "Text-to-speech could not start (${e.javaClass.simpleName}). " +
                    "Check your phone's text-to-speech settings.",
                missingData = false
            )
        }
    }

    private fun onInit(status: Int) {
        mainHandler.post {
            if (shutdown) {
                // Screen was disposed while TTS initialized;
                // don't resurrect callbacks into dead state.
                runCatching { tts?.shutdown() }
                tts = null
                return@post
            }
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                runCatching {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = postSpeaking(true)
                        override fun onDone(utteranceId: String?) = postSpeaking(false)
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            postSpeaking(false)
                            reportError(
                                "Speaking failed. The voice may need to be " +
                                    "downloaded in text-to-speech settings.",
                                missingData = true
                            )
                        }
                        override fun onError(utteranceId: String?, errorCode: Int) {
                            postSpeaking(false)
                            reportError(
                                "Speaking failed (error $errorCode). The voice " +
                                    "may need to be downloaded in " +
                                    "text-to-speech settings.",
                                missingData = true
                            )
                        }
                    })
                }
                val next = pending
                pending = null
                if (next != null) doSpeak(next)
            } else {
                ready = false
                pending = null
                postSpeaking(false)
                reportError(
                    "Text-to-speech is not available on this phone yet. " +
                        "Install or enable a TTS engine in settings, then try again.",
                    missingData = true
                )
            }
        }
    }

    private fun doSpeak(utterance: PendingUtterance) {
        val engine = tts ?: return
        var sawMissingData = false
        var languageSet = false
        for (locale in utterance.candidates) {
            val result = runCatching { engine.setLanguage(locale) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            when {
                result >= TextToSpeech.LANG_AVAILABLE -> {
                    languageSet = true
                    break
                }
                result == TextToSpeech.LANG_MISSING_DATA -> sawMissingData = true
            }
        }
        if (!languageSet) {
            postSpeaking(false)
            reportError(
                if (sawMissingData) {
                    "No ${utterance.languageLabel} voice data installed yet. " +
                        "Tap Install voice to download it (one time), then " +
                        "speaking works offline."
                } else {
                    "This phone's text-to-speech does not support " +
                        "${utterance.languageLabel}. Install a voice for it " +
                        "in text-to-speech settings."
                },
                missingData = true
            )
            return
        }
        val result = runCatching {
            engine.speak(
                utterance.text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "translator-${System.nanoTime()}"
            )
        }.getOrDefault(TextToSpeech.ERROR)
        if (result == TextToSpeech.ERROR) {
            postSpeaking(false)
            reportError(
                "Speaking failed. Try again, or check the " +
                    "${utterance.languageLabel} voice in text-to-speech settings.",
                missingData = true
            )
        } else {
            postSpeaking(true)
        }
    }

    fun stop() {
        pending = null
        runCatching { tts?.stop() }
        postSpeaking(false)
    }

    fun shutdown() {
        shutdown = true
        pending = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }

    private fun postSpeaking(speaking: Boolean) {
        mainHandler.post { onSpeakingChanged?.invoke(speaking) }
    }

    private fun reportError(message: String, missingData: Boolean) {
        mainHandler.post { onError?.invoke(message, missingData) }
    }
}

/**
 * Speech-recognition wrapper (English). One session at a time; never
 * throws.
 *
 * v0.7.3 endpointing: Android's recognizer endpoints on its own
 * shorter silence, so a TingDong session is a chain of recognizer
 * segments. Each segment result is accumulated and recognition
 * restarts while the speaker may only be pausing; the session
 * finalizes only after an obvious stop
 * ([ListeningPolicy.TRAILING_SILENCE_MS] with no loud frame and no
 * partial change), on [stop], or at the
 * [ListeningPolicy.MAX_LISTEN_MS] safety cap. A deadline timer
 * enforces the trailing silence even while a restarted recognizer
 * is still waiting for speech, so finishing is not delayed by the
 * recognizer's own speech timeout.
 */
class SpeechListener(context: Context) {
    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    enum class Mode { ON_DEVICE, STANDARD }

    /** Which recognizer the current/last session used. */
    var mode: Mode? = null
        private set

    var onPartial: ((String) -> Unit)? = null
    var onFinal: ((String) -> Unit)? = null
    var onErrorMessage: ((String) -> Unit)? = null
    var onListeningChanged: ((Boolean) -> Unit)? = null

    /** Live mic level 0f..1f while listening (v0.7.3 meter). */
    var onLevel: ((Float) -> Unit)? = null

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    // Session state (main thread only: recognizer callbacks and the
    // deadline timer all run there).
    private var generation = 0
    private var tracker: EndpointTracker? = null
    private var transcript = TranscriptAccumulator()
    private var currentPartial = ""
    private var speechTag = "en-US"
    private var label = "English (en-US)"
    private var manualStop = false
    private var suppressed = false
    private var busyRetries = 0
    private var deadlineRunnable: Runnable? = null

    /**
     * Start listening in [speechTag] ("en-US" or "zh-TW").
     * Returns true if a session started; otherwise [onErrorMessage] fired.
     */
    fun start(speechTag: String): Boolean {
        cancelDeadline()
        destroyRecognizer()
        generation++
        this.speechTag = speechTag
        label = speechLanguageLabel(speechTag)
        tracker = EndpointTracker(System.currentTimeMillis())
        transcript = TranscriptAccumulator()
        currentPartial = ""
        manualStop = false
        suppressed = false
        busyRetries = 0
        val started = startSegment(generation)
        if (started) {
            setListening(true)
            scheduleDeadline(generation)
        }
        return started
    }

    /** Stop now and deliver whatever was heard so far. */
    fun stop() {
        if (!listening) return
        manualStop = true
        finishSession(generation)
    }

    /** Cancel without delivering a result. */
    fun cancel() {
        suppressed = true
        generation++
        cancelDeadline()
        destroyRecognizer()
        setListening(false)
        onLevel?.invoke(0f)
    }

    fun destroy() {
        cancel()
    }

    /** Create a recognizer and start one segment. Main thread. */
    private fun startSegment(session: Int): Boolean {
        destroyRecognizer()
        val created: Pair<SpeechRecognizer, Mode>? = runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) ->
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext) to
                        Mode.ON_DEVICE
                SpeechRecognizer.isRecognitionAvailable(appContext) ->
                    SpeechRecognizer.createSpeechRecognizer(appContext) to Mode.STANDARD
                else -> null
            }
        }.getOrNull()

        if (created == null) {
            if (transcript.isEmpty() && currentPartial.isBlank()) {
                onErrorMessage?.invoke(
                    "Speech recognition is not available on this phone. " +
                        "Enable the Google app / voice input, or type instead."
                )
            } else {
                finishSession(session)
            }
            return false
        }

        val (rec, recMode) = created
        recognizer = rec
        mode = recMode

        runCatching { rec.setRecognitionListener(listener(session)) }
            .onFailure {
                destroyRecognizer()
                onErrorMessage?.invoke("Microphone could not start. Please try again.")
                return false
            }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            // Ask the recognizer itself to wait for an obvious stop
            // and to allow long speech. Many recognizers ignore
            // these; the segment chain above is the real guarantee.
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                ListeningPolicy.TRAILING_SILENCE_MS
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                ListeningPolicy.TRAILING_SILENCE_MS
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                ListeningPolicy.MAX_LISTEN_MS
            )
        }

        return runCatching {
            rec.startListening(intent)
            true
        }.getOrElse {
            destroyRecognizer()
            if (transcript.isEmpty() && currentPartial.isBlank()) {
                onErrorMessage?.invoke(
                    "Microphone could not start (${it.javaClass.simpleName}). " +
                        "Check the microphone permission and try again."
                )
            } else {
                finishSession(session)
            }
            false
        }
    }

    /**
     * A segment ended (result or recoverable error). Restart while
     * the speaker may just be pausing; otherwise finalize.
     */
    private fun onSegmentEnded(session: Int, segment: String?, error: Int?) {
        if (session != generation || suppressed || manualStop) return
        destroyRecognizer()
        if (!segment.isNullOrBlank()) {
            transcript.addSegment(segment)
            currentPartial = ""
            onPartial?.invoke(transcript.joined())
        }
        val now = System.currentTimeMillis()
        val activeTracker = tracker
        when {
            activeTracker == null -> finishSession(session)
            activeTracker.shouldFinish(now) -> finishSession(session)
            // Hard errors end the session; timeouts/no-match just
            // mean this segment heard nothing, so keep waiting
            // until our own silence policy says stop.
            error != null && !isRecoverableSegmentError(error) ->
                finishWithError(session, error)
            else -> {
                if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                    busyRetries++
                    if (busyRetries > MAX_BUSY_RETRIES) {
                        finishWithError(session, error)
                        return
                    }
                }
                // Brief pause so the old recognizer fully releases
                // the mic before the next segment grabs it.
                mainHandler.postDelayed(
                    {
                        if (session == generation && !suppressed && !manualStop) {
                            if (startSegment(session)) {
                                scheduleDeadline(session)
                            } else {
                                // startSegment already reported the
                                // error or delivered the transcript.
                                cancelDeadline()
                                setListening(false)
                                onLevel?.invoke(0f)
                            }
                        }
                    },
                    SEGMENT_RESTART_DELAY_MS
                )
                scheduleDeadline(session)
            }
        }
    }

    private fun isRecoverableSegmentError(error: Int): Boolean = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_CLIENT -> true
        else -> false
    }

    /** Deliver the accumulated transcript (or a friendly error). */
    private fun finishSession(session: Int) {
        if (session != generation) return
        generation++ // stale callbacks/timers become no-ops
        cancelDeadline()
        destroyRecognizer()
        setListening(false)
        onLevel?.invoke(0f)
        if (suppressed) return
        if (currentPartial.isNotBlank()) {
            transcript.addSegment(currentPartial)
            currentPartial = ""
        }
        val heard = transcript.joined().trim()
        if (heard.isBlank()) {
            onErrorMessage?.invoke(
                "I didn't catch that. Tap the mic and try again, " +
                    "a bit closer to the phone."
            )
        } else {
            onFinal?.invoke(heard)
        }
    }

    private fun finishWithError(session: Int, error: Int) {
        // Heard something already? Deliver it instead of failing
        // the whole long utterance over a late segment error.
        if (!transcript.isEmpty() || currentPartial.isNotBlank()) {
            finishSession(session)
            return
        }
        if (session != generation) return
        generation++
        cancelDeadline()
        destroyRecognizer()
        setListening(false)
        onLevel?.invoke(0f)
        if (!suppressed) onErrorMessage?.invoke(errorMessage(error, label))
    }

    /**
     * Timer that finalizes at the endpointing deadline (trailing
     * silence / initial silence / cap), rescheduled as speech
     * activity pushes the deadline out.
     */
    private fun scheduleDeadline(session: Int) {
        cancelDeadline()
        val activeTracker = tracker ?: return
        val delay = (activeTracker.finishDeadlineMs() -
            System.currentTimeMillis()).coerceAtLeast(50L)
        val runnable = Runnable {
            if (session != generation || suppressed || manualStop) return@Runnable
            val now = System.currentTimeMillis()
            if (tracker?.shouldFinish(now) == true) {
                finishSession(session)
            } else {
                scheduleDeadline(session)
            }
        }
        deadlineRunnable = runnable
        mainHandler.postDelayed(runnable, delay)
    }

    private fun cancelDeadline() {
        deadlineRunnable?.let { mainHandler.removeCallbacks(it) }
        deadlineRunnable = null
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun setListening(value: Boolean) {
        if (listening != value) {
            listening = value
            onListeningChanged?.invoke(value)
        }
    }

    private fun listener(session: Int): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (session == generation) setListening(true)
            }

            override fun onBeginningOfSpeech() {
                if (session != generation) return
                tracker?.onSpeechActivity(System.currentTimeMillis())
                scheduleDeadline(session)
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (session != generation) return
                onLevel?.invoke(rmsDbToLevel(rmsdB))
                if (rmsdB >= ListeningPolicy.SPEECH_RMS_DB_THRESHOLD) {
                    tracker?.onSpeechActivity(System.currentTimeMillis())
                    scheduleDeadline(session)
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                if (session != generation) return
                val text = firstResult(partialResults)
                if (!text.isNullOrBlank() && text != currentPartial) {
                    currentPartial = text
                    busyRetries = 0
                    tracker?.onSpeechActivity(System.currentTimeMillis())
                    scheduleDeadline(session)
                    onPartial?.invoke(transcript.withPartial(text))
                }
            }

            override fun onResults(results: Bundle?) {
                if (session != generation) return
                busyRetries = 0
                onSegmentEnded(session, firstResult(results), error = null)
            }

            override fun onError(error: Int) {
                if (session != generation) return
                onSegmentEnded(session, segment = null, error = error)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }

    private fun firstResult(bundle: Bundle?): String? =
        bundle
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull { it.isNotBlank() }

    private fun errorMessage(error: Int, label: String): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH ->
            "I didn't catch that. Tap the mic and try again."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "No speech heard. Tap the mic and start speaking right away."
        SpeechRecognizer.ERROR_AUDIO ->
            "Microphone problem. Check that no other app is using the mic."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission is off. Allow it so the app can hear you."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "The microphone is busy. Wait a second and tap the mic again."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition needs internet right now, or the offline " +
                "$label speech pack is not installed. Connect once and " +
                "download the offline pack in voice input settings, or type instead."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Offline $label speech is not installed on this phone yet. " +
                "Download the $label offline speech pack in voice input " +
                "settings (one time), then listening works offline."
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS ->
            "Too many voice requests. Wait a moment and try again."
        SpeechRecognizer.ERROR_CLIENT ->
            "Voice input was interrupted. Tap the mic to try again."
        else ->
            "Voice input failed (error $error). Tap the mic to try again, " +
                "or type instead."
    }

    private companion object {
        const val SEGMENT_RESTART_DELAY_MS = 180L
        const val MAX_BUSY_RETRIES = 5
    }
}
