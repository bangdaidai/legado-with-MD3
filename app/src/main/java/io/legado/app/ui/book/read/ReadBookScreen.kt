package io.legado.app.ui.book.read

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.repository.ReadPreferences
import io.legado.app.domain.model.AiReasoningLevel
import io.legado.app.domain.usecase.BookmarkTargetVerdict
import io.legado.app.ui.book.changesource.ChangeChapterSourceEffect
import io.legado.app.ui.book.changesource.ChangeChapterSourceViewModel
import io.legado.app.ui.book.read.sheet.AiRewritePresetConfigSheet
import io.legado.app.ui.book.read.sheet.AiTextCleanSheet
import io.legado.app.ui.book.read.sheet.AiTextRewriteSheet
import io.legado.app.ui.book.read.sheet.BgTextConfigSheet
import io.legado.app.ui.book.read.sheet.ChangeChapterSourceSheet
import io.legado.app.ui.book.read.sheet.ChapterSummarySheet
import io.legado.app.ui.book.read.sheet.CharsetConfigSheet
import io.legado.app.ui.book.read.sheet.ClickActionConfigSheet
import io.legado.app.ui.book.read.sheet.ContentEditSheet
import io.legado.app.ui.book.read.sheet.DownloadSheet
import io.legado.app.ui.book.read.sheet.EyeProtectionConfigSheet
import io.legado.app.ui.book.read.sheet.FloatingBarIconConfigSheet
import io.legado.app.ui.book.read.sheet.BubbleStyleSheet
import io.legado.app.ui.book.read.sheet.HighlightRuleConfigSheet
import io.legado.app.ui.book.read.sheet.MarkingSheet
import io.legado.app.ui.book.read.sheet.MarkingNotePopup
import io.legado.app.ui.book.read.sheet.MoreConfigSheet
import io.legado.app.ui.book.read.sheet.PageAnimConfigSheet
import io.legado.app.ui.book.read.sheet.PageKeyConfigSheet
import io.legado.app.ui.book.read.sheet.PhotoSheet
import io.legado.app.ui.book.read.sheet.ReaderMoreActionsSheet
import io.legado.app.ui.book.read.sheet.ShadowSetSheet
import io.legado.app.ui.book.read.sheet.SimulatedReadingSheet
import io.legado.app.ui.book.read.sheet.TextProcessingSheet
import io.legado.app.ui.book.read.sheet.TitleBarActionConfigSheet
import io.legado.app.ui.book.read.sheet.ToolButtonConfigSheet
import io.legado.app.ui.book.read.sheet.UnderlineConfigSheet
import io.legado.app.ui.dict.DictSheet
import io.legado.app.ui.book.knowledge.CharacterQuerySheet
import io.legado.app.ui.dict.ExternalDictSheet
import io.legado.app.ui.widget.shareCard.ShareCardPreviewSheet
import io.legado.app.ui.widget.components.FontFolderState
import io.legado.app.ui.widget.components.FontSelectSheet
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.bookmark.BookmarkEditSheet
import io.legado.app.ui.widget.components.button.series.MediumPlainButton
import io.legado.app.ui.widget.components.changeSource.ChangeSourceSheet
import io.legado.app.ui.widget.components.checkBox.CheckboxItem
import io.legado.app.ui.widget.components.log.AppLogSheet
import io.legado.app.utils.toastOnUi
import io.legado.app.ui.book.read.sheet.ReadAloudConfigContent
import io.legado.app.ui.book.readaloud.player.ReadAloudPlayerViewModel
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet

/**
 * Stateless reader overlays: back handling, dialogs and sheets.
 * [ReadBookRouteScreen] owns the Compose Canvas reading surface.
 */
@Composable
fun ReadBookOverlayRoute(
    viewModel: ReadBookViewModel,
    state: ReadBookUiState,
    preferences: ReadPreferences,
    onOpenTextSelectMenuConfig: () -> Unit,
    onPickBookmarkBadgeImage: () -> Unit,
    onResetBookmarkBadge: () -> Unit,
    onOpenBubbleManage: () -> Unit = {},
    sheetsVisible: Boolean = true,
    additionalSheetContent: @Composable (ReadBookSheet, Boolean, () -> Unit) -> Unit = { _, _, _ -> },
) {
    val aiActive = rememberFeatureActivated(
        state.findSheet<ReadBookSheet.ChapterSummary>() != null ||
                state.findSheet<ReadBookSheet.AiTextClean>() != null ||
                state.findSheet<ReadBookSheet.AiTextRewrite>() != null ||
                state.findSheet<ReadBookSheet.AiRewritePresetConfig>() != null
    )
    val highlightActive = rememberFeatureActivated(
        state.findSheet<ReadBookSheet.HighlightRuleConfig>() != null
    )
    val markingActive = rememberFeatureActivated(state.findSheet<ReadBookSheet.Marking>() != null)
    val contentEditActive =
        rememberFeatureActivated(state.findSheet<ReadBookSheet.ContentEdit>() != null)
    val contentProcessActive = rememberFeatureActivated(
        state.findSheet<ReadBookSheet.TextProcessing>() != null
    )
    val aiState = if (aiActive) {
        viewModel.aiState.collectAsStateWithLifecycle().value
    } else ReadAiUiState()
    val highlightRuleState = if (highlightActive) {
        viewModel.highlightRuleState.collectAsStateWithLifecycle().value
    } else HighlightRuleConfigUiState()
    val markingState = if (markingActive) {
        viewModel.markingState.collectAsStateWithLifecycle().value
    } else MarkingUiState()
    // 备注浮窗独立于笔记弹层：不跟着 markingActive 门控，否则「弹层没开」时它也收集不到。
    val markingNotePreview = viewModel.markingNotePreview.collectAsStateWithLifecycle().value
    val contentEditState = if (contentEditActive) {
        viewModel.contentEditState.collectAsStateWithLifecycle().value
    } else ContentEditUiState()
    val contentProcessState = if (contentProcessActive) {
        viewModel.contentProcessState.collectAsStateWithLifecycle().value
    } else ContentProcessConfigUiState()
    ReadBookScreen(
        state = state,
        sheetsVisible = sheetsVisible,
        additionalSheetContent = additionalSheetContent,
        aiState = aiState,
        highlightRuleState = highlightRuleState,
        markingState = markingState,
        markingNotePreview = markingNotePreview,
        contentEditState = contentEditState,
        contentProcessState = contentProcessState,
        preferences = preferences,
        onIntent = viewModel::onIntent,
        onOpenTextSelectMenuConfig = onOpenTextSelectMenuConfig,
        onPickBookmarkBadgeImage = onPickBookmarkBadgeImage,
        onResetBookmarkBadge = onResetBookmarkBadge,
        onOpenBubbleManage = onOpenBubbleManage,
    )
}

