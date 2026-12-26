package io.legado.app.domain.model.readaloud

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

/** Fish Audio 离线音色目录条目；目录只存 ID 与选角资料，密钥留在引擎设置。 */
data class FishAudioCatalogVoice(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("gender") val gender: String? = null,
    @SerializedName("language") val language: String? = null,
    @SerializedName("style") val style: String? = null,
    @SerializedName("tags") val tags: List<String> = emptyList(),
    @SerializedName("sample_text") val sampleText: String? = null,
    @SerializedName("extra") val extra: FishAudioVoiceExtra? = null,
) {
    val ageStage: String? get() = extra?.ageStage
    val roleHints: String? get() = extra?.roleHints
}

data class FishAudioVoiceExtra(
    @SerializedName("age_stage") val ageStage: String? = null,
    @SerializedName("role_hints") val roleHints: String? = null,
    @SerializedName("age_min") val ageMin: Int? = null,
    @SerializedName("age_max") val ageMax: Int? = null,
)

/** 展示顺序；分组不修改引擎目录，也不参与自动选声。 */
enum class FishAudioVoiceCategory(val key: String) {
    BOY("boy"),
    GIRL("girl"),
    TEEN_MALE("teen_male"),
    TEEN_FEMALE("teen_female"),
    YOUNG_MALE("young_male"),
    YOUNG_FEMALE("young_female"),
    MIDDLE_MALE("middle_male"),
    MIDDLE_FEMALE("middle_female"),
    OLDER_MALE("older_male"),
    OLDER_FEMALE("older_female"),
    NARRATOR_MALE("narrator_male"),
    NARRATOR_FEMALE("narrator_female"),
    OTHER_MALE("other_male"),
    OTHER_FEMALE("other_female"),
    SYSTEM("system"),
    UNSPECIFIED("unspecified"),
}

private enum class FishAudioAge(
    val male: FishAudioVoiceCategory,
    val female: FishAudioVoiceCategory,
) {
    CHILD(FishAudioVoiceCategory.BOY, FishAudioVoiceCategory.GIRL),
    TEEN(FishAudioVoiceCategory.TEEN_MALE, FishAudioVoiceCategory.TEEN_FEMALE),
    YOUNG(FishAudioVoiceCategory.YOUNG_MALE, FishAudioVoiceCategory.YOUNG_FEMALE),
    MIDDLE(FishAudioVoiceCategory.MIDDLE_MALE, FishAudioVoiceCategory.MIDDLE_FEMALE),
    OLDER(FishAudioVoiceCategory.OLDER_MALE, FishAudioVoiceCategory.OLDER_FEMALE),
    NARRATOR(FishAudioVoiceCategory.NARRATOR_MALE, FishAudioVoiceCategory.NARRATOR_FEMALE),
    UNKNOWN(FishAudioVoiceCategory.OTHER_MALE, FishAudioVoiceCategory.OTHER_FEMALE),
}

private fun ageForYears(years: Int): FishAudioAge? = when (years) {
    in 0..11 -> FishAudioAge.CHILD
    in 12..17 -> FishAudioAge.TEEN
    in 18..35 -> FishAudioAge.YOUNG
    in 36..59 -> FishAudioAge.MIDDLE
    in 60..120 -> FishAudioAge.OLDER
    else -> null
}

private fun ageForLabel(value: String): FishAudioAge? = when (value.trim().lowercase()) {
    "child", "儿童", "孩童", "童", "童声", "男童", "女童" -> FishAudioAge.CHILD
    "teen", "少年", "少女", "少年男声", "少年女声" -> FishAudioAge.TEEN
    "young_adult", "青年", "男青年", "女青年", "青年男声", "青年女声" -> FishAudioAge.YOUNG
    "middle_aged", "mature", "中年", "男中年", "女中年", "中年男声", "中年女声" -> FishAudioAge.MIDDLE
    "older_adult", "senior", "老年", "男老年", "女老年", "老年男声", "老年女声" -> FishAudioAge.OLDER
    "narrator", "旁白", "男旁白", "女旁白" -> FishAudioAge.NARRATOR
    else -> null
}

/** 只使用明确的引擎字段或标签，不从名字猜年龄或性别。 */
val FishAudioCatalogVoice.category: FishAudioVoiceCategory
    get() {
        val stage = ageStage?.trim()?.takeIf(String::isNotEmpty)
        if (stage == "system" || stage == "系统" || tags.any { it == "系统" || it == "系统音" }) {
            return FishAudioVoiceCategory.SYSTEM
        }
        val male = when (gender?.trim()?.lowercase()) {
            "male", "男" -> true
            "female", "女" -> false
            else -> return FishAudioVoiceCategory.UNSPECIFIED
        }
        val age = when {
            stage == "旁白" || tags.any { it == "旁白" } -> FishAudioAge.NARRATOR
            else -> {
                val min = extra?.ageMin
                val max = extra?.ageMax
                // 个别目录把童声也标为 teen；只在完整区间落在同一阶段时采用区间。
                val interval = if (min != null && max != null && min <= max) {
                    ageForYears(min)?.takeIf { it == ageForYears(max) }
                } else null
                interval ?: stage?.let(::ageForLabel)
                    ?: tags.firstNotNullOfOrNull { ageForLabel(it.substringBefore('-').removePrefix("高清")) }
                    ?: FishAudioAge.UNKNOWN
            }
        }
        return if (male) age.male else age.female
    }

data class FishAudioVoiceSection(
    val category: FishAudioVoiceCategory,
    val voices: List<FishAudioCatalogVoice>,
)

fun List<FishAudioCatalogVoice>.voiceSections(selectedId: String? = null): List<FishAudioVoiceSection> {
    val groups = groupBy { it.category }
    return FishAudioVoiceCategory.entries.mapNotNull { category ->
        val rows = groups[category] ?: return@mapNotNull null
        val ordered = if (selectedId == null) rows else {
            val current = rows.filter { it.id == selectedId }
            current + rows.filterNot { it.id == selectedId }
        }
        FishAudioVoiceSection(category, ordered)
    }
}

fun parseFishAudioCatalog(json: String, gson: Gson = Gson()): List<FishAudioCatalogVoice> {
    val voices = gson.fromJson(json, Array<FishAudioCatalogVoice>::class.java)?.toList().orEmpty()
    require(voices.isNotEmpty()) { "Fish Audio 音色目录为空" }
    require(voices.all { it.id.isNotBlank() && it.name.isNotBlank() }) { "Fish Audio 音色目录字段缺失" }
    require(voices.map { it.id }.distinct().size == voices.size) { "Fish Audio 音色目录存在重复 ID" }
    return voices
}
