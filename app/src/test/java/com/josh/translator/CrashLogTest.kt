package com.josh.translator

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    @Test
    fun formatContainsDiagnosticsButNoPrivateData() {
        val text = CrashLog.format(
            timestampIso = "2026-12-24T01:44:00.000Z",
            threadName = "main",
            appVersion = "0.7.1-prototype",
            device = "Test Phone Android 15 (API 35)",
            throwable = IllegalStateException(
                "failed for user@example.com token=abc123"
            )
        )
        assertTrue(text.contains("2026-12-24T01:44:00.000Z"))
        assertTrue(text.contains("Thread: main"))
        assertTrue(text.contains("IllegalStateException"))
        assertFalse(text.contains("user@example.com"))
        assertFalse(text.contains("abc123"))
    }

    @Test
    fun redactStripsApiKeys() {
        val redacted = CrashLog.redact("key AIzaSyD1234567890abcdefghij end")
        assertFalse(redacted.contains("AIza"))
        assertTrue(redacted.contains("[api-key]"))
    }
}
