package io.legado.app.ui.main.bookshelf

import android.content.ClipData
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.core.ui.bookshelf.BookshelfHeader
import io.legado.app.core.ui.bookshelf.BookshelfHeaderBook
import io.legado.app.core.ui.bookshelf.diagonalBookshelfHeaderHeight
import io.legado.app.core.ui.bookshelf.dimensionalBookshelfHeight
import io.legado.app.core.ui.bookshelf.rememberDiagonalHeaderViewportHeight
import io.legado.app.data.entities.BookGroup
import io.legado.app.data.entities.BookTag
import io.legado.app.domain.model.PrivateUnlockTarget
import io.legado.app.domain.model.settings.BookshelfHeaderStyle
import io.legado.app.help.security.BiometricUnlockLauncher
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.group.GroupEditSheet
import io.legado.app.ui.book.info.GroupSelectSheet
import io.legado.app.ui.main.LocalMainPageIndex
import io.legado.app.ui.main.LocalMainPagerTopBarHost
import io.legado.app.ui.main.MainPagerPageChromeEffect
import io.legado.app.ui.main.MainPagerTopBarHost
import io.legado.app.ui.main.bookCoverSharedElementKey
import io.legado.app.ui.main.shelfShellSharedTransitionOverlay
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.LocalBottomOverlayPadding
import io.legado.app.ui.theme.ProvideAppDensity
import io.legado.app.ui.theme.adaptiveContentPaddingBookshelf
import io.legado.app.ui.theme.adaptiveContentPaddingBookshelfCoverGrid
import io.legado.app.ui.theme.adaptiveHorizontalPadding
import io.legado.app.ui.theme.adaptiveHorizontalPaddingValue
import io.legado.app.ui.theme.bookshelfCoverGridSidePadding
import io.legado.app.ui.theme.extendIntoHorizontalPadding
import io.legado.app.ui.widget.components.AppPullToRefresh
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.PreloadContainerBackgrounds
import io.legado.app.ui.widget.components.AppTextField
import io.legado.app.ui.widget.components.EmptyMessage
import io.legado.app.ui.widget.components.SearchBar
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.button.series.SmallPlainButton
import io.legado.app.ui.widget.components.button.series.SmallToggleButton
import io.legado.app.ui.widget.components.button.series.ToggleStyle
import io.legado.app.ui.widget.components.button.ToggleChip
import io.legado.app.ui.widget.components.card.NormalCard
import io.legado.app.ui.widget.components.card.TextCard
import io.legado.app.ui.widget.components.checkBox.AppCheckbox
import io.legado.app.ui.widget.components.divider.PillHeaderDivider
import io.legado.app.ui.widget.components.filePicker.FilePickerSheet
import io.legado.app.ui.widget.components.icon.AppIcon
import io.legado.app.ui.widget.components.icon.AppIcons
import io.legado.app.ui.widget.components.image.cover.bookshelfSharedCoverSourceId
import io.legado.app.ui.widget.components.importComponents.SourceInputDialog
import io.legado.app.ui.widget.components.lazylist.FastScrollLazyVerticalGrid
import io.legado.app.ui.widget.components.list.TopFloatingStickyItem
import io.legado.app.ui.widget.components.log.AppLogSheet
import io.legado.app.ui.widget.components.menuItem.RoundDropdownMenu
import io.legado.app.ui.widget.components.menuItem.RoundDropdownMenuItem
import io.legado.app.ui.widget.components.privacy.PrivateLockedPage
import io.legado.app.ui.widget.components.privacy.findFragmentActivity
import io.legado.app.ui.widget.components.progressIndicator.AppCircularProgressIndicator
import io.legado.app.ui.widget.components.reorderAccessibility
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarScrollBehavior
import io.legado.app.ui.widget.components.topbar.TopBarActionButton
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

