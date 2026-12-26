package io.legado.app.ui.book.knowledge
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import io.legado.app.R
import io.legado.app.data.entities.BookCharacterProfile
import io.legado.app.domain.model.AiReasoningLevel
import io.legado.app.ui.ai.AiModelSwitchSheetAction
import io.legado.app.ui.ai.AiTaskResultSheet
import io.legado.app.ui.ai.label
import io.legado.app.ui.ai.chat.AiThinkingStepsCard
import io.legado.app.ui.widget.components.modalBottomSheet.MarkdownSheet
import io.legado.app.ui.widget.components.modalBottomSheet.SheetAction
import io.legado.app.ui.widget.components.modalBottomSheet.SheetMenuAction
import io.legado.app.ui.ai.chat.ReasoningCard
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.AppFloatingActionButton
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.AppTextField
import io.legado.app.ui.widget.components.button.series.MediumTonalButton
import io.legado.app.ui.widget.components.card.GlassCard
import io.legado.app.ui.widget.components.card.TextCard
import io.legado.app.ui.widget.components.checkBox.CheckboxItem
import io.legado.app.ui.widget.components.icon.AppIcon
import io.legado.app.ui.widget.components.progressIndicator.AppCircularProgressIndicator
import io.legado.app.ui.widget.components.tabRow.AppTabRow
import io.legado.app.ui.widget.components.text.AnimatedTextLine
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.TopBarActionButton
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import io.legado.app.utils.toastOnUi
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BookCharacterListScreen(
    state: CharacterListUiState,
    onIntent: (CharacterListIntent) -> Unit,
    effects: Flow<CharacterListEffect>,
    onBack: () -> Unit,
    onOpenDetail: (characterId: String?) -> Unit,
    onRefresh: () -> Unit,
) {
    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val roleFilterLabels = remember {
        listOf(
            "" to R.string.knowledge_type_all,
            BookCharacterProfile.ROLE_MALE_LEAD to R.string.role_male_lead,
            BookCharacterProfile.ROLE_FEMALE_LEAD to R.string.role_female_lead,
            BookCharacterProfile.ROLE_MALE_SUPPORTING to R.string.role_male_supporting,
            BookCharacterProfile.ROLE_FEMALE_SUPPORTING to R.string.role_female_supporting,
        )
    }
    val tabTitles = roleFilterLabels.map { stringResource(it.second) }
    val selectedTabIndex =
        roleFilterLabels.indexOfFirst { it.first == state.roleFilter }.coerceAtLeast(0)
    LaunchedEffect(effects) {
        effects.collectLatest { effect ->
            when (effect) {
                is CharacterListEffect.OpenCharacterDetail -> onOpenDetail(effect.characterId)
                is CharacterListEffect.ShowToast -> context.toastOnUi(effect.message)
            }
        }
    }
    DisposableEffect(lifecycleOwner, onRefresh) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    AppScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            GlassMediumFlexibleTopAppBar(
                title = stringResource(R.string.book_characters),
                navigationIcon = {
                    TopBarNavigationButton(onClick = onBack)
                },
                actions = {
                    TopBarActionButton(
                        onClick = { onIntent(CharacterListIntent.ShowImportDialog) },
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = stringResource(R.string.character_import),
                    )
                    TopBarActionButton(
                        onClick = { onIntent(CharacterListIntent.OpenAiIdentify) },
                        imageVector = Icons.Default.Person,
                        contentDescription = stringResource(R.string.ai_identify_characters),
                    )
                },
                scrollBehavior = scrollBehavior,
                bottomContent = {
                    AppTabRow(
                        tabTitles = tabTitles,
                        selectedTabIndex = selectedTabIndex,
                        onTabSelected = { index ->
                            onIntent(CharacterListIntent.SetRoleFilter(roleFilterLabels[index].first))
                        }
                    )
                }
            )
        },
        floatingActionButton = {
            AppFloatingActionButton(
                onClick = { onIntent(CharacterListIntent.AddCharacter) },
                icon = Icons.Default.Add,
                tooltipText = stringResource(R.string.add_character),
            )
        },
    ) { paddingValues ->
        if (state.isLoading && state.characters.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) {
                AppCircularProgressIndicator()
            }
        } else {
            CharacterListContent(
                state = state,
                onIntent = onIntent,
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                paddingValues = paddingValues
            )
        }
    }
    CharacterIdentifySheet(state.aiSheet, state.isAiSheetVisible, onIntent)

    if (state.showImportDialog) {
        var importText by remember { mutableStateOf("") }
        AppAlertDialog(
            show = true,
            onDismissRequest = { onIntent(CharacterListIntent.HideImportDialog) },
            title = stringResource(R.string.character_import),
            content = {
                Column {
                    AppText(
                        text = stringResource(R.string.character_import_help_link),
                        style = LegadoTheme.typography.bodySmall,
                        color = LegadoTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .clickable { onIntent(CharacterListIntent.ShowImportHelp) }
                    )
                    AppTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        singleLine = false,
                        maxLines = 15,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 400.dp),
                    )
                }
            },
            confirmText = stringResource(R.string.ok),
            onConfirm = { onIntent(CharacterListIntent.ImportCharacters(importText)) },
            dismissText = stringResource(R.string.cancel),
            onDismiss = { onIntent(CharacterListIntent.HideImportDialog) }
        )
    }

    state.importHelp?.let { help ->
        MarkdownSheet(
            show = true,
            title = stringResource(R.string.character_import),
            content = help,
            onDismissRequest = { onIntent(CharacterListIntent.HideImportHelp) },
        )
    }
}
@Composable
private fun CharacterIdentifySheet(
    sheet: CharacterIdentifySheet?,
    visible: Boolean,
    onIntent: (CharacterListIntent) -> Unit,
) {
    val loading = sheet?.loading == true
    val reasoningLevel = sheet?.reasoningLevel ?: AiReasoningLevel.AUTO
    val reasoningLabels = AiReasoningLevel.entries.map { it.label() }
    val reasoningTitle = stringResource(R.string.ai_thinking_mode)
    // 模型下拉需要它自己的迷你 ViewModel，先拿到声明式操作再拼头部
    val modelAction = AiModelSwitchSheetAction(
        enabled = sheet != null && !loading,
        // 选完模型自动重试，保留 fork 的“换模型即重跑”能力
        onSelected = { onIntent(CharacterListIntent.RunAiIdentify) },
    )
    val endActions = buildList {
        add(modelAction)
        if (sheet != null && sheet.candidates.isNotEmpty()) {
            add(
                SheetAction(
                    onClick = { onIntent(CharacterListIntent.SaveAiCandidates) },
                    contentDescription = stringResource(R.string.ai_identify_characters_save),
                    icon = Icons.Default.Save,
                    enabled = !loading,
                )
            )
        }
    }.toImmutableList()
    AiTaskResultSheet(
        show = visible && sheet != null,
        onDismissRequest = { onIntent(CharacterListIntent.DismissAiIdentify) },
        title = stringResource(R.string.ai_identify_characters),
        // 两个 AI 参数入口收进面板头部：左上是思考档位、右上是模型，都是图标 + 下拉菜单，
        // 正文只保留任务结果，避免每次识别都要先划过两块选择器。
        startSheetActions = persistentListOf(
            SheetAction(
                onClick = { onIntent(CharacterListIntent.RunAiIdentify) },
                icon = Icons.Default.Refresh,
                contentDescription = stringResource(R.string.retry),
                enabled = !loading,
            ),
            SheetAction(
                icon = Icons.Default.Lightbulb,
                contentDescription = "$reasoningTitle · ${reasoningLabels[reasoningLevel.ordinal]}",
                selected = reasoningLevel != AiReasoningLevel.OFF,
                enabled = sheet != null && !loading,
                menu = AiReasoningLevel.entries.mapIndexed { index, level ->
                    SheetMenuAction(
                        id = level.name,
                        label = reasoningLabels[index],
                        checked = level == reasoningLevel,
                        onClick = {
                            onIntent(CharacterListIntent.SetAiIdentifyReasoningLevel(level))
                        },
                    )
                }.toImmutableList(),
            ),
        ),
        endSheetActions = endActions,
    ) {
        when {
            sheet == null -> Unit
            sheet.loading -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (sheet.steps.isEmpty()) {
                    // 步骤尚未产生时显示"思考中"计时头部，避免面板空白
                    ReasoningCard(
                        text = "",
                        isStreaming = true,
                        messageCreatedAt = sheet.startedAt,
                    )
                } else {
                    AiThinkingStepsCard(
                        steps = sheet.steps,
                        isStreaming = true,
                        messageCreatedAt = sheet.startedAt,
                    )
                }
                MediumTonalButton(
                    onClick = { onIntent(CharacterListIntent.CancelAiIdentify) },
                    text = stringResource(R.string.ai_identify_characters_stop),
                )
            }
            sheet.error != null -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedTextLine(
                    sheet.error,
                    color = LegadoTheme.colorScheme.error,
                    // 环境样式偏大，错误提示按正文字号渲染
                    style = LegadoTheme.typography.bodyMedium,
                )
            }
            sheet.candidates.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedTextLine(
                    stringResource(R.string.ai_identify_characters_hint),
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                    style = LegadoTheme.typography.bodyMedium,
                )
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sheet.candidates.forEach { candidate ->
                    CharacterIdentifyCandidateRow(candidate, onIntent)
                }
            }
        }
    }
}