@Composable
private fun rememberFeatureActivated(active: Boolean): Boolean {
    var activated by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        if (active) activated = true
    }
    return active || activated
}

@Composable
fun ReadBookScreen(
    state: ReadBookUiState,
    sheetsVisible: Boolean = true,
    additionalSheetContent: @Composable (ReadBookSheet, Boolean, () -> Unit) -> Unit = { _, _, _ -> },
    aiState: ReadAiUiState,
    highlightRuleState: HighlightRuleConfigUiState,
    markingState: MarkingUiState,
    markingNotePreview: MarkingNotePreview?,
    contentEditState: ContentEditUiState,
    contentProcessState: ContentProcessConfigUiState,
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
    onOpenTextSelectMenuConfig: () -> Unit,
    onPickBookmarkBadgeImage: () -> Unit,
    onResetBookmarkBadge: () -> Unit,
    onOpenBubbleManage: () -> Unit = {},
) {
    // Dialogs driven by activeDialog state
    val restoreDialog = state.activeDialog as? ReadBookDialog.ConfirmRestoreProgress
    val syncDialog = state.activeDialog as? ReadBookDialog.SureSyncProgress
    val restoreLastProgressDialog = state.activeDialog as? ReadBookDialog.RestoreLastBookProgress
    val skipDialog = state.activeDialog as? ReadBookDialog.ConfirmSkipToChapter
    val payDialog = state.activeDialog as? ReadBookDialog.ConfirmChapterPay
    val addToBookshelfDialog = state.activeDialog as? ReadBookDialog.ConfirmAddToBookshelf
    val readRecordAliasDialog = state.activeDialog as? ReadBookDialog.ReadRecordAliasConflict
    val externalUrlDialog = state.activeDialog as? ReadBookDialog.ConfirmOpenExternalUrl
    val context = LocalContext.current
    // 单章换源 ViewModel 常驻于阅读页顶层：关闭换源 Sheet 后正文获取、界面回写仍继续，
    // 同时避免每次开关 Sheet 都重建 ViewModel 触发整源扫描。
    val chapterSourceViewModel: ChangeChapterSourceViewModel = org.koin.androidx.compose.koinViewModel()
    val currentIntent by rememberUpdatedState(onIntent)
    val resources by rememberUpdatedState(LocalResources.current)
    LaunchedEffect(chapterSourceViewModel, context) {
        chapterSourceViewModel.effects.collect { effect ->
            when (effect) {
                is ChangeChapterSourceEffect.RestoreDefault -> {
                    currentIntent(ReadBookIntent.DismissSheetIfTop(ReadBookSheet.ChangeChapterSource(effect.target)))
                    currentIntent(ReadBookIntent.RestoreSelectedChapter(effect.target))
                }
                is ChangeChapterSourceEffect.ReplaceContent -> {
                    currentIntent(
                        ReadBookIntent.SaveChapterContent(
                            effect.target,
                            effect.content,
                            effect.origin,
                            effect.originName,
                            effect.themeFingerprint,
                        )
                    )
                    currentIntent(ReadBookIntent.DismissSheetIfTop(ReadBookSheet.ChangeChapterSource(effect.target)))
                }
                is ChangeChapterSourceEffect.ShowToast -> context.toastOnUi(effect.message)
                is ChangeChapterSourceEffect.ShowToastResource ->
                    context.toastOnUi(resources.getString(effect.messageRes))
            }
        }
    }
    var rememberAliasChoice by remember(readRecordAliasDialog) { mutableStateOf(false) }

    AppAlertDialog(
        show = state.activeDialog == ReadBookDialog.ConfirmRestoreChapterSource,
        onDismissRequest = { onIntent(ReadBookIntent.DismissDialog) },
        title = stringResource(R.string.reader_source_restore),
        text = stringResource(R.string.reader_source_restore_confirm),
        confirmText = stringResource(R.string.ok),
        onConfirm = { onIntent(ReadBookIntent.ConfirmRestoreChapterSource) },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.DismissDialog) },
    )

    AppAlertDialog(
        show = readRecordAliasDialog != null,
        onDismissRequest = { onIntent(ReadBookIntent.ResolveReadRecordAlias(false, rememberAliasChoice)) },
        title = stringResource(R.string.read_record_alias_title),
        text = readRecordAliasDialog?.let {
            stringResource(R.string.read_record_alias_message, it.bookName, it.readTime / 60000, it.author)
        }.orEmpty(),
        confirmText = stringResource(R.string.read_record_alias_merge),
        onConfirm = { onIntent(ReadBookIntent.ResolveReadRecordAlias(true, rememberAliasChoice)) },
        dismissText = stringResource(R.string.read_record_alias_keep_separate),
        onDismiss = { onIntent(ReadBookIntent.ResolveReadRecordAlias(false, rememberAliasChoice)) },
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
            ) {
                CheckboxItem(
                    title = stringResource(R.string.read_record_alias_remember),
                    checked = rememberAliasChoice,
                    onCheckedChange = { rememberAliasChoice = it },
                )
                MediumPlainButton(
                    onClick = {
                        onIntent(ReadBookIntent.ClearReadRecordAliasDecisions)
                    },
                    modifier = Modifier.align(Alignment.End),
                    text = stringResource(R.string.read_record_alias_revoke),
                )
            }
        },
    )

    AppAlertDialog(
        show = restoreDialog != null,
        onDismissRequest = { onIntent(ReadBookIntent.DismissDialog) },
        title = stringResource(R.string.restore_progress),
        text = stringResource(R.string.found_cloud_progress),
        confirmText = stringResource(R.string.ok),
        onConfirm = {
            restoreDialog?.let { onIntent(ReadBookIntent.SureNewProgress(it.progress)) }
            onIntent(ReadBookIntent.DismissDialog)
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.DismissDialog) },
    )
    AppAlertDialog(
        show = syncDialog != null,
        onDismissRequest = { onIntent(ReadBookIntent.DismissDialog) },
        title = stringResource(R.string.sync_progress),
        text = stringResource(R.string.progress_exceeds_cloud),
        confirmText = stringResource(R.string.ok),
        onConfirm = {
            syncDialog?.let { onIntent(ReadBookIntent.SureSyncProgress(it.progress)) }
            onIntent(ReadBookIntent.DismissDialog)
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.DismissDialog) },
    )
    AppAlertDialog(
        show = restoreLastProgressDialog != null,
        onDismissRequest = { onIntent(ReadBookIntent.KeepCurrentBookProgress()) },
        title = stringResource(R.string.draw),
        text = stringResource(R.string.restore_last_book_process),
        confirmText = stringResource(R.string.ok),
        onConfirm = { onIntent(ReadBookIntent.RestoreLastBookProgress()) },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.KeepCurrentBookProgress()) },
    )
    AppAlertDialog(
        show = skipDialog != null,
        onDismissRequest = { onIntent(ReadBookIntent.DismissDialog) },
        title = stringResource(R.string.chapter_list),
        text = stringResource(R.string.confirm_skip_to_chapter),
        confirmText = stringResource(R.string.ok),
        onConfirm = { onIntent(ReadBookIntent.DismissDialog) },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.DismissDialog) },
    )
    AppAlertDialog(
        show = payDialog != null,
        onDismissRequest = { onIntent(ReadBookIntent.DismissDialog) },
        title = stringResource(R.string.chapter_pay),
        text = payDialog?.chapterTitle ?: "",
        confirmText = stringResource(R.string.ok),
        onConfirm = {
            onIntent(ReadBookIntent.DismissDialog)
            onIntent(ReadBookIntent.ConfirmPayAction)
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.DismissDialog) },
    )
    AppAlertDialog(
        show = addToBookshelfDialog != null,
        onDismissRequest = { onIntent(ReadBookIntent.ExitWithoutAddingCurrentBookToBookshelf) },
        title = stringResource(R.string.add_to_bookshelf),
        text = stringResource(
            R.string.check_add_bookshelf,
            addToBookshelfDialog?.bookName.orEmpty()
        ),
        confirmText = stringResource(R.string.ok),
        onConfirm = { onIntent(ReadBookIntent.ConfirmAddCurrentBookToBookshelf) },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.ExitWithoutAddingCurrentBookToBookshelf) },
    )

    // 书签/笔记跳转前校验未通过的确认框
    val pendingTarget = state.pendingBookmarkTarget
    AppAlertDialog(
        show = pendingTarget != null,
        onDismissRequest = { onIntent(ReadBookIntent.CancelBookmarkTargetJump) },
        title = stringResource(R.string.bookmark_target_may_shift),
        text = stringResource(
            when (pendingTarget?.verdict) {
                is BookmarkTargetVerdict.SourceChanged ->
                    R.string.bookmark_target_source_changed

                BookmarkTargetVerdict.ContentMismatch ->
                    R.string.bookmark_target_content_mismatch

                BookmarkTargetVerdict.TitleMismatch ->
                    R.string.bookmark_target_title_mismatch

                null -> R.string.bookmark_target_title_mismatch
                BookmarkTargetVerdict.Match -> R.string.bookmark_target_title_mismatch
            }
        ),
        confirmText = stringResource(R.string.bookmark_target_jump_anyway),
        onConfirm = { onIntent(ReadBookIntent.ConfirmBookmarkTargetJump) },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { onIntent(ReadBookIntent.CancelBookmarkTargetJump) },
    )

    // Keep each layer keyed and mounted until its own sheet exit animation has finished.
    // Native modal windows must be created in stack order, including after recreation.
    val layers = remember { androidx.compose.runtime.mutableStateListOf<ReaderSheetLayer>() }
    var nextLayerId by rememberSaveable { mutableStateOf(0L) }
    var activeLayerIds by rememberSaveable { mutableStateOf<Map<String, Long>>(emptyMap()) }
    LaunchedEffect(state.sheetStack) {
        val previous = layers.filter { it.present }
        val nextIds = mutableMapOf<String, Long>()
        layers.indices.forEach { index -> layers[index] = layers[index].copy(present = false) }
        state.sheetStack.forEach { sheet ->
            val kind = checkNotNull(sheet::class.qualifiedName)
            val retained = previous.find { it.sheet::class == sheet::class }
            if (retained == null) {
                val id = activeLayerIds[kind] ?: nextLayerId++
                layers.add(ReaderSheetLayer(id, sheet, true))
                nextIds[kind] = id
            } else {
                val index = layers.indexOfFirst { it.id == retained.id }
                layers[index] = retained.copy(sheet = sheet, present = true)
                nextIds[kind] = retained.id
            }
        }
        activeLayerIds = nextIds.toMap()
    }
    // 只有栈顶弹层可见：下层保持挂载（退场动画和原生窗口创建顺序仍按栈序），但不再显示。
    val topLayerId = topReaderSheetLayerId(layers, state.sheetStack)
    layers.forEach { layer ->
        androidx.compose.runtime.key(layer.id) {
            val alive = io.legado.app.ui.book.read.sheet.rememberSheetAlive(
                layer.present,
                exitMillis = 600L
            )
            if (alive) {
                val topSheet = layer.present && layer.id == topLayerId
                val visible = topSheet && sheetsVisible
                val layerIntent: (ReadBookIntent) -> Unit = { intent ->
                    if (layer.present) {
                        onIntent(
                            if (intent == ReadBookIntent.DismissSheet ||
                                intent == ReadBookIntent.SetActiveSheet(null)
                            ) ReadBookIntent.DismissSheetIfTop(layer.sheet) else intent
                        )
                    }
                }
                ReadBookSheetContent(
                    state = state.copy(
                        sheetStack = kotlinx.collections.immutable.persistentListOf(
                            layer.sheet
                        )
                    ),
                    sheetsVisible = visible,
                    sourceSessionActive = topSheet,
                    onOpenBubbleManage = onOpenBubbleManage,
                    aiState = aiState,
                    highlightRuleState = highlightRuleState,
                    markingState = markingState,
                    contentEditState = contentEditState,
                    contentProcessState = contentProcessState,
                    chapterSourceViewModel = chapterSourceViewModel,
                    preferences = preferences,
                    onIntent = layerIntent,
                    onOpenTextSelectMenuConfig = onOpenTextSelectMenuConfig,
                    onPickBookmarkBadgeImage = onPickBookmarkBadgeImage,
                    onResetBookmarkBadge = onResetBookmarkBadge,
                    onOpenBubbleManage = onOpenBubbleManage,
                    markingNotePreview = markingNotePreview,
                )
                additionalSheetContent(layer.sheet, visible) {
                    layerIntent(ReadBookIntent.DismissSheet)
                }
            } else {
                androidx.compose.runtime.SideEffect { layers.removeAll { it.id == layer.id } }
            }
        }
    }
    // 分享弹窗独立于 Sheet 退场宿主，关闭上层后才显式关闭笔记层。
    ShareCardPreviewSheet(
        show = state.showShareCard,
        data = state.shareCardData,
        loading = state.shareCardLoading,
        onDismissRequest = { onIntent(ReadBookIntent.DismissShareCard) },
        scene = state.shareCardScene,
    )
}

