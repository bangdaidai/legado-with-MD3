package io.legado.app.help.readaloud.playback

import io.legado.app.help.http.okHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/** Fish Audio 官方定价文档中的 TTS 模型档位。 */
data class FishAudioModelOption(
    val id: String,
    val free: Boolean,
)

/** 动态读取官方定价文档里的全部 TTS 模型，避免把模型名写死在客户端。 */
internal object FishAudioModelCatalog {
    const val DOCS_URL =
        "https://docs.fish.audio/developer-guide/models-pricing/pricing-and-rate-limits.md"

    /** 官网不可达时的回退选项。 */
    val fallbackModels: List<FishAudioModelOption> = listOf(
        FishAudioModelOption("s3-pro-free", free = true),
        FishAudioModelOption("s3-pro", free = false),
        FishAudioModelOption("drama-3", free = false),
        FishAudioModelOption("s2.1-pro", free = false),
        FishAudioModelOption("s2-pro", free = false),
        FishAudioModelOption("s1", free = false),
    )

    private val docsClient by lazy {
        okHttpClient.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
    }

    fun fetch(): List<FishAudioModelOption> {
        val markdown = docsClient.newCall(Request.Builder().url(DOCS_URL).build())
            .execute().use { response ->
                if (!response.isSuccessful) error("Fish Audio 模型文档请求失败：HTTP ${response.code}")
                response.body.string()
            }
        return parse(markdown).ifEmpty { fallbackModels }
    }

    /** 只认定价表里带 “/ M UTF-8 bytes” 单价的行，避免混入 ASR / Realtime 等其他模型。 */
    fun parse(markdown: String): List<FishAudioModelOption> {
        val rowRegex = Regex(
            """^\|\s*`([a-z0-9][a-z0-9._-]*)`[^|]*\|[^|]*[$]([0-9]+(?:\.[0-9]+)?)\s*/\s*M\s+UTF-8\s+bytes""",
            RegexOption.MULTILINE,
        )
        return rowRegex.findAll(markdown.replace("\\$", "$")).map { match ->
            FishAudioModelOption(
                id = match.groupValues[1],
                free = BigDecimal(match.groupValues[2]).compareTo(BigDecimal.ZERO) == 0,
            )
        }.toList().distinctBy(FishAudioModelOption::id)
    }
}