@Composable
private fun CharacterIdentifyCandidateRow(
    candidate: CharacterIdentifyCandidateUi,
    onIntent: (CharacterListIntent) -> Unit,
) {
    val expanded = rememberSaveable(candidate.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CheckboxItem(
            title = candidate.name,
            checked = candidate.selected,
            onCheckedChange = { onIntent(CharacterListIntent.ToggleAiCandidate(candidate.id)) },
        )
        if (candidate.summary.isNotBlank()) {
            // 一段完整简介自然展开：收起时单行省略，展开时全文，避免拆成两块导致间距不一致
            val overflowed = remember(candidate.summary) { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded.value = !expanded.value }
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .animateContentSize(),
                verticalAlignment = Alignment.Top,
            ) {
                AppText(
                    text = candidate.summary,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded.value) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (!expanded.value) overflowed.value = result.hasVisualOverflow
                    },
                    modifier = Modifier.weight(1f),
                )
                if (expanded.value || overflowed.value) {
                    AppIcon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = LegadoTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(if (expanded.value) 180f else 0f),
                    )
                }
            }
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterListContent(
    state: CharacterListUiState,
    onIntent: (CharacterListIntent) -> Unit,
    modifier: Modifier = Modifier,
    paddingValues: PaddingValues
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = adaptiveContentPadding(
            top = paddingValues.calculateTopPadding(),
            bottom = 120.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.characters.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedTextLine(
                        text = stringResource(R.string.character_empty_hint),
                        style = LegadoTheme.typography.bodyMedium,
                        color = LegadoTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(
            items = state.characters,
            key = { it.id },
        ) { character ->
            CharacterListItem(
                character = character,
                onClick = { onIntent(CharacterListIntent.OpenCharacter(character.id)) },
            )
        }
    }
}
@Composable
private fun CharacterListItem(
    character: CharacterListItemUi,
    onClick: () -> Unit,
) {
    val avatarLoadFailed = remember(character.avatarUri) { mutableStateOf(false) }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(LegadoTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (!character.avatarUri.isNullOrBlank() && !avatarLoadFailed.value) {
                    AsyncImage(
                        model = character.avatarUri,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop,
                        onError = { avatarLoadFailed.value = true },
                    )
                } else {
                    AppIcon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = LegadoTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnimatedTextLine(
                        text = character.name,
                        style = LegadoTheme.typography.titleSmall,
                    )
                    if (character.role.isNotBlank()) {
                        val roleLabel = when (character.role) {
                            BookCharacterProfile.ROLE_MALE_LEAD -> stringResource(R.string.role_male_lead)
                            BookCharacterProfile.ROLE_FEMALE_LEAD -> stringResource(R.string.role_female_lead)
                            BookCharacterProfile.ROLE_MALE_SUPPORTING -> stringResource(R.string.role_male_supporting)
                            BookCharacterProfile.ROLE_FEMALE_SUPPORTING -> stringResource(R.string.role_female_supporting)
                            BookCharacterProfile.ROLE_SUPPORTING -> stringResource(R.string.role_supporting)
                            else -> character.role
                        }
                        TextCard(text = roleLabel)
                    }
                }
                if (character.summary.isNotBlank()) {
                    AnimatedTextLine(
                        text = character.summary,
                        style = LegadoTheme.typography.bodySmall,
                        color = LegadoTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}
