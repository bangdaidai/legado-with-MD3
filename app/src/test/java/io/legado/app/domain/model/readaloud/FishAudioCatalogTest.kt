package io.legado.app.domain.model.readaloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FishAudioCatalogTest {

    private fun loadCatalog(): List<FishAudioCatalogVoice> {
        val json = checkNotNull(javaClass.classLoader?.getResourceAsStream("fish_audio_voices.json"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseFishAudioCatalog(json)
    }

    @Test
    fun bundledCatalogHas638DistinctVoices() {
        val voices = loadCatalog()
        assertEquals(638, voices.size)
        assertEquals(638, voices.map { it.id }.distinct().size)
        assertTrue(voices.all { it.name.isNotBlank() && it.sampleText?.isNotBlank() == true })
    }

    @Test
    fun categoryUsesOnlyExplicitFieldsNotNameGuessing() {
        val voice = FishAudioCatalogVoice(
            id = "x", name = "苍老的老奶奶", gender = "female",
            tags = emptyList(), extra = null,
        )
        assertEquals(FishAudioVoiceCategory.OTHER_FEMALE, voice.category)

        val child = FishAudioCatalogVoice(
            id = "y", name = "幼态童声", gender = "female",
            tags = listOf("女童", "童"),
            extra = FishAudioVoiceExtra(ageStage = "child"),
        )
        assertEquals(FishAudioVoiceCategory.GIRL, child.category)

        val narrator = FishAudioCatalogVoice(
            id = "z", name = "说书先生", gender = "male",
            tags = listOf("旁白"),
        )
        assertEquals(FishAudioVoiceCategory.NARRATOR_MALE, narrator.category)

        val system = FishAudioCatalogVoice(id = "s", name = "系统", tags = listOf("系统"))
        assertEquals(FishAudioVoiceCategory.SYSTEM, system.category)
    }

    @Test
    fun sectionsKeepCategoryOrderAndMoveSelectedVoiceFirst() {
        val voices = listOf(
            FishAudioCatalogVoice("a", "少年甲", "male", extra = FishAudioVoiceExtra(ageStage = "teen")),
            FishAudioCatalogVoice("b", "少年乙", "male", extra = FishAudioVoiceExtra(ageStage = "teen")),
            FishAudioCatalogVoice("c", "旁白", "female", tags = listOf("旁白")),
        )
        val sections = voices.voiceSections(selectedId = "b")
        assertEquals(
            listOf(FishAudioVoiceCategory.TEEN_MALE, FishAudioVoiceCategory.NARRATOR_FEMALE),
            sections.map { it.category },
        )
        assertEquals(listOf("b", "a"), sections.first().voices.map { it.id })
    }
}
