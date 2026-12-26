package io.legado.app.help.readaloud.playback

import io.legado.app.domain.model.readaloud.CloudTtsVoiceDescriptor
import io.legado.app.domain.model.readaloud.FishAudioCatalogVoice
import io.legado.app.domain.model.readaloud.category
import io.legado.app.domain.model.readaloud.parseFishAudioCatalog
import io.legado.app.utils.GSON
import splitties.init.appCtx

/** 按需从 assets 加载 Fish Audio 离线音色目录；加载无需 API Key 或网络。 */
object FishAudioVoiceCatalog {
    private const val ASSET_PATH = "fish_audio_voices.json"

    val voices: List<FishAudioCatalogVoice> by lazy {
        appCtx.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { reader ->
            parseFishAudioCatalog(reader.readText(), GSON)
        }
    }

    private val byId: Map<String, FishAudioCatalogVoice> by lazy {
        voices.associateBy { it.id }
    }

    fun contains(id: String): Boolean = id in byId

    fun descriptor(id: String): CloudTtsVoiceDescriptor? = byId[id]?.let(::descriptor)

    fun descriptors(): List<CloudTtsVoiceDescriptor> = voices.map(::descriptor)

    fun descriptor(voice: FishAudioCatalogVoice): CloudTtsVoiceDescriptor =
        CloudTtsVoiceDescriptor(
            id = voice.id,
            displayName = voice.name,
            locale = voice.language.orEmpty(),
            gender = voice.gender.orEmpty(),
            styles = listOfNotNull(voice.style?.takeIf(String::isNotBlank), voice.roleHints?.takeIf(String::isNotBlank))
                .distinct(),
            roles = voice.tags,
            categoryKey = voice.category.key,
            sampleText = voice.sampleText.orEmpty(),
            roleHints = voice.roleHints.orEmpty(),
        )

    fun search(query: String): List<CloudTtsVoiceDescriptor> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return descriptors()
        return voices.filter { voice ->
            listOfNotNull(
                voice.id, voice.name, voice.language, voice.style, voice.roleHints, voice.sampleText,
            ).any { it.contains(trimmed, ignoreCase = true) } ||
                voice.tags.any { it.contains(trimmed, ignoreCase = true) }
        }.map(::descriptor)
    }
}