@OptIn(
    ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class,
    ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class,
    ExperimentalAnimationApi::class
)
@Composable
fun BookshelfRouteScreen(
    viewModel: BookshelfViewModel = koinViewModel(),
    scrollToTopRequest: Long = 0L,
    onScrollToTopRequestHandled: (Long) -> Unit = {},
    onBookClick: (BookShelfItem, String?) -> Unit,
    onBookLongClick: (book: BookShelfItem, sharedCoverKey: String?) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateToRemoteImport: () -> Unit,
    onNavigateToLocalImport: () -> Unit,
    onNavigateToCache: (Long) -> Unit,
    onNavigateToSettings: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    readerInSharedTransition: Boolean = false,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val allGroups by viewModel.allGroupsFlow.collectAsStateWithLifecycle()
    val tagColorMap by viewModel.tagColorMapFlow.collectAsStateWithLifecycle()
    val excludedTags by viewModel.excludedTagsFlow.collectAsStateWithLifecycle()
    // 预热书架卡片/容器背景图内存缓存，让滚动回收行和页面返回时同步快路径直接命中，
    // 避免每实例各自异步解码导致的"图案先大再跳正常"和"一块一块卡出来"。
    // 上游的 PostExit 离场快照不采用：本地返回转场已用预排位一段到位方案覆盖同一问题。
    PreloadContainerBackgrounds(
        bookshelfSettings = state.settings,
    )
    BookshelfScreen(
        uiState = state,
        onIntent = viewModel::onIntent,
        effects = viewModel.effects,
        allGroups = allGroups,
        tagColorMap = tagColorMap,
        excludedTags = excludedTags,
        scrollToTopRequest = scrollToTopRequest,
        onScrollToTopRequestHandled = onScrollToTopRequestHandled,
        onBookClick = onBookClick,
        onBookLongClick = onBookLongClick,
        onNavigateToSearch = onNavigateToSearch,
        onNavigateToRemoteImport = onNavigateToRemoteImport,
        onNavigateToLocalImport = onNavigateToLocalImport,
        onNavigateToCache = onNavigateToCache,
        onNavigateToSettings = onNavigateToSettings,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        readerInSharedTransition = readerInSharedTransition,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class,
    ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class,
    ExperimentalAnimationApi::class
)
@Composable
fun BookshelfScreen(
    uiState: BookshelfUiState,
    onIntent: (BookshelfIntent) -> Unit,
    effects: kotlinx.coroutines.flow.Flow<BookshelfEffect>,
    allGroups: List<io.legado.app.data.entities.BookGroup>,
    tagColorMap: Map<String, Long> = emptyMap(),
    excludedTags: List<io.legado.app.data.entities.ExcludedTag> = emptyList(),
    scrollToTopRequest: Long = 0L,
    onScrollToTopRequestHandled: (Long) -> Unit = {},
    onBookClick: (BookShelfItem, String?) -> Unit,
    onBookLongClick: (book: BookShelfItem, sharedCoverKey: String?) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onNavigateToRemoteImport: () -> Unit,
    onNavigateToLocalImport: () -> Unit,
    onNavigateToCache: (Long) -> Unit,
    // 私密功能需要本地密码，未设置时引导去设置页
    onNavigateToSettings: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    readerInSharedTransition: Boolean = false,
) {
    val scope = rememberCoroutineScope()

    ReportDrawnWhen { !uiState.isInitialLoading }

    val clipboardManager = LocalClipboard.current
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    // 资源串在 composable 作用域内解析：LocalContext.current.getString 不感知配置变化，
    // 语言/字体缩放切换后可能拿到过期值（LocalContextGetResourceValueCall）。
    val unlockTitle = stringResource(R.string.private_unlock_title)
    val unlockSubtitle = stringResource(R.string.private_unlock_subtitle)
    val unlockUsePassword = stringResource(R.string.private_unlock_use_password)

    /** 系统生物验证框必须由 FragmentActivity 承载；拿不到宿主就直接用应用内密码 */
    fun launchBiometricUnlock(target: PrivateUnlockTarget) {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.PrivatePassword(target)))
            return
        }
        BiometricUnlockLauncher.launch(
            activity = activity,
            title = unlockTitle,
            subtitle = unlockSubtitle,
            negativeButtonText = unlockUsePassword,
            onPassword = { password ->
                onIntent(BookshelfIntent.UnlockPrivateWithBiometricPassword(target, password))
            },
            onFallback = {
                onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.PrivatePassword(target)))
            },
            onError = { message ->
                scope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }

    /**
     * 点击脱敏的私密书籍：等同于点了一次"验证"。
     *
     * 验证通过后由 ViewModel 打开阅读，而不是在这里直接调 onBookClick——解锁是异步的，
     * 要等列表重新包含这本书再打开，否则事件会早于状态更新而丢失。
     */
    val requestBookUnlock: (String) -> Unit = { bookUrl ->
        onIntent(BookshelfIntent.RequestPrivateUnlock(PrivateUnlockTarget.Book(bookUrl)))
    }

    /**
     * 打开书籍的统一出口。
     *
     * 不在这里撤销授权：撤销的所有权已经移到阅读器入口的私密闸门——
     * 它是"授权存活到离开阅读器为止"的唯一事实来源。在这里提前撤销会让紧随其后的
     * 闸门把刚验证过的用户再拦一次。
     */
    val openBook: (BookShelfItem, String?) -> Unit = { book, sharedCoverKey ->
        onBookClick(book, sharedCoverKey)
    }

    LaunchedEffect(Unit) {
        effects.collect { effect ->
            when (effect) {
                is BookshelfEffect.ShowSnackbar -> {
                    val result = snackbarHostState.showSnackbar(
                        message = effect.message,
                        actionLabel = effect.actionLabel,
                        withDismissAction = true
                    )
                    if (result == SnackbarResult.ActionPerformed && effect.url != null) {
                        clipboardManager.setClipEntry(
                            ClipEntry(
                                ClipData.newPlainText(
                                    "url",
                                    effect.url
                                )
                            )
                        )
                    }
                }

                is BookshelfEffect.RequestBiometricUnlock -> launchBiometricUnlock(effect.target)

                BookshelfEffect.NavigateToLocalPasswordSettings -> onNavigateToSettings()
            }
        }
    }

    // 解锁是"一致性关键"的动作：等这本书不再是锁定态、且重新出现在列表里之后再打开，
    // 否则事件会早于状态更新而丢失。
    //
    // 两个坑都在 key 与判定上：
    // 1. privateAccess 必须进 key。"每次都要验证"频率下，验证成功只把目标写进
    //    grantedBookUrls，列表内容一眼不变——只拿列表当 key 的话这次授权压根不会触发重启；
    // 2. 判定用"这本书还锁不锁"而不是 privateAccess.isUnlocked，后者的只在
    //    "本次进程验证一次"频率下才置位，用它当门槛会让"每次都要验证"的用户永远打不开。
    LaunchedEffect(
        uiState.pendingOpenBookUrl,
        uiState.privateAccess,
        uiState.items,
        uiState.visibleGroupBooks
    ) {
        val url = uiState.pendingOpenBookUrl ?: return@LaunchedEffect
        val bookUi = uiState.items.firstOrNull { it.book.bookUrl == url }
            ?: uiState.visibleGroupBooks[uiState.selectedGroupId]
                ?.firstOrNull { it.book.bookUrl == url }
            ?: return@LaunchedEffect
        if (uiState.isBookLocked(bookUi)) return@LaunchedEffect
        onIntent(BookshelfIntent.ConsumePendingOpenBook)
        openBook(bookUi.book, null)
    }

    LaunchedEffect(uiState.pendingUploadUrl) {
        val url = uiState.pendingUploadUrl ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "上传成功: $url",
            actionLabel = "复制链接",
            withDismissAction = true,
        )
        if (result == SnackbarResult.ActionPerformed) {
            clipboardManager.setClipEntry(
                ClipEntry(ClipData.newPlainText("url", url))
            )
        }
        onIntent(BookshelfIntent.UploadResultConsumed)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let {
                val groupId = uiState.groups.getOrNull(uiState.selectedGroupIndex)?.groupId ?: -1L
                onIntent(BookshelfIntent.ImportFromUri(it, groupId))
            }
        }
    )

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { uri ->
            uri?.let { onIntent(BookshelfIntent.ExportToUri(it, uiState.items)) }
        }
    )

    val activeOverlay = uiState.activeOverlay
    val showGroupMenu = activeOverlay == BookshelfOverlay.GroupMenu
    val isEditMode = uiState.isEditMode
    val selectedBookUrls = uiState.selectedBookUrls
    val selectedItems = remember(uiState.items, selectedBookUrls) {
        uiState.items.filter { it.book.bookUrl in selectedBookUrls }
    }
    val hasSeriesActions = selectedItems.size >= 2 ||
            selectedItems.any { !it.book.seriesId.isNullOrBlank() }
    val isInFolderRoot = uiState.isInFolderRoot
    val bookGroupStyle = uiState.bookGroupStyle
    val tagFilterExpanded = uiState.settings.bookshelfTagFilterExpanded

    val transitionState = remember { SeekableTransitionState(isInFolderRoot) }
    val folderTransition = rememberTransition(transitionState, label = "FolderTransition")
    LaunchedEffect(isInFolderRoot) {
        if (transitionState.targetState != isInFolderRoot) {
            transitionState.animateTo(isInFolderRoot)
        }
    }

    val groupOrderKey = remember(uiState.groups) { uiState.groups.map { it.groupId } }
    val pagerState = key(groupOrderKey) {
        rememberPagerState(
            initialPage = uiState.selectedGroupIndex.coerceAtLeast(0),
            pageCount = { uiState.groups.size }
        )
    }
    val folderGridState = rememberLazyGridState()
    val standaloneSearchGridState = rememberLazyGridState()
    val groupGridStates = mutableMapOf<Long, LazyGridState>()
    uiState.groups.forEach { group ->
        key(group.groupId) {
            groupGridStates[group.groupId] = rememberLazyGridState()
        }
    }
    var revealHeaderForGroup by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(revealHeaderForGroup, uiState.settings.headerStyle) {
        val groupId = revealHeaderForGroup ?: return@LaunchedEffect
        if (uiState.settings.headerStyle == BookshelfHeaderStyle.Hidden) return@LaunchedEffect
        val grid = groupGridStates[groupId]
        if (grid != null && grid.firstVisibleItemIndex <= 1 && grid.firstVisibleItemScrollOffset == 0) {
            grid.requestScrollToItem(0)
        }
        revealHeaderForGroup = null
    }
    val latestGroups by rememberUpdatedState(uiState.groups)
    val latestSelectedGroupId by rememberUpdatedState(uiState.selectedGroupId)

    LaunchedEffect(uiState.selectedGroupIndex, uiState.groups.size) {
        if (uiState.groups.isNotEmpty()
            && uiState.selectedGroupIndex in uiState.groups.indices
            && pagerState.currentPage != uiState.selectedGroupIndex
        ) {
            pagerState.scrollToPage(uiState.selectedGroupIndex)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val groups = latestGroups
                if (groups.isNotEmpty() && page in groups.indices) {
                    val targetGroupId = groups[page].groupId
                    if (latestSelectedGroupId != targetGroupId) {
                        onIntent(BookshelfIntent.ChangeGroup(targetGroupId))
                    }
                }
            }
    }

    val currentTabGroupId =
        uiState.groups.getOrNull(pagerState.settledPage)?.groupId ?: BookGroup.IdAll
    val searchGroupExists = uiState.allGroups.any { it.groupId == uiState.selectedGroupId }
    val currentGroupId = if (uiState.isSearch && searchGroupExists) {
        uiState.selectedGroupId
    } else {
        currentTabGroupId
    }
    val isUsingStandaloneSearchGroup =
        uiState.isSearch && uiState.groups.none { it.groupId == currentGroupId }
    val isShowingFolderRoot =
        bookGroupStyle == 2 && isInFolderRoot && !isUsingStandaloneSearchGroup
    LaunchedEffect(scrollToTopRequest) {
        if (scrollToTopRequest > 0L) {
            val targetGridState = when {
                isShowingFolderRoot -> folderGridState
                isUsingStandaloneSearchGroup -> standaloneSearchGridState
                else -> groupGridStates[currentGroupId]
            }
            try {
                targetGridState?.animateScrollToItem(0)
            } finally {
                onScrollToTopRequestHandled(scrollToTopRequest)
            }
        }
    }
    val currentGroupBookCount = uiState.currentGroupBookCount

    val clearSelection = {
        onIntent(BookshelfIntent.ClearSelection)
    }
    val exitEditMode = {
        onIntent(BookshelfIntent.ExitEditMode)
    }
    val toggleEditMode = {
        onIntent(BookshelfIntent.ToggleEditMode)
    }
    val toggleBookSelection: (String) -> Unit = { bookUrl ->
        onIntent(BookshelfIntent.ToggleBookSelection(bookUrl))
    }

    // 必须用 settledPage：currentPage 在滑动过程中每帧都变，当 key 会让整个书架页逐帧重组，
    // 且 fling 期间对每个中间页重复派发一次 ClearSelection（同文件 433/447/922 行均用 settledPage）
    LaunchedEffect(pagerState.settledPage, isInFolderRoot) {
        clearSelection()
    }

    BackHandler(enabled = isEditMode) {
        if (selectedBookUrls.isNotEmpty()) {
            clearSelection()
        } else {
            exitEditMode()
        }
    }

    val currentGroupName = uiState.currentGroupName

    PredictiveBackHandler(enabled = bookGroupStyle == 2 && !isInFolderRoot && !isEditMode) { progress ->
        try {
            progress.collect { backEvent ->
                transitionState.seekTo(backEvent.progress, targetState = true)
            }
            onIntent(BookshelfIntent.SetInFolderRoot(true))
            transitionState.animateTo(true)
        } catch (e: CancellationException) {
            transitionState.animateTo(false)
        }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val bookshelfFolderLayoutMode = if (isLandscape) {
        uiState.settings.bookshelfFolderLayoutModeLandscape
    } else {
        uiState.settings.bookshelfFolderLayoutModePortrait
    }
    val bookshelfFolderLayoutGrid = if (isLandscape) {
        uiState.settings.bookshelfFolderLayoutGridLandscape
    } else {
        uiState.settings.bookshelfFolderLayoutGridPortrait
    }
    val bookshelfFolderLayoutList = if (isLandscape) {
        uiState.settings.bookshelfFolderLayoutListLandscape
    } else {
        uiState.settings.bookshelfFolderLayoutListPortrait
    }
    val currentMenuGroupId =
        if (uiState.isSearch) uiState.selectedGroupId else currentTabGroupId
    val editStickySummary = if (uiState.isEditMode) {
        BookshelfEditStickySummary(
            selectedCount = uiState.selectedBookUrls.size,
            currentGroupTotalCount = currentGroupBookCount,
            groupName = currentGroupName,
            showGroupName = uiState.bookGroupStyle != 0
        )
    } else {
        null
    }

    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()
    val pagerTopBarHost = LocalMainPagerTopBarHost.current
    val bottomOverlayPadding = LocalBottomOverlayPadding.current
    val mainPageIndex = LocalMainPageIndex.current
    var showTopBarMenu by remember { mutableStateOf(false) }
    var showEditMenu by remember { mutableStateOf(false) }
    val toggleShelfFilter = {
        toggleBookshelfFilter(
            isSearch = uiState.isSearch,
            selectedGroupId = uiState.selectedGroupId,
            currentTabGroupId = currentTabGroupId,
            onIntent = onIntent,
        )
    }
    val onSearchClick = {
        if (uiState.settings.bookshelfSearchActionDirectToSearch) {
            onNavigateToSearch(uiState.searchKey.trim())
        } else {
            toggleShelfFilter()
        }
    }
    val onSearchLongClick = {
        if (uiState.settings.bookshelfSearchActionDirectToSearch) {
            toggleShelfFilter()
        } else {
            onNavigateToSearch(uiState.searchKey.trim())
        }
    }

    AppScaffold(
        modifier = if (pagerTopBarHost != null) {
            Modifier
        } else {
            Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
        },
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .padding(bottom = 72.dp)
            )
        },
        topBar = {
            Box(
                modifier = Modifier.shelfShellSharedTransitionOverlay(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    readerInSharedTransition = readerInSharedTransition,
                )
            ) {
            BookshelfTopBar(
                uiState = uiState,
                pagerTopBarHost = pagerTopBarHost,
                pageIndex = mainPageIndex,
                scrollBehavior = scrollBehavior,
                onSearchClick = onSearchClick,
                onSearchLongClick = onSearchLongClick,
                onSearchQueryChange = { onIntent(BookshelfIntent.SetSearchKey(it)) },
                onSearchSubmit = { rawQuery ->
                    rawQuery.trim()
                        .takeIf { it.isNotEmpty() }
                        ?.let(onNavigateToSearch)
                },
                onClearSearch = { onIntent(BookshelfIntent.SetSearchKey("")) },
                onExitEditMode = exitEditMode,
                actions = {
                    AnimatedVisibility(visible = isEditMode) {
                        TopBarActionButton(
                            onClick = { onIntent(BookshelfIntent.SelectAllVisible) },
                            imageVector = Icons.Default.SelectAll,
                            contentDescription = stringResource(R.string.select_all)
                        )
                    }
                    AnimatedVisibility(visible = isEditMode) {
                        TopBarActionButton(
                            onClick = { onIntent(BookshelfIntent.InvertVisibleSelection) },
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.revert_selection)
                        )
                    }
                    AnimatedVisibility(visible = isEditMode) {
                        TopBarActionButton(
                            onClick = {
                                if (selectedBookUrls.isNotEmpty()) {
                                    onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.BatchDownloadConfirmDialog))
                                }
                            },
                            imageVector = Icons.Default.Download,
                            contentDescription = stringResource(R.string.action_download)
                        )
                    }
                    AnimatedVisibility(visible = isEditMode) {
                        TopBarActionButton(
                            onClick = {
                                if (selectedBookUrls.isNotEmpty()) {
                                    onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.GroupSelectSheet))
                                }
                            },
                            imageVector = Icons.Default.Bookmarks,
                            contentDescription = stringResource(R.string.move_to_group)
                        )
                    }
                    AnimatedVisibility(visible = isEditMode && uiState.privateAccess.hasPassword) {
                        val selected = uiState.items.filter { it.book.bookUrl in selectedBookUrls }
                        val targetPrivate = selected.none { it.isPrivate }
                        TopBarActionButton(
                            onClick = {
                                if (selectedBookUrls.isNotEmpty()) {
                                    onIntent(
                                        BookshelfIntent.SetBooksPrivate(
                                            selectedBookUrls,
                                            targetPrivate
                                        )
                                    )
                                }
                            },
                            imageVector = Icons.Default.Lock,
                            contentDescription = stringResource(
                                if (targetPrivate) {
                                    R.string.private_mark_book
                                } else {
                                    R.string.private_unmark_book
                                }
                            )
                        )
                    }

                    AnimatedVisibility(visible = isEditMode) {
                        TopBarActionButton(
                            onClick = {
                                if (selectedBookUrls.isNotEmpty()) {
                                    onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.DeleteBooksConfirmDialog))
                                }
                            },
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete_selected)
                        )
                    }

                    if (isEditMode && hasSeriesActions) {
                        Box {
                            TopBarActionButton(
                                onClick = { showEditMenu = true },
                                imageVector = AppIcons.MoreVert,
                                contentDescription = stringResource(R.string.more_menu)
                            )
                            RoundDropdownMenu(
                                expanded = showEditMenu,
                                onDismissRequest = { showEditMenu = false }
                            ) { dismiss ->
                                if (selectedItems.size >= 2) {
                                    RoundDropdownMenuItem(
                                        text = stringResource(R.string.bookshelf_series_create),
                                        onClick = {
                                            // 按当前书架顺序收纳，列表顺序即系列卷序
                                            onIntent(
                                                BookshelfIntent.ShowOverlay(
                                                    BookshelfOverlay.SeriesCreate(
                                                        selectedItems.map { it.book.bookUrl }
                                                    )
                                                )
                                            )
                                            dismiss()
                                        }
                                    )
                                }
                                if (selectedItems.any { !it.book.seriesId.isNullOrBlank() }) {
                                    RoundDropdownMenuItem(
                                        text = stringResource(R.string.bookshelf_series_remove),
                                        onClick = {
                                            onIntent(
                                                BookshelfIntent.RemoveBooksFromSeries(selectedBookUrls)
                                            )
                                            dismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (!isEditMode) {
                        Box {
                            TopBarActionButton(
                                onClick = { showTopBarMenu = true },
                                imageVector = AppIcons.MoreVert,
                                contentDescription = stringResource(R.string.more_menu)
                            )
                            RoundDropdownMenu(
                                expanded = showTopBarMenu,
                                onDismissRequest = { showTopBarMenu = false }
                            ) { dismiss ->
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.add_remote_book),
                                    onClick = { onNavigateToRemoteImport(); dismiss() },
                                    leadingIcon = { AppIcon(Icons.Default.Wifi, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.book_local),
                                    onClick = { onNavigateToLocalImport(); dismiss() },
                                    leadingIcon = { AppIcon(Icons.Default.Save, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.update_toc),
                                    onClick = {
                                        onIntent(BookshelfIntent.RefreshToc(uiState.items))
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.Refresh, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.layout_setting),
                                    onClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.ConfigSheet))
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.GridView, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.group_manage),
                                    onClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.GroupManageSheet))
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Outlined.ViewCarousel, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.add_url),
                                    onClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.AddUrlDialog))
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.Link, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.bookshelf_duplicate_scan),
                                    onClick = {
                                        onIntent(
                                            BookshelfIntent.ShowOverlay(
                                                BookshelfOverlay.DuplicateScanSheet
                                            )
                                        )
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.Search, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.selection_mode),
                                    onClick = {
                                        toggleEditMode()
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.Edit, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.bookshelf_management),
                                    onClick = {
                                        val groupId =
                                            uiState.groups.getOrNull(uiState.selectedGroupIndex)?.groupId
                                                ?: -1L
                                        onNavigateToCache(groupId)
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.Bookmarks, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.export_bookshelf),
                                    onClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.ExportSheet))
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.UploadFile, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.import_bookshelf),
                                    onClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.ImportSheet))
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.CloudDownload, null) }
                                )
                                RoundDropdownMenuItem(
                                    text = stringResource(R.string.log),
                                    onClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.LogSheet))
                                        dismiss()
                                    },
                                    leadingIcon = { AppIcon(Icons.Default.History, null) }
                                )
                            }
                        }
                    }
                },
                bottomContent = {
                    if (bookGroupStyle == 0 && uiState.groups.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val selectedTabIndex =
                                pagerState.currentPage.coerceIn(0, uiState.groups.size - 1)
                            val tabTitles = remember(uiState.groups) {
                                uiState.groups.map { it.groupName }
                            }

                            // 分组标签行的 16dp 视口边距、24dp 标签间距、指示器对齐
                            // 全部由组件内部处理，外层不要再加水平 padding
                            val showExpandButton = uiState.settings.shouldShowExpandButton
                            BookshelfGroupTabRow(
                                tabTitles = tabTitles,
                                selectedTabIndex = selectedTabIndex,
                                onTabSelected = { index ->
                                    scope.launch { pagerState.animateScrollToPage(index) }
                                },
                                hasTrailingButton = showExpandButton,
                                modifier = Modifier.weight(1f)
                            )

                            if (showExpandButton) {
                                Box(
                                    modifier = Modifier.padding(
                                        end = adaptiveHorizontalPaddingValue()
                                    )
                                ) {
                                    SmallToggleButton(
                                        checked = showGroupMenu,
                                        onCheckedChange = {
                                            if (it) {
                                                onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.GroupMenu))
                                            } else {
                                                onIntent(BookshelfIntent.DismissOverlay)
                                            }
                                        },
                                        onLongClick = {
                                            if (uiState.settings.showBookshelfTagFilter
                                                && uiState.bookshelfTags.isNotEmpty()
                                                && !uiState.isSearch
                                            ) {
                                                onIntent(BookshelfIntent.ToggleTagFilterExpanded)
                                            }
                                        },
                                        style = ToggleStyle.Outlined,
                                        icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                                        contentDescription = stringResource(R.string.group_manage)
                                    )
                                    RoundDropdownMenu(
                                        expanded = showGroupMenu,
                                        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) }
                                    ) { dismiss ->
                                        uiState.groups.forEachIndexed { index, group ->
                                            RoundDropdownMenuItem(
                                                text = group.groupName,
                                                onClick = {
                                                    if (uiState.isSearch) {
                                                        onIntent(BookshelfIntent.ChangeGroup(group.groupId))
                                                    }
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(
                                                            index
                                                        )
                                                    }
                                                    dismiss()
                                                },
                                                trailingIcon = {
                                                    val isSelected = if (uiState.isSearch) {
                                                        uiState.selectedGroupId == group.groupId
                                                    } else {
                                                        selectedTabIndex == index
                                                    }
                                                    if (isSelected) {
                                                        AppIcon(
                                                            Icons.Default.Check,
                                                            null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            )
                                        }

                                        if (uiState.isSearch) {
                                            val allGroup = uiState.allGroups.firstOrNull {
                                                it.groupId == BookGroup.IdAll
                                            }
                                            val hiddenGroups = uiState.allGroups.filter {
                                                !it.show && it.groupId != BookGroup.IdAll
                                            }

                                            if (allGroup != null || hiddenGroups.isNotEmpty()) {
                                                PillHeaderDivider(
                                                    title = "${stringResource(R.string.all)} / ${
                                                        stringResource(
                                                            R.string.hide
                                                        )
                                                    }"
                                                )

                                                allGroup?.let { group ->
                                                    RoundDropdownMenuItem(
                                                        text = group.groupName,
                                                        onClick = {
                                                            onIntent(BookshelfIntent.ChangeGroup(group.groupId))
                                                            dismiss()
                                                        },
                                                        trailingIcon = {
                                                            if (uiState.selectedGroupId == group.groupId) {
                                                                AppIcon(
                                                                    Icons.Default.Check,
                                                                    null,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    )
                                                }

                                                hiddenGroups.forEach { group ->
                                                    RoundDropdownMenuItem(
                                                        text = group.groupName,
                                                        onClick = {
                                                            onIntent(BookshelfIntent.ChangeGroup(group.groupId))
                                                            dismiss()
                                                        },
                                                        trailingIcon = {
                                                            if (uiState.selectedGroupId == group.groupId) {
                                                                AppIcon(
                                                                    Icons.Default.Check,
                                                                    null,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }


                        }
                    }

                    // 标签筛选行（仅 Tab 模式且开启标签筛选时显示，搜索模式下不显示）
                    val showTagFilter = uiState.settings.showBookshelfTagFilter
                        && bookGroupStyle == 0
                        && uiState.bookshelfTags.isNotEmpty()
                        && !uiState.isSearch
                    AnimatedVisibility(
                        visible = showTagFilter && tagFilterExpanded,
                        modifier = Modifier.padding(horizontal = adaptiveHorizontalPaddingValue())
                    ) {
                        TagFilterRow(
                            tags = uiState.bookshelfTags,
                            selectedTagIds = uiState.selectedTagIds,
                            onTagClick = { tagId ->
                                onIntent(BookshelfIntent.ToggleTagSelection(tagId))
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            )
            }
        }
    ) { paddingValues ->
        val currentGroup = if (uiState.isSearch) {
            uiState.allGroups.firstOrNull { it.groupId == currentGroupId }
        } else {
            uiState.groups.getOrNull(pagerState.settledPage)
        }
        val pullToRefreshEnabled = (currentGroup?.enableRefresh ?: true) && !isEditMode

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pagePadding = adaptiveContentPaddingBookshelfCoverGrid(
                top = paddingValues.calculateTopPadding(),
                bottom = bookshelfPageBottomPadding(uiState.useRaisedBottomInset, bottomOverlayPadding),
            )
            val diagonalViewportHeight = rememberDiagonalHeaderViewportHeight(
                maxHeight - pagePadding.calculateTopPadding(),
            ) - pagePadding.calculateBottomPadding()
            AppPullToRefresh(
                isRefreshing = uiState.isRefreshing,
                onRefresh = { onIntent(BookshelfIntent.RefreshBooks(uiState.items)) },
                enabled = pullToRefreshEnabled,
                topPadding = paddingValues.calculateTopPadding(),
                scrollBehavior = if (pagerTopBarHost != null) null else scrollBehavior
            ) {
                folderTransition.AnimatedContent(
                transitionSpec = {
                    val easing = FastOutSlowInEasing
                    val duration = 480
                    if (targetState) {
                        (fadeIn(animationSpec = tween(duration, easing = easing)) +
                                scaleIn(
                                    initialScale = 1.2f,
                                    animationSpec = tween(duration, easing = easing)
                                ))
                            .togetherWith(fadeOut(animationSpec = tween(duration, easing = easing)) +
                                    scaleOut(
                                        targetScale = 0.8f,
                                        animationSpec = tween(duration, easing = easing)
                                    )
                            )
                    } else {
                        (fadeIn(animationSpec = tween(duration, easing = easing)) +
                                scaleIn(
                                    initialScale = 0.8f,
                                    animationSpec = tween(duration, easing = easing)
                                ))
                            .togetherWith(fadeOut(animationSpec = tween(duration, easing = easing)) +
                                    scaleOut(
                                        targetScale = 1.2f,
                                        animationSpec = tween(duration, easing = easing)
                                    )
                            )
                    }
                }
            ) { isRoot ->
                if (uiState.groups.isEmpty() && !uiState.isSearch) {
                    if (!uiState.isInitialLoading) {
                        EmptyMessage(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    top = paddingValues.calculateTopPadding(),
                                    bottom = 120.dp
                                ),
                            messageResId = R.string.bookshelf_empty
                        )
                    }
                } else if (bookGroupStyle == 2 && isRoot && !isUsingStandaloneSearchGroup) {
                    val folderColumns =
                        if (bookshelfFolderLayoutMode == 0) bookshelfFolderLayoutList else bookshelfFolderLayoutGrid
                    val isGridMode = bookshelfFolderLayoutMode != 0
                    // 分组网格与书籍网格共用同一套尺寸开关，避免同一开关在两层页面表现不一致
                    val folderImmersive = isGridMode && uiState.settings.gridImmersiveActive
                    val folderSpacing = if (folderImmersive) 1.dp else 8.dp
                    val folderCells = if (isGridMode && !uiState.settings.bookshelfGridFixedColumns) {
                        GridCells.Adaptive(
                            minSize = (uiState.settings.bookshelfGridCoverWidth +
                                    if (folderImmersive) 0 else 8).dp
                        )
                    } else {
                        GridCells.Fixed(folderColumns.coerceAtLeast(1))
                    }
                    FastScrollLazyVerticalGrid(
                        columns = folderCells,
                        state = folderGridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                with(sharedTransitionScope) {
                                    if (this != null) Modifier.skipToLookaheadSize() else Modifier
                                }
                            ),
                        contentPadding = adaptiveContentPaddingBookshelf(
                            top = paddingValues.calculateTopPadding(),
                            bottom = (if (uiState.useRaisedBottomInset) 120.dp else 8.dp)
                                .coerceAtLeast(bottomOverlayPadding),
                            horizontal = if (folderImmersive) 0.dp else 4.dp,
                            edgeToEdge = folderImmersive,
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (isGridMode) folderSpacing else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (isGridMode) folderSpacing else 0.dp),
                        showFastScroll = uiState.settings.showBookshelfFastScroller
                    ) {
                        itemsIndexed(
                            uiState.groups,
                            key = { _, it -> it.groupId }) { index, group ->
                            // 私密分组在文件夹根目录也不露出预览封面与书籍数量
                            val groupLocked = uiState.isGroupLocked(group)
                            val countText = if (uiState.settings.showBookCount && !groupLocked) {
                                uiState.groupBookCounts[group.groupId]?.let {
                                    stringResource(R.string.book_count, it)
                                }
                            } else {
                                null
                            }
                            val previewBooks = if (groupLocked) {
                                emptyList()
                            } else {
                                uiState.groupPreviews[group.groupId] ?: emptyList()
                            }
                            if (bookshelfFolderLayoutMode == 0) {
                                BookGroupItemList(
                                    settings = uiState.settings,
                                    group = group,
                                    previewBooks = previewBooks,
                                    countText = countText,
                                    isCompact = uiState.settings.bookshelfLayoutCompact,
                                    titleMaxLines = uiState.settings.bookshelfTitleMaxLines,
                                    coverShadow = uiState.settings.bookshelfCoverShadow,
                                    onClick = {
                                        scope.launch { pagerState.scrollToPage(index) }
                                        onIntent(BookshelfIntent.SetInFolderRoot(false))
                                    },
                                    onLongClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.GroupEditSheet(group.groupId)))
                                    },
                                    onBookClick = { book -> openBook(book, null) }
                                )
                            } else {
                                BookGroupItemGrid(
                                    settings = uiState.settings,
                                    group = group,
                                    previewBooks = previewBooks,
                                    countText = countText,
                                    gridStyle = uiState.settings.bookshelfGridLayout,
                                    immersive = folderImmersive,
                                    titleSmallFont = uiState.settings.bookshelfTitleSmallFont,
                                    titleCenter = uiState.settings.bookshelfTitleCenter,
                                    titleMaxLines = uiState.settings.bookshelfTitleMaxLines,
                                    coverShadow = uiState.settings.bookshelfCoverShadow,
                                    onClick = {
                                        scope.launch { pagerState.scrollToPage(index) }
                                        onIntent(BookshelfIntent.SetInFolderRoot(false))
                                    },
                                    onLongClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.GroupEditSheet(group.groupId)))
                                    }
                                )
                            }
                        }
                    }
                } else {
                    // 注意：锁定态只替换"某个分组自己的内容区"，不能替换整个分页容器，
                    // 否则用户会被卡在锁定页里、连相邻分组都切不过去。
                    if (isUsingStandaloneSearchGroup) {
                        if (uiState.selectedGroupLocked) {
                            PrivateGroupLockedPage(
                                groupId = uiState.selectedGroupId,
                                uiState = uiState,
                                onIntent = onIntent,
                            )
                        } else {
                            BookshelfPage(
                                gridState = standaloneSearchGridState,
                                paddingValues = paddingValues,
                                bottomOverlayPadding = bottomOverlayPadding,
                                diagonalViewportHeight = diagonalViewportHeight,
                                books = rememberBooksHeldDuringEnter(
                                    snapshotKey = "search:$currentGroupId",
                                    gridState = standaloneSearchGridState,
                                    books = uiState.items,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    // 搜索结果列表不记录开书提示、也永不预排：等同上游
                                    predictMoveToFrontOnReturn = false,
                                ),
                                uiState = uiState,
                                selectedBookUrls = selectedBookUrls,
                                canReorderBooks = false,
                                onToggleBookSelection = { toggleBookSelection(it.book.bookUrl) },
                                draggingBooks = null,
                                pendingSavedBooks = null,
                                onDragStarted = {},
                                onMoveBook = { _, _, _ -> },
                                onDragFinished = {},
                                onGlobalSearch = { onNavigateToSearch(uiState.searchKey.trim()) },
                                // 搜索结果不会因阅读而重排：滑下去点书就不挂封面转场，
                                // 走普通页面转场（挂了就找不到稳定的终点格子）。
                                onBookClick = { book, coverKey ->
                                    val atTop = isBookshelfGridAtTop(standaloneSearchGridState)
                                    onBookClick(book, coverKey.takeIf { atTop })
                                },
                                onSeriesRename = {
                                    onIntent(
                                        BookshelfIntent.ShowOverlay(
                                            BookshelfOverlay.SeriesRename(it)
                                        )
                                    )
                                },
                                onSeriesManage = { urls ->
                                    onIntent(BookshelfIntent.EditSeries(urls))
                                },
                                onSeriesSetCover = { name, cover ->
                                    onIntent(BookshelfIntent.SetSeriesCover(name, cover))
                                },
                                onSeriesExpandChange = { name ->
                                    onIntent(BookshelfIntent.SetExpandedSeries(name))
                                },
                                onSeriesDissolve = { name, count ->
                                    onIntent(
                                        BookshelfIntent.ShowOverlay(
                                            BookshelfOverlay.SeriesDissolve(name, count)
                                        )
                                    )
                                },
                                onLockedBookClick = requestBookUnlock,
                                onBookLongClick = onBookLongClick,
                                isCurrentPage = true,
                                sharedCoverGroupId = currentGroupId,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                tagColorMap = tagColorMap,
                                excludedTags = excludedTags,
                            )
                        }
                    } else {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    with(sharedTransitionScope) {
                                        if (this != null) Modifier.skipToLookaheadSize() else Modifier
                                    }
                                ),
                            beyondViewportPageCount = 0,
                            key = { if (it < uiState.groups.size) uiState.groups[it].groupId else it }
                        ) { pageIndex ->
                            val group = uiState.groups.getOrNull(pageIndex)
                            if (group != null) {
                                val isSelectedGroup = group.groupId == uiState.selectedGroupId
                                val groupEffectiveSort = group.bookSort.takeIf { it >= 0 }
                                    ?: uiState.bookshelfSort
                                // "按最近阅读"（else 分支）和"按最近阅读/更新"（4）都以阅读时间倒序为准，
                                // 刚读过的书返回后必然落第 1 格：返程转场可以按最终顺序预排位，
                                // 必要时再把列表拉回顶部让第 1 格进屏。
                                // 这一个判定同时管两件事——返回时要不要接管列表顺序，
                                // 以及点击时要不要挂封面 sharedBounds。
                                val predictMoveToFrontOnReturn =
                                    (groupEffectiveSort == 4 ||
                                            groupEffectiveSort !in 1..5) &&
                                            uiState.bookshelfSortOrder == 1
                                val groupGridState = groupGridStates.getValue(group.groupId)
                                val books = rememberBooksHeldDuringEnter(
                                    snapshotKey = "group:${group.groupId}",
                                    gridState = groupGridState,
                                    books = uiState.visibleGroupBooks[group.groupId]
                                        ?: persistentListOf(),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    predictMoveToFrontOnReturn = predictMoveToFrontOnReturn,
                                )
                                val canReorderBooks = isEditMode &&
                                        !uiState.isSearch &&
                                        groupEffectiveSort == 3 &&
                                        isSelectedGroup
                                if (uiState.isGroupLocked(group)) {
                                    PrivateGroupLockedPage(
                                        groupId = group.groupId,
                                        uiState = uiState,
                                        onIntent = onIntent,
                                    )
                                } else {
                                    BookshelfPage(
                                        gridState = groupGridState,
                                        paddingValues = paddingValues,
                                        bottomOverlayPadding = bottomOverlayPadding,
                                        diagonalViewportHeight = diagonalViewportHeight,
                                        books = books,
                                        uiState = uiState,
                                        selectedBookUrls = selectedBookUrls,
                                        canReorderBooks = canReorderBooks,
                                        onToggleBookSelection = {
                                            toggleBookSelection(it.book.bookUrl)
                                        },
                                        draggingBooks = if (isSelectedGroup) {
                                            uiState.draggingBooks
                                        } else {
                                            null
                                        },
                                        pendingSavedBooks = if (isSelectedGroup) {
                                            uiState.pendingSavedBooks
                                        } else {
                                            null
                                        },
                                        onDragStarted = {
                                            if (isSelectedGroup) {
                                                onIntent(BookshelfIntent.StartDragging(it))
                                            }
                                        },
                                        onMoveBook = { from, to, currentBooks ->
                                            if (isSelectedGroup) {
                                                onIntent(
                                                    BookshelfIntent.MoveDragging(
                                                        from,
                                                        to,
                                                        currentBooks
                                                    )
                                                )
                                            }
                                        },
                                        onDragFinished = {
                                            if (isSelectedGroup) {
                                                onIntent(BookshelfIntent.FinishDragging)
                                            }
                                        },
                                        onGlobalSearch = {
                                            onNavigateToSearch(uiState.searchKey.trim())
                                        },
                                        onBookClick = { book, coverKey ->
                                            // 记录本次开书（书名/是否接管转场/推进戳/当时顺序），
                                            // 供返回转场冻结并预排位。同一个判定也决定这次
                                            // 开书挂不挂封面转场：拿不到稳定终点格子就不挂。
                                            val holdsTransition = recordBookshelfOpenHint(
                                                snapshotKey = "group:${group.groupId}",
                                                gridState = groupGridState,
                                                bookUrl = book.bookUrl,
                                                books = books,
                                                mayMoveToFrontOnReturn = predictMoveToFrontOnReturn,
                                            )
                                            onBookClick(book, coverKey.takeIf { holdsTransition })
                                        },
                                        onLockedBookClick = requestBookUnlock,
                                        // 长按进详情页同样算一次"开书"：详情页 → 阅读页 →
                                        // 返回详情页 → 再返回书架，这一腿回到书架时列表已经
                                        // 按最近阅读重排过。不记录提示就既不冻结顺序也不预排，
                                        // 而详情页那端照样挂着 sharedBounds——终点格会在转场
                                        // 里从第 N 格甩到第 1 格（封面闪到屏幕角落）。
                                        onBookLongClick = { book, coverKey ->
                                            recordBookshelfOpenHint(
                                                snapshotKey = "group:${group.groupId}",
                                                gridState = groupGridState,
                                                bookUrl = book.bookUrl,
                                                books = books,
                                                mayMoveToFrontOnReturn = predictMoveToFrontOnReturn,
                                            )
                                            onBookLongClick(book, coverKey)
                                        },
                                        isCurrentPage = isSelectedGroup,
                                        sharedCoverGroupId = group.groupId,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        tagColorMap = tagColorMap,
                                        excludedTags = excludedTags,
                                        onSeriesRename = {
                                            onIntent(
                                                BookshelfIntent.ShowOverlay(
                                                    BookshelfOverlay.SeriesRename(it)
                                                )
                                            )
                                        },
                                        onSeriesManage = { urls ->
                                            onIntent(BookshelfIntent.EditSeries(urls))
                                        },
                                        onSeriesSetCover = { name, cover ->
                                            onIntent(BookshelfIntent.SetSeriesCover(name, cover))
                                        },
                                        onSeriesExpandChange = { name ->
                                            onIntent(BookshelfIntent.SetExpandedSeries(name))
                                        },
                                        onSeriesDissolve = { name, count ->
                                            onIntent(
                                                BookshelfIntent.ShowOverlay(
                                                    BookshelfOverlay.SeriesDissolve(name, count)
                                                )
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }

            TopFloatingStickyItem(
                item = editStickySummary,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = paddingValues.calculateTopPadding() + 6.dp),
            ) { summary ->
                val closeDescription = stringResource(R.string.close)
                Box {
                    NormalCard(
                        cornerRadius = 32.dp,
                        containerColor = LegadoTheme.colorScheme.surfaceContainer,
                        contentColor = LegadoTheme.colorScheme.onCardContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(all = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextCard(
                                icon = AppIcons.Close,
                                modifier = Modifier.semantics {
                                    contentDescription = closeDescription
                                    role = Role.Button
                                },
                                backgroundColor = LegadoTheme.colorScheme.surfaceContainerHighest,
                                cornerRadius = 16.dp,
                                verticalPadding = 8.dp,
                                horizontalPadding = 8.dp,
                                onClick = exitEditMode
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AppText(
                                text = stringResource(
                                    R.string.bookshelf_selected_count,
                                    summary.selectedCount
                                ),
                                style = LegadoTheme.typography.labelSmallEmphasized
                            )
                            AppText(
                                text = " · ${
                                    stringResource(
                                        R.string.bookshelf_total_count,
                                        summary.currentGroupTotalCount
                                    )
                                }",
                                style = LegadoTheme.typography.labelSmallEmphasized
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            if (summary.showGroupName && !summary.groupName.isNullOrBlank()) {
                                TextCard(
                                    text = summary.groupName,
                                    textStyle = LegadoTheme.typography.labelSmallEmphasized,
                                    backgroundColor = LegadoTheme.colorScheme.surfaceContainerHighest,
                                    cornerRadius = 16.dp,
                                    verticalPadding = 8.dp,
                                    horizontalPadding = 12.dp,
                                    modifier = Modifier.semantics {
                                        role = Role.Button
                                    },
                                    onClick = {
                                        onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.GroupMenu))
                                    }
                                )
                            }
                        }
                    }


                    if (summary.showGroupName) {
                        RoundDropdownMenu(
                            expanded = showGroupMenu,
                            onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) }
                        ) { dismiss ->
                            uiState.groups.forEach { group ->
                                RoundDropdownMenuItem(
                                    text = group.groupName,
                                    onClick = {
                                        val targetIndex =
                                            uiState.groups.indexOfFirst { it.groupId == group.groupId }
                                        if (targetIndex >= 0) {
                                            scope.launch {
                                                if (pagerState.currentPage != targetIndex) {
                                                    pagerState.animateScrollToPage(targetIndex)
                                                }
                                            }
                                        }
                                        if (uiState.isSearch || uiState.selectedGroupId != group.groupId) {
                                            onIntent(BookshelfIntent.ChangeGroup(group.groupId))
                                        }
                                        if (bookGroupStyle == 2) {
                                            onIntent(BookshelfIntent.SetInFolderRoot(false))
                                        }
                                        dismiss()
                                    },
                                    trailingIcon = {
                                        if (currentMenuGroupId == group.groupId) {
                                            AppIcon(
                                                Icons.Default.Check,
                                                null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

        }
    }

    BookshelfOverlays(
        activeOverlay = activeOverlay,
        uiState = uiState,
        onIntent = onIntent,
        allGroups = allGroups,
        selectedBookUrls = selectedBookUrls,
        importLauncher = importLauncher,
        exportLauncher = exportLauncher,
        onHeaderStyleChange = { style ->
            val groupId = uiState.selectedGroupId
            val grid = groupGridStates[groupId]
            revealHeaderForGroup = groupId.takeIf {
                style != BookshelfHeaderStyle.Hidden &&
                    uiState.settings.headerStyle == BookshelfHeaderStyle.Hidden &&
                    grid?.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0
            }
            onIntent(BookshelfIntent.UpdateSetting { it.copy(headerStyle = style) })
        },
        clearSelection = clearSelection
    )
}

internal fun toggleBookshelfFilter(
    isSearch: Boolean,
    selectedGroupId: Long,
    currentTabGroupId: Long,
    onIntent: (BookshelfIntent) -> Unit,
) {
    val active = !isSearch
    onIntent(BookshelfIntent.SetSearchMode(active))
    if (!active && selectedGroupId != currentTabGroupId) {
        onIntent(BookshelfIntent.ChangeGroup(currentTabGroupId))
    }
}

@Composable
private fun BookshelfTopBar(
    uiState: BookshelfUiState,
    pagerTopBarHost: MainPagerTopBarHost?,
    pageIndex: Int,
    scrollBehavior: GlassTopAppBarScrollBehavior,
    onSearchClick: () -> Unit,
    onSearchLongClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onClearSearch: () -> Unit,
    onExitEditMode: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable ColumnScope.() -> Unit = {}
) {
    val searchContentDescription = stringResource(R.string.search)
    val filterContentDescription = stringResource(R.string.bookshelf_filter)
    val searchFirst = uiState.settings.bookshelfSearchActionDirectToSearch
    val exitEditModeDescription = stringResource(R.string.cancel_select)
    // 横划顶栏接管后，本页不再画自己的顶栏，只把标题、操作区和下方内容注册给主壳顶栏。
    if (pagerTopBarHost != null) {
        MainPagerPageChromeEffect(
            host = pagerTopBarHost,
            pageIndex = pageIndex,
            subtitle = uiState.subtitle,
            actions = {
                if (uiState.isEditMode) {
                    TopBarActionButton(
                        onClick = onExitEditMode,
                        imageVector = AppIcons.Close,
                        contentDescription = exitEditModeDescription,
                    )
                }
                TopBarActionButton(
                    onClick = onSearchClick,
                    onLongClick = onSearchLongClick,
                    onLongClickLabel = if (searchFirst) filterContentDescription else searchContentDescription,
                    imageVector = AppIcons.Search,
                    contentDescription = if (searchFirst) searchContentDescription else filterContentDescription,
                )
                actions()
            },
            bottomContent = {
                AnimatedVisibility(
                    modifier = Modifier.adaptiveHorizontalPadding(),
                    visible = uiState.isSearch,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    SearchBar(
                        query = uiState.searchKey,
                        onQueryChange = onSearchQueryChange,
                        onSearch = onSearchSubmit,
                        trailingIcon = {
                            if (uiState.searchKey.isNotEmpty()) {
                                SmallPlainButton(
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                    onClick = onClearSearch,
                                    icon = AppIcons.Close,
                                    contentDescription = stringResource(R.string.clear)
                                )
                            }
                        }
                    )
                }
                bottomContent()
            },
        )
        return
    }
    GlassMediumFlexibleTopAppBar(
        modifier = Modifier.fillMaxWidth(),
        navigationIcon = {
            if (uiState.isEditMode) {
                TopBarNavigationButton(
                    onClick = onExitEditMode,
                    imageVector = AppIcons.Close,
                    contentDescription = exitEditModeDescription
                )
            }
        },
        title = if (uiState.isLoading) {
            stringResource(R.string.loading)
        } else {
            uiState.title.ifEmpty { stringResource(R.string.bookshelf) }
        },
        useCharMode = uiState.isLoading,
        subtitle = uiState.subtitle,
        scrollBehavior = scrollBehavior,
        actions = {
            TopBarActionButton(
                onClick = onSearchClick,
                onLongClick = onSearchLongClick,
                onLongClickLabel = if (searchFirst) filterContentDescription else searchContentDescription,
                imageVector = AppIcons.Search,
                contentDescription = if (searchFirst) searchContentDescription else filterContentDescription,
            )
            actions()
        },
        bottomContent = {
            AnimatedVisibility(
                modifier = Modifier.adaptiveHorizontalPadding(),
                visible = uiState.isSearch,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                SearchBar(
                    query = uiState.searchKey,
                    onQueryChange = onSearchQueryChange,
                    onSearch = onSearchSubmit,
                    trailingIcon = {
                        if (uiState.searchKey.isNotEmpty()) {
                            SmallPlainButton(
                                modifier = Modifier.padding(horizontal = 4.dp),
                                onClick = onClearSearch,
                                icon = AppIcons.Close,
                                contentDescription = stringResource(R.string.clear)
                            )
                        }
                    }
                )
            }
            bottomContent()
        }
    )
}

@Composable
private fun BookshelfOverlays(
    activeOverlay: BookshelfOverlay?,
    uiState: BookshelfUiState,
    onIntent: (BookshelfIntent) -> Unit,
    allGroups: List<BookGroup>,
    selectedBookUrls: Set<String>,
    importLauncher: ManagedActivityResultLauncher<Array<String>, Uri?>,
    exportLauncher: ManagedActivityResultLauncher<String, Uri?>,
    onHeaderStyleChange: (BookshelfHeaderStyle) -> Unit,
    clearSelection: () -> Unit
) {
    BookshelfConfigSheet(
        show = activeOverlay == BookshelfOverlay.ConfigSheet,
        settings = uiState.settings,
        onUpdate = { onIntent(BookshelfIntent.UpdateSetting(it)) },
        onHeaderStyleChange = onHeaderStyleChange,
        enableCustomTagColors = uiState.enableCustomTagColors,
        themeColor = uiState.themeColor,
        onCustomTagColorsEnabledChange = {
            onIntent(BookshelfIntent.SetCustomTagColorsEnabled(it))
        },
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) }
    )

    GroupManageSheet(
        show = activeOverlay == BookshelfOverlay.GroupManageSheet,
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) }
    )

    ShelfDuplicateScanSheet(
        show = activeOverlay == BookshelfOverlay.DuplicateScanSheet,
        state = uiState.duplicateScan,
        onScan = { onIntent(BookshelfIntent.ScanShelfDuplicates) },
        onDelete = { onIntent(BookshelfIntent.DeleteShelfDuplicate(it)) },
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) }
    )

    // 应用内密码解锁：生物不可用、用户点了"使用密码"，或设备不支持时的统一兜底
    if (activeOverlay is BookshelfOverlay.PrivatePassword) {
        val target = activeOverlay.target
        var password by remember(target) { mutableStateOf("") }
        AppAlertDialog(
            show = true,
            onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
            title = stringResource(R.string.private_unlock_password_title),
            content = {
                AppTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = stringResource(R.string.private_unlock_password_title),
                    backgroundColor = LegadoTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmText = stringResource(R.string.ok),
            onConfirm = {
                onIntent(BookshelfIntent.SubmitPrivatePassword(target, password))
            },
            dismissText = stringResource(R.string.cancel),
            onDismiss = { onIntent(BookshelfIntent.DismissOverlay) },
        )
    }

    if (activeOverlay is BookshelfOverlay.GroupEditSheet) {
        val editGroup = allGroups.firstOrNull { it.groupId == activeOverlay.groupId }
        if (editGroup != null) {
            GroupEditSheet(
                show = true,
                group = editGroup,
                onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) }
            )
        }
    }

    GroupSelectSheet(
        show = activeOverlay == BookshelfOverlay.GroupSelectSheet,
        groups = allGroups.filter { it.groupId > 0 },
        currentGroupId = 0L,
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
        onConfirm = { groupId ->
            onIntent(BookshelfIntent.MoveBooksToGroup(selectedBookUrls, groupId))
            onIntent(BookshelfIntent.DismissOverlay)
            clearSelection()
        }
    )

    val seriesCreate = activeOverlay as? BookshelfOverlay.SeriesCreate
    BookshelfSeriesNameDialog(
        show = seriesCreate != null,
        title = stringResource(R.string.bookshelf_series_create),
        initialName = seriesCreate?.let { overlay ->
            val selectedUrls = overlay.bookUrls.toSet()
            defaultSeriesName(
                books = uiState.items.filter { it.book.bookUrl in selectedUrls },
                isLocked = uiState::isBookLocked,
            )
        }.orEmpty(),
        confirmText = stringResource(R.string.bookshelf_series_create),
        onDismiss = { onIntent(BookshelfIntent.DismissOverlay) },
        onConfirm = { name ->
            onIntent(BookshelfIntent.CreateSeries(name, seriesCreate?.bookUrls.orEmpty()))
        },
        // 当前分组里已有的系列名，选中即可把书移入已有系列
        suggestions = if (seriesCreate != null) remember(
            uiState.items,
            uiState.privateAccess,
            uiState.privateSettings
        ) {
            uiState.items
                .filterNot { uiState.isBookLocked(it) }
                .mapNotNull { it.book.seriesId?.takeIf(String::isNotBlank) }
                .distinct()
        } else emptyList(),
    )

    val seriesRename = activeOverlay as? BookshelfOverlay.SeriesRename
    BookshelfSeriesNameDialog(
        show = seriesRename != null,
        title = stringResource(R.string.bookshelf_series_rename),
        initialName = seriesRename?.seriesName.orEmpty(),
        confirmText = stringResource(R.string.ok),
        onDismiss = { onIntent(BookshelfIntent.DismissOverlay) },
        onConfirm = { name ->
            onIntent(BookshelfIntent.RenameSeries(seriesRename?.seriesName.orEmpty(), name))
        },
    )

    val seriesDissolve = activeOverlay as? BookshelfOverlay.SeriesDissolve
    AppAlertDialog(
        show = seriesDissolve != null,
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
        title = stringResource(R.string.bookshelf_series_dissolve),
        text = stringResource(
            R.string.bookshelf_series_dissolve_message,
            seriesDissolve?.seriesName.orEmpty(),
            seriesDissolve?.memberCount ?: 0,
        ),
        confirmText = stringResource(android.R.string.ok),
        onConfirm = {
            onIntent(BookshelfIntent.DissolveSeries(seriesDissolve?.seriesName.orEmpty()))
        },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = { onIntent(BookshelfIntent.DismissOverlay) },
    )

    SourceInputDialog(
        show = activeOverlay == BookshelfOverlay.AddUrlDialog,
        title = stringResource(R.string.add_book_url),
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
        onConfirm = { url ->
            onIntent(BookshelfIntent.AddBookByUrl(url))
            onIntent(BookshelfIntent.DismissOverlay)
        }
    )

    FilePickerSheet(
        show = activeOverlay == BookshelfOverlay.ImportSheet,
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
        title = stringResource(R.string.import_bookshelf),
        onSelectSysFile = { types ->
            importLauncher.launch(types)
            onIntent(BookshelfIntent.DismissOverlay)
        },
        onManualInput = {
            onIntent(BookshelfIntent.ShowOverlay(BookshelfOverlay.AddUrlDialog))
        },
        allowExtensions = arrayOf("json", "txt")
    )

    FilePickerSheet(
        show = activeOverlay == BookshelfOverlay.ExportSheet,
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
        title = stringResource(R.string.export_bookshelf),
        onSelectSysDir = {
            onIntent(BookshelfIntent.DismissOverlay)
            exportLauncher.launch("bookshelf.json")
        },
        onUpload = {
            onIntent(BookshelfIntent.DismissOverlay)
            onIntent(BookshelfIntent.UploadBookshelf(uiState.items))
        }
    )

    AppLogSheet(
        show = activeOverlay == BookshelfOverlay.LogSheet,
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) }
    )

    AppAlertDialog(
        show = activeOverlay == BookshelfOverlay.BatchDownloadConfirmDialog,
        onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
        title = stringResource(R.string.draw),
        text = stringResource(R.string.sure_cache_book),
        confirmText = stringResource(android.R.string.ok),
        onConfirm = {
            onIntent(BookshelfIntent.DismissOverlay)
            onIntent(BookshelfIntent.DownloadBooks(selectedBookUrls))
        },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = { onIntent(BookshelfIntent.DismissOverlay) }
    )

    if (activeOverlay == BookshelfOverlay.DeleteBooksConfirmDialog) {
        // 勾选态只活在这次弹窗里：每次打开都从"不删源文件"起步
        var deleteOriginal by remember { mutableStateOf(false) }
        val hasLocalBook = remember(uiState.items, selectedBookUrls) {
            uiState.items.any { it.book.isLocal && it.book.bookUrl in selectedBookUrls }
        }
        AppAlertDialog(
            show = true,
            onDismissRequest = { onIntent(BookshelfIntent.DismissOverlay) },
            title = stringResource(R.string.delete_selected),
            text = stringResource(R.string.bookshelf_selected_count, selectedBookUrls.size),
            content = {
                if (hasLocalBook) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppCheckbox(
                            checked = deleteOriginal,
                            onCheckedChange = { deleteOriginal = it }
                        )
                        AppText(
                            text = stringResource(R.string.delete_book_file),
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            },
            confirmText = stringResource(R.string.delete),
            onConfirm = {
                onIntent(BookshelfIntent.DeleteBooks(selectedBookUrls, deleteOriginal))
                onIntent(BookshelfIntent.DismissOverlay)
            },
            dismissText = stringResource(R.string.cancel),
            onDismiss = { onIntent(BookshelfIntent.DismissOverlay) }
        )
    }

    if (uiState.isLoading) {
        val loadingDescription = uiState.loadingText ?: stringResource(R.string.loading)
        Dialog(onDismissRequest = {}) {
            ProvideAppDensity {
                NormalCard(
                    modifier = Modifier.semantics {
                        contentDescription = loadingDescription
                    },
                    cornerRadius = 12.dp,
                    containerColor = LegadoTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppCircularProgressIndicator()
                        uiState.loadingText?.let {
                            AppText(
                                text = it,
                                modifier = Modifier.padding(top = 16.dp),
                                style = LegadoTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class BookshelfEditStickySummary(
    val selectedCount: Int,
    val currentGroupTotalCount: Int,
    val groupName: String?,
    val showGroupName: Boolean,
)

/**
 * 从书架某列表页最后点开过的书（key = "group:分组ID"），返回转场冻结/预排位用。
 *
 * NavDisplay 在去程转场结束后会销毁书架组合，`remember` 无法跨组合存活，
 * 所以记录必须放在组合外；列表稳定可见时清除。
 */
private val bookshelfOpenHints = mutableMapOf<String, BookshelfOpenHint>()

private data class BookshelfOpenHint(
    val bookUrl: String,
    /**
     * 这次开书是否接管返回转场期间的列表顺序。
     *
     * 两种情况接管：点击时列表停在顶部（上游的闪角问题只发生在这种情况下）；
     * 或者列表滑下去了，但本次排序会把刚读过的书顶到第 1 格——那种情况返回时列表
     * 会先瞬时回到顶部，第 1 格进屏，飞行中的封面才有终点格子可落。
     */
    val holdsTransition: Boolean,
    /** 点击开书时 [ReadBook.lastReadProgressAdvanced] 里该书的推进时间戳（没推进过=0）。 */
    val advanceStamp: Long,
    /** 点击时刻列表展示的顺序：转场期间按它冻结呈现，避免终点格子中途跳位。 */
    val orderAtOpen: ImmutableList<BookUiItem>,
)

/** 列表是否停在顶部（第一行完整可见、未被标题栏裁切）。 */
private fun isBookshelfGridAtTop(gridState: LazyGridState): Boolean =
    gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0

/**
 * 点击开书时记录：书名、这次是否接管返回转场、点击时刻的阅读推进戳和列表顺序，
 * 并把接管判定返回给调用方（它同时决定这次开书挂不挂封面 sharedBounds）。
 *
 * 接管判定同时管两件事，缺一不可：
 * 1. 这次开书挂不挂封面 sharedBounds。不接管就不挂——那种情况下被点那格随时可能被
 *    阅读进度落库引发的重排换掉内容，飞行中的封面会失去终点格子（表现是"那一行变
 *    空白、封面往屏幕左上角飞"），走普通页面转场即可。
 * 2. 转场期间是否按 [BookshelfOpenHint.orderAtOpen] 接管列表顺序（见
 *    [rememberBooksHeldDuringEnter]）；其余情况完全不接管。
 *
 * 两种接管情形都能保证返回时那本书的终点格子在屏内：停在顶部时终点就在首屏；
 * 排序会把刚读过的书顶到第 1 格时，返回转场会先把列表拉回顶部。
 */
private fun recordBookshelfOpenHint(
    snapshotKey: String,
    gridState: LazyGridState,
    bookUrl: String,
    books: ImmutableList<BookUiItem>,
    mayMoveToFrontOnReturn: Boolean,
): Boolean {
    // 记下点击时刻的推进戳：返程只有出现"比这更新"的推进才预排位，
    // 避免上一轮阅读留下的标记让"点开看一眼就返回"也误飞第 1 格。
    val advanceStamp = ReadBook.lastReadProgressAdvanced
        ?.takeIf { it.first == bookUrl }?.second ?: 0L
    val holdsTransition = isBookshelfGridAtTop(gridState) || mayMoveToFrontOnReturn
    bookshelfOpenHints[snapshotKey] =
        BookshelfOpenHint(bookUrl, holdsTransition, advanceStamp, books)
    return holdsTransition
}

/** 按"最近阅读倒序"的最终结果预排：刚读过的书时间戳最新，必然落到第 1 格。 */
private fun moveBookToFront(
    books: ImmutableList<BookUiItem>,
    bookUrl: String,
): ImmutableList<BookUiItem> {
    val index = books.indexOfFirst { it.book.bookUrl == bookUrl }
    if (index <= 0) return books
    // ImmutableList 没有 removeAt；先在可变副本里"取出再插到头部"，再冻结返回
    val reordered = books.toMutableList()
    reordered.add(0, reordered.removeAt(index))
    return reordered.toImmutableList()
}

/**
 * 被点书返回后是否真的会重排到第 1 格：本次开书期间阅读位置推进过才行。
 * 只点开没翻页的书不会重排，预排反而会在落定后被真实顺序弹回。
 */
private fun readProgressAdvancedDuring(hint: BookshelfOpenHint): Boolean {
    val advanced = ReadBook.lastReadProgressAdvanced ?: return false
    return advanced.first == hint.bookUrl && advanced.second > hint.advanceStamp
}

/**
 * 返回转场期间冻结/预排列表顺序，修上游"返回书架封面闪现左上角"。
 *
 * 上游问题：首屏点开 2/3/4 号书返回时，阅读时间落库触发的重排在 pop 转场开始后
 * 几帧才重新发射，sharedBounds 终点从第 N 格跳到第 1 格，封面闪到屏幕角落再拉回。
 *
 * 只接管一种情况——点击时这次开书被判定为接管（见 [recordBookshelfOpenHint]）：
 * - 去程：按点击时刻的顺序冻结，重排发射不会让格子在封面飞出时跳位；
 * - 返程：排序为"按阅读时间倒序"系且本次真的推进了阅读位置时，直接展示预排到
 *   第 1 格的最终顺序，同时把列表瞬时拉回顶部让第 1 格进屏，封面一段动画飞向
 *   第 1 格，落定后与真实顺序一致；
 *   没推进或别的排序则保持冻结顺序飞回原槽位，落定后应用真实顺序。
 *
 * 其余一切情况（搜索页、无提示）原样透传真实列表，与上游行为一致。
 * 列表内容集在阅读器里变化（删书、移组、加书）时快照不可信，立即回到真实列表，
 * 不展示幽灵条目。
 */
@Composable
private fun rememberBooksHeldDuringEnter(
    snapshotKey: String,
    gridState: LazyGridState,
    books: ImmutableList<BookUiItem>,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    predictMoveToFrontOnReturn: Boolean,
): ImmutableList<BookUiItem> {
    if (animatedVisibilityScope == null) return books
    val transition = animatedVisibilityScope.transition
    val entering = transition.currentState != EnterExitState.Visible ||
        transition.targetState != EnterExitState.Visible
    // currentState 已不是 Visible：处于（或刚从）隐藏态回来，才允许预排位；
    // 去程 current 仍是 Visible，只冻结不预排，避免点击瞬间列表跳动。
    val returning = entering && transition.currentState != EnterExitState.Visible
    val hint = bookshelfOpenHints[snapshotKey]?.takeIf { it.holdsTransition }
    val moveToFront = hint != null && hint.orderAtOpen.size == books.size &&
        returning && predictMoveToFrontOnReturn && readProgressAdvancedDuring(hint)
    val displayed = when {
        hint == null || hint.orderAtOpen.size != books.size -> books
        moveToFront -> moveBookToFront(hint.orderAtOpen, hint.bookUrl)
        entering -> hint.orderAtOpen
        else -> books
    }

    // 预排到第 1 格时把列表瞬时拉回顶部：终点格子（第 1 格）必须尽早进屏，否则它落在
    // 视口外、压根没被组合，飞行中的封面就拿不到终点。用 SideEffect 而不是 LaunchedEffect
    // ——后者要等首帧布局之后才跑。scrollToItem 是 suspend，SideEffect 里只能经
    // rememberCoroutineScope 立即 launch，launch 同步调度后仍在下一帧前生效。
    // 这一跳发生在阅读器淡出还没结束时，正常返回看不见；预测返回在松手提交那一刻才触发
    // （手势过程中 currentState 仍是 Visible），取消手势不会动列表位置。
    val scrollScope = rememberCoroutineScope()
    SideEffect {
        if (moveToFront && !isBookshelfGridAtTop(gridState)) {
            scrollScope.launch { gridState.scrollToItem(0, 0) }
        }
    }

    LaunchedEffect(entering, snapshotKey) {
        if (!entering) bookshelfOpenHints.remove(snapshotKey)
    }
    return displayed
}

/**
 * 私密分组的锁定态内容区。
 *
 * 只替换"这个分组自己的内容"，不动分页容器——否则用户会被卡在锁定页里，
 * 连相邻分组都切不过去。提示块复用 [PrivateLockedPage]，与详情页脱敏态是同一套呈现。
 */
@Composable
private fun PrivateGroupLockedPage(
    groupId: Long,
    uiState: BookshelfUiState,
    onIntent: (BookshelfIntent) -> Unit,
) {
    PrivateLockedPage(
        title = stringResource(R.string.private_locked_group_title),
        description = stringResource(
            if (uiState.privateAccess.hasPassword) {
                R.string.private_locked_group_desc
            } else {
                R.string.private_content_no_password
            }
        ),
        actionText = stringResource(
            if (uiState.privateAccess.hasPassword) {
                R.string.private_verify_and_view
            } else {
                R.string.set_local_password
            }
        ),
        onAction = {
            onIntent(BookshelfIntent.RequestPrivateUnlock(PrivateUnlockTarget.Group(groupId)))
        }
    )
}

@Composable
fun BookshelfPage(
    gridState: LazyGridState,
    paddingValues: PaddingValues,
    bottomOverlayPadding: Dp,
    diagonalViewportHeight: Dp,
    books: ImmutableList<BookUiItem>,
    uiState: BookshelfUiState,
    selectedBookUrls: ImmutableSet<String>,
    canReorderBooks: Boolean,
    onToggleBookSelection: (BookUiItem) -> Unit,
    draggingBooks: ImmutableList<BookUiItem>?,
    pendingSavedBooks: ImmutableList<BookUiItem>?,
    onDragStarted: (ImmutableList<BookUiItem>) -> Unit,
    onMoveBook: (fromIndex: Int, toIndex: Int, currentBooks: ImmutableList<BookUiItem>) -> Unit,
    onDragFinished: () -> Unit,
    onGlobalSearch: () -> Unit,
    onBookClick: (BookShelfItem, String?) -> Unit,
    onBookLongClick: (BookShelfItem, String?) -> Unit,
    /** 折叠系列的长按管理：重命名 / 管理成员 / 解散 */
    onSeriesRename: (String) -> Unit,
    onSeriesManage: (bookUrls: Set<String>) -> Unit,
    onSeriesDissolve: (seriesName: String, memberCount: Int) -> Unit,
    onSeriesSetCover: (seriesName: String, cover: String?) -> Unit,
    /** 展开/收起就地抽屉；状态由 ViewModel 持有，跳转阅读器返回后不会丢 */
    onSeriesExpandChange: (String?) -> Unit,
    /** 点击处于脱敏状态的私密书籍：请求验证，验证通过后自动打开阅读 */
    onLockedBookClick: (String) -> Unit = {},
    isCurrentPage: Boolean = true,
    sharedCoverGroupId: Long,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    tagColorMap: Map<String, Long> = emptyMap(),
    excludedTags: List<io.legado.app.data.entities.ExcludedTag> = emptyList(),
) {
    if (books.isEmpty()) {
        if (!isCurrentPage) return
        if (uiState.isSearch) {
            EmptyMessage(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = paddingValues.calculateTopPadding(),
                        bottom = 120.dp
                    ),
                message = stringResource(R.string.bookshelf_empty_global_search),
                buttonText = stringResource(R.string.global_search),
                onButtonClick = onGlobalSearch
            )
        } else if (!uiState.isInitialLoading) {
            EmptyMessage(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = paddingValues.calculateTopPadding(),
                        bottom = 120.dp
                    ),
                messageResId = R.string.bookshelf_empty
            )
        }
        return
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val bookshelfLayoutMode = if (isLandscape) {
        uiState.settings.bookshelfLayoutModeLandscape
    } else {
        uiState.settings.bookshelfLayoutModePortrait
    }
    val bookshelfLayoutGrid = if (isLandscape) {
        uiState.settings.bookshelfLayoutGridLandscape
    } else {
        uiState.settings.bookshelfLayoutGridPortrait
    }
    val bookshelfLayoutList = if (isLandscape) {
        uiState.settings.bookshelfLayoutListLandscape
    } else {
        uiState.settings.bookshelfLayoutListPortrait
    }
    val columns = if (bookshelfLayoutMode == 0) bookshelfLayoutList else bookshelfLayoutGrid
    val isGridMode = bookshelfLayoutMode != 0
    val bookItemGridStyle = uiState.settings.bookshelfGridLayout
    // 沉浸网格：仅紧凑/仅封面样式生效——封面之间只留 1dp，左右直接贴屏幕边，封面不带圆角
    val immersiveGrid = isGridMode && uiState.settings.gridImmersiveActive
    val gridSpacing = if (immersiveGrid) 1.dp else 8.dp
    // 系列抽屉要把上下操作条铺到屏幕边、成员区再缩回网格内容边距，这里先取同一份口径
    val seriesEdgeInset =
        if (immersiveGrid) 0.dp else bookshelfCoverGridSidePadding()
    // 关闭「固定列数」时列数由封面宽度推出：单元格最小宽度 = 封面 + 左右内边距（沉浸模式下无内边距）。
    val coverItemPadding = if (immersiveGrid) 0 else 4
    val gridCells = if (isGridMode && !uiState.settings.bookshelfGridFixedColumns) {
        GridCells.Adaptive(minSize = (uiState.settings.bookshelfGridCoverWidth + coverItemPadding * 2).dp)
    } else {
        GridCells.Fixed(columns.coerceAtLeast(1))
    }
    val bookItemIsCompact = uiState.settings.bookshelfLayoutCompact
    val bookItemTitleSmallFont = uiState.settings.bookshelfTitleSmallFont
    val bookItemTitleCenter = uiState.settings.bookshelfTitleCenter
    val bookItemTitleMaxLines = uiState.settings.bookshelfTitleMaxLines
    val bookItemCoverShadow = uiState.settings.bookshelfCoverShadow
    val showFastScroll = uiState.settings.showBookshelfFastScroller
    val listContentDescription = stringResource(R.string.bookshelf)
    val hapticFeedback = LocalHapticFeedback.current
    val displayBooks = draggingBooks ?: pendingSavedBooks ?: books
    // 折叠只在非编辑、非搜索态生效：编辑态要保住「网格索引 == 书索引」供拖拽重排，
    // 搜索态要能直接看到命中的那一卷，不能被收纳夹吞掉。
    val collapseSeries = !uiState.isEditMode && !uiState.isSearch
    val headerStyle = uiState.settings.headerStyle
    val leadingContent: (@Composable (Dp) -> Unit)? =
        if (headerStyle != BookshelfHeaderStyle.Hidden && collapseSeries && !canReorderBooks) {
            val featuredBooks = remember(books, uiState.privateAccess, uiState.privateSettings) {
                books.asSequence()
                    .filterNot(uiState::isBookLocked)
                    .map { it.book }
                    .toList()
            }
            val shelfBooks = remember(featuredBooks) {
                featuredBooks.map { book ->
                    BookshelfHeaderBook(
                        bookUrl = book.bookUrl,
                        title = book.name,
                        author = book.author,
                        cover = book.getDisplayCover(),
                        origin = book.origin,
                    )
                }.toImmutableList()
            }
            if (shelfBooks.isEmpty()) null else {
                { diagonalHeight ->
                    BookshelfHeader(
                        style = headerStyle,
                        books = shelfBooks,
                        diagonalHeight = diagonalHeight,
                        onOpen = { onBookClick(featuredBooks[it], null) },
                        onPreview = { onBookLongClick(featuredBooks[it], null) },
                        modifier = Modifier
                            .extendIntoHorizontalPadding(seriesEdgeInset)
                            .padding(vertical = BookshelfLeadingVerticalPadding),
                    )
                }
            }
        } else {
            null
        }
    val expandedSeriesName = uiState.expandedSeriesName
    val entries = remember(
        displayBooks,
        collapseSeries,
        uiState.seriesCovers,
        expandedSeriesName,
        uiState.privateAccess,
        uiState.privateSettings,
    ) {
        buildBookshelfEntries(
            books = displayBooks,
            collapseSeries = collapseSeries,
            seriesCovers = uiState.seriesCovers,
            expandedSeries = expandedSeriesName,
            isLocked = uiState::isBookLocked,
        )
    }
    // 切换分组/进入搜索或编辑态时收起面板，避免展开状态跨上下文残留
    LaunchedEffect(uiState.selectedGroupId, collapseSeries) {
        if (!collapseSeries) onSeriesExpandChange(null)
    }
    val coverContext = LocalContext.current
    val coverScope = rememberCoroutineScope()
    var coverTargetSeries by remember { mutableStateOf<String?>(null) }
    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val target = coverTargetSeries
        coverTargetSeries = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        coverScope.launch {
            saveSeriesCover(coverContext, uri)?.let { path ->
                onSeriesSetCover(target, path)
            }
        }
    }
    val reorderableState = rememberReorderableLazyGridState(gridState) { from, to ->
        if (canReorderBooks) {
            onMoveBook(from.index, to.index, displayBooks)
            hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }
    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            onDragFinished()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(
                with(sharedTransitionScope) {
                    if (this != null) Modifier.skipToLookaheadSize() else Modifier
                }
            )
    ) {
        val contentPadding = adaptiveContentPaddingBookshelfCoverGrid(
            top = paddingValues.calculateTopPadding(),
            bottom = bookshelfPageBottomPadding(uiState.useRaisedBottomInset, bottomOverlayPadding),
            immersive = immersiveGrid,
        )
        val verticalSpacing = if (isGridMode) gridSpacing else 0.dp
        val diagonalHeight = diagonalBookshelfHeaderHeight(
            viewportHeight = diagonalViewportHeight,
            spacing = BookshelfLeadingVerticalPadding * 2 + verticalSpacing,
        )
        val leadingItemHeight = if (showFastScroll && leadingContent != null) {
            val shelfHeight = if (headerStyle == BookshelfHeaderStyle.Diagonal) {
                diagonalHeight
            } else {
                dimensionalBookshelfHeight(maxWidth)
            }
            with(LocalDensity.current) {
                (shelfHeight.roundToPx() + 2 * BookshelfLeadingVerticalPadding.roundToPx()).toDp()
            }
        } else {
            null
        }
        FastScrollLazyVerticalGrid(
            columns = gridCells,
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = listContentDescription
                    testTagsAsResourceId = true
                }
                .testTag("bookshelf_list")
                .then(
                    with(sharedTransitionScope) {
                        if (this != null) Modifier.skipToLookaheadSize() else Modifier
                    }
                ),
            contentPadding = contentPadding,
            // 列表模式同样支持每行多本：卡片宽度被切分后，相邻卡片的边框会贴成一条线，
            // 所以水平方向也要留间距，取与网格一致的间距（垂直方向由卡片自身 4dp 内边距提供）。
            // 沉浸网格下卡片不再留内边距，间距收窄到 1dp 就是封面之间唯一的间隙。
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            horizontalArrangement = Arrangement.spacedBy(gridSpacing),
            showFastScroll = showFastScroll,
            leadingItemHeight = leadingItemHeight,
        ) {
            if (leadingContent != null) {
                item(key = BookshelfLeadingItemKey, span = { GridItemSpan(maxLineSpan) }) {
                    leadingContent(diagonalHeight)
                }
            }
            itemsIndexed(
                items = entries,
                key = { _, entry -> entry.key },
                // 展开面板独占一整行，做到「在书架里就地打开文件夹」
                span = { _, entry ->
                    if (entry is BookshelfEntry.SeriesPanel) {
                        GridItemSpan(maxLineSpan)
                    } else {
                        GridItemSpan(1)
                    }
                },
            ) { index, entry ->
                if (entry is BookshelfEntry.SeriesPanel) {
                    val panelSeries = entry.series
                    BookshelfSeriesPanel(
                        settings = uiState.settings,
                        tagColorMap = if (uiState.enableCustomTagColors) tagColorMap else emptyMap(),
                        excludedTags = excludedTags,
                        series = panelSeries,
                        columns = columns,
                        // 列数与间距必须和上面的 LazyGrid 同一口径：关闭「固定列数」时
                        // 真实列数由可用宽度推出，面板在自身宽度上重算一遍。
                        adaptiveColumns = isGridMode && !uiState.settings.bookshelfGridFixedColumns,
                        minCellWidthDp = (uiState.settings.bookshelfGridCoverWidth +
                                coverItemPadding * 2).toFloat(),
                        spacing = gridSpacing,
                        edgeInset = seriesEdgeInset,
                        layoutMode = bookshelfLayoutMode,
                        gridStyle = bookItemGridStyle,
                        immersive = immersiveGrid,
                        isCompact = bookItemIsCompact,
                        titleSmallFont = bookItemTitleSmallFont,
                        titleCenter = bookItemTitleCenter,
                        titleMaxLines = bookItemTitleMaxLines,
                        coverShadow = bookItemCoverShadow,
                        isLocked = uiState::isBookLocked,
                        isUpdating = { uiState.updatingBooks.contains(it.book.bookUrl) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        sharedCoverSourceId = bookshelfSharedCoverSourceId(sharedCoverGroupId),
                        onBookClick = { item, sharedCoverKey ->
                            // 不在跳转阅读器前收起抽屉：状态在 ViewModel，返回后仍保持展开
                            if (uiState.isBookLocked(item)) {
                                onLockedBookClick(item.book.bookUrl)
                            } else {
                                onBookClick(item.book, sharedCoverKey)
                            }
                        },
                        onBookLongClick = { item, sharedCoverKey ->
                            // 长按进详情同样不收起抽屉：展开状态在 ViewModel 里，
                            // 这里主动清掉会让返回书架时抽屉凭空消失
                            onBookLongClick(item.book, sharedCoverKey)
                        },
                        onCollapse = { onSeriesExpandChange(null) },
                        onPickCover = {
                            coverTargetSeries = panelSeries.name
                            coverPicker.launch("image/*")
                        },
                        onResetCover = { onSeriesSetCover(panelSeries.name, null) },
                        onRename = { onSeriesRename(panelSeries.name) },
                        onManageMembers = {
                            onSeriesManage(
                                panelSeries.members.mapTo(hashSetOf()) { it.book.bookUrl }
                            )
                        },
                        onDissolve = {
                            onSeriesDissolve(panelSeries.name, panelSeries.members.size)
                        },
                    )
                    return@itemsIndexed
                }
                if (entry is BookshelfEntry.Series) {
                    BookshelfSeriesCard(
                        settings = uiState.settings,
                        series = entry,
                        previewBooks = remember(
                            entry.members,
                            uiState.privateAccess,
                            uiState.privateSettings,
                        ) {
                            entry.members.filterNot { uiState.isBookLocked(it) }.take(4)
                        },
                        layoutMode = bookshelfLayoutMode,
                        gridStyle = bookItemGridStyle,
                        immersive = immersiveGrid,
                        isCompact = bookItemIsCompact,
                        titleSmallFont = bookItemTitleSmallFont,
                        titleCenter = bookItemTitleCenter,
                        titleMaxLines = bookItemTitleMaxLines,
                        coverShadow = bookItemCoverShadow,
                        expanded = expandedSeriesName == entry.name,
                        onClick = {
                            onSeriesExpandChange(
                                if (expandedSeriesName == entry.name) null else entry.name
                            )
                        },
                        onPickCover = {
                            coverTargetSeries = entry.name
                            coverPicker.launch("image/*")
                        },
                        onResetCover = { onSeriesSetCover(entry.name, null) },
                        onRename = { onSeriesRename(entry.name) },
                        onManageMembers = {
                            onSeriesManage(
                                entry.members.mapTo(hashSetOf()) { it.book.bookUrl }
                            )
                        },
                        onDissolve = { onSeriesDissolve(entry.name, entry.members.size) },
                    )
                    // 单本分支保持原有层级与「网格索引 == 书索引」的重排语义
                    return@itemsIndexed
                }
                val bookUi = (entry as BookshelfEntry.Single).item
                val isSelected = selectedBookUrls.contains(bookUi.book.bookUrl)
                val sharedCoverKey = bookCoverSharedElementKey(
                    bookUi.book.bookUrl,
                    bookshelfSharedCoverSourceId(sharedCoverGroupId)
                )
                ReorderableItem(
                    state = reorderableState,
                    key = bookUi.book.bookUrl,
                    enabled = canReorderBooks
                ) { isDragging ->
                    val bookLocked = uiState.isBookLocked(bookUi)
                    // 锁定 ⇄ 解锁的过渡在 BookItem 内部完成：封面走模糊深度、文字走占位替换。
                    // 不在这一层整体模糊，是因为整体 blur 会把封面圆角与阴影一起糊掉。
                    BookItem(
                        settings = uiState.settings,
                        tagColorMap = if (uiState.enableCustomTagColors) tagColorMap else emptyMap(),
                        excludedTags = excludedTags,
                        bookUi = bookUi,
                        modifier = Modifier
                            .reorderAccessibility(
                                index = index,
                                itemCount = displayBooks.size,
                                enabled = canReorderBooks,
                            ) { from, to ->
                                onDragStarted(displayBooks)
                                onMoveBook(from, to, displayBooks)
                                onDragFinished()
                            }
                            .then(
                                if (canReorderBooks) {
                                    Modifier.longPressDraggableHandle(
                                        onDragStarted = {
                                            onDragStarted(displayBooks)
                                            hapticFeedback.performHapticFeedback(
                                                HapticFeedbackType.GestureThresholdActivate
                                            )
                                        },
                                        onDragStopped = {
                                            hapticFeedback.performHapticFeedback(
                                                HapticFeedbackType.GestureEnd
                                            )
                                        }
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .graphicsLayer {
                                alpha = if (isDragging) 0.5f else 1f
                            },
                        layoutMode = bookshelfLayoutMode,
                        isSelected = isSelected,
                        gridStyle = bookItemGridStyle,
                        immersive = immersiveGrid,
                        isCompact = bookItemIsCompact,
                        isUpdating = uiState.updatingBooks.contains(bookUi.book.bookUrl),
                        locked = bookLocked,
                        titleSmallFont = bookItemTitleSmallFont,
                        titleCenter = bookItemTitleCenter,
                        titleMaxLines = bookItemTitleMaxLines,
                        coverShadow = bookItemCoverShadow,
                        isSearchMode = uiState.isSearch,
                        searchKey = uiState.searchKey,
                        isEditMode = uiState.isEditMode,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        sharedCoverKey = sharedCoverKey,
                        onClick = {
                            if (uiState.isEditMode) {
                                onToggleBookSelection(bookUi)
                            } else if (bookLocked) {
                                onLockedBookClick(bookUi.book.bookUrl)
                            } else {
                                onBookClick(bookUi.book, sharedCoverKey)
                            }
                        },
                        onLongClick = if (canReorderBooks) {
                            null
                        } else {
                            {
                                if (uiState.isEditMode) {
                                    onToggleBookSelection(bookUi)
                                } else {
                                    // 长按一律进详情页：脱敏渲染在详情页内完成，
                                    // 不给"长按只弹验证、进不去详情"的分叉
                                    onBookLongClick(bookUi.book, sharedCoverKey)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * 书架标签筛选行：横向滚动的标签 Chip 列表
 */
@Composable
private fun TagFilterRow(
    tags: ImmutableList<io.legado.app.data.entities.BookTag>,
    selectedTagIds: ImmutableSet<Long>,
    onTagClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.padding(vertical = 4.dp),
        // 与分组标签行同节奏：盒子间距 16dp + 盒内水平 4dp，视觉文字间距 24dp
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(tags, key = { it.id }) { tag ->
            val isSelected = tag.id in selectedTagIds
            ToggleChip(
                label = tag.name,
                selected = isSelected,
                onToggle = { onTagClick(tag.id) },
                compact = true,
                light = true,
                // 比第一行分组标签（labelLargeEmphasized）小一档，形成主次层级
                textStyle = LegadoTheme.typography.labelMediumEmphasized,
                horizontalPadding = 4.dp
            )
        }
    }
}

private const val BookshelfLeadingItemKey = "bookshelf:leading"
private val BookshelfLeadingVerticalPadding = 8.dp

private fun bookshelfPageBottomPadding(useRaisedBottomInset: Boolean, overlayPadding: Dp): Dp =
    (if (useRaisedBottomInset) 120.dp else 8.dp).coerceAtLeast(overlayPadding)