@androidx.compose.runtime.Stable
private data class ReaderSheetLayer(
    val id: Long,
    val sheet: ReadBookSheet,
    val present: Boolean,
)

@Composable
private fun ReadBookSheetContent(
    state: ReadBookUiState,
    sheetsVisible: Boolean,
    sourceSessionActive: Boolean,
    aiState: ReadAiUiState,
    highlightRuleState: HighlightRuleConfigUiState,
    markingState: MarkingUiState,
    contentEditState: ContentEditUiState,
    contentProcessState: ContentProcessConfigUiState,
    chapterSourceViewModel: ChangeChapterSourceViewModel,
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
    onOpenTextSelectMenuConfig: () -> Unit,
    onPickBookmarkBadgeImage: () -> Unit,
    onResetBookmarkBadge: () -> Unit,
    onOpenBubbleManage: () -> Unit = {},
    markingNotePreview: MarkingNotePreview?,
) {
    val visibleState =
        if (sheetsVisible) state else state.copy(sheetStack = kotlinx.collections.immutable.persistentListOf())

    // Each mounted layer composes its own sheet; show controls its enter/exit animation.
    fun dismissSheet(sheet: ReadBookSheet? = state.activeSheet): () -> Unit = {
        sheet?.let { onIntent(ReadBookIntent.DismissSheetIfTop(it)) }
    }

    // 多角色分配弹层（点击正文角色胶囊打开）
    if (state.activeSheet is ReadBookSheet.RoleCast) {
        io.legado.app.ui.book.read.sheet.ReadAloudCastSheet(
            show = visibleState.findSheet<ReadBookSheet.RoleCast>() != null,
            ordinal = visibleState.findSheet<ReadBookSheet.RoleCast>()?.ordinal ?: -1,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.RoleCast>()),
            onIntent = onIntent,
            menuConfig = state.menuConfig,
        )
    }

    // 段首配乐弹层（点击正文 ♪ 胶囊打开）
    if (state.activeSheet is ReadBookSheet.BgmScene) {
        io.legado.app.ui.book.read.sheet.BgmSceneSheet(
            show = visibleState.findSheet<ReadBookSheet.BgmScene>() != null,
            paragraphIndex = visibleState.findSheet<ReadBookSheet.BgmScene>()?.paragraphIndex ?: -1,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.BgmScene>()),
            onIntent = onIntent,
            menuConfig = state.menuConfig,
        )
    }

    // 本章背景音乐总览（配乐弹层/朗读面板打开，一屏改完本章所有区间）
    if (state.activeSheet is ReadBookSheet.BgmSceneTable) {
        io.legado.app.ui.book.read.sheet.BgmSceneTableSheet(
            show = visibleState.findSheet<ReadBookSheet.BgmSceneTable>() != null,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.BgmSceneTable>()),
            onIntent = onIntent,
        )
    }

    // AI 识别配乐场景弹层（角色那一趟已随「AI 分配角色」入口退役）
    io.legado.app.ui.book.read.sheet.AiCastDialogSheet(
        show = state.activeSheet is ReadBookSheet.AiCastDialog,
        // 推理强度的唯一真相在朗读设置，这里只把当前值交给弹层回显
        reasoningLevel = AiReasoningLevel.fromStorage(
            state.speechAnalysisReasoningLevel,
            AiReasoningLevel.OFF,
        ),
        onDismissRequest = dismissSheet(),
        onIntent = onIntent,
    )
    // 听书下载悬浮窗：和其余卡片一样常挂，show 由 sheet 类型驱动，退场动画才有地方播
    // （上游 aef93c63b 重写了这份弹层，不再接收 menuConfig；菜单级开关仍由入口项控制）
    io.legado.app.ui.book.read.sheet.ReaderAudioDownloadSheet(
        show = state.activeSheet is ReadBookSheet.AudioDownload,
        onDismissRequest = dismissSheet(),
    )

    if (state.activeSheet is ReadBookSheet.ShadowSet) {
        ShadowSetSheet(
            show = visibleState.findSheet<ReadBookSheet.ShadowSet>() != null,
            config = state.sheetConfig,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.ShadowSet>()),
            onIntent = onIntent,
        )
    }
    if (state.activeSheet is ReadBookSheet.TextProcessing) {
        TextProcessingSheet(
            show = visibleState.findSheet<ReadBookSheet.TextProcessing>() != null,
            book = state.book,
            allRules = state.allReplaceRules,
            effectiveRules = state.effectiveReplaceRules,
            replaceEnabled = state.useReplaceRule,
            contentProcessState = contentProcessState,
            onIntent = onIntent,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.TextProcessing>()),
        )
    }
    if (state.activeSheet is ReadBookSheet.MoreActions) {
        ReaderMoreActionsSheet(
            show = visibleState.findSheet<ReadBookSheet.MoreActions>() != null,
            state = state,
            onIntent = onIntent,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.MoreActions>()),
        )
    }
    if (state.activeSheet is ReadBookSheet.UnderlineConfig) {
        UnderlineConfigSheet(
            show = visibleState.findSheet<ReadBookSheet.UnderlineConfig>() != null,
            config = state.sheetConfig,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.UnderlineConfig>()),
            onIntent = onIntent,
        )
    }
    val fontSelectFolderState = remember(preferences.fontFolder) {
        FontFolderState.Loaded(preferences.fontFolder.takeIf { it.isNotEmpty() }?.toUri())
    }
    val fontSelectSystemTypefaces = stringArrayResource(R.array.system_typefaces)
    FontSelectSheet(
        show = state.activeSheet is ReadBookSheet.FontSelect,
        title = stringResource(R.string.select_font),
        folderState = fontSelectFolderState,
        selectedFontPath = state.styleConfig.textFont,
        onDismissRequest = dismissSheet(),
        onSelectFont = { onIntent(ReadBookIntent.SelectFont(it.uri.toString())) },
        onSelectSystemTypeface = { onIntent(ReadBookIntent.SelectSystemTypeface(it)) },
        onOpenFolderPicker = { onIntent(ReadBookIntent.OpenFontFolderPicker) },
        systemTypefaces = fontSelectSystemTypefaces,
    )
    FontSelectSheet(
        show = state.activeSheet is ReadBookSheet.TitleFontSelect,
        title = stringResource(R.string.read_config_title_settings),
        folderState = fontSelectFolderState,
        selectedFontPath = state.styleConfig.titleFont,
        onDismissRequest = dismissSheet(),
        onSelectFont = { onIntent(ReadBookIntent.SelectTitleFont(it.uri.toString())) },
        onSelectSystemTypeface = { onIntent(ReadBookIntent.SelectTitleSystemTypeface(it)) },
        onOpenFolderPicker = { onIntent(ReadBookIntent.OpenFontFolderPicker) },
        systemTypefaces = fontSelectSystemTypefaces,
    )
    ToolButtonConfigSheet(
        show = state.activeSheet is ReadBookSheet.ToolButtonConfig,
        items = state.menuConfig.bottomBarButtons,
        customIcons = state.menuConfig.readMenuCustomIcons,
        onDismissRequest = dismissSheet(),
        onIntent = onIntent,
    )
    EyeProtectionConfigSheet(
        show = state.activeSheet is ReadBookSheet.EyeProtection,
        enabled = state.eyeProtection.enabled,
        intensity = state.eyeProtection.intensity,
        autoNight = state.eyeProtection.autoNight,
        schedule = state.eyeProtection.schedule,
        startTime = state.eyeProtection.startTime,
        endTime = state.eyeProtection.endTime,
        onDismissRequest = dismissSheet(),
        onEnabledChange = { onIntent(ReadBookIntent.EyeProtectionEnabledChanged(it)) },
        onIntensityChange = { onIntent(ReadBookIntent.EyeProtectionIntensityChanged(it)) },
        onAutoNightChange = { onIntent(ReadBookIntent.EyeProtectionAutoNightChanged(it)) },
        onScheduleChange = { onIntent(ReadBookIntent.EyeProtectionScheduleChanged(it)) },
        onStartTimeChange = { onIntent(ReadBookIntent.EyeProtectionStartTimeChanged(it)) },
        onEndTimeChange = { onIntent(ReadBookIntent.EyeProtectionEndTimeChanged(it)) },
    )
    FloatingBarIconConfigSheet(
        show = state.activeSheet is ReadBookSheet.FloatingBarIconConfig,
        items = state.menuConfig.titleBarButtons,
        customIcons = state.menuConfig.titleBarCustomIcons,
        onDismissRequest = dismissSheet(),
        onIntent = onIntent,
    )
    TitleBarActionConfigSheet(
        show = state.activeSheet is ReadBookSheet.TitleBarActionConfig,
        items = state.menuConfig.titleBarActions,
        customIcons = state.menuConfig.titleBarCustomIcons,
        onDismissRequest = dismissSheet(),
        onIntent = onIntent,
    )
    HighlightRuleConfigSheet(
        show = state.activeSheet is ReadBookSheet.HighlightRuleConfig,
        state = highlightRuleState,
        allConfigNames = state.sheetConfig.configNames,
        config = state.sheetConfig,
        onDismissRequest = dismissSheet(),
        onIntent = onIntent,
    )
    BubbleStyleSheet(
        show = state.activeSheet is ReadBookSheet.BubbleStyle,
        onDismissRequest = dismissSheet(),
        onOpenManage = onOpenBubbleManage,
    )
    MarkingSheet(
        show = state.activeSheet is ReadBookSheet.Marking,
        state = markingState,
        onDismissRequest = { onIntent(ReadBookIntent.DismissMarking) },
        onSave = { style, note ->
            onIntent(ReadBookIntent.SaveMarking(style, note))
        },
        onDelete = { onIntent(ReadBookIntent.DeleteMarking) },
        onStylePreview = { style ->
            onIntent(ReadBookIntent.MarkingStylePreview(style))
        },
        onGenerateShareCard = if (markingState.editing != null) {
            { onIntent(ReadBookIntent.GenerateShareCardFromMarking) }
        } else {
            null
        },
    )
    // 备注浮窗：点角标打开（只读）；点浮窗里的备注则进笔记弹层改线型/颜色/备注，
    // 锚点沿用角标，弹层贴着角标浮出来、正文实时预览不被挡住。
    markingNotePreview?.let { preview ->
        MarkingNotePopup(
            anchor = preview.anchor,
            note = preview.note,
            onEditNote = {
                // EditMarking 会顺带收起只读浮窗（openForEdit 开头就 dismissNote），
                // 不必先发一次 DismissMarkingNote，否则中间会多一帧空窗。
                onIntent(ReadBookIntent.EditMarking(preview.markingId, preview.anchor))
            },
            onDismissRequest = { onIntent(ReadBookIntent.DismissMarkingNote) },
        )
    }
    ContentEditSheet(
        show = state.activeSheet is ReadBookSheet.ContentEdit,
        state = contentEditState,
        onIntent = onIntent,
        onDismissRequest = dismissSheet(),
    )
    ChapterSummarySheet(
        show = state.activeSheet is ReadBookSheet.ChapterSummary,
        state = aiState.chapterSummary,
        onIntent = onIntent,
        onDismissRequest = dismissSheet(),
    )
    AiTextCleanSheet(
        show = state.activeSheet is ReadBookSheet.AiTextClean,
        state = aiState.aiTextClean,
        onIntent = onIntent,
        onDismissRequest = dismissSheet(),
    )
    AiTextRewriteSheet(
        show = state.activeSheet is ReadBookSheet.AiTextRewrite,
        state = aiState.aiTextRewrite,
        onIntent = onIntent,
        onDismissRequest = dismissSheet(),
    )
    AiRewritePresetConfigSheet(
        show = state.activeSheet is ReadBookSheet.AiRewritePresetConfig,
        state = aiState.aiRewritePresetConfig,
        onIntent = onIntent,
        onDismissRequest = { onIntent(ReadBookIntent.CloseAiRewritePresetConfig) },
    )
    MoreConfigSheet(
        show = state.activeSheet is ReadBookSheet.MoreConfig,
        onDismissRequest = dismissSheet(),
        onIntent = onIntent,
        onOpenClickRegionalConfig = {
            onIntent(ReadBookIntent.DismissSheet)
            onIntent(ReadBookIntent.ShowSheet(ReadBookSheet.ClickActionConfig))
        },
        onOpenPageKeyConfig = {
            onIntent(ReadBookIntent.DismissSheet)
            onIntent(ReadBookIntent.ShowSheet(ReadBookSheet.PageKeyConfig))
        },
        onOpenTextSelectMenuConfig = onOpenTextSelectMenuConfig,
        onPickBookmarkBadgeImage = onPickBookmarkBadgeImage,
        onResetBookmarkBadge = onResetBookmarkBadge,
    )
    AppLogSheet(
        show = state.activeSheet is ReadBookSheet.AppLog,
        onDismissRequest = dismissSheet(),
    )
    BgTextConfigSheet(
        show = state.activeSheet is ReadBookSheet.BgTextConfig,
        onDismissRequest = dismissSheet(),
        onIntent = onIntent,
        onSelectImage = { onIntent(ReadBookIntent.OpenReadStyleImagePicker) },
        onSelectImageForMode = { isNight ->
            onIntent(ReadBookIntent.OpenReadStyleImagePickerForMode(isNight))
        },
        onImportConfig = { onIntent(ReadBookIntent.OpenReadStyleImport) },
        onExportConfig = { onIntent(ReadBookIntent.OpenReadStyleExport) },
        styleConfig = state.styleConfig,
    )
    // 朗读设置已改为 Navigation 3 整页（ReadAloudConfigScreen），阅读页不再挂弹层宿主；
    // 听书播放浮层的设置弹窗由 ReadAloudPlayerMorphHost 自己承载。

    val aloudPlayerViewModel: ReadAloudPlayerViewModel =
        org.koin.compose.koinInject()
    val aloudPlayerShellState by aloudPlayerViewModel.uiState.collectAsStateWithLifecycle()
    /*
     * 朗读设置是窗口级浮层（AppModalBottomSheet 在 miuix 引擎下走独立窗口），压上整屏页时它
     * 不会跟着下沉，于是从「引擎与音色」「角色与配乐」里那几个跳转项进新页面时，朗读设置
     * 还悬在新页面上面。导航栈顶不是阅读页就把它收起来；返回后栈顶回到阅读页，弹层自己摊回来，
     * 停在哪个 tab 由 readAloudConfigTab 记着（见 ReadBookContract 里的注释）。
     */
    val navRouteTracker: io.legado.app.ui.main.MainNavRouteTracker = org.koin.compose.koinInject()
    val readerIsTop = navRouteTracker.backStack.collectAsStateWithLifecycle()
        .value.lastOrNull() is io.legado.app.ui.main.MainRouteReadBook
    // 听书播放页是 Activity 级 morph 浮层（见 ReadAloudPlayerMorphHost），阅读器内
    // 只保留经典控制面板自己的朗读配置卡片；两者共用同一份配置内容。
    if (state.activeSheet is ReadBookSheet.ReadAloudConfig) {
        AppModalBottomSheet(
            show = visibleState.findSheet<ReadBookSheet.ReadAloudConfig>() != null && readerIsTop,
            onDismissRequest = dismissSheet(visibleState.findSheet<ReadBookSheet.ReadAloudConfig>()),
            title = stringResource(R.string.aloud_config),
        ) {
            ReadAloudConfigContent(
                state = state,
                playerState = aloudPlayerShellState,
                onIntent = onIntent,
                onPlayerIntent = aloudPlayerViewModel::onIntent,
                selectedTab = state.readAloudConfigTab,
                onTabSelected = { onIntent(ReadBookIntent.SetReadAloudConfigTab(it)) },
            )
        }
    }

    val dictSheet = state.findSheet<ReadBookSheet.Dict>()
    if (dictSheet != null) {
        DictSheet(
            show = sheetsVisible,
            word = dictSheet.word,
            onDismissRequest = dismissSheet(dictSheet),
        )
    }
    val externalDictSheet = state.findSheet<ReadBookSheet.ExternalDict>()
    if (externalDictSheet != null) {
        ExternalDictSheet(
            show = sheetsVisible,
            apps = state.externalDictApps,
            loading = state.externalDictLoading,
            onSelect = { app ->
                onIntent(
                    ReadBookIntent.SelectExternalDictApp(
                        app = app,
                        text = externalDictSheet.word,
                        gravity = externalDictSheet.gravity,
                        height = externalDictSheet.height,
                        width = externalDictSheet.width,
                    )
                )
                dismissSheet(externalDictSheet)()
            },
            onDismissRequest = dismissSheet(externalDictSheet),
        )
    }
    val photoSheet = state.findSheet<ReadBookSheet.Photo>()
    if (photoSheet != null) {
        PhotoSheet(
            show = sheetsVisible,
            src = photoSheet.src,
            sourceOrigin = photoSheet.sourceOrigin,
            onDismissRequest = dismissSheet(photoSheet),
        )
    }
    val characterQuerySheet = state.findSheet<ReadBookSheet.CharacterQuery>()
    if (characterQuerySheet != null) {
        CharacterQuerySheet(
            show = sheetsVisible,
            name = characterQuerySheet.name,
            onDismissRequest = dismissSheet(characterQuerySheet),
            onJumpToChapter = { chapterIndex ->
                dismissSheet(characterQuerySheet)()
                onIntent(ReadBookIntent.OpenChapterResult(chapterIndex, 0))
            },
        )
    }
    val bookmarkSheet = state.findSheet<ReadBookSheet.Bookmark>()
    bookmarkSheet?.let { sheet ->
        BookmarkEditSheet(
            show = sheetsVisible,
            bookmark = sheet.bookmark,
            onDismiss = { onIntent(ReadBookIntent.DismissSheetIfTop(sheet)) },
            onSave = { onIntent(ReadBookIntent.SaveBookmark(it)) },
            onDelete = { onIntent(ReadBookIntent.DeleteBookmark(it)) },
        )
    }

    val showCharsetSheet = visibleState.findSheet<ReadBookSheet.Charset>() != null
    val showSimulatedReadingSheet = visibleState.findSheet<ReadBookSheet.SimulatedReading>() != null

    // AlertDialog-based sheets and special cases — conditionally composed
    val sendSheetIntent = onIntent
    state.sheetStack.filter {
        sheetsVisible || it is ReadBookSheet.ChangeBookSource || it is ReadBookSheet.ChangeChapterSource
    }.forEach { sheet ->
        androidx.compose.runtime.key(sheet::class) {
            val onIntent: (ReadBookIntent) -> Unit = { intent ->
                sendSheetIntent(
                    if (intent == ReadBookIntent.DismissSheet ||
                        intent == ReadBookIntent.SetActiveSheet(null)
                    ) ReadBookIntent.DismissSheetIfTop(sheet) else intent
                )
            }
            val dismissSheet = { onIntent(ReadBookIntent.DismissSheet) }
            when (sheet) {
                is ReadBookSheet.ClickActionConfig -> {
                    ClickActionConfigSheet(
                        onDismissRequest = dismissSheet,
                    )
                }

                is ReadBookSheet.PageKeyConfig -> {
                    PageKeyConfigSheet(
                        onDismissRequest = dismissSheet,
                    )
                }


                is ReadBookSheet.PageAnim -> {
                    PageAnimConfigSheet(
                        onDismissRequest = dismissSheet,
                        onAnimChanged = { onIntent(ReadBookIntent.PageAnimChanged) },
                    )
                }

                is ReadBookSheet.Download -> {
                    DownloadSheet(
                        preview = state.cacheRangePreview,
                        onScanRange = { start, end ->
                            onIntent(ReadBookIntent.ScanCacheRange(start, end))
                        },
                        onDismissRequest = dismissSheet,
                        onDownload = { start, end ->
                            onIntent(ReadBookIntent.DismissSheet)
                            onIntent(ReadBookIntent.DownloadChapters(start, end))
                        },
                    )
                }

                is ReadBookSheet.AudioDownload -> Unit

                is ReadBookSheet.Charset -> {
                    CharsetConfigSheet(
                        show = showCharsetSheet,
                        onDismissRequest = dismissSheet,
                    )
                }

                is ReadBookSheet.SimulatedReading -> {
                    SimulatedReadingSheet(
                        show = showSimulatedReadingSheet,
                        onDismissRequest = dismissSheet,
                        onApply = { onIntent(ReadBookIntent.ApplySimulatedReading) },
                    )
                }

                is ReadBookSheet.Bookmark -> Unit

                is ReadBookSheet.BookNavigation -> Unit

                is ReadBookSheet.InfoConfig -> {
                    // Integrated into TypographyPage
                    LaunchedEffect(sheet) {
                        onIntent(ReadBookIntent.DismissSheet)
                    }
                }

                is ReadBookSheet.ChangeChapterSource -> {
                    val book = state.book
                    if (book?.bookUrl == sheet.target.bookUrl && book.origin == sheet.target.defaultOrigin) {
                        // 编辑页只遮住窗口，不解绑换源；真正退场的旧层不能解除新面板的观察。
                        if (sourceSessionActive) {
                            DisposableEffect(chapterSourceViewModel, sheet) {
                                chapterSourceViewModel.initData(
                                    book, sheet.target,
                                    state.chapterSource?.origin ?: book.origin,
                                )
                                onDispose { chapterSourceViewModel.dispose() }
                            }
                        }
                        ChangeChapterSourceSheet(
                            uiState = chapterSourceViewModel.uiState,
                            onIntent = chapterSourceViewModel::onIntent,
                            show = sheetsVisible,
                            onDismissRequest = dismissSheet,
                            bookScoreFlow = chapterSourceViewModel::bookScoreFlow,
                            onBookScoreClick = chapterSourceViewModel::onBookScoreClick,
                            onEditSource = { sourceUrl ->
                                onIntent(ReadBookIntent.OpenSourceEditByUrl(sourceUrl))
                            },
                        )
                    } else {
                        LaunchedEffect(sheet) {
                            onIntent(ReadBookIntent.DismissSheet)
                        }
                    }
                }

                is ReadBookSheet.ChangeBookSource -> {
                    val changeSourceSheet = sheet
                    val changeSourceBook = state.book
                    if (changeSourceBook == null) {
                        LaunchedEffect(changeSourceSheet) {
                            onIntent(ReadBookIntent.DismissSheet)
                        }
                    }
                    if (changeSourceBook != null) {
                        ChangeSourceSheet(
                            show = sheetsVisible,
                            sessionActive = sourceSessionActive,
                            // 书架进度异步落盘，换源匹配应使用正在显示的章而非上次保存的位置。
                            oldBook = changeSourceBook.copy(
                                durChapterIndex = state.durChapterIndex,
                                durChapterTitle = state.chapterName.ifBlank { changeSourceBook.durChapterTitle },
                            ),
                            fromReadBookActivity = true,
                            allowAddAsNew = false,
                            dismissOnReplaceStart = true,
                            onEditSource = { onIntent(ReadBookIntent.OpenSourceEditByUrl(it)) },
                            editedSourceUrl = state.pendingEditedSource,
                            onSourceEditHandled = { onIntent(ReadBookIntent.SourceEditHandled(it)) },
                            onDismissRequest = { onIntent(ReadBookIntent.DismissSheet) },
                            onReplace = { _, newBook, toc, _ ->
                                onIntent(ReadBookIntent.DismissSheet)
                                onIntent(ReadBookIntent.ChangeSource(newBook, toc))
                            },
                            onReplaceBook = { newBook ->
                                onIntent(ReadBookIntent.ChangeSourceBook(newBook))
                            },
                            onAddAsNew = { newBook, toc ->
                                onIntent(ReadBookIntent.DismissSheet)
                                onIntent(ReadBookIntent.AddSourceAsNewBook(newBook, toc))
                            },
                            // fork：换源时保留「换本地书」入口
                            onReplaceLocal = { localBook, toc, _ ->
                                onIntent(ReadBookIntent.ChangeSource(localBook, toc))
                            },
                        )
                    }
                }

                // Sheets using AppModalBottomSheet are composed unconditionally above
                else -> {}
            }
        }

    }
}

private fun topReaderSheetLayerId(
    layers: List<ReaderSheetLayer>,
    sheetStack: List<ReadBookSheet>,
): Long? {
    val topSheetClass = sheetStack.lastOrNull()?.let { it::class } ?: return null
    return layers.lastOrNull { it.present && it.sheet::class == topSheetClass }?.id
}
