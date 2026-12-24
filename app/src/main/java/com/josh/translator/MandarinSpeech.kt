package com.josh.translator

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/**
 * App-owned offline Mandarin hearing (v0.4).
 *
 * Some phones offer no downloadable zh-TW offline speech pack, so
 * Mandarin listening does not depend on the phone's
 * speech service. Instead the app downloads the Vosk small Chinese model
 * once (official alphacephei.com URL, SHA-256 verified) into app-private
 * storage and recognizes Mandarin fully on-device with Vosk
 * (Apache-2.0). Audio never leaves the phone.
 *
 * English listening still uses the phone's on-device recognizer, whose
 * English (US) offline pack, where installed.
 */
object MandarinPack {
    const val MODEL_NAME = "vosk-model-small-cn-0.22"
    const val DOWNLOAD_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip"
    const val ZIP_BYTES = 43_898_754L
    const val ZIP_SHA256 =
        "3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba"
    const val DISPLAY_SIZE = "42 MB"

    fun packDir(context: Context): File =
        File(context.filesDir, "speech/$MODEL_NAME")

    private fun markerFile(context: Context): File =
        File(context.filesDir, "speech/$MODEL_NAME.installed")

    /** True only when a checksum-verified model is fully unpacked. */
    fun isInstalled(context: Context): Boolean {
        val dir = packDir(context)
        val marker = markerFile(context)
        return File(dir, "am/final.mdl").isFile &&
            File(dir, "graph/HCLr.fst").isFile &&
            marker.isFile &&
            runCatching { marker.readText().trim() == ZIP_SHA256 }
                .getOrDefault(false)
    }

