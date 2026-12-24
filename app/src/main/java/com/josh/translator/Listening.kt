package com.josh.translator

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Listening endpointing policy (v0.7.3).
 *
 * Lengthen listening while someone is speaking,
 * detect an obvious stop so the speaker is not cut off, and support
 * longer speaking time.
 *
 * Both recognizers therefore share one policy instead of finalizing
 * on their own first internal endpoint:
 * - brief mid-sentence pauses are ignored: a session only finishes
 *   after [TRAILING_SILENCE_MS] with no speech activity;
 * - long speech is segmented by the recognizer and accumulated, up
 *   to a generous [MAX_LISTEN_MS] safety cap;
 * - if nobody starts speaking, the session gives up after
 *   [INITIAL_SILENCE_MS] instead of listening forever.
 *
 * "Speech activity" is a loud-enough audio frame, a changed partial
 * transcript, or the recognizer reporting speech beginning. A
 * recognizer segment endpoint by itself is NOT activity: Vosk and
 * Android both endpoint after their own shorter silence, and
 * counting that moment as speech would stretch every stop.
 */
object ListeningPolicy {
    /** Silence after speech that counts as an obvious stop. */
    const val TRAILING_SILENCE_MS = 2_800L

    /** Give up if no speech starts within this long. */
    const val INITIAL_SILENCE_MS = 10_000L

    /** Safety cap; speech may continue (segmented) until here. */
    const val MAX_LISTEN_MS = 120_000L

    /**
     * PCM16 RMS amplitude (0..32767) at/above which a Mandarin audio
     * frame counts as speech. Quiet room tone sits far below this;
     * speech near the phone sits far above it.
     */
    const val SPEECH_RMS_THRESHOLD = 600.0

    /**
     * Android onRmsChanged dB at/above which an English frame counts
     * as speech. Partial-transcript changes are the primary signal;
     * this only keeps the session alive between partials.
     */
    const val SPEECH_RMS_DB_THRESHOLD = 1.0f
}

/**
 * Pure endpointing state machine, unit-tested with a fake clock.
 * All times are milliseconds from any monotonic-ish source the
 * caller chooses, as long as they are consistent.
 */
class EndpointTracker(
    private val startedAtMs: Long,
    private val trailingSilenceMs: Long = ListeningPolicy.TRAILING_SILENCE_MS,
    private val initialSilenceMs: Long = ListeningPolicy.INITIAL_SILENCE_MS,
    private val maxListenMs: Long = ListeningPolicy.MAX_LISTEN_MS
) {
    var lastSpeechAtMs: Long? = null
        private set

    val hasHeardSpeech: Boolean get() = lastSpeechAtMs != null

    fun onSpeechActivity(nowMs: Long) {
        val last = lastSpeechAtMs
        if (last == null || nowMs > last) lastSpeechAtMs = nowMs
    }

    fun elapsedMs(nowMs: Long): Long = max(0L, nowMs - startedAtMs)

    /** Milliseconds of silence since the last speech, or null. */
    fun silenceMs(nowMs: Long): Long? =
        lastSpeechAtMs?.let { max(0L, nowMs - it) }

    fun isCapReached(nowMs: Long): Boolean = elapsedMs(nowMs) >= maxListenMs

    /**
     * True when the session should finalize now: safety cap hit,
     * nobody ever spoke within the initial window, or speech was
     * followed by an obvious stop (trailing silence threshold).
     */
    fun shouldFinish(nowMs: Long): Boolean {
        if (isCapReached(nowMs)) return true
        val last = lastSpeechAtMs
            ?: return elapsedMs(nowMs) >= initialSilenceMs
        return nowMs - last >= trailingSilenceMs
    }

    /** Earliest time [shouldFinish] may turn true, for timers. */
    fun finishDeadlineMs(): Long {
        val cap = startedAtMs + maxListenMs
        val last = lastSpeechAtMs
        val silenceDeadline = if (last == null) {
            startedAtMs + initialSilenceMs
        } else {
            last + trailingSilenceMs
        }
        return min(cap, silenceDeadline)
    }
}

/**
 * Accumulates recognizer segments into one transcript. Long speech
 * arrives as several finalized segments plus a live partial; the
 * joined text is what the UI shows and what finally translates.
 * Duplicate tails (a recognizer repeating its last segment as the
 * final result) are dropped.
 */
class TranscriptAccumulator(private val separator: String = " ") {
    private val segments = mutableListOf<String>()

    val segmentCount: Int get() = segments.size

    fun addSegment(raw: String): Boolean {
        val segment = raw.trim()
        if (segment.isEmpty()) return false
        val joined = joined()
        // Recognizers sometimes repeat the last segment (or the whole
        // transcript so far) as their final result; don't double it.
        if (segment == segments.lastOrNull() || segment == joined) return false
        if (joined.isNotEmpty() && joined.endsWith(separator + segment)) return false
        segments.add(segment)
        return true
    }

    fun joined(): String = segments.joinToString(separator)

    /** Accumulated segments plus the live partial, for display. */
    fun withPartial(partial: String): String {
        val live = partial.trim()
        val base = joined()
        return when {
            live.isEmpty() -> base
            base.isEmpty() -> live
            live == base || base.endsWith(separator + live) -> base
            else -> base + separator + live
        }
    }

    fun isEmpty(): Boolean = segments.isEmpty()
}

/** RMS amplitude of a PCM16 little-endian frame. */
fun pcm16Rms(buffer: ByteArray, length: Int): Double {
    val samples = length / 2
    if (samples <= 0) return 0.0
    var sumSquares = 0.0
    var i = 0
    while (i + 1 < length) {
        val sample = (buffer[i].toInt() and 0xFF) or (buffer[i + 1].toInt() shl 8)
        val signed = if (sample >= 0x8000) sample - 0x10000 else sample
        sumSquares += signed.toDouble() * signed.toDouble()
        i += 2
    }
    return sqrt(sumSquares / samples)
}

/** Map a PCM16 RMS amplitude to a 0f..1f level for the UI meter. */
fun rmsToLevel(rms: Double): Float {
    if (rms <= 1.0) return 0f
    // Log scale: threshold speech ~0.45, loud speech near 1.
    val level = ln(rms / 50.0) / ln(12_000.0 / 50.0)
    return level.toFloat().coerceIn(0f, 1f)
}

/** Map Android onRmsChanged dB (roughly -2..10) to 0f..1f. */
fun rmsDbToLevel(rmsdB: Float): Float =
    ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)

/** "0:07" style elapsed label for the listening indicator. */
fun formatElapsed(seconds: Long): String {
    val safe = max(0L, seconds)
    return "%d:%02d".format(safe / 60, safe % 60)
}
