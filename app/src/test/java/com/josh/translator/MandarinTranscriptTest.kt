package com.josh.translator

import org.junit.Assert.assertEquals
import org.junit.Test

class MandarinTranscriptTest {

    @Test
    fun removesSpacesBetweenChineseWords() {
        assertEquals(
            "请问捷运站在哪里我要一碗牛肉面",
            normalizeMandarinTranscript("请问 捷运 站 在 哪里 我 要 一碗 牛肉面")
        )
    }

    @Test
    fun keepsSpacesInsideLatinRuns() {
        assertEquals(
            "我要去Taipei 101",
            normalizeMandarinTranscript("我 要 去 Taipei 101")
        )
    }

    @Test
    fun blankStaysBlank() {
        assertEquals("", normalizeMandarinTranscript("   "))
        assertEquals("", normalizeMandarinTranscript(""))
    }
}