    /**
     * Download (resumable), verify SHA-256, and unpack the model.
     * [onProgress] receives 0f..1f for the download phase.
     * Throws with a friendly message on failure; cancellation keeps the
     * partial file so a retry resumes instead of starting over.
     */
    suspend fun download(context: Context, onProgress: (Float) -> Unit) {
        withContext(Dispatchers.IO) {
            val speechDir = File(context.filesDir, "speech").apply { mkdirs() }
            val partFile = File(speechDir, "$MODEL_NAME.zip.part")
            val zipFile = File(speechDir, "$MODEL_NAME.zip")

            // Resume from a previous partial download when possible.
            var existing = if (partFile.isFile) partFile.length() else 0L
            if (existing >= ZIP_BYTES) {
                partFile.delete()
                existing = 0L
            }

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
                }
                val code = connection.responseCode
                val append = existing > 0 && code == HttpURLConnection.HTTP_PARTIAL
                if (!append) existing = 0L
                if (code != HttpURLConnection.HTTP_OK &&
                    code != HttpURLConnection.HTTP_PARTIAL
                ) {
                    throw IllegalStateException(
                        "Download server answered $code. Check your connection and try again."
                    )
                }
                val total = ZIP_BYTES
                var done = existing
                connection.inputStream.use { input ->
                    FileOutputStream(partFile, append).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var lastReported = -1
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            done += read
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                val fraction = (done.toFloat() / total).coerceIn(0f, 1f)
                                withContext(Dispatchers.Main) { onProgress(fraction) }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException(
                    "Download interrupted (${e.message ?: e.javaClass.simpleName}). " +
                        "Reconnect to Wi-Fi and tap Download again — it resumes where it stopped.",
                    e
                )
            } finally {
                runCatching { connection?.disconnect() }
            }

            if (partFile.length() != ZIP_BYTES) {
                throw IllegalStateException(
                    "Download incomplete (${partFile.length() / 1_000_000} of " +
                        "${ZIP_BYTES / 1_000_000} MB). Tap Download again to resume."
                )
            }

            // Verify before trusting the archive.
            val digest = MessageDigest.getInstance("SHA-256")
            partFile.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (sha != ZIP_SHA256) {
                partFile.delete()
                throw IllegalStateException(
                    "Downloaded file failed its integrity check and was deleted. " +
                        "Tap Download to try again."
                )
            }
            if (zipFile.exists()) zipFile.delete()
            if (!partFile.renameTo(zipFile)) {
                partFile.copyTo(zipFile, overwrite = true)
                partFile.delete()
            }

            // Unpack into a staging dir, then swap in atomically-ish so a
            // half-unpacked model is never mistaken for an installed one.
            val staging = File(speechDir, "$MODEL_NAME.staging")
            staging.deleteRecursively()
            staging.mkdirs()
            try {
                ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        currentCoroutineContext().ensureActive()
                        val name = entry.name.removePrefix("$MODEL_NAME/")
                        if (name.isNotEmpty()) {
                            val target = File(staging, name)
                            // Zip-slip guard: stay inside staging.
                            require(
                                target.canonicalPath.startsWith(
                                    staging.canonicalPath + File.separator
                                )
                            ) { "Unexpected file in model archive: ${entry.name}" }
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else {
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { out -> zip.copyTo(out) }
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } catch (e: CancellationException) {
                staging.deleteRecursively()
                throw e
            }
            if (!File(staging, "am/final.mdl").isFile) {
                staging.deleteRecursively()
                throw IllegalStateException(
                    "Model archive did not contain the expected files. Tap Download to retry."
                )
            }
            val dest = packDir(context)
            dest.deleteRecursively()
            if (!staging.renameTo(dest)) {
                staging.copyRecursively(dest, overwrite = true)
                staging.deleteRecursively()
            }
            markerFile(context).writeText(ZIP_SHA256)
            zipFile.delete()
            withContext(Dispatchers.Main) { onProgress(1f) }
        }
    }
}

/**
 * Vosk outputs Chinese as space-separated words; Mandarin text reads
 * naturally without spaces between characters. Keep spaces only around
 * Latin/digit runs.
 */
fun normalizeMandarinTranscript(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val out = StringBuilder()
    val chars = trimmed.toCharArray()
    for (i in chars.indices) {
        val c = chars[i]
        if (c == ' ') {
            val prev = out.lastOrNull()
            val next = chars.getOrNull(i + 1)
            val keepSpace = prev != null && next != null &&
                (prev.isLetterOrDigit() && prev.code < 0x2E80) &&
                (next.isLetterOrDigit() && next.code < 0x2E80)
            if (keepSpace) out.append(' ')
        } else {
            out.append(c)
        }
    }
    return out.toString().trim()
}

/**
 * Offline Mandarin recognizer: AudioRecord (16 kHz mono PCM16) feeding a
 * Vosk recognizer on a background thread. Partial results stream to
 * [onPartial].
 *
 * v0.7.3 endpointing: Vosk's own endpoint only finalizes a SEGMENT;
 * the session keeps listening through brief pauses and accumulates
 * segments until an obvious stop ([ListeningPolicy.TRAILING_SILENCE_MS]
 * with no loud frame and no partial change), [stop], or the generous
 * [ListeningPolicy.MAX_LISTEN_MS] safety cap. Transcripts are
 * converted to Traditional characters before delivery. Nothing here
 * throws into the UI.
 */
class MandarinListener(
    context: Context,
    private val scriptConverter: ScriptConverter = IcuWithBundledFallbackConverter()
) {
    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    var onPartial: ((String) -> Unit)? = null
    var onFinal: ((String) -> Unit)? = null
    var onErrorMessage: ((String) -> Unit)? = null
    var onListeningChanged: ((Boolean) -> Unit)? = null

    /** Live mic level 0f..1f while listening (v0.7.3 meter). */
    var onLevel: ((Float) -> Unit)? = null

    @Volatile private var running = false
    @Volatile private var stopRequested = false
    @Volatile private var destroyRequested = false
    @Volatile private var generation = 0
    private var thread: Thread? = null
    private var model: Model? = null

    val isListening: Boolean get() = running

    /** Start listening. Model must already be installed. */
    fun start(): Boolean {
        if (running) return true
        if (!MandarinPack.isInstalled(appContext)) {
            postError(
                "Mandarin listening pack is not downloaded yet. " +
                    "Download it once (Wi-Fi recommended), then listening " +
                    "works fully offline."
            )
            return false
        }
        stopRequested = false
        destroyRequested = false
        val sessionGeneration = ++generation
        running = true
        postListening(true)
        thread = Thread(
            { runRecognition(sessionGeneration) }, "mandarin-listener"
        ).apply {
            isDaemon = true
            start()
        }
        return true
    }

    /** Stop now and deliver whatever was heard. */
    fun stop() {
        stopRequested = true
    }

    /** Cancel without delivering a result. */
    fun cancel() {
        stopRequested = true
        // Suppress the final callback by clearing it for this session;
        // the UI reassigns callbacks on each start via its own wiring.
        if (running) {
            suppressGeneration = generation
        }
    }

    @Volatile private var suppressGeneration = -1

    fun destroy() {
        // v0.7.1: never close the Vosk model from the UI thread
        // while the recognition thread may be inside native code
        // using it — that is a native use-after-free crash. The
        // owning thread closes it in its finally block.
        destroyRequested = true
        cancel()
        if (!running) {
            runCatching { model?.close() }
            model = null
        }
    }

    private fun runRecognition(sessionGeneration: Int) {
        var recorder: AudioRecord? = null
        var recognizer: Recognizer? = null
        val transcript = TranscriptAccumulator()
        var lastPartial = ""
        try {
            val loadedModel = model ?: Model(MandarinPack.packDir(appContext).absolutePath)
                .also { model = it }
            recognizer = Recognizer(loadedModel, SAMPLE_RATE.toFloat())

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) throw IllegalStateException("microphone buffer unavailable")
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, SAMPLE_RATE) // ~1s of audio
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("microphone could not initialize")
            }
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("microphone could not start recording")
            }

            val buffer = ByteArray(4096) // 128 ms of 16 kHz PCM16
            val tracker = EndpointTracker(System.currentTimeMillis())
            var lastLevelPostedAt = 0L
            while (!stopRequested) {
                val now = System.currentTimeMillis()
                // Obvious stop / initial silence / safety cap.
                if (tracker.shouldFinish(now)) break
                val read = recorder.read(buffer, 0, buffer.size)
                when {
                    read > 0 -> {
                        val frameAt = System.currentTimeMillis()
                        val rms = pcm16Rms(buffer, read)
                        if (rms >= ListeningPolicy.SPEECH_RMS_THRESHOLD) {
                            tracker.onSpeechActivity(frameAt)
                        }
                        if (frameAt - lastLevelPostedAt >= LEVEL_POST_MS) {
                            lastLevelPostedAt = frameAt
                            postLevel(rmsToLevel(rms))
                        }
                        if (recognizer.acceptWaveForm(buffer, read)) {
                            // Vosk endpointed a segment after its own
                            // shorter silence. Accumulate it and KEEP
                            // listening: only our trailing-silence
                            // policy (or tap-to-stop / cap) ends the
                            // session, so mid-sentence pauses and
                            // long speech are not cut off.
                            val segment = parseText(recognizer.result, "text")
                            if (transcript.addSegment(segment)) {
                                lastPartial = ""
                                postPartial(displayText(transcript, ""))
                            }
                        } else {
                            val partial = parseText(recognizer.partialResult, "partial")
                            if (partial.isNotBlank() && partial != lastPartial) {
                                lastPartial = partial
                                // A growing transcript is speech even
                                // when the speaker is quiet.
                                tracker.onSpeechActivity(
                                    System.currentTimeMillis()
                                )
                                postPartial(displayText(transcript, partial))
                            }
                        }
                    }
                    read == AudioRecord.ERROR_INVALID_OPERATION ||
                        read == AudioRecord.ERROR_BAD_VALUE ->
                        throw IllegalStateException("microphone read failed ($read)")
                    // ERROR_DEAD_OBJECT / transient 0: brief pause, retry.
                    else -> Thread.sleep(20)
                }
            }

            val tail = parseText(recognizer.finalResult, "text")
            val tailAdded = transcript.addSegment(tail)
            // Manual stop mid-utterance: if Vosk returned no final
            // tail, keep the live partial as the last segment.
            if (!tailAdded && tail.isBlank() && lastPartial.isNotBlank()) {
                transcript.addSegment(lastPartial)
            }
            val heard = normalizeMandarinTranscript(transcript.joined())
            when {
                suppressGeneration == sessionGeneration -> Unit
                heard.isBlank() -> postError(
                    "I didn't catch that. Tap the mic and try again, " +
                        "a bit closer to the phone."
                )
                else -> postFinal(scriptConverter.toTraditional(heard))
            }
        } catch (t: Throwable) {
            if (suppressGeneration != sessionGeneration) {
                postError(
                    "Mandarin listening failed (${t.message ?: t.javaClass.simpleName}). " +
                        "Check the microphone permission and try again, or type instead."
                )
            }
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            runCatching { recognizer?.close() }
            if (destroyRequested) {
                runCatching { model?.close() }
                model = null
            }
            running = false
            postLevel(0f)
            postListening(false)
        }
    }

    private fun displayText(
        transcript: TranscriptAccumulator,
        partial: String
    ): String = scriptConverter.toTraditional(
        normalizeMandarinTranscript(transcript.withPartial(partial))
    )

    private fun postLevel(level: Float) =
        mainHandler.post { onLevel?.invoke(level) }

    private fun parseText(json: String?, key: String): String =
        runCatching { JSONObject(json ?: "{}").optString(key, "") }
            .getOrDefault("")

    private fun postPartial(text: String) =
        mainHandler.post { onPartial?.invoke(text) }

    private fun postFinal(text: String) =
        mainHandler.post { onFinal?.invoke(text) }

    private fun postError(message: String) =
        mainHandler.post { onErrorMessage?.invoke(message) }

    private fun postListening(listening: Boolean) =
        mainHandler.post { onListeningChanged?.invoke(listening) }

    private companion object {
        const val SAMPLE_RATE = 16_000

        /** Mic-level UI updates, throttled. */
        const val LEVEL_POST_MS = 150L
    }
}
