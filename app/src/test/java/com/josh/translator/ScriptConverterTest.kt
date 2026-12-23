package com.josh.translator

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptConverterTest {

    private val converter = BundledSimplifiedToTraditional

    @Test
    fun convertsCommonSimplifiedToTraditional() {
        assertEquals("請問捷運站在哪裡？", converter.toTraditional("请问捷运站在哪里？"))
        assertEquals("我要一碗牛肉麵，不要辣，謝謝。", converter.toTraditional("我要一碗牛肉面，不要辣，谢谢。"))
        assertEquals("這個多少錢？可以刷卡嗎？", converter.toTraditional("这个多少钱？可以刷卡吗？"))
    }

    @Test
    fun phraseOverridesHandleAmbiguousCharacters() {
        assertEquals("沒關係", converter.toTraditional("没关系"))
        assertEquals("見面", converter.toTraditional("见面")) // not 見麵
        assertEquals("公里", converter.toTraditional("公里")) // not 公裡
        assertEquals("餅乾", converter.toTraditional("饼干"))
        assertEquals("計程車", converter.toTraditional("出租车"))
        assertEquals("馬鈴薯", converter.toTraditional("土豆"))
    }

    @Test
    fun alreadyTraditionalIsUnchanged() {
        val text = "請問捷運站在哪裡？我要一碗牛肉麵。"
        assertEquals(text, converter.toTraditional(text))
    }

    @Test
    fun blankAndEnglishPassThrough() {
        assertEquals("", converter.toTraditional(""))
        assertEquals("Hello, thank you!", converter.toTraditional("Hello, thank you!"))
    }
}
