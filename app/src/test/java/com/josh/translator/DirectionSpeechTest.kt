package com.josh.translator

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectionSpeechTest {

    @Test
    fun `english to mandarin speaks english in and mandarin out`() {
        assertEquals("en-US", Direction.EN_TO_ZH.sourceSpeechTag)
        assertEquals("zh-TW", Direction.EN_TO_ZH.targetSpeechTag)
    }

    @Test
    fun `mandarin to english speaks mandarin in and english out`() {
        assertEquals("zh-TW", Direction.ZH_TO_EN.sourceSpeechTag)
        assertEquals("en-US", Direction.ZH_TO_EN.targetSpeechTag)
    }

    @Test
    fun `swapping flips speech tags`() {
        val swapped = Direction.EN_TO_ZH.swapped()
        assertEquals(Direction.EN_TO_ZH.sourceSpeechTag, swapped.targetSpeechTag)
        assertEquals(Direction.EN_TO_ZH.targetSpeechTag, swapped.sourceSpeechTag)
    }
}
