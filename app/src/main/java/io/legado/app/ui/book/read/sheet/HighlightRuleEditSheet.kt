package io.legado.app.ui.book.read.sheet

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
// Dp.isFinite 是这个包里的扩展属性，不是 kotlin.math 那个 Float 版本，必须显式导入
import androidx.compose.ui.unit.isFinite
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.rememberAsyncImagePainter
import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.data.entities.HighlightRule
import io.legado.app.data.entities.BookCharacterProfile
import io.legado.app.data.repository.ReadSettingsRepository
import io.legado.app.data.repository.configNames
import io.legado.app.data.repository.toJsonArray
import io.legado.app.feature.reader.core.layout.ReaderChapterBlockMeasurer
import io.legado.app.feature.reader.core.layout.ReaderChapterMeasureResult
import io.legado.app.feature.reader.core.layout.ReaderChapterMeasureStyle
import io.legado.app.feature.reader.core.layout.ReaderImageDimensionsResolver
import io.legado.app.feature.reader.core.layout.ReaderPaginationConfig
import io.legado.app.feature.reader.core.layout.ReaderPaginator
import io.legado.app.feature.reader.core.layout.ReaderTextAlignment
import io.legado.app.feature.reader.core.layout.ReaderTextShaperFactory
import io.legado.app.feature.reader.core.model.ReaderElement
import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderRect
import io.legado.app.feature.reader.core.model.ReaderTextBackgroundRun
import io.legado.app.feature.reader.core.model.ReaderTextStyle
import io.legado.app.feature.reader.core.model.contentClipRect
import io.legado.app.feature.reader.core.model.textBackgroundRuns
import io.legado.app.feature.reader.core.source.ReaderChapterSource
import io.legado.app.feature.reader.core.source.ReaderChapterSourceBlock
import io.legado.app.feature.reader.core.style.READER_DOUBLE_LINE_GAP_DP
import io.legado.app.feature.reader.core.style.READER_STRIKE_HEIGHT_RATIO
import io.legado.app.feature.reader.core.style.ReaderBackgroundBand
import io.legado.app.feature.reader.core.style.ReaderStyleTarget
import io.legado.app.feature.reader.core.style.mergeBackgroundBounds
import io.legado.app.feature.reader.core.style.underlineControlSupport
import io.legado.app.feature.reader.drawTextBackground
import io.legado.app.feature.reader.drawBackgroundBand
import io.legado.app.feature.reader.legacy.LegacyReaderPaginationStyleFactory
import io.legado.app.feature.reader.legacy.LegacyReaderStyleRangeMapper
import io.legado.app.feature.reader.platform.AndroidReaderTextShaper
import io.legado.app.feature.reader.platform.ReaderAndroidPaintFactory
import io.legado.app.feature.reader.platform.ReaderPageDecorationDrawCache
import io.legado.app.feature.reader.platform.ReaderTextBackgroundLoader
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadStyleResolver
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.AppTextField
import io.legado.app.ui.widget.components.FontFolderState
import io.legado.app.ui.widget.components.FontSelectSheet
import io.legado.app.ui.book.read.ReadSheetConfigUiState
import io.legado.app.ui.widget.components.NinePatchEditorDialog
import io.legado.app.ui.widget.components.SectionTitle
import io.legado.app.ui.widget.components.ValueStepper
import io.legado.app.ui.widget.components.card.NormalCard
import io.legado.app.ui.widget.components.dialog.ColorPickerSheet
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.modalBottomSheet.SheetAction
import io.legado.app.ui.widget.components.settingItem.TinyClickableSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyClearColorModeSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyDropdownSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySliderSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySwitchSettingItem
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.dpToPx
import io.legado.app.utils.spToPx
import io.legado.app.utils.SelectImageContract
import io.legado.app.utils.launch
import io.legado.app.utils.textHeight
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.ui.widget.components.text.drawFluorescentBand
import io.legado.app.ui.widget.components.text.drawUnderlineSegment
import io.legado.app.ui.widget.components.text.forEachLineSegment
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HighlightRuleEditSheet(
    show: Boolean,
    rule: HighlightRule?,
    allConfigNames: List<String>,
    /** 正文那一份排版快照：保留参数以兼容角色气泡等调用方；fork 版预览直接读 ReadBookConfig，此参数当前不参与渲染。 */
    config: ReadSheetConfigUiState = ReadSheetConfigUiState(),
    onDismissRequest: () -> Unit,
    onSave: (HighlightRule) -> Unit,
    /** false = 角色气泡那一份：去掉「规则信息」段（名称 / 正则 / 作用域 / 停用）。 */
    showRuleInfo: Boolean = true,
    title: String? = null,
) {
    val isNew = rule == null
    val initial = remember(show, rule) { rule ?: HighlightRule() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Rule info state
    var pattern by remember(show, rule) { mutableStateOf(initial.pattern) }
    var name by remember(show, rule) { mutableStateOf(initial.name) }
    var targetScope by remember(show, rule) { mutableIntStateOf(initial.targetScope) }
    var enabled by remember(show, rule) { mutableStateOf(initial.enabled) }
    var sampleText by remember(show, rule) {
        mutableStateOf(initial.sampleText.ifBlank { "她轻声说：今晚就出发。" })
    }

    // Style state
    // 日间色：null 表示自动派生（从夜间色反向派生）
    var textColor by remember(show, rule) { mutableStateOf(initial.textColor) }
    // 夜间色：null 表示自动派生（从日间色正向派生）
    var textColorNight by remember(show, rule) { mutableStateOf(initial.textColorNight) }
    var bgColor by remember(show, rule) { mutableStateOf(initial.bgColor) }
    var bgColorNight by remember(show, rule) { mutableStateOf(initial.bgColorNight) }
    // 0 = 无下划线（原「下划线开关」的关），>0 = 具体线型；开关与样式合并为单一来源
    var underlineMode by remember(
        show,
        rule
    ) { mutableIntStateOf(initial.underlineMode) }
    var underlineColor by remember(show, rule) { mutableStateOf(initial.underlineColor) }
    var underlineColorNight by remember(show, rule) { mutableStateOf(initial.underlineColorNight) }
    // 初值钳到滑块范围：sanitizeRule 只在保存/整表加载时跑，备份导入或直接改库的
    // 越界值会一路带到滑块上，越界状态下组件行为不可预期
    var underlineWidth by remember(show, rule) {
        mutableFloatStateOf(initial.underlineWidth.coerceIn(0.1f, 10f))
    }
    var underlineOffset by remember(show, rule) {
        mutableFloatStateOf(initial.underlineOffset.coerceIn(-10f, 20f))
    }
    var underlineSvgPath by remember(
        show,
        rule
    ) { mutableStateOf(initial.underlineSvgPath.orEmpty()) }
    var underlineBelowText by remember(show, rule) { mutableStateOf(initial.underlineBelowText) }
    var underlineFeather by remember(show, rule) { mutableFloatStateOf(initial.underlineFeather) }
    var underlineDashLen by remember(show, rule) { mutableFloatStateOf(initial.underlineDashLen) }
    var underlineDashGap by remember(show, rule) { mutableFloatStateOf(initial.underlineDashGap) }
    var underlineWavePeak by remember(show, rule) { mutableFloatStateOf(initial.underlineWavePeak) }
    var underlineWaveLength by remember(show, rule) { mutableFloatStateOf(initial.underlineWaveLength) }
    var useProtagonist by remember(show, rule) { mutableStateOf(initial.useProtagonist) }
    var characterRole by remember(show, rule) { mutableStateOf(initial.characterRole.orEmpty()) }
    var bgImage by remember(show, rule) { mutableStateOf(initial.bgImage.orEmpty()) }
    var bgImageFit by remember(show, rule) { mutableIntStateOf(initial.bgImageFit) }
    var bgImageScale by remember(show, rule) { mutableFloatStateOf(initial.bgImageScale.coerceIn(0.1f, 5f)) }
    var bgBorderScale by remember(show, rule) { mutableFloatStateOf(initial.bgBorderScale.coerceIn(0.1f, 3f)) }
    var hasBgImage by remember(show, rule) { mutableStateOf(initial.bgImage?.isNotBlank() == true) }

    // Border state — 颜色为 null 就当没开；粗细与圆角只在颜色非空时参与绘制与保存。
    var hasBorder by remember(show, rule) {
        mutableStateOf(initial.borderColor != null || initial.borderColorNight != null)
    }
    var borderColor by remember(show, rule) { mutableStateOf(initial.borderColor) }
    var borderColorNight by remember(show, rule) { mutableStateOf(initial.borderColorNight) }
    var borderWidth by remember(show, rule) { mutableFloatStateOf(initial.borderWidth) }
    var borderRadius by remember(show, rule) { mutableFloatStateOf(initial.borderRadius) }

    // Font weight state
    var fontWeight by remember(show, rule) { mutableIntStateOf(initial.fontWeight) }
    var isItalic by remember(show, rule) { mutableStateOf(initial.isItalic) }
    var fontSizeOffset by remember(show, rule) { mutableIntStateOf(initial.fontSizeOffset) }

    // Nine-slice state
    var npLeft by remember(show, rule) { mutableFloatStateOf(initial.npLeft) }
    var npRight by remember(show, rule) { mutableFloatStateOf(initial.npRight) }
    var npTop by remember(show, rule) { mutableFloatStateOf(initial.npTop) }
    var npBottom by remember(show, rule) { mutableFloatStateOf(initial.npBottom) }
    var bgPaddingStart by remember(show, rule) { mutableFloatStateOf(initial.bgPaddingStart) }
    var bgPaddingEnd by remember(show, rule) { mutableFloatStateOf(initial.bgPaddingEnd) }
    var bgPaddingTop by remember(show, rule) { mutableFloatStateOf(initial.bgPaddingTop) }
    var bgPaddingBottom by remember(show, rule) { mutableFloatStateOf(initial.bgPaddingBottom) }
    var matchSpacingBefore by remember(show, rule) {
        mutableFloatStateOf(initial.effectiveMatchSpacingBeforeDp().coerceIn(0f, 40f))
    }
    var matchSpacingAfter by remember(show, rule) {
        mutableFloatStateOf(initial.effectiveMatchSpacingAfterDp().coerceIn(0f, 40f))
    }
    var lineSpacingTop by remember(show, rule) {
        mutableFloatStateOf(initial.effectiveLineSpacingTopDp().coerceIn(0f, 40f))
    }
    var lineSpacingBottom by remember(show, rule) {
        mutableFloatStateOf(initial.effectiveLineSpacingBottomDp().coerceIn(0f, 40f))
    }
    var showNinePatchEditor by remember(show, rule) { mutableStateOf(false) }
    var showInsetEditor by remember { mutableStateOf(false) }
    var showMatchSpacingEditor by remember { mutableStateOf(false) }
    var manualNineSlice by remember(show, rule) { mutableStateOf(initial.manualNineSlice) }

    // 预览必须与正文渲染取同一份切分线来源：非手动且图片带 .9.png 引导线时正文吃自动值，
    // 这里同步换算，避免"预览调好了、正文没生效"。
    val effectiveNineSlice = remember(bgImage, manualNineSlice, npLeft, npRight, npTop, npBottom) {
        val automatic = if (bgImage.isNotBlank() && !manualNineSlice) {
            ReaderTextBackgroundLoader.nineSliceFractions(bgImage)
        } else null
        NineSliceValues(
            left = automatic?.left ?: npLeft,
            right = automatic?.right ?: npRight,
            top = automatic?.top ?: npTop,
            bottom = automatic?.bottom ?: npBottom,
        )
    }

    // Config binding state — empty set = global (applies to all configs)
    var configNames by remember(show, rule) {
        mutableStateOf(initial.configName.orEmpty().configNames().toSet())
    }

    // Font state
    var hasFont by remember(show, rule) { mutableStateOf(initial.fontPath?.isNotBlank() == true) }
    var fontPath by remember(show, rule) { mutableStateOf(initial.fontPath.orEmpty()) }

    // Color picker state
    var showTextColorPicker by remember(show, rule) { mutableStateOf(false) }
    var showTextColorNightPicker by remember(show, rule) { mutableStateOf(false) }
    var showBgColorPicker by remember(show, rule) { mutableStateOf(false) }
    var showBgColorNightPicker by remember(show, rule) { mutableStateOf(false) }
    var showUnderlineColorPicker by remember(show, rule) { mutableStateOf(false) }
    var showUnderlineColorNightPicker by remember(show, rule) { mutableStateOf(false) }
    var showBorderColorPicker by remember(show, rule) { mutableStateOf(false) }
    var showBorderColorNightPicker by remember(show, rule) { mutableStateOf(false) }
    var showFontSelect by remember(show, rule) { mutableStateOf(false) }

    // Validation
    var patternError by remember(show, rule) { mutableStateOf<String?>(null) }

    // 停靠预览区是否展开：默认展开，调参时随时能看到效果；折叠后只留标题行把高度让给表单
    var previewDockExpanded by remember(show, rule) { mutableStateOf(true) }

    // File picker for background images (uses SelectImageContract for visual photo picker)
    val imagePicker = rememberLauncherForActivityResult(
        SelectImageContract()
    ) { result ->
        val uri = result.uri
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val dir = File(appCtx.filesDir, "bg_images")
                        if (!dir.exists()) dir.mkdirs()
                        val displayName = context.contentResolver.query(
                            uri,
                            arrayOf(OpenableColumns.DISPLAY_NAME),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    .takeIf { it >= 0 }
                                    ?.let(cursor::getString)
                            } else {
                                null
                            }
                        }
                        val suffix = when {
                            displayName?.endsWith(".9.png", ignoreCase = true) == true -> ".9.png"
                            displayName?.substringAfterLast('.', "").isNullOrBlank() -> ".img"
                            else -> ".${displayName.substringAfterLast('.')}"
                        }
                        val target = File(dir, "bg_${System.currentTimeMillis()}$suffix")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        } ?: throw java.io.FileNotFoundException("Open input stream failed")
                        target.absolutePath
                    }
                }.onSuccess { path ->
                    bgImage = path
                }.onFailure { throwable ->
                    context.toastOnUi(R.string.error)
                    AppLog.put("选择高亮背景图失败", throwable)
                }
            }
        }
    }

    val titleRes = if (isNew) R.string.new_rule else R.string.edit_rule

    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        title = title ?: stringResource(titleRes),
        startSheetAction = SheetAction(
            icon = if (previewDockExpanded) {
                Icons.Default.KeyboardArrowDown
            } else {
                Icons.Default.KeyboardArrowUp
            },
            contentDescription = stringResource(
                if (previewDockExpanded) R.string.collapse else R.string.expand
            ),
            onClick = { previewDockExpanded = !previewDockExpanded },
        ),
        endSheetAction = SheetAction(
            onClick = {
                val failure = if (showRuleInfo && pattern.isNotBlank()) {
                    runCatching { Regex(pattern) }.exceptionOrNull()
                } else {
                    null
                }
                if (failure != null) {
                    patternError = failure.message
                } else {
                    patternError = null
                    onSave(
                        initial.copy(
                            name = name,
                            pattern = pattern,
                            sampleText = sampleText,
                            targetScope = targetScope,
                            enabled = enabled,
                            textColor = textColor,
                            textColorNight = textColorNight,
                            bgColor = bgColor,
                            bgColorNight = bgColorNight,
                            borderColor = if (hasBorder) borderColor else null,
                            borderColorNight = if (hasBorder) borderColorNight else null,
                            borderWidth = borderWidth,
                            borderRadius = borderRadius,
                            underlineMode = underlineMode,
                            underlineColor = if (underlineMode > 0) underlineColor else null,
                            underlineColorNight = if (underlineMode > 0) underlineColorNight else null,
                            underlineWidth = underlineWidth,
                            underlineOffset = underlineOffset,
                            underlineSvgPath = underlineSvgPath.ifBlank { null },
                            underlineFeather = underlineFeather,
                            underlineBelowText = underlineBelowText,
                            underlineDashLen = underlineDashLen,
                            underlineDashGap = underlineDashGap,
                            underlineWavePeak = underlineWavePeak,
                            underlineWaveLength = underlineWaveLength,
                            bgImage = if (hasBgImage) bgImage.ifBlank { null } else null,
                            bgImageFit = if (hasBgImage && bgImage.isNotBlank()) bgImageFit else 0,
                            bgImageScale = bgImageScale,
                            bgBorderScale = bgBorderScale,
                            configName = if (configNames.isEmpty()) null else configNames.toList().toJsonArray(),
                            fontPath = if (hasFont) fontPath.ifBlank { null } else null,
                            fontWeight = fontWeight,
                            isItalic = isItalic,
                            fontSizeOffset = fontSizeOffset,
                            npLeft = npLeft,
                            npRight = npRight,
                            npTop = npTop,
                            npBottom = npBottom,
                            bgPaddingStart = bgPaddingStart,
                            bgPaddingEnd = bgPaddingEnd,
                            bgPaddingTop = bgPaddingTop,
                            bgPaddingBottom = bgPaddingBottom,
                            letterSpacingBefore = matchSpacingBefore,
                            letterSpacingAfter = matchSpacingAfter,
                            lineSpacingTop = lineSpacingTop,
                            lineSpacingBottom = lineSpacingBottom,
                            useProtagonist = useProtagonist,
                            characterRole = characterRole.ifBlank { null },
                            manualNineSlice = manualNineSlice,
                        ).withoutLegacyMargins()
                    )
                }
            },
            icon = Icons.Default.Done,
            contentDescription = stringResource(R.string.save),
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 设置项滚动区：预览停到底部后，表单只能分到「弹层高度 - 预览高度」，
            // 用 weight 吃满剩余高度；fill = false 保证表单内容不足时弹层不被撑到最大高度。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                // === Section 1: Rule Info ===
                if (showRuleInfo) {
                    SectionTitle(stringResource(R.string.rule_info))

                    AppTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(R.string.rule_name),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(8.dp))

                    AppTextField(
                        value = pattern,
                        onValueChange = {
                            pattern = it
                            patternError = null
                        },
                        label = stringResource(R.string.rule_pattern),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = patternError != null,
                        enabled = !useProtagonist,
                        supportingText = patternError?.let {
                            { AppText(it, color = LegadoTheme.colorScheme.error) }
                        },
                    )

                    Spacer(Modifier.height(8.dp))

                    // 跟随主角：用知识图谱中的人物名代替正则
                    TinySwitchSettingItem(
                        title = stringResource(R.string.use_protagonist),
                        checked = useProtagonist,
                        onCheckedChange = { useProtagonist = it },
                    )
                    AnimatedVisibility(visible = useProtagonist) {
                        TinyDropdownSettingItem(
                            title = stringResource(R.string.character_role_filter),
                            selectedValue = characterRole,
                            displayEntries = arrayOf(
                                stringResource(R.string.character_role_all),
                                stringResource(R.string.character_role_male_lead),
                                stringResource(R.string.character_role_female_lead),
                                stringResource(R.string.character_role_male_supporting),
                                stringResource(R.string.character_role_female_supporting),
                            ),
                            entryValues = arrayOf(
                                "",
                                BookCharacterProfile.ROLE_MALE_LEAD,
                                BookCharacterProfile.ROLE_FEMALE_LEAD,
                                BookCharacterProfile.ROLE_MALE_SUPPORTING,
                                BookCharacterProfile.ROLE_FEMALE_SUPPORTING,
                            ),
                            onValueChange = { characterRole = it },
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    val scopeEntries = arrayOf(
                        stringResource(R.string.target_all),
                        stringResource(R.string.target_title),
                        stringResource(R.string.target_body),
                    )
                    val scopeValues = arrayOf(
                        HighlightRule.TARGET_ALL.toString(),
                        HighlightRule.TARGET_TITLE.toString(),
                        HighlightRule.TARGET_BODY.toString(),
                    )
                    TinyDropdownSettingItem(
                        title = stringResource(R.string.target_scope),
                        selectedValue = targetScope.toString(),
                        displayEntries = scopeEntries,
                        entryValues = scopeValues,
                        onValueChange = {
                            targetScope = it.toIntOrNull() ?: HighlightRule.TARGET_ALL
                        },
                    )

                    TinySwitchSettingItem(
                        title = stringResource(R.string.enable_rule),
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )
                }

                // === Section 2: Style Settings ===
                SectionTitle(stringResource(R.string.style_settings))

                // 自定义字体
                TinySwitchSettingItem(
                    title = "自定义字体",
                    checked = hasFont,
                    onCheckedChange = { hasFont = it },
                )
                AnimatedVisibility(visible = hasFont) {
                    TinyClickableSettingItem(
                        title = stringResource(R.string.select_font),
                        description = fontPath.ifBlank { null }?.let { File(it).name },
                        onClick = { showFontSelect = true },
                    )
                }

                // Text color
                TinyClearColorModeSettingItem(
                    title = stringResource(R.string.text_color),
                    dayColor = textColor,
                    nightColor = textColorNight,
                    onClickColor = { isNight ->
                        if (isNight) showTextColorNightPicker = true
                        else showTextColorPicker = true
                    },
                    onClearColor = { _ ->
                        // 刷新：同时清除日间色和夜间色
                        textColor = null
                        textColorNight = null
                    },
                )

                // Font weight — three options: Regular(400), Bold(700), Light(300)
                val weightEntries = stringArrayResource(R.array.text_font_weight)
                TinyDropdownSettingItem(
                    title = stringResource(R.string.font_weight_text),
                    selectedValue = fontWeight.toString(),
                    displayEntries = weightEntries,
                    entryValues = arrayOf("400", "700", "300"),
                    onValueChange = { fontWeight = it.toIntOrNull() ?: 400 },
                )

                // Italic
                TinySwitchSettingItem(
                    title = stringResource(R.string.read_config_italic),
                    checked = isItalic,
                    onCheckedChange = { isItalic = it },
                )

                // Font size offset
                TinySliderSettingItem(
                    title = stringResource(R.string.font_size_offset),
                    value = fontSizeOffset.toFloat(),
                    valueRange = -10f..10f,
                    steps = 19,
                    description = if (fontSizeOffset == 0) {
                        stringResource(R.string.text_default)
                    } else {
                        stringResource(R.string.font_size_offset_value, fontSizeOffset)
                    },
                    onValueChange = { fontSizeOffset = it.toInt() },
                )

                // Underline — 「无」即原来的关闭，选中具体线型即原来的开启；下拉常驻，细节项按选中态展开
                // 排列按使用频率：基础线型在前，自定义 SVG 挪到最后（少数场景、选项里最长）
                val underlineEntries = arrayOf(
                    stringResource(R.string.underline_none),
                    stringResource(R.string.underline_solid),
                    stringResource(R.string.underline_dashed),
                    stringResource(R.string.bookmark_mark_effect_highlight),
                    stringResource(R.string.underline_wave),
                    stringResource(R.string.underline_title_bar),
                    stringResource(R.string.bookmark_mark_effect_strike),
                    stringResource(R.string.underline_svg),
                )
                // 与 displayEntries 一一对应：值是实际的 underlineMode，不能随排序变
                val underlineValues = arrayOf("0", "1", "2", "7", "3", "4", "6", "5")
                TinyDropdownSettingItem(
                    title = stringResource(R.string.underline_style),
                    selectedValue = underlineMode.toString(),
                    displayEntries = underlineEntries,
                    entryValues = underlineValues,
                    onValueChange = { underlineMode = it.toIntOrNull() ?: 0 },
                )
                AnimatedVisibility(visible = underlineMode > 0) {
                    Column {
                        // 哪些参数对当前线型真的有效果，由共享几何判定，和正文渲染同一口径。
                        // 荧光(7) 是铺下半行的填充色带、删除线(6) 固定在行高 52%，
                        // 宽度/偏移/圆头/羽化对它们都是死参数，露出来只会让人白调。
                        val support = underlineControlSupport(underlineMode)
                        AnimatedVisibility(visible = underlineMode == 5) {
                            AppTextField(
                                value = underlineSvgPath,
                                onValueChange = { underlineSvgPath = it },
                                label = stringResource(R.string.svg_path),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        TinyClearColorModeSettingItem(
                            title = stringResource(R.string.underline_color),
                            dayColor = underlineColor,
                            nightColor = underlineColorNight,
                            onClickColor = { isNight ->
                                if (isNight) showUnderlineColorNightPicker = true
                                else showUnderlineColorPicker = true
                            },
                            onClearColor = { _ ->
                                // 刷新：同时清除日间色和夜间色
                                underlineColor = null
                                underlineColorNight = null
                            },
                        )

                        AnimatedVisibility(visible = support.width) {
                            TinySliderSettingItem(
                                title = stringResource(R.string.underline_width),
                                value = underlineWidth,
                                // 上限与 HighlightRuleRepository.sanitizeRule 的
                                // coerceIn(0.1f, 10f) 一致：滑块放到 20 会让用户拖到
                                // 10dp 以上，保存时被静默压回 10dp 且无任何提示
                                valueRange = 0.1f..10f,
                                description = String.format("%.1f dp", underlineWidth),
                                onValueChange = { underlineWidth = (it * 10).toInt() / 10f },
                                onReset = { underlineWidth = 1f },
                            )
                        }

                        AnimatedVisibility(visible = support.offset) {
                            TinySliderSettingItem(
                                title = stringResource(R.string.underline_offset),
                                value = underlineOffset,
                                // 同上，与 sanitizeRule 的 coerceIn(-10f, 20f) 对齐
                                valueRange = -10f..20f,
                                description = String.format("%+.1f dp", underlineOffset),
                                onValueChange = { underlineOffset = (it * 10).toInt() / 10f },
                                onReset = { underlineOffset = 2f },
                            )
                        }

                        AnimatedVisibility(visible = support.layer) {
                            TinySwitchSettingItem(
                                title = stringResource(R.string.underline_below_text),
                                checked = underlineBelowText,
                                onCheckedChange = { underlineBelowText = it },
                            )
                        }

                        AnimatedVisibility(visible = support.feather) {
                            TinySliderSettingItem(
                                title = stringResource(R.string.underline_feather),
                                value = underlineFeather,
       // 上限与 HighlightRuleRepository.sanitizeRule 的 coerceIn(0f, 10f) 一致：
                                // 滑块放到 20 会让用户拖到 10dp 以上，保存时被静默压回且无提示。
                                // 5dp 太小——线宽往往只有 1~2dp，5dp 羽化糊出来也就 11dp 高，
                                // 相对正文仍是「一条粗带」而不是「化开的边」。
                                valueRange = 0f..10f,
                                description = String.format("%.1f dp", underlineFeather),
                                onValueChange = { underlineFeather = (it * 10).toInt() / 10f },
                            )
                        }

                        AnimatedVisibility(visible = support.dashPattern) {
                            Column {
                                TinySliderSettingItem(
                                    title = stringResource(R.string.underline_dash_len),
                                    value = underlineDashLen,
                                    valueRange = 0f..20f,
                                    description = String.format("%.1f dp", underlineDashLen),
                                    onValueChange = { underlineDashLen = (it * 10).toInt() / 10f },
                                    onReset = { underlineDashLen = 8f },
                                )
                                TinySliderSettingItem(
                                    title = stringResource(R.string.underline_dash_gap),
                                    value = underlineDashGap,
                                    valueRange = 0f..20f,
                                    description = String.format("%.1f dp", underlineDashGap),
                                    onValueChange = { underlineDashGap = (it * 10).toInt() / 10f },
                                    onReset = { underlineDashGap = 5f },
                                )
                            }
                        }

                        // 波浪形状：峰高是实际画出来的高度（渲染时控制点取 2 倍），
                        // 波长是一个完整「上-下」周期。默认值与迁移前一致。
                        AnimatedVisibility(visible = support.waveShape) {
                            Column {
                                TinySliderSettingItem(
                                    title = stringResource(R.string.underline_wave_peak),
                                    value = underlineWavePeak,
                                    valueRange = 0.5f..12f,
                                    description = String.format("%.1f dp", underlineWavePeak),
                                    onValueChange = { underlineWavePeak = (it * 10).toInt() / 10f },
                                    onReset = { underlineWavePeak = HighlightRule.DEFAULT_WAVE_PEAK_DP },
                                )
                                TinySliderSettingItem(
                                    title = stringResource(R.string.underline_wave_length),
                                    value = underlineWaveLength,
                                    valueRange = 4f..60f,
                                    description = String.format("%.1f dp", underlineWaveLength),
                                    onValueChange = { underlineWaveLength = (it * 2).toInt() / 2f },
                                    onReset = { underlineWaveLength = HighlightRule.DEFAULT_WAVE_LENGTH_DP },
                                )
                            }
                        }
                    }
                }

                // Background color
                TinyClearColorModeSettingItem(
                    title = stringResource(R.string.bg_color),
                    dayColor = bgColor,
                    nightColor = bgColorNight,
                    onClickColor = { isNight ->
                        if (isNight) showBgColorNightPicker = true
                        else showBgColorPicker = true
                    },
                    onClearColor = { _ ->
                        // 刷新：同时清除日间色和夜间色
                        bgColor = null
                        bgColorNight = null
                    },
                )

                // Background image
                TinySwitchSettingItem(
                    title = stringResource(R.string.highlight_bg_image),
                    checked = hasBgImage,
                    onCheckedChange = { hasBgImage = it },
                )
                AnimatedVisibility(visible = hasBgImage) {
                    TinyClickableSettingItem(
                        title = stringResource(R.string.highlight_bg_image),
                        description = bgImage.ifBlank { null }?.let { File(it).name },
                        onClick = {
                            imagePicker.launch()
                        },
                    )
                }
                AnimatedVisibility(visible = hasBgImage && bgImage.isNotBlank()) {
                    Column {
                        val fitEntries = arrayOf(
                            stringResource(R.string.bg_fit_tile),
                            stringResource(R.string.bg_fit_stretch),
                            stringResource(R.string.bg_fit_crop),
                            stringResource(R.string.bg_fit_nine_patch),
                        )
                        val fitValues = arrayOf("0", "1", "2", "3")
                        TinyDropdownSettingItem(
                            title = stringResource(R.string.bg_image_fit),
                            selectedValue = bgImageFit.toString(),
                            displayEntries = fitEntries,
                            entryValues = fitValues,
                            onValueChange = {
                                val newFit = it.toIntOrNull() ?: 0
                                bgImageFit = newFit
                                if (newFit == 3) {
                                    showNinePatchEditor = true
                                }
                            },
                        )

                        AnimatedVisibility(visible = bgImageFit == 3) {
                            Column {
                                // 边框大小：只缩放四角与上下左右四条边条的厚度，中间文字带不受影响。
                                // <1 四角等比变细、边条只缩厚度；1.0 跟随整张图的等比倍率（原样）。
                                TinySliderSettingItem(
                                    title = stringResource(R.string.highlight_bg_border_scale),
                                    value = bgBorderScale,
                                    // 与 HighlightRuleRepository.sanitizeRule 的 coerceIn(0.1f, 3f) 一致
                                    valueRange = 0.1f..3f,
                                    steps = 28,
                                    stepSize = 0.1f,
                                    showDecimal = true,
                                    valueFormat = { String.format("%.1f", it) },
                                    description = String.format("%.1fx", bgBorderScale),
                                    onValueChange = { bgBorderScale = (it * 10).roundToInt() / 10f },
                                )
                                TinyClickableSettingItem(
                                    title = "内边距",
                                    description = String.format("左%.0f 右%.0f 上%.0f 下%.0f", bgPaddingStart, bgPaddingEnd, bgPaddingTop, bgPaddingBottom),
                                    onClick = { showInsetEditor = !showInsetEditor },
                                )
                                AnimatedVisibility(visible = showInsetEditor) {
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        // 一行四个按钮，点击切换哪个方向的滑块
                                        var activeInset by remember { mutableIntStateOf(-1) }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            listOf("左" to 0, "右" to 1, "上" to 2, "下" to 3).forEach { (label, idx) ->
                                                val selected = activeInset == idx
                                                val values = listOf(bgPaddingStart, bgPaddingEnd, bgPaddingTop, bgPaddingBottom)
                                                NormalCard(
                                                    onClick = { activeInset = if (selected) -1 else idx },
                                                    containerColor = if (selected) LegadoTheme.colorScheme.secondaryContainer
                                                        else LegadoTheme.colorScheme.surfaceContainerLow,
                                                    cornerRadius = 8.dp,
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    AppText(
                                                        "$label ${values[idx].toInt()}",
                                                        style = LegadoTheme.typography.labelSmall,
                                                        color = if (selected) LegadoTheme.colorScheme.onSecondaryContainer
                                                            else LegadoTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth(),
                                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                    )
                                                }
                                            }
                                        }
                                        // 选中方向的滑块
                                        AnimatedVisibility(visible = activeInset >= 0) {
                                            val range = -32f..64f
                                            val currentVal = when (activeInset) {
                                                0 -> bgPaddingStart; 1 -> bgPaddingEnd
                                                2 -> bgPaddingTop; else -> bgPaddingBottom
                                            }
                                            val updateInset: (Float) -> Unit = { v ->
                                                val rounded = v.toInt().toFloat()
                                                when (activeInset) {
                                                    0 -> bgPaddingStart = rounded
                                                    1 -> bgPaddingEnd = rounded
                                                    2 -> bgPaddingTop = rounded
                                                    else -> bgPaddingBottom = rounded
                                                }
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Slider(
                                                    value = currentVal,
                                                    onValueChange = updateInset,
                                                    valueRange = range,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                // 步进按钮：1dp 精调，滑块粗调
                                                ValueStepper(
                                                    value = currentVal,
                                                    displayValue = currentVal,
                                                    valueRange = range,
                                                    onValueChange = updateInset,
                                                    stepSize = 1f,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                TinyClickableSettingItem(
                    title = stringResource(R.string.highlight_match_spacing),
                    description = stringResource(
                        R.string.highlight_match_spacing_summary,
                        stringResource(R.string.left), matchSpacingBefore,
                        stringResource(R.string.right), matchSpacingAfter,
                        stringResource(R.string.top), lineSpacingTop,
                        stringResource(R.string.bottom), lineSpacingBottom,
                    ),
                    onClick = { showMatchSpacingEditor = !showMatchSpacingEditor },
                )
                AnimatedVisibility(visible = showMatchSpacingEditor) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        var activeDirection by remember { mutableIntStateOf(-1) }
                        val values = listOf(
                            matchSpacingBefore, matchSpacingAfter, lineSpacingTop, lineSpacingBottom,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val directions = listOf(
                                stringResource(R.string.left) to 0,
                                stringResource(R.string.right) to 1,
                                stringResource(R.string.top) to 2,
                                stringResource(R.string.bottom) to 3,
                            )
                            directions.forEach { (label, index) ->
                                val selected = activeDirection == index
                                NormalCard(
                                    onClick = { activeDirection = if (selected) -1 else index },
                                    containerColor = if (selected) LegadoTheme.colorScheme.secondaryContainer
                                        else LegadoTheme.colorScheme.surfaceContainerLow,
                                    cornerRadius = 8.dp,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    AppText(
                                        "$label ${values[index].toInt()}",
                                        style = LegadoTheme.typography.labelSmall,
                                        color = if (selected) LegadoTheme.colorScheme.onSecondaryContainer
                                            else LegadoTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            .fillMaxWidth(),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(visible = activeDirection >= 0) {
                            val currentValue = values[activeDirection]
                            val updateValue: (Float) -> Unit = { value ->
                                val rounded = value.toInt().toFloat()
                                when (activeDirection) {
                                    0 -> matchSpacingBefore = rounded
                                    1 -> matchSpacingAfter = rounded
                                    2 -> lineSpacingTop = rounded
                                    else -> lineSpacingBottom = rounded
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Slider(
                                    value = currentValue,
                                    onValueChange = updateValue,
                                    valueRange = 0f..40f,
                                    modifier = Modifier.weight(1f),
                                )
                                ValueStepper(
                                    value = currentValue,
                                    displayValue = currentValue,
                                    valueRange = 0f..40f,
                                    onValueChange = updateValue,
                                    stepSize = 1f,
                                )
                            }
                        }
                    }
                }

                // Border
                TinySwitchSettingItem(
                    title = stringResource(R.string.highlight_border),
                    checked = hasBorder,
                    onCheckedChange = {
                        hasBorder = it
                        if (it && borderColor == null && borderColorNight == null) {
                            borderColor = 0xFF63C37D.toInt()
                        }
                    },
                )
                AnimatedVisibility(visible = hasBorder) {
                    Column {
                        TinyClearColorModeSettingItem(
                            title = stringResource(R.string.select_color),
                            dayColor = borderColor,
                            nightColor = borderColorNight,
                            onClickColor = { isNight ->
                                if (isNight) showBorderColorNightPicker = true
                                else showBorderColorPicker = true
                            },
                            onClearColor = {
                                borderColor = null
                                borderColorNight = null
                                hasBorder = false
                            },
                        )
                        TinySliderSettingItem(
                            title = stringResource(R.string.highlight_border_width),
                            value = borderWidth,
                            valueRange = 0.5f..10f,
                            description = String.format("%.1f dp", borderWidth),
                            onValueChange = { borderWidth = (it * 10).toInt() / 10f },
                        )
                        TinySliderSettingItem(
                            title = stringResource(R.string.highlight_border_radius),
                            value = borderRadius,
                            valueRange = 0f..24f,
                            description = String.format("%.1f dp", borderRadius),
                            onValueChange = { borderRadius = it },
                        )
                    }
                }

                // === Section 3: Config Binding ===
                if (allConfigNames.isNotEmpty()) {
                    SectionTitle("应用排版")
                    LazyRow(
                        modifier = Modifier.padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Global toggle
                        item {
                            val selected = configNames.isEmpty()
                            val bg = if (selected) LegadoTheme.colorScheme.secondaryContainer
                            else LegadoTheme.colorScheme.surfaceContainerLow
                            val fg = if (selected) LegadoTheme.colorScheme.onSecondaryContainer
                            else LegadoTheme.colorScheme.onSurfaceVariant
                            NormalCard(
                                onClick = { configNames = emptySet() },
                                containerColor = bg,
                                cornerRadius = 8.dp,
                            ) {
                                AppText(
                                    "全局",
                                    style = LegadoTheme.typography.labelMedium,
                                    color = fg,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                        itemsIndexed(allConfigNames) { _, cn ->
                            val selected = cn in configNames
                            val bg = if (selected) LegadoTheme.colorScheme.secondaryContainer
                            else LegadoTheme.colorScheme.surfaceContainerLow
                            val fg = if (selected) LegadoTheme.colorScheme.onSecondaryContainer
                            else LegadoTheme.colorScheme.onSurfaceVariant
                            NormalCard(
                                onClick = {
                                    configNames = if (selected) configNames - cn
                                    else configNames + cn
                                },
                                containerColor = bg,
                                cornerRadius = 8.dp,
                            ) {
                                AppText(
                                    cn,
                                    style = LegadoTheme.typography.labelMedium,
                                    color = fg,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

            }

            // === 停靠预览区（原 Section 5）===
            // 预览常驻弹层底部：调上面的正则、颜色、下划线、九宫格时不用滚到末尾也能看到效果。
            // 折叠开关在标题栏左侧（与「保存」对称），这里只在展开时占高度。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 16.dp),
            ) {
                // 折叠时留一条分隔线，让「底部有个可展开的面板」这件事仍然看得出来
                HorizontalDivider(color = LegadoTheme.colorScheme.outlineVariant)
                if (previewDockExpanded) {
                    Spacer(Modifier.height(8.dp))
                    // 停靠区高度有限：示例文本按 4 行封顶，再长就在框里滚动，不能把上方的表单挤没。
                    // 不给 label——标题栏已有「预览效果」说明这里是什么，浮动标签白占一行高度；
                    // 改用 placeholder，只在空内容时出现，输入后不占位。
                    // 字号跟卡片里的预览一致（同为 previewBaseFontSize = 正文字号）：
                    // 输入框与它下面那张卡片本来就是同一段文字的两种呈现，字号不一致
                    // 看起来像两个不相干的东西。字距也对齐，否则汉字间距会差一截。
                    val sampleTextStyle = remember(previewBaseFontSize, ReadBookConfig.letterSpacing) {
                        TextStyle(
                            fontSize = previewBaseFontSize.sp,
                            letterSpacing = ReadBookConfig.letterSpacing.em,
                        )
                    }
                    CompositionLocalProvider(LocalTextStyle provides sampleTextStyle) {
                        AppTextField(
                            value = sampleText,
                            onValueChange = { sampleText = it },
                            placeholder = {
                                AppText(
                                    text = stringResource(R.string.sample_text),
                                    style = sampleTextStyle,
                                )
                            },
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    // 预览页面底色跟随「应用排版」绑定的排版；「全局」没绑定具体排版，用当前正在用的那份
                    val previewConfig = remember(configNames) {
                        configNames.firstNotNullOfOrNull { ReadBookConfig.configByName(it) }
                            ?: ReadBookConfig.durConfig
                    }
                    val previewDayBgImage = pageBgImagePathOf(previewConfig.bgType, previewConfig.bgStr)
                    val previewDayBgColor = if (previewDayBgImage == null) {
                        previewConfig.bgStr.toPreviewColor(0xFFEEEEEE.toInt())
                    } else {
                        0xFFEEEEEE.toInt()
                    }
                    // 夜间预览：夜间色优先，否则从日间色派生
                    val nightTextColor = textColorNight ?: textColor?.let { ColorUtils.flipLightness(it) }
                    val nightBgColor = bgColorNight ?: bgColor?.let { ColorUtils.flipLightness(it) }
                    val nightUnderlineColor = if (underlineMode > 0) {
                        underlineColorNight ?: underlineColor?.let { ColorUtils.flipLightness(it) }
                    } else null
                    val previewNightBgImage = pageBgImagePathOf(
                        previewConfig.bgTypeNight, previewConfig.bgStrNight
                    )
                    val previewNightBgColor = if (previewNightBgImage == null) {
                        previewConfig.bgStrNight.toPreviewColor(0xFF000000.toInt())
                    } else {
                        0xFF000000.toInt()
                    }

                    // 日、夜两块共用同一批样式参数，只有排版底色与色板不同，抽成本地 composable
                    // 免得把这三十来个参数抄两遍。卡片内不画标题（label 传 null），
                    // 靠底色深浅区分日夜，省下的高度留给表单。
                    @Composable
                    fun DayPreview() {
                        HighlightRulePreview(
                            // 不画「日间」标题：日夜上下相邻，靠底色深浅就能分辨
                            label = null,
                            sampleText = sampleText,
                            pattern = pattern,
                            textColor = textColor,
                            bgColor = bgColor,
                            borderColor = if (hasBorder) {
                                borderColor ?: borderColorNight?.let { ColorUtils.flipLightness(it) }
                            } else null,
                            borderWidth = borderWidth,
                            borderRadius = borderRadius,
                            bgImage = if (hasBgImage) bgImage else "",
                            bgImageFit = bgImageFit,
                            bgImageScale = bgImageScale,
                            bgBorderScale = bgBorderScale,
                            underlineMode = underlineMode,
                            underlineColor = if (underlineMode > 0) underlineColor else null,
                            underlineWidth = underlineWidth,
                            underlineOffset = underlineOffset,
                            underlineSvgPath = underlineSvgPath,
                            pageBgColor = previewDayBgColor,
                            pageTextColor = previewConfig.getTextColor().toPreviewColor(0xFF3E3D3B.toInt()),
                            pageBgImagePath = previewDayBgImage,
                            npLeft = effectiveNineSlice.left,
                            npRight = effectiveNineSlice.right,
                            npTop = effectiveNineSlice.top,
                            npBottom = effectiveNineSlice.bottom,
                            bgPadStart = bgPaddingStart,
                            bgPadEnd = bgPaddingEnd,
                            bgPadTop = bgPaddingTop,
                            bgPadBottom = bgPaddingBottom,
                            matchSpacingBefore = matchSpacingBefore,
                            matchSpacingAfter = matchSpacingAfter,
                            lineSpacingTop = lineSpacingTop,
                            lineSpacingBottom = lineSpacingBottom,
                            fontSizeOffset = fontSizeOffset,
                            fontWeight = fontWeight,
                            isItalic = isItalic,
                            underlineBelowText = underlineBelowText,
                            underlineFeather = underlineFeather,
                            underlineDashLen = underlineDashLen,
                            underlineDashGap = underlineDashGap,
                            underlineWavePeak = underlineWavePeak,
                            underlineWaveLength = underlineWaveLength,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    @Composable
                    fun NightPreview() {
                        HighlightRulePreview(
                            // 同上，不画「夜间」标题
                            label = null,
                            sampleText = sampleText,
                            pattern = pattern,
                            textColor = nightTextColor,
                            bgColor = nightBgColor,
                            borderColor = if (hasBorder) {
                                borderColorNight ?: borderColor?.let { ColorUtils.flipLightness(it) }
                            } else null,
                            borderWidth = borderWidth,
                            borderRadius = borderRadius,
                            bgImage = "",
                            bgImageFit = bgImageFit,
                            bgImageScale = bgImageScale,
                            bgBorderScale = bgBorderScale,
                            underlineMode = underlineMode,
                            underlineColor = nightUnderlineColor,
                            underlineWidth = underlineWidth,
                            underlineOffset = underlineOffset,
                            underlineSvgPath = underlineSvgPath,
                            pageBgColor = previewNightBgColor,
                            pageTextColor = previewConfig.getTextColorNight()
                                .toPreviewColor(0xFFADADAD.toInt()),
                            pageBgImagePath = previewNightBgImage,
                            npLeft = npLeft,
                            npRight = npRight,
                            npTop = npTop,
                            npBottom = npBottom,
                            bgPadStart = bgPaddingStart,
                            bgPadEnd = bgPaddingEnd,
                            bgPadTop = bgPaddingTop,
                            bgPadBottom = bgPaddingBottom,
                            matchSpacingBefore = matchSpacingBefore,
                            matchSpacingAfter = matchSpacingAfter,
                            lineSpacingTop = lineSpacingTop,
                            lineSpacingBottom = lineSpacingBottom,
                            fontSizeOffset = fontSizeOffset,
                            fontWeight = fontWeight,
                            isItalic = isItalic,
                            underlineBelowText = underlineBelowText,
                            underlineFeather = underlineFeather,
                            underlineDashLen = underlineDashLen,
                            underlineDashGap = underlineDashGap,
                            underlineWavePeak = underlineWavePeak,
                            underlineWaveLength = underlineWaveLength,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // 日夜上下堆叠、各占满宽：并排会把卡片压到半宽，
                    // 下划线、九宫格这类以行高为锚的效果在半宽里看不出真实表现。
                    // 配了高亮背景图时正文只用那张图，夜间色不参与渲染，这时只显示日间。
                    DayPreview()
                    if (!hasBgImage || bgImage.isBlank()) {
                        Spacer(Modifier.height(8.dp))
                        NightPreview()
                    }
                }
            }
        }
    }

    // Color pickers
    ColorPickerSheet(
        show = showTextColorPicker,
        initialColor = textColor ?: 0,
        onDismissRequest = { showTextColorPicker = false },
        onColorSelected = { color ->
            textColor = color
            // 自动派生夜间色（如果夜间色未被用户手动设置过）
            if (textColorNight == null) {
                textColorNight = ColorUtils.flipLightness(color)
            }
            showTextColorPicker = false
        },
    )
    ColorPickerSheet(
        show = showBgColorPicker,
        initialColor = bgColor ?: 0,
        onDismissRequest = { showBgColorPicker = false },
        onColorSelected = { color ->
            bgColor = color
            // 自动派生夜间色（如果夜间色未被用户手动设置过）
            if (bgColorNight == null) {
                bgColorNight = ColorUtils.flipLightness(color)
            }
            showBgColorPicker = false
        },
    )
    ColorPickerSheet(
        show = showUnderlineColorPicker,
        initialColor = underlineColor ?: 0,
        onDismissRequest = { showUnderlineColorPicker = false },
        onColorSelected = { color ->
            underlineColor = color
            // 自动派生夜间色（如果夜间色未被用户手动设置过）
            if (underlineColorNight == null) {
                underlineColorNight = ColorUtils.flipLightness(color)
            }
            showUnderlineColorPicker = false
        },
    )
    // Night color pickers
    ColorPickerSheet(
        show = showTextColorNightPicker,
        initialColor = textColorNight ?: textColor?.let { ColorUtils.flipLightness(it) } ?: 0,
        onDismissRequest = { showTextColorNightPicker = false },
        onColorSelected = { color ->
            textColorNight = color
            // 自动派生日间色（如果日间色未被用户手动设置过）
            if (textColor == null) {
                textColor = ColorUtils.flipLightness(color)
            }
            showTextColorNightPicker = false
        },
    )
    ColorPickerSheet(
        show = showBgColorNightPicker,
        initialColor = bgColorNight ?: bgColor?.let { ColorUtils.flipLightness(it) } ?: 0,
        onDismissRequest = { showBgColorNightPicker = false },
        onColorSelected = { color ->
            bgColorNight = color
            // 自动派生日间色（如果日间色未被用户手动设置过）
            if (bgColor == null) {
                bgColor = ColorUtils.flipLightness(color)
            }
            showBgColorNightPicker = false
        },
    )
    ColorPickerSheet(
        show = showUnderlineColorNightPicker,
        initialColor = underlineColorNight ?: underlineColor?.let { ColorUtils.flipLightness(it) } ?: 0,
        onDismissRequest = { showUnderlineColorNightPicker = false },
        onColorSelected = { color ->
            underlineColorNight = color
            // 自动派生日间色（如果日间色未被用户手动设置过）
            if (underlineColor == null) {
                underlineColor = ColorUtils.flipLightness(color)
            }
            showUnderlineColorNightPicker = false
        },
    )
    ColorPickerSheet(
        show = showBorderColorPicker,
        initialColor = borderColor ?: borderColorNight?.let { ColorUtils.flipLightness(it) } ?: 0,
        onDismissRequest = { showBorderColorPicker = false },
        onColorSelected = { color ->
            borderColor = color
            if (borderColorNight == null) {
                borderColorNight = ColorUtils.flipLightness(color)
            }
            showBorderColorPicker = false
        },
    )
    ColorPickerSheet(
        show = showBorderColorNightPicker,
        initialColor = borderColorNight ?: borderColor?.let { ColorUtils.flipLightness(it) } ?: 0,
        onDismissRequest = { showBorderColorNightPicker = false },
        onColorSelected = { color ->
            borderColorNight = color
            if (borderColor == null) {
                borderColor = ColorUtils.flipLightness(color)
            }
            showBorderColorNightPicker = false
        },
    )

    // Nine-patch editor
    NinePatchEditorDialog(
        show = showNinePatchEditor,
        imagePath = bgImage,
        // np* 存的是「角块占比」，编辑器内部用「绝对线位置(0~1)」，此处做转换
        initialLeft = effectiveNineSlice.left,
        initialRight = 1f - effectiveNineSlice.right,
        initialTop = effectiveNineSlice.top,
        initialBottom = 1f - effectiveNineSlice.bottom,
        onDismissRequest = { showNinePatchEditor = false },
        onSave = { left, right, top, bottom ->
            npLeft = left
            npRight = 1f - right
            npTop = top
            npBottom = 1f - bottom
            // 只有真的在编辑器里保存过切分线才转手动；选九宫格后直接关编辑器＝保持自动切
            manualNineSlice = true
            showNinePatchEditor = false
        },
    )

    // Font selector
    val readSettingsRepository: ReadSettingsRepository = org.koin.compose.koinInject()
    val fontSelectScope = rememberCoroutineScope()
    val fontSelectPreferences by readSettingsRepository.preferences.collectAsStateWithLifecycle(
        initialValue = null
    )
    val fontFolderState = remember(fontSelectPreferences) {
        val pref = fontSelectPreferences
        if (pref == null) {
            FontFolderState.Loading
        } else {
            FontFolderState.Loaded(pref.fontFolder.takeIf { it.isNotEmpty() }?.toUri())
        }
    }
    val systemTypefaces = stringArrayResource(R.array.system_typefaces)
    val fontFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(
                it, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            fontSelectScope.launch {
                readSettingsRepository.setFontFolder(it.toString())
            }
        }
    }
    FontSelectSheet(
        show = showFontSelect,
        title = stringResource(R.string.select_font),
        folderState = fontFolderState,
        selectedFontPath = fontPath,
        onDismissRequest = { showFontSelect = false },
        onSelectFont = { fontPath = it.uri.toString(); showFontSelect = false },
        onSelectSystemTypeface = { fontPath = ""; showFontSelect = false },
        onOpenFolderPicker = { fontFolderLauncher.launch(null) },
        systemTypefaces = systemTypefaces,
    )
}

private val previewBaseFontSize: Int get() = ReadBookConfig.textSize

/** 命中段的一行文字矩形。 */
private data class PreviewLineSegment(
    val l: Float,
    val r: Float,
    val t: Float,
    val b: Float,
)

/** 预览卡：正文卡与悬浮卡共用同一份内容，浮起来的那张多一行标题和阴影。 */
/** 角色气泡弹层复用同一张预览卡：它跑的就是正文那条管线，不留第二套口径。 */
@Composable
internal fun HighlightPreviewCard(
    rule: HighlightRule,
    config: ReadSheetConfigUiState,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
) {
    NormalCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        containerColor = if (floating) {
            LegadoTheme.colorScheme.surfaceContainerHigh
        } else {
            LegadoTheme.colorScheme.surfaceContainerLow
        },
        elevation = if (floating) 6.dp else 0.dp,
    ) {
        if (floating) {
            AppText(
                stringResource(R.string.preview_effect),
                style = LegadoTheme.typography.labelMedium,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, top = 8.dp),
            )
        }
        HighlightRulePreview(
            rule = rule,
            config = config,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (floating) 144.dp else 168.dp)
                .clipToBounds()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * 预览文本与命中留白的分段结果。
 *
 * 左右留白沿用正文的同行可见邻字条件，只在命中段对应侧还有可见文字时插入等宽占位
 * （见 [buildMarginSegmentation]）。[text] 是插入占位后的显示文本，[ranges] 是命中文字在
 * [text] 中的新区间（画气泡与下划线都用它），[placeholders] 交给 TextMeasurer 渲染成对应
 * 宽度的空白，占位本身没有字形、也不落在气泡里。
 */
private data class MarginSegmentation(
    val text: String,
    val ranges: List<IntRange>,
    val placeholders: List<AnnotatedString.Range<Placeholder>>,
)

/** 按命中区间给 [text] 套上预览样式（颜色/背景/粗斜/字号偏移），供两次测量共用。 */
private fun buildPreviewAnnotated(
    text: String,
    ranges: List<IntRange>,
    resolvedTextColor: Color,
    bgColor: Int?,
    bgBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    fontWeight: Int,
    isItalic: Boolean,
    fontSizeOffset: Int,
): AnnotatedString = buildAnnotatedString {
    append(text)
    ranges.forEach { range ->
        addStyle(
            SpanStyle(
                color = resolvedTextColor,
                background = if (bgColor != null && bgBitmap == null) Color(bgColor) else Color.Unspecified,
                fontWeight = when {
                    fontWeight >= 700 -> androidx.compose.ui.text.font.FontWeight.Bold
                    fontWeight <= 300 -> androidx.compose.ui.text.font.FontWeight.Light
                    else -> null
                },
                fontStyle = if (isItalic) androidx.compose.ui.text.font.FontStyle.Italic else null,
                // 字号偏移只作用于命中文字，不影响整行
                fontSize = if (fontSizeOffset != 0) {
                    (previewBaseFontSize + fontSizeOffset).sp
                } else {
                    androidx.compose.ui.unit.TextUnit.Unspecified
                },
            ),
            range.first,
            (range.last + 1).coerceAtMost(text.length),
        )
    }
}

/**
 * 规则预览：整块走正文那一条管线，示例句按**正文那一栏的宽度、字号与页边距**排版，再把整页等比缩进卡片。
 *
 * 规则→样式用 [LegacyReaderStyleRangeMapper]（命中字距、命中行行距、背景图切线都在那里换算），
 * 测量用 [ReaderChapterBlockMeasurer]，分页用 [ReaderPaginator]，绘制用正文同一份
 * [drawTextBackground] 与 [ReaderPageDecorationDrawCache]。正文怎么断行、气泡多大、字落在哪，
 * 预览就是那个结果——包括「命中字距只在段外留白，不许把图拉长」这一条。
 *
 * 缩放只放在最后一步：整页视口（含左右页边距）等比映射到卡片宽，预览里文字两侧留的边就是
 * 正文那一圈页边距按比例缩小的结果——调页边距参数时预览跟着变，边距不再是「贴边的一栏」。
 * 顶部只裁掉内容以上的空白，留一小圈余量，描边与圆角色带的四角不贴边；底边的裁切线吸附到
 * 放得下的最后一整行的行盒底，落在行与行之间，不会把一行字拦腰截成上下两半。
 */
@Composable
private fun HighlightRulePreview(
    rule: HighlightRule,
    config: ReadSheetConfigUiState,
    modifier: Modifier = Modifier,
) {
    // 正文分页读的就是窗口宽：视口取同一份，断行才会与正文一致。
    val bodyViewportWidthPx = LocalWindowInfo.current.containerSize.width
    val baseTextSizePx = config.textSize.toFloat().spToPx()
    val layout = rememberReaderPreviewLayout(
        rule = rule,
        config = config,
        sample = rule.normalizedSampleText(),
        viewportWidthPx = bodyViewportWidthPx,
        // 视口给高：示例句必须全落在第一页，不然一拉「命中行行距」就把最后一行挤到丢掉的第二页，
        // 预览里就看不到规则生效。超出的部分由裁切线吸行底处理。
        viewportHeightPx = (baseTextSizePx * 60f).toInt(),
    )
    val decorations = remember(layout) { layout?.let { ReaderPageDecorationDrawCache.create(it.page) } }
    val backgroundPaint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val stylePaints = remember { mutableMapOf<ReaderTextStyle, Paint>() }
    Canvas(modifier) {
        val page = layout?.page
        if (page != null && decorations != null && bodyViewportWidthPx > 0 && size.width > 0f) {
            val runs = page.textBackgroundRuns()
            // 顶部裁切基准：内容外接框（含阴影/斜体/气泡外扩），从这里往下展示。
            val clip = page.contentClipRect(runs)
            val previewScale = size.width / bodyViewportWidthPx
            // 顶部余量（页面坐标系）：描边、圆角色带越出行盒的部分不贴边。
            val topBleedPagePx = PreviewTopBleedDp.toPx() / previewScale
            // 底边吸行：比可见底边再高一个小余量之内结束的行不算「放得下」，
            // 免得行盒底正好压在画布边上时描边还是被削掉半根。
            val lineSnapPadPagePx = PreviewLineSnapDp.toPx() / previewScale
            val visibleBottomPagePx = clip.top - topBleedPagePx + size.height / previewScale
            val lastFullBottom = page.elements
                .filterIsInstance<ReaderElement.Text>()
                .map { it.bounds.bottom }
                .filter { it <= visibleBottomPagePx - lineSnapPadPagePx }
                .maxOrNull()
            val clipBottomPx = if (lastFullBottom != null) {
                (lastFullBottom - clip.top + topBleedPagePx + lineSnapPadPagePx) * previewScale
            } else {
                // 一整行都放不下（画布过矮）：退回画满画布高，切在哪儿都比空白强。
                size.height
            }
            clipRect(0f, 0f, size.width, clipBottomPx) {
                // pivot 必须钉在原点：scale 默认拿画布中心当原点，坐标映射会整体偏移
                // 画布尺寸的 (1-scale)/2，裁切线跟着错位约一个行高，最后一行整行被裁、
                // 上一行被拦腰切开。钉在原点后页面坐标才严格按上面的推导落位。
                scale(previewScale, pivot = Offset.Zero) {
                    // 只平移掉内容以上的部分：左右页边距原样留在卡片里，就是正文的边距。
                    translate(0f, topBleedPagePx - clip.top) {
                        drawReaderPreviewPage(layout, runs, decorations, backgroundPaint, stylePaints)
                    }
                }
            }
        }
    }
}

/** 预览内容顶部与卡片边缘之间留的余量：给描边、圆角色带这些越出行盒的装饰让位。 */
private val PreviewTopBleedDp = 4.dp

/** 底边吸行的安全余量：行盒底离裁切边不足这个数就整行下移到下一屏。 */
private val PreviewLineSnapDp = 2.dp

/** 排版好的一页 + 背景图位图：几何全部已经在 [ReaderPage] 里按正文口径算完。 */
private data class ReaderPreviewLayout(val page: ReaderPage, val background: Bitmap?)

/**
 * 算一页要读一次图片尺寸与字体度量，放后台线程；示例句最长三行，代价可以忽略。
 * 重算期间沿用上一次的页，滑杆拖动时不会闪白。
 */
@Composable
private fun rememberReaderPreviewLayout(
    rule: HighlightRule,
    config: ReadSheetConfigUiState,
    sample: String,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
): ReaderPreviewLayout? {
    var layout by remember { mutableStateOf<ReaderPreviewLayout?>(null) }
    LaunchedEffect(rule, config, sample, viewportWidthPx, viewportHeightPx) {
        if (viewportWidthPx <= 1 || viewportHeightPx <= 1) return@LaunchedEffect
        layout = withContext(Dispatchers.Default) {
            buildReaderPreviewLayout(
                rule = rule,
                config = config,
                sample = sample,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
            )
        }
    }
    return layout
}

private suspend fun buildReaderPreviewLayout(
    rule: HighlightRule,
    config: ReadSheetConfigUiState,
    sample: String,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
): ReaderPreviewLayout? {
    // 基础样式与页边距照抄正文那一份装配（见 LegacyReaderPaginationStyleFactory.create）：
    // 字号、字重、斜体、字色、字距、行距、段首缩进、四边页距，一项都不另算。
    val baseStyle = ReaderTextStyle(
        colorArgb = config.textColor,
        fontSizePx = config.textSize.toFloat().spToPx(),
        fontWeight = LegacyReaderPaginationStyleFactory.resolveWeight(config.textBold),
        italic = config.textItalic,
    )
    val lineSpacingMultiplier = config.lineSpacing / 10f
    val baseShaper = AndroidReaderTextShaper(ReaderAndroidPaintFactory.createTextPaint(baseStyle))
    val lineMetrics = baseShaper.fontLineMetrics
    val source = ReaderChapterSource(
        chapterIndex = 0,
        title = "",
        blocks = listOf(ReaderChapterSourceBlock.Text(value = sample, chapterPosition = 0)),
        characterCount = sample.length,
        semanticContent = sample,
    )
    val measured = ReaderChapterBlockMeasurer(
        bodyShaper = baseShaper,
        titleShaper = baseShaper,
        imageDimensionsResolver = ReaderImageDimensionsResolver { null },
        // 命中段可以改字号：宽度得用放大后的那支笔量，和正文一样按样式各建一支。
        textShaperFactory = ReaderTextShaperFactory {
            AndroidReaderTextShaper(ReaderAndroidPaintFactory.createTextPaint(it))
        },
    ).measure(
        source = source,
        style = ReaderChapterMeasureStyle(
            bodyStyle = baseStyle,
            titleStyle = baseStyle,
            bodyIndentCharacters = config.paragraphIndentCount,
            bodyAlignment = if (config.textFullJustify) {
                ReaderTextAlignment.JUSTIFY
            } else {
                ReaderTextAlignment.START
            },
            titleAlignment = ReaderTextAlignment.START,
            bodyLineHeightPx = lineMetrics.heightPx,
            bodyBaselineOffsetPx = lineMetrics.baselineOffsetPx,
            bodyLineSpacingMultiplier = lineSpacingMultiplier,
            letterSpacingEm = config.letterSpacing,
            // 每一项改动都必须落在「我是李四。」上：区间钉死，不看用户填的正则命没命中——
            // 命不中时整块预览是死的，调字色/背景图/命中字距全都看不出差别。
            // 只有用户把示例句改成不含那一段的内容时，才退回按正则命中。
            // （停用或只作用于标题的规则照样看得见效果：字面区间这两样都不参与。）
            styleRanges = rule.previewHitRange()?.let { (hitStart, hitEnd) ->
                LegacyReaderStyleRangeMapper.rangesForLiteralRange(
                    rule = rule,
                    start = hitStart,
                    endExclusive = hitEnd,
                    target = ReaderStyleTarget.BODY,
                    priority = 0,
                    isNightTheme = ReadStyleResolver.isNightTheme(),
                )
            } ?: LegacyReaderStyleRangeMapper.map(
                source = source,
                rules = listOf(rule.copy(enabled = true, targetScope = HighlightRule.TARGET_ALL)),
                processes = emptyList(),
                // 预览没有真实书：书级角色气泡按空表走
                bookUrl = "",
                isNightTheme = ReadStyleResolver.isNightTheme(),
            ),
        ),
    ) as? ReaderChapterMeasureResult.Success ?: return null
    val page = ReaderPaginator.paginateBlocks(
        measured.blocks,
        ReaderPaginationConfig(
            chapterIndex = 0,
            chapterTitle = "",
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            paddingLeftPx = config.paddingLeft.toFloat().dpToPx(),
            paddingTopPx = config.paddingTop.toFloat().dpToPx(),
            paddingRightPx = config.paddingRight.toFloat().dpToPx(),
            paddingBottomPx = config.paddingBottom.toFloat().dpToPx(),
            lineHeightPx = lineMetrics.heightPx,
            baselineOffsetPx = lineMetrics.baselineOffsetPx,
            lineSpacingMultiplier = lineSpacingMultiplier,
            letterSpacingPx = config.letterSpacing * baseStyle.fontSizePx,
            paragraphSpacingPx = lineMetrics.heightPx * config.paragraphSpacing / 10f,
        ),
    ).firstOrNull() ?: return null
    val background = rule.bgImage?.takeIf { it.isNotBlank() }
        ?.let(ReaderTextBackgroundLoader::load)
    return ReaderPreviewLayout(page, background)
}

/** 与 `ReaderCanvasSurface` 同一顺序：背景色条 → 背景图 → 半截高亮 → 字 → 线。 */
private fun DrawScope.drawReaderPreviewPage(
    layout: ReaderPreviewLayout,
    backgroundRuns: List<ReaderTextBackgroundRun>,
    decorations: ReaderPageDecorationDrawCache,
    backgroundPaint: Paint,
    stylePaints: MutableMap<ReaderTextStyle, Paint>,
) {
    val native = drawContext.canvas.nativeCanvas
    val textElements = layout.page.elements.filterIsInstance<ReaderElement.Text>()
    textElements.mergeBackgroundBounds().forEach { band ->
        drawBackgroundBand(band)
    }
    layout.background?.let { bitmap ->
        backgroundRuns.forEach { run ->
            drawTextBackground(native, bitmap, run, backgroundPaint, 1.dp.toPx())
        }
    }
    decorations.halfHighlights.forEach { it.draw(native) }
    textElements.forEach { element ->
        val paint = stylePaints.getOrPut(element.style) {
            ReaderAndroidPaintFactory.create(element.style)
        }
        native.drawText(element.value, element.bounds.left, element.baselinePx, paint)
    }
    decorations.contentRules.forEach { it.draw(native) }
    decorations.styledUnderlines.forEach { it.draw(native) }
    decorations.overlayRules.forEach { it.draw(native) }
}

/**
 * 在命中段两侧插入等宽占位，复现通用命中字距的排版留白。
 * 先按无占位文本量折行，只有同一行前侧或后侧仍有可见文字时才插对应占位；
 * 行首、行尾、纯缩进和纯尾随空白都不让。占位没有字形，也不属于背景框。
 */
private fun buildMarginSegmentation(
    sampleText: String,
    matchRanges: List<IntRange>,
    baseResult: TextLayoutResult,
    marginStartWidth: androidx.compose.ui.unit.TextUnit,
    marginEndWidth: androidx.compose.ui.unit.TextUnit,
): MarginSegmentation {
    fun hasVisibleOnLine(start: Int, endExclusive: Int): Boolean {
        for (index in start until endExclusive) {
            if (!sampleText[index].isWhitespace()) return true
        }
        return false
    }

    fun hasPrevOnLine(offset: Int): Boolean {
        if (offset <= 0) return false
        if (baseResult.getLineForOffset(offset - 1) != baseResult.getLineForOffset(offset)) {
            return false
        }
        val lineStart = baseResult.getLineStart(baseResult.getLineForOffset(offset))
        return hasVisibleOnLine(lineStart, offset)
    }

    fun hasNextOnLine(offset: Int): Boolean {
        if (offset + 1 >= sampleText.length) return false
        val line = baseResult.getLineForOffset(offset)
        if (baseResult.getLineForOffset(offset + 1) != line) return false
        val lineEnd = baseResult.getLineEnd(line).coerceAtMost(sampleText.length)
        return hasVisibleOnLine(offset + 1, lineEnd)
    }

    val runs = ArrayList<IntRange>(matchRanges.size)
    matchRanges.forEach { range ->
        val last = runs.lastOrNull()
        if (last != null && range.first <= last.last + 1) {
            runs[runs.lastIndex] = last.first..maxOf(last.last, range.last)
        } else {
            runs += range
        }
    }
    val builder = StringBuilder(sampleText.length)
    val shifted = ArrayList<IntRange>(runs.size)
    val placeholders = ArrayList<AnnotatedString.Range<Placeholder>>(runs.size * 2)
    var cursor = 0
    runs.forEach { range ->
        builder.append(sampleText, cursor, range.first)
        if (marginStartWidth.value > 0f && hasPrevOnLine(range.first)) {
            val at = builder.length
            builder.append(' ')
            placeholders += AnnotatedString.Range(
                Placeholder(
                    width = marginStartWidth,
                    height = previewBaseFontSize.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                ),
                at,
                at + 1,
            )
        }
        val hitStart = builder.length
        builder.append(sampleText, range.first, range.last + 1)
        shifted += hitStart until builder.length
        if (marginEndWidth.value > 0f && hasNextOnLine(range.last)) {
            val at = builder.length
            builder.append(' ')
            placeholders += AnnotatedString.Range(
                Placeholder(
                    width = marginEndWidth,
                    height = previewBaseFontSize.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                ),
                at,
                at + 1,
            )
        }
        cursor = range.last + 1
    }
    builder.append(sampleText, cursor, sampleText.length)
    return MarginSegmentation(builder.toString(), shifted, placeholders)
}

/** 排版背景图的加载地址；bgType 0 是纯色，1 是 assets 内置图，2 是外部图片 */
private fun pageBgImagePathOf(bgType: Int, bgStr: String): String? = when (bgType) {
    1 -> "file:///android_asset/bg/$bgStr"
    2 -> ReadStyleResolver.backgroundPath(bgType, bgStr)
    else -> null
}

/** 颜色字符串解析不出来（比如 bgStr 存的是图片文件名）时退回 fallback */
private fun String?.toPreviewColor(fallback: Int): Int =
    this?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() } ?: fallback

/** 预览实际生效的九宫格切分线（自动探测优先时与正文渲染同一口径） */
private data class NineSliceValues(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
)

@Composable
internal fun HighlightRulePreview(
    /** 卡片内的标题行。传 null 不画——并排停靠时靠底色深浅就能分清日夜，省一行是一行。 */
    label: String?,
    sampleText: String,
    pattern: String,
    textColor: Int?,
    bgColor: Int?,
    borderColor: Int? = null,
    borderWidth: Float = 0f,
    borderRadius: Float = 0f,
    bgImage: String,
    bgImageFit: Int,
    bgImageScale: Float,
    /** 九宫格「边框大小」：只缩放四角与边条厚度，见 [NinePatchDrawHelper.layout]。 */
    bgBorderScale: Float = 1f,
    underlineMode: Int,
    underlineColor: Int?,
    underlineWidth: Float,
    underlineOffset: Float,
    /** 自定义 SVG 下划线的 pathData，只有 underlineMode == 5 会用。 */
    underlineSvgPath: String = "",
    pageBgColor: Int,
    pageTextColor: Int,
    /** 排版背景是图片时的加载地址，为 null 表示纯色背景 */
    pageBgImagePath: String? = null,
    npLeft: Float = 0.5f,
    npRight: Float = 0.5f,
    npTop: Float = 0.5f,
    npBottom: Float = 0.5f,
    bgPadStart: Float = 0f,
    bgPadEnd: Float = 0f,
    bgPadTop: Float = 0f,
    bgPadBottom: Float = 0f,
    matchSpacingBefore: Float = 0f,
    matchSpacingAfter: Float = 0f,
    lineSpacingTop: Float = 0f,
    lineSpacingBottom: Float = 0f,
    fontSizeOffset: Int = 0,
    fontWeight: Int = 400,
    isItalic: Boolean = false,
    underlineBelowText: Boolean = false,
    underlineFeather: Float = 0f,
    underlineDashLen: Float = 8f,
    underlineDashGap: Float = 5f,
    /** 波浪实际峰高（dp）。渲染时控制点取 2 倍，见 drawUnderlineSegment。 */
    underlineWavePeak: Float = 1.5f,
    /** 波浪波长（dp，一个完整「上-下」周期）。 */
    underlineWaveLength: Float = 24f,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val defaultTextColor = Color(pageTextColor)
    val resolvedTextColor = textColor?.let { Color(it) } ?: defaultTextColor
    val resolvedUnderlineColor = underlineColor?.let { Color(it) } ?: resolvedTextColor

    // 加载背景图 Bitmap，原始 Bitmap 供九宫格绘制使用
    val bgRawBitmap = remember(bgImage) {
        if (bgImage.isBlank()) null
        else runCatching {
            BitmapFactory.decodeFile(bgImage)
        }.getOrNull()
    }
    val bgBitmap = remember(bgRawBitmap) { bgRawBitmap?.asImageBitmap() }

    // 与渲染层同一个 .9.png 判定：引导边占 1px，切分/绘制时都要从内容尺寸里排除。
    val bgBorderPx = if (bgImage.substringBefore('?').substringBefore('#')
            .endsWith(".9.png", ignoreCase = true)) 1f else 0f

    // 九宫格绘制用的 Paint
    val ninePatchPaint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            isFilterBitmap = true
        }
    }

    // 真正跑一遍正则，只有命中的片段才应用样式
    val matchRanges = remember(pattern, sampleText) {
        if (pattern.isBlank() || sampleText.isEmpty()) {
            emptyList()
        } else {
            runCatching {
                Regex(pattern).findAll(sampleText)
                    .filter { !it.range.isEmpty() }
                    .map { it.range }
                    .toList()
            }.getOrDefault(emptyList())
        }
    }

    // 命中字距是排版留白：把命中段前后的文字推开，背景框本身不因此变宽。
    // 只在命中段那一侧确实还有文字时出现，避免整段命中凭空多出前后缩进。
    val density = LocalDensity.current
    val marginStartWidth = with(density) { matchSpacingBefore.coerceAtLeast(0f).dp.toSp() }
    val marginEndWidth = with(density) { matchSpacingAfter.coerceAtLeast(0f).dp.toSp() }
    val applyMatchSpacing = marginStartWidth.value > 0f || marginEndWidth.value > 0f
    val matchLineTopPx = with(density) { lineSpacingTop.coerceAtLeast(0f).dp.toPx() }
    val matchLineBottomPx = with(density) { lineSpacingBottom.coerceAtLeast(0f).dp.toPx() }

    val labelColor = if (ColorUtils.isColorLight(pageBgColor)) {
        Color(0x99000000)
    } else {
        Color(0x99FFFFFF)
    }
    // 排版背景是图片时铺在卡片上，纯色时该 painter 为 null
    val pageBgPainter = if (pageBgImagePath != null) {
        rememberAsyncImagePainter(pageBgImagePath)
    } else {
        null
    }
    // 卡片内容的水平内边距：既是 Column 的 padding，也是文本测量要从可用宽度里扣掉的量，
    // 两者必须同源，否则测出来的折行位置和画出来的画布对不上
    val cardContentPadding = 16.dp
    // 文本按卡片真实宽度测量：预览并排停靠后卡片不再满宽，
    // 继续按「屏宽 - 64dp」估算只会让文字按错误的宽度折行、超出画布被裁掉
    BoxWithConstraints(modifier = modifier) {
        val previewConstraintWidth = with(density) {
            val contentWidth = if (maxWidth.isFinite) maxWidth - cardContentPadding * 2 else maxWidth
            contentWidth.coerceAtLeast(0.dp).roundToPx()
        }
        NormalCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 12.dp,
            containerColor = Color(pageBgColor),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (pageBgPainter != null) {
                            // 不用 Modifier.paint：它在高度无界的滚动容器里会拿图片固有尺寸
                            // 反算 minHeight，把卡片撑成整张图那么高（sizeToIntrinsics=false 也挡不住，
                            // 那个分支还要求宽高都有界）。drawBehind 只画不测量，尺寸仍由文字决定。
                            Modifier.drawBehind {
                                val src = pageBgPainter.intrinsicSize
                                if (!src.isSpecified || src.width <= 0f || src.height <= 0f) {
                                    return@drawBehind
                                }
                                // 等比放大到铺满后居中裁切，等价于 ContentScale.Crop
                                val factor = ContentScale.Crop.computeScaleFactor(src, size)
                                val dst = Size(src.width * factor.scaleX, src.height * factor.scaleY)
                                clipRect {
                                    translate(
                                        (size.width - dst.width) / 2f,
                                        (size.height - dst.height) / 2f,
                                    ) {
                                        with(pageBgPainter) { draw(dst) }
                                    }
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = cardContentPadding, vertical = 12.dp)
            ) {
                if (!label.isNullOrEmpty()) {
                    AppText(
                        text = label,
                        style = LegadoTheme.typography.labelSmall,
                        color = labelColor,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                if (pattern.isNotBlank() && matchRanges.isEmpty()) {
                    AppText(
                        text = stringResource(R.string.highlight_preview_no_match),
                        style = LegadoTheme.typography.labelSmall,
                        color = labelColor,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                // 与正文 ChapterProvider.contentPaint 同口径计算行高（descent - ascent + leading）：
                // Compose 默认行高会取 CJK 回退字体的高度量，比正文 Paint 的 fontMetrics 高，
                // 九宫格这类以行高为锚的背景会因此预览偏大、正文偏小，必须强制对齐
                val bodyLineHeight = remember(previewBaseFontSize) {
                    val textBoldWeight = when (val bold = ReadBookConfig.textBold) {
                        1 -> 900
                        2 -> 300
                        0 -> 400
                        in 100..900 -> bold
                        else -> 400
                    }
                    android.text.TextPaint().apply {
                        textSize = with(density) { previewBaseFontSize.sp.toPx() }
                        letterSpacing = ReadBookConfig.letterSpacing
                        typeface = ReaderAndroidPaintFactory
                            .loadTypeface(ReadBookConfig.textFont, textBoldWeight, false)
                    }.textHeight
                }
                val previewTextStyle = TextStyle(
                    fontSize = previewBaseFontSize.sp,
                    color = defaultTextColor,
                    lineHeight = with(density) { bodyLineHeight.toSp() },
                    letterSpacing = ReadBookConfig.letterSpacing.em,
                )
                val baseAnnotated = remember(
                    sampleText, matchRanges, resolvedTextColor, bgColor, bgBitmap,
                    fontWeight, isItalic, fontSizeOffset,
                ) {
                    buildPreviewAnnotated(
                        sampleText, matchRanges, resolvedTextColor,
                        bgColor, bgBitmap, fontWeight, isItalic, fontSizeOffset,
                    )
                }
                val basePreviewResult = textMeasurer.measure(
                    text = baseAnnotated,
                    style = previewTextStyle,
                    maxLines = 5,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = previewConstraintWidth),
                )
                val marginSegmentation = remember(
                    applyMatchSpacing, sampleText, matchRanges, basePreviewResult,
                    marginStartWidth, marginEndWidth,
                ) {
                    if (!applyMatchSpacing) {
                        MarginSegmentation(sampleText, matchRanges, emptyList())
                    } else {
                        buildMarginSegmentation(
                            sampleText, matchRanges, basePreviewResult,
                            marginStartWidth, marginEndWidth,
                        )
                    }
                }
                val annotated = remember(
                    marginSegmentation, bgBitmap, resolvedTextColor, bgColor,
                    fontWeight, isItalic, fontSizeOffset,
                ) {
                    buildPreviewAnnotated(
                        marginSegmentation.text, marginSegmentation.ranges, resolvedTextColor,
                        bgColor, bgBitmap, fontWeight, isItalic, fontSizeOffset,
                    )
                }
                val previewTextResult = textMeasurer.measure(
                    text = annotated,
                    style = previewTextStyle,
                    placeholders = marginSegmentation.placeholders,
                    maxLines = 5,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = previewConstraintWidth),
                )
                val matchedLineIndices = remember(
                    previewTextResult, marginSegmentation.ranges,
                ) {
                    buildSet {
                        marginSegmentation.ranges.forEach { range ->
                            val firstLine = previewTextResult.getLineForOffset(range.first)
                            val lastLine = previewTextResult.getLineForOffset(range.last)
                            for (line in firstLine..lastLine) add(line)
                        }
                    }
                }
                val lineShifts = remember(
                    previewTextResult.lineCount, matchedLineIndices, matchLineTopPx, matchLineBottomPx,
                ) {
                    FloatArray(previewTextResult.lineCount).also { shifts ->
                        var shift = 0f
                        for (line in shifts.indices) {
                            val matched = line in matchedLineIndices
                            shifts[line] = shift + if (matched) matchLineTopPx else 0f
                            if (matched) shift += matchLineTopPx + matchLineBottomPx
                        }
                    }
                }
                val extraLineSpacePx = matchedLineIndices.size * (matchLineTopPx + matchLineBottomPx)
                // 九宫格背景会向外扩角块与 padding，超出行高的部分要给 Canvas 预留空间，否则预览被裁掉
                var ninePatchTopOverhang = 0f
                var ninePatchBottomOverhang = 0f
                if (bgImageFit == 3 && bgRawBitmap != null) {
                    val maxLineHeight = (0 until previewTextResult.lineCount)
                        .maxOf { previewTextResult.getLineBottom(it) - previewTextResult.getLineTop(it) }
                        .coerceAtLeast(1f)
                    // 用足够宽的矩形探测：角块只在文字放不下时才缩小，宽矩形给出上下外扩的最大值
                    val probeBox = io.legado.app.help.highlight.NinePatchDrawHelper.layout(
                        0f, 0f, 10000f, maxLineHeight,
                        bgRawBitmap.width.toFloat(), bgRawBitmap.height.toFloat(),
                        npLeft, npRight, npTop, npBottom,
                        bgPadStart * density.density, bgPadEnd * density.density,
                        bgPadTop * density.density, bgPadBottom * density.density,
                        borderPx = bgBorderPx,
                        imageScale = bgImageScale,
                        borderScale = bgBorderScale,
                    )
                    if (probeBox != null) {
                        ninePatchTopOverhang = -probeBox.top
                        ninePatchBottomOverhang = probeBox.bottom - maxLineHeight
                    }
                }
                // 下划线画在行底 + offset 处，圆头/羽化/双线/波浪还要向下延伸，
                // 画布按最大外扩预留，否则贴底时整条线连同柔边一起被裁掉。
                // extra 与正文 overflowPadPx 同一口径：波浪按实际峰高（控制点的一半），
                // 双线按净间隙 + 线宽。荧光(7) 是行盒内的填充色带，不需要额外外扩。
                val underlineBottomOverhangPx = if (underlineMode in 1..5) {
                    with(density) {
                        val extra = when (underlineMode) {
                            3 -> underlineWavePeak.dp.toPx()
                            4 -> READER_DOUBLE_LINE_GAP_DP.dp.toPx() + underlineWidth.dp.toPx()
                            else -> 0f
                        }
                        underlineOffset.dp.toPx().coerceAtLeast(0f) +
                            underlineWidth.dp.toPx() / 2f +
                            underlineFeather.dp.toPx() + extra
                    }
                } else {
                    0f
                }
                // 正文在带背景图时只画图、不画边框；预览沿用同一条件。
                val borderStrokeWidthPx = if (borderColor != null && bgImage.isBlank()) {
                    with(density) { borderWidth.dp.toPx() }.coerceAtLeast(0f)
                } else {
                    0f
                }
                val borderOverhangPx = borderStrokeWidthPx / 2f
                val topOverhangPx = maxOf(ninePatchTopOverhang, borderOverhangPx)
                val bottomOverhangPx = maxOf(
                    ninePatchBottomOverhang, underlineBottomOverhangPx, borderOverhangPx,
                )
                val canvasHeightDp = with(density) {
                    (previewTextResult.size.height + extraLineSpacePx + topOverhangPx + bottomOverhangPx).toDp()
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(canvasHeightDp)
                ) {
                    // 外扩部分超出文本区，整体下移让上描边/上角块完整显示（Canvas 高度已预留）
                    if (topOverhangPx != 0f) {
                        drawContext.canvas.translate(0f, topOverhangPx)
                    }

                    // 行级留白只作用于命中的行；背景、边框、下划线与文字共用同一个行位移。
                    fun lineShift(top: Float): Float {
                        val line = (0 until previewTextResult.lineCount).firstOrNull {
                            abs(previewTextResult.getLineTop(it) - top) < 0.5f
                        } ?: return 0f
                        return lineShifts.getOrElse(line) { 0f }
                    }

                    // 在匹配区域画背景图（命中字距已作为排版留白插在命中段前后：气泡只
                    // 包住命中文字矩形，角块落在文字 ± 内边距处，留白落在图外）
                    if (bgBitmap != null && marginSegmentation.ranges.isNotEmpty()) {
                        val density = this.density
                        marginSegmentation.ranges.forEach { range ->
                            val start = range.first
                            val endExclusive = (range.last + 1).coerceAtMost(marginSegmentation.text.length)
                            val segments = mutableListOf<PreviewLineSegment>()
                            previewTextResult.forEachLineSegment(start, endExclusive) { rectL, rectR, rectT, rectB, _ ->
                                segments += PreviewLineSegment(rectL, rectR, rectT, rectB)
                            }
                            segments.forEach { segment ->
                                val rectL = segment.l
                                val rectR = segment.r
                                val rectT = segment.t + lineShift(segment.t)
                                val rectB = segment.b + lineShift(segment.t)
                                if (bgImageFit == 3 && bgRawBitmap != null) {
                                    // 与渲染层同一套几何（NinePatchDrawHelper.layout）：
                                    // 以行高为锚算四角并外扩背景框，文字落在中段拉伸区内；
                                    // 渲染层矩形上下各内缩 1dp（TextLine.bgPaddingTop/Bottom），这里保持一致。
                                    val nineSliceInset = minOf(1.dp.toPx(), (rectB - rectT) / 4f)
                                    io.legado.app.help.highlight.NinePatchDrawHelper.layout(
                                        rectL, rectT + nineSliceInset, rectR, rectB - nineSliceInset,
                                        bgRawBitmap.width.toFloat(), bgRawBitmap.height.toFloat(),
                                        npLeft, npRight, npTop, npBottom,
                                        bgPadStart * density, bgPadEnd * density,
                                        bgPadTop * density, bgPadBottom * density,
                                        borderPx = bgBorderPx,
                                        imageScale = bgImageScale,
                                        borderScale = bgBorderScale,
                                    )?.let { box ->
                                        io.legado.app.help.highlight.NinePatchDrawHelper.draw(
                                            drawContext.canvas.nativeCanvas,
                                            bgRawBitmap,
                                            box.left, box.top, box.right, box.bottom,
                                            ninePatchPaint,
                                            leftX = npLeft, rightX = 1f - npRight,
                                            topY = npTop, bottomY = 1f - npBottom,
                                            box.cornerL, box.cornerR, box.cornerT, box.cornerB,
                                            borderPx = bgBorderPx,
                                        )
                                    }
                                } else {
                                    // 非九宫格也吃「图片大小」：整张图按倍率居中缩放，再裁到行框内
                                    // （与正文 fit 1/2 的居中缩放 + clipRect 同口径）。倍率 1 时
                                    // 与原样拉伸到行框完全一致；命中留白只推开文字，不改变图片框。
                                    val boxW = rectR - rectL
                                    val boxH = rectB - rectT
                                    val drawW = boxW * bgImageScale
                                    val drawH = boxH * bgImageScale
                                    clipRect(rectL, rectT, rectR, rectB) {
                                        drawImage(
                                            image = bgBitmap,
                                            dstOffset = androidx.compose.ui.unit.IntOffset(
                                                (rectL + (boxW - drawW) / 2f).toInt(),
                                                (rectT + (boxH - drawH) / 2f).toInt(),
                                            ),
                                            dstSize = androidx.compose.ui.unit.IntSize(
                                                drawW.toInt().coerceAtLeast(1),
                                                drawH.toInt().coerceAtLeast(1),
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (borderStrokeWidthPx > 0f) {
                        val radiusPx = borderRadius.dp.toPx().coerceAtLeast(0f)
                        marginSegmentation.ranges.forEach { range ->
                            val endExclusive = (range.last + 1).coerceAtMost(marginSegmentation.text.length)
                            previewTextResult.forEachLineSegment(range.first, endExclusive) { left, right, top, bottom, _ ->
                                drawBackgroundBand(
                                    ReaderBackgroundBand(
                                        fillColorArgb = null,
                                        bounds = ReaderRect(
                                            left, top + lineShift(top), right, bottom + lineShift(top),
                                        ),
                                        borderColorArgb = borderColor,
                                        borderWidthPx = borderStrokeWidthPx,
                                        borderRadiusPx = radiusPx,
                                    )
                                )
                            }
                        }
                    }

                    // 下划线绘制块（可在文字上层或下层）
                    val drawUnderlinesBlock: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
                        if (underlineMode > 0) {
                            marginSegmentation.ranges.forEach { range ->
                                val start = range.first
                                val endExclusive = (range.last + 1).coerceAtMost(marginSegmentation.text.length)
                                previewTextResult.forEachLineSegment(start, endExclusive) { left, right, top, bottom, _ ->
                                    val shift = lineShift(top)
                                    when (underlineMode) {
                                        // 7 荧光：不是下划线，是铺下半行的填充色带（正文
                                        // ReaderHalfHighlightDrawCommand 同口径）。宽度/偏移/圆头/
                                        // 羽化对它无效，只有颜色生效，透明度用颜色自带的 alpha，
                                        // 不额外压暗（对照 MarkingEffect.toStyle 的口径）。
                                        7 -> drawFluorescentBand(
                                            left = left,
                                            right = right,
                                            top = top + shift,
                                            bottom = bottom + shift,
                                            color = resolvedUnderlineColor,
                                            feather = if (underlineControlSupport(7).feather) underlineFeather else 0f,
                                        )

                                        // 6 删除线：固定落在行高 READER_STRIKE_HEIGHT_RATIO 处，不吃偏移；
                                        // 圆头与羽化对该线型不开放，这里显式不传，免得旧数据
                                        // 里存的值画出与正文不同的效果
                                        6 -> drawUnderlineSegment(
                                            mode = 1,
                                            color = resolvedUnderlineColor,
                                            widthDp = underlineWidth,
                                            startX = left,
                                            endX = right,
                                            y = top + shift + (bottom - top) * READER_STRIKE_HEIGHT_RATIO,
                                        )

                                        else -> drawUnderlineSegment(
                                            mode = underlineMode,
                                            color = resolvedUnderlineColor,
                                            widthDp = underlineWidth,
                                            startX = left,
                                            endX = right,
                                            y = bottom + shift + underlineOffset.dp.toPx(),
                                            // 羽化按线型适用性取：双实线/删除线/自定义 SVG 不开放，旧数据里存的值                                             // 不该在这里画出来。正文侧走 ReaderUnderline 的 featherEffective，                                             // 两边读同一份 underlineControlSupport。
                                            feather = if (underlineControlSupport(underlineMode).feather) {
                                                underlineFeather
                                            } else {
                                                0f
                                            },
                                            dashLen = underlineDashLen,
                                            dashGap = underlineDashGap,
                                            svgPath = underlineSvgPath,
                                            wavePeakDp = underlineWavePeak,
                                            waveLengthDp = underlineWaveLength,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 荧光色带必须压在文字层之下，与正文渲染一致，不受「下层」开关影响
                    val belowText = underlineBelowText || underlineMode == 7
                    if (belowText) drawUnderlinesBlock()
                    if (extraLineSpacePx > 0f) {
                        for (line in 0 until previewTextResult.lineCount) {
                            val shift = lineShifts.getOrElse(line) { 0f }
                            clipRect(
                                left = 0f,
                                top = previewTextResult.getLineTop(line) + shift,
                                right = size.width,
                                bottom = previewTextResult.getLineBottom(line) + shift,
                            ) {
                                translate(top = shift) { drawText(previewTextResult) }
                            }
                        }
                    } else {
                        drawText(previewTextResult)
                    }
                    if (!belowText) drawUnderlinesBlock()

                    // 恢复画布，避免平移泄漏到后续绘制
                    if (topOverhangPx != 0f) {
                        drawContext.canvas.translate(0f, -topOverhangPx)
                    }
                }
            }
        }
    }
}

@Composable
private fun NineSliceSlider(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    TinySliderSettingItem(
        title = title,
        value = value,
        // 四条线都能拉到 100%：图案不在正中间的图要把拉伸带整个推到一侧，
        // 夹在 0.5 就会把图案从中间切断（交叉时的画法见 `ReaderNineSliceLayout.cells`）
        valueRange = 0f..1f,
        steps = 99,
        stepSize = 0.01f,
        showDecimal = true,
        valueFormat = { String.format(Locale.ROOT, "%.2f", it) },
        description = String.format(Locale.ROOT, "%.0f%%", value * 100f),
        onValueChange = { onValueChange((it * 100).roundToInt() / 100f) },
    )
}

private enum class NineSliceHandle { LEFT, RIGHT, TOP, BOTTOM }

private data class NineSlicePreviewRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right get() = left + width
    val bottom get() = top + height
}

/** 预览的深浅色切换：两枚小卡，与「应用排版」那排同一个形状。 */
@Composable
private fun PreviewModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NormalCard(
        onClick = onClick,
        containerColor = if (selected) {
            LegadoTheme.colorScheme.secondaryContainer
        } else {
            LegadoTheme.colorScheme.surfaceContainerLow
        },
        cornerRadius = 8.dp,
    ) {
        AppText(
            label,
            style = LegadoTheme.typography.labelMedium,
            color = if (selected) {
                LegadoTheme.colorScheme.onSecondaryContainer
            } else {
                LegadoTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** 高亮编辑使用与当前正文一致的阅读配色。 */
private fun currentReadModeIsNight(): Boolean =
    ReadStyleResolver.currentMode() == ReadStyleResolver.ReadStyleMode.Night

/** 取色器这一轮在改哪一栏的哪一套颜色。 */
private enum class RuleColorTarget {
    TextDay,
    TextNight,
    BgDay,
    BgNight,
    BorderDay,
    BorderNight,
    UnderlineDay,
    UnderlineNight,
}

private fun nineSlicePreviewRect(
    canvasWidth: Float,
    canvasHeight: Float,
    bitmapWidth: Float,
    bitmapHeight: Float,
): NineSlicePreviewRect {
    val imageAspect = bitmapWidth / bitmapHeight
    return if (imageAspect > canvasWidth / canvasHeight) {
        val height = canvasWidth / imageAspect
        NineSlicePreviewRect(0f, (canvasHeight - height) / 2f, canvasWidth, height)
    } else {
        val width = canvasHeight * imageAspect
        NineSlicePreviewRect((canvasWidth - width) / 2f, 0f, width, canvasHeight)
    }
}
