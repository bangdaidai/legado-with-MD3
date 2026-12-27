package io.legado.app.ui.book.readaloud.cloudtts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceLanguageTagTest {

    @Test
    fun `maps common locale codes to single character labels`() {
        assertEquals("中", voiceLanguageTag("zh-CN"))
        assertEquals("中", voiceLanguageTag("zh_CN"))
        assertEquals("中", voiceLanguageTag("zh-CN-sichuan"))
        assertEquals("台", voiceLanguageTag("zh-TW"))
        assertEquals("台", voiceLanguageTag("zh-Hant"))
        assertEquals("粤", voiceLanguageTag("zh-HK"))
        assertEquals("粤", voiceLanguageTag("yue-CN"))
        assertEquals("英", voiceLanguageTag("en-US"))
        assertEquals("日", voiceLanguageTag("ja-JP"))
        assertEquals("韩", voiceLanguageTag("ko-KR"))
    }

    @Test
    fun `takes first language when catalog joins multiple locales`() {
        assertEquals("中", voiceLanguageTag("zh-CN, zh-TW, yue-CN"))
        assertEquals("中", voiceLanguageTag("中文"))
        assertEquals("粤", voiceLanguageTag("粤语"))
        assertEquals("台", voiceLanguageTag("臺灣"))
    }

    @Test
    fun `ignores unknown or blank values and keeps existing single character label`() {
        assertNull(voiceLanguageTag(null))
        assertNull(voiceLanguageTag(""))
        assertNull(voiceLanguageTag(" tlh "))
        assertEquals("中", voiceLanguageTag("中"))
    }
}
