package io.legado.app.ui.book.readaloud.cloudtts

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.help.readaloud.ReadAloudVoiceTraits
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.card.NormalCard
import io.legado.app.ui.widget.components.card.TagChip
import io.legado.app.ui.widget.components.card.TagChipSize
import io.legado.app.ui.widget.components.text.AppText

/**
 * 音色卡片的标签体系：统一复用 App 标准 [TagChip]（Small 紧凑尺寸），
 * 不再为音色单独定义字号、圆角与内边距，保证与书架、书籍信息等处的标签一致。
 */

/** 标准小标签：单行截断，长文本不把标题区域撑高。 */
@Composable
fun VoiceTraitTag(
    text: String,
    modifier: Modifier = Modifier,
) {
    TagChip(
        tag = text,
        size = TagChipSize.Small,
        modifier = modifier.widthIn(max = 112.dp),
        maxLines = 1,
    )
}

/**
 * 语言/区域代码压成单个汉字标签：`zh-CN` → 中、`zh-TW` → 台、`zh-HK` / `yue-CN` → 粤。
 *
 * 音色目录、脚本、系统 TTS 的 locale 写法不统一（zh-CN、yue-CN、zh-HK、zh-CN-sichuan、
 * 甚至逗号拼接的多语言），直接展示原码或截前 6 位又长又乱。只认常见语言，认不出的不显示，
 * 避免冒出 `zh-CN`、`Chines` 这类标签；已经是单字标签的原样返回，可重复调用。
 */
fun voiceLanguageTag(raw: String?): String? {
    val first = raw.orEmpty().split(',', '，', ';', '/').firstOrNull()?.trim().orEmpty()
    if (first.isEmpty()) return null
    if (first.length == 1) return first
    val lower = first.lowercase()
    val code = lower.replace('_', '-')
    val mapped = when {
        code.startsWith("yue") || "-hk" in code || "-mo" in code || "cantonese" in lower -> "粤"
        code.startsWith("zh-tw") || code.startsWith("zh-hant") || "taiwan" in lower -> "台"
        code.startsWith("wuu") -> "吴"
        code.startsWith("zh") || code.startsWith("cmn") || "chinese" in lower -> "中"
        code.startsWith("en") || "english" in lower -> "英"
        code.startsWith("ja") || "japanese" in lower -> "日"
        code.startsWith("ko") || "korean" in lower -> "韩"
        code.startsWith("fr") -> "法"
        code.startsWith("de") -> "德"
        code.startsWith("es") -> "西"
        code.startsWith("ru") -> "俄"
        code.startsWith("it") -> "意"
        code.startsWith("pt") -> "葡"
        code.startsWith("ar") -> "阿"
        code.startsWith("th") -> "泰"
        code.startsWith("vi") -> "越"
        code.startsWith("id") -> "印"
        code.startsWith("ms") -> "马"
        code.startsWith("tr") -> "土"
        code.startsWith("nl") -> "荷"
        code.startsWith("pl") -> "波"
        else -> when {
            "粤" in first || "粵" in first -> "粤"
            "台" in first || "臺灣" in first || "台湾" in first -> "台"
            "中文" in first || "普通话" in first || "国语" in first || "國語" in first -> "中"
            "英文" in first || "英语" in first || "英語" in first -> "英"
            "日文" in first || "日语" in first || "日語" in first -> "日"
            "韩文" in first || "韩语" in first || "韓語" in first -> "韩"
            else -> null
        }
    }
    return mapped
}

/**
 * 标签行：性别（有才显示）+ 语言 + 风格 + 描述标签 + 引擎名灰字。
 */
@Composable
fun VoiceTraitTagRow(
    genderLabel: String?,
    languageLabel: String?,
    styleLabel: String?,
    tags: List<String>,
    engineName: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        genderLabel?.let { VoiceTraitTag(it) }
        voiceLanguageTag(languageLabel)?.let { VoiceTraitTag(it) }
        styleLabel?.let { VoiceTraitTag(it) }
        tags.forEach { tag ->
            if (tag.isNotBlank()) VoiceTraitTag(tag)
        }
        engineName?.takeIf { it.isNotBlank() }?.let {
            AppText(
                text = it,
                style = LegadoTheme.typography.labelSmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 窄行标签条：性别符号 + 语言 + 风格 + 描述标签 + 引擎名弱色块，超宽横向滑动。
 *
 * 声音池成员行、未归池音色这些「一行一条音色」的地方共用；与 [VoiceTraitTagRow] 的差别
 * 只在不吃满宽度、放不下可滑，适合塞进列表行第二行。所有字段都空时整条不画，不占行高。
 */
@Composable
fun VoiceTraitTagStrip(
    gender: String,
    language: String,
    style: String,
    tags: List<String>,
    engineName: String,
    modifier: Modifier = Modifier,
) {
    val genderSymbol = when (gender) {
        ReadAloudVoiceTraits.GENDER_MALE -> "♂"
        ReadAloudVoiceTraits.GENDER_FEMALE -> "♀"
        else -> null
    }
    val visibleTags = tags.filter(String::isNotBlank).take(3)
    if (genderSymbol == null && language.isBlank() && style.isBlank() &&
        visibleTags.isEmpty() && engineName.isBlank()
    ) {
        return
    }
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        genderSymbol?.let { VoiceTraitTag(it) }
        voiceLanguageTag(language)?.let { VoiceTraitTag(it) }
        style.takeIf(String::isNotBlank)?.let { VoiceTraitTag(it) }
        visibleTags.forEach { VoiceTraitTag(it) }
        engineName.takeIf(String::isNotBlank)?.let { VoiceTraitTag(it) }
    }
}

/**
 * 音色卡片：标题行（含尾部操作槽）+ 标签行，视觉结构与 TinySettingItem 对齐
 * （NormalCard 12dp 圆角、surfaceContainerLow 底、水平 12dp 内边距）。
 */
@Composable
fun VoiceCardItem(
    title: String,
    modifier: Modifier = Modifier,
    tags: (@Composable () -> Unit)? = null,
    scrollableTags: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    NormalCard(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .padding(bottom = 4.dp)
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        cornerRadius = 12.dp,
        containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                // 第一行：名字 + 紧跟的语言/分类/风格小图标，整体横向可滑；
                // 名字按完整宽度排在前面，后面的标签往左滑查看，避免标签把名字挤出可见区
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AppText(
                        text = title,
                        style = LegadoTheme.typography.titleSmallEmphasized,
                        color = LegadoTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                    tags?.invoke()
                }
                // 第二行：引擎名/池/标签等横向滑动区，内容超出宽度时左右滑看全
                scrollableTags?.invoke()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                trailingContent?.invoke()
            }
        }
    }
}
