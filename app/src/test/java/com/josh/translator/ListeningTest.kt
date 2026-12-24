package com.josh.translator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningTest {

    @Test
    fun briefPauseDoesNotFinish() {
        val tracker = EndpointTracker(startedAtMs = 0)
        tracker.onSpeechActivity(1_000)
        // 1.5 s mid-sentence pause: keep listening.
        assertFalse(tracker.shouldFinish(2_500))
        // Speaker resumes; the silence clock resets.
        tracker.onSpeechActivity(2_600)
        assertFalse(tracker.shouldFinish(5_000))
    }

    @Test
    fun obviousStopFinishesAfterTrailingSilence() {
        val tracker = EndpointTracker(startedAtMs = 0)
        tracker.onSpeechActivity(1_000)
        assertFalse(
            tracker.shouldFinish(1_000 + ListeningPolicy.TRAILING_SILENCE_MS - 1)
        )
        assertTrue(
            tracker.shouldFinish(1_000 + ListeningPolicy.TRAILING_SILENCE_MS)
        )
    }

    @Test
    fun noSpeechGivesUpAfterInitialSilence() {
        val tracker = EndpointTracker(startedAtMs = 5_000)
        assertFalse(
            tracker.shouldFinish(5_000 + ListeningPolicy.INITIAL_SILENCE_MS - 1)
        )
        assertTrue(
            tracker.shouldFinish(5_000 + ListeningPolicy.INITIAL_SILENCE_MS)
        )
    }

    @Test
    fun longSpeechRunsUntilSafetyCap() {
        val tracker = EndpointTracker(startedAtMs = 0)
        // Speech every 2 s for 45 s: never finishes early.
        var t = 0L
        while (t <= 45_000L) {
            tracker.onSpeechActivity(t)
            assertFalse("finished early at $t", tracker.shouldFinish(t + 1_000))
            t += 2_000
        }
        // Continuous speech still stops at the cap.
        tracker.onSpeechActivity(ListeningPolicy.MAX_LISTEN_MS - 500)
        assertFalse(tracker.shouldFinish(ListeningPolicy.MAX_LISTEN_MS - 1))
        assertTrue(tracker.shouldFinish(ListeningPolicy.MAX_LISTEN_MS))
        assertTrue(tracker.isCapReached(ListeningPolicy.MAX_LISTEN_MS))
    }

    @Test
    fun deadlineTracksSpeechActivity() {
        val tracker = EndpointTracker(startedAtMs = 0)
        assertEquals(
            ListeningPolicy.INITIAL_SILENCE_MS,
            tracker.finishDeadlineMs()
        )
        tracker.onSpeechActivity(3_000)
        assertEquals(
            3_000 + ListeningPolicy.TRAILING_SILENCE_MS,
            tracker.finishDeadlineMs()
        )
    }

    @Test
    fun segmentsAccumulateWithLivePartial() {
        val transcript = TranscriptAccumulator()
        assertTrue(transcript.addSegment("hello there"))
        assertTrue(transcript.addSegment("how are you"))
        assertEquals("hello there how are you", transcript.joined())
        assertEquals(
            "hello there how are you I am fine",
            transcript.withPartial("I am fine")
        )
        assertEquals(2, transcript.segmentCount)
    }

    @Test
    fun duplicateTailSegmentsAreDropped() {
        val transcript = TranscriptAccumulator()
        assertTrue(transcript.addSegment("good morning"))
        // Recognizer repeats last segment / whole transcript as final.
        assertFalse(transcript.addSegment("good morning"))
        assertTrue(transcript.addSegment("thank you"))
        assertFalse(transcript.addSegment("good morning thank you"))
        assertFalse(transcript.addSegment("  "))
        assertEquals("good morning thank you", transcript.joined())
    }

    @Test
    fun mandarinSegmentsJoinForNormalization() {
        val transcript = TranscriptAccumulator()
        transcript.addSegment("请问 捷运 站")
        transcript.addSegment("在 哪里")
        assertEquals(
            "请问捷运站在哪里",
            normalizeMandarinTranscript(transcript.joined())
        )
    }

    @Test
    fun pcmRmsAndLevel() {
        val silence = ByteArray(4096)
        assertEquals(0.0, pcm16Rms(silence, silence.size), 0.001)
        assertEquals(0f, rmsToLevel(0.0), 0.001f)

        // Constant amplitude 4000 PCM16 little-endian.
        val loud = ByteArray(4096)
        for (i in loud.indices step 2) {
            loud[i] = (4000 and 0xFF).toByte()
            loud[i + 1] = (4000 shr 8).toByte()
        }
        assertEquals(4000.0, pcm16Rms(loud, loud.size), 0.001)
        assertTrue(pcm16Rms(loud, loud.size) >= ListeningPolicy.SPEECH_RMS_THRESHOLD)
        assertTrue(rmsToLevel(4000.0) > 0.7f)
        assertTrue(rmsToLevel(100.0) < rmsToLevel(4000.0))
    }

    @Test
    fun elapsedFormatting() {
        assertEquals("0:00", formatElapsed(0))
        assertEquals("0:07", formatElapsed(7))
        assertEquals("0:45", formatElapsed(45))
        assertEquals("2:00", formatElapsed(120))
    }
}
