package io.legado.app.ui.book.info

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.MotionEvent
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.size.Size
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import io.legado.app.R
import io.legado.app.constant.BookType
import io.legado.app.data.entities.BaseSource
import io.legado.app.data.entities.BookGroup
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.domain.usecase.BookShelfKey
import io.legado.app.domain.usecase.ResolveBookShelfStateUseCase
import io.legado.app.domain.model.BookSearchScope
import io.legado.app.help.WebCacheManager
import io.legado.app.help.coil.CoverExtras
import io.legado.app.help.http.handleRenderProcessGone
import io.legado.app.help.webView.WebJsExtensions
import io.legado.app.ui.association.OnLineImportActivity
import io.legado.app.ui.book.search.ScopeSelection
import io.legado.app.ui.book.search.ScopeSelectSheet
import io.legado.app.ui.main.homepage.modules.BannerModule
import androidx.compose.material.icons.filled.Search
import io.legado.app.ui.theme.AppThemeMode
import io.legado.app.ui.theme.ThemeResolver
import io.legado.app.ui.theme.ComposeEngine
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.LocalAppUiConfiguration
import io.legado.app.ui.theme.LocalHazeState
import io.legado.app.ui.theme.LocalLegadoThemeColors
import io.legado.app.ui.theme.ProvideColorSchemeOverride
import io.legado.app.ui.theme.ThemeEngine
import io.legado.app.ui.theme.ThemeOverrideState
import io.legado.app.ui.theme.animateColorSchemeAsState
import io.legado.app.ui.theme.fadingEdge
import io.legado.app.ui.theme.rememberImageSeedColor
import io.legado.app.ui.theme.rememberThemeOverride
import io.legado.app.ui.theme.responsiveHazeEffectFixedStyle
import io.legado.app.ui.theme.responsiveHazeEffectStatusBar
import io.legado.app.ui.theme.MiuixBlurredTopBar
import io.legado.app.ui.widget.components.AppPullToRefresh
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.AppTextField
import io.legado.app.ui.widget.components.WebViewContainerCompose
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.privacy.PrivateLockedPage
import io.legado.app.ui.widget.components.alert.BookDeleteConfirmDialog
import io.legado.app.ui.widget.components.book.SearchBookListItem
import io.legado.app.ui.widget.components.book.SearchBookPreviewSheet
import io.legado.app.ui.widget.components.button.series.SmallTonalButton
import io.legado.app.ui.widget.components.card.GlassCard
import io.legado.app.ui.widget.components.card.HighlightTagRow
import io.legado.app.ui.widget.components.card.TagChip
import io.legado.app.ui.widget.components.card.TagChipSize
import io.legado.app.ui.widget.components.changeSource.ChangeSourceSheet
import io.legado.app.ui.widget.components.icon.AppIcon
import io.legado.app.ui.widget.components.icon.AppIcons
import io.legado.app.ui.widget.components.image.cover.BookCoverImage
import io.legado.app.ui.widget.components.image.cover.CoilBookCover
import io.legado.app.ui.widget.components.image.cover.buildCoverImageRequest
import io.legado.app.ui.widget.components.image.cover.cachedCoverAspectRatio
import io.legado.app.ui.widget.components.image.cover.usesDefaultBookCover
import io.legado.app.ui.widget.components.log.AppLogSheet
import io.legado.app.ui.widget.components.menuItem.RoundDropdownMenu
import io.legado.app.ui.widget.components.menuItem.RoundDropdownMenuItem
import io.legado.app.ui.widget.components.progressIndicator.AppCircularProgressIndicator
import io.legado.app.ui.widget.components.text.AnimatedTextLine
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.ui.widget.components.text.HtmlContent
import io.legado.app.ui.widget.components.text.MarkdownBlock
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarScrollBehavior
import io.legado.app.ui.widget.components.topbar.M3GlassScrollBehavior
import io.legado.app.ui.widget.components.topbar.MiuixGlassScrollBehavior
import io.legado.app.ui.widget.components.topbar.MiuixNativeTopBar
import io.legado.app.ui.widget.components.topbar.TopBarActionButton
import io.legado.app.ui.widget.components.topbar.TopBarActionsRow
import io.legado.app.ui.widget.components.mochi.ProvideMochiScrollBlurProgress
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton
import ui.feice.mochi.basic.MochiButtonDefaults
import io.legado.app.ui.widget.components.variable.VariableEditorSheet
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.HtmlFormatter
import io.legado.app.utils.openUrl
import kotlinx.collections.immutable.ImmutableList
import io.legado.app.ui.widget.components.menu.AppAction
import io.legado.app.ui.widget.components.menu.AppActionGroup
import io.legado.app.ui.widget.components.menu.AppActionMenu
import io.legado.app.ui.widget.components.topbar.TopBarActionMenu
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import kotlin.math.abs
import io.legado.app.model.BookCover as BookCoverModel
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookInfoScreen(
    state: BookInfoUiState,
    groups: ImmutableList<BookGroup>,
    onIntent: (BookInfoIntent) -> Unit,
    onBack: () -> Unit,
    bookshelfState: Set<BookShelfKey>,
    otherWorksState: OtherWorksState,
    otherWorksScopeRaw: String,
    otherWorksScopeNames: ImmutableList<String>,
    otherWorksEnabledGroups: ImmutableList<String>,
    otherWorksEnabledSources: ImmutableList<BookSourcePart>,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    sharedCoverKey: String? = null,
) {
    val waitForSharedTransition = sharedCoverKey != null && animatedVisibilityScope != null
    val transition = animatedVisibilityScope?.transition
    val transitionSettled = transition?.let {
        it.currentState == EnterExitState.Visible &&
                it.targetState == EnterExitState.Visible &&
                !it.isRunning
    } == true
    val sharedTransitionFinished = !waitForSharedTransition || transitionSettled
    var canApplyCoverTheme by remember(
        sharedCoverKey,
        state.book?.bookUrl,
        waitForSharedTransition,
    ) {
        mutableStateOf(!waitForSharedTransition)
    }
    LaunchedEffect(sharedTransitionFinished) {
        if (sharedTransitionFinished) {
            canApplyCoverTheme = true
        }
    }
    val initiallyUsesDefaultCover = state.book?.let { usesDefaultBookCover(it.coverPath) } ?: true
    var usesDefaultCover by remember(
        state.book?.bookUrl,
        state.book?.coverPath,
        initiallyUsesDefaultCover,
    ) {
        mutableStateOf(initiallyUsesDefaultCover)
    }
    val uiConfig = LocalAppUiConfiguration.current
    val isEInkTheme = uiConfig.isEInkTheme
    val backdropStyle = state.book?.let {
        resolveBookInfoBackdropStyle(
            book = it,
            usesDefaultCover = usesDefaultCover,
            defaultCoverBackground = state.bookInfoDefaultCoverBackground,
            networkCoverBackground = state.bookInfoNetworkCoverBackground,
            isEInkMode = isEInkTheme,
        )
    }
    val bookColorTheme = rememberBookInfoColorTheme(
        book = state.book,
        enabled = backdropStyle?.showCover == true,
        usesDefaultCover = usesDefaultCover,
        followCoverColor = state.bookInfoFollowCoverColor,
        defaultCover = state.defaultCover,
        defaultCoverDark = state.defaultCoverDark,
        loadCoverOnlyOnWifi = state.loadCoverOnlyOnWifi,
    )

    BookInfoColorTheme(theme = bookColorTheme.takeIf {
        canApplyCoverTheme && backdropStyle?.showCover == true
    }) {
        BookInfoScreenContent(
            state = state,
            groups = groups,
            onIntent = onIntent,
            onBack = onBack,
            bookshelfState = bookshelfState,
            otherWorksState = otherWorksState,
            otherWorksScopeRaw = otherWorksScopeRaw,
            otherWorksScopeNames = otherWorksScopeNames,
            otherWorksEnabledGroups = otherWorksEnabledGroups,
            otherWorksEnabledSources = otherWorksEnabledSources,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            sharedCoverKey = sharedCoverKey,
            backdropStyle = backdropStyle,
            usesDefaultCover = usesDefaultCover,
            isEInkTheme = isEInkTheme,
            onNetworkCoverLoadError = { failedCoverPath ->
                if (failedCoverPath == state.book?.coverPath) {
                    usesDefaultCover = true
                }
            },
        )
    }

    // 应用内密码解锁弹层：生物不可用、或用户点了"使用密码"时由 VM 置位。
    // 与书架的 PrivatePassword 覆盖层同一组件、同一文案，保持弹层风格一致。
    if (state.showPrivatePasswordDialog) {
        var password by remember { mutableStateOf("") }
        AppAlertDialog(
            show = true,
            onDismissRequest = { onIntent(BookInfoIntent.DismissPrivatePassword) },
            title = stringResource(R.string.private_unlock_password_title),
            content = {
                AppTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = stringResource(R.string.private_unlock_password_title),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmText = stringResource(R.string.ok),
            onConfirm = { onIntent(BookInfoIntent.SubmitPrivatePassword(password)) },
            dismissText = stringResource(R.string.cancel),
            onDismiss = { onIntent(BookInfoIntent.DismissPrivatePassword) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun BookInfoScreenContent(
    state: BookInfoUiState,
    groups: ImmutableList<BookGroup>,
    onIntent: (BookInfoIntent) -> Unit,
    onBack: () -> Unit,
    bookshelfState: Set<BookShelfKey>,
    otherWorksState: OtherWorksState,
    otherWorksScopeRaw: String,
    otherWorksScopeNames: ImmutableList<String>,
    otherWorksEnabledGroups: ImmutableList<String>,
    otherWorksEnabledSources: ImmutableList<BookSourcePart>,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    sharedCoverKey: String?,
    backdropStyle: BookInfoBackdropStyle?,
    usesDefaultCover: Boolean,
    isEInkTheme: Boolean,
    onNetworkCoverLoadError: (String?) -> Unit,
) {
    val isMiuix = LegadoTheme.composeEngine == ComposeEngine.Miuix
    val intro = state.book?.intro
    val hasWebIntro = remember(intro) { parseBookInfoIntro(intro) is BookInfoIntroContent.Web }
    val scrollBehavior = if (isMiuix) {
        MiuixGlassScrollBehavior(MiuixScrollBehavior())
    } else {
        M3GlassScrollBehavior(TopAppBarDefaults.exitUntilCollapsedScrollBehavior())
    }
    val listState = rememberLazyListState()
    // 关联书籍长按预览：与搜索/发现页一致，用局部状态托管预览 sheet
    var previewRelatedBook by remember { mutableStateOf<SearchBook?>(null) }
    // 「其他作品」范围选择弹窗：点范围/搜索都不自动搜，仅写偏好
    var showOtherWorksScopeSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 资源串在 composable 作用域内解析：LocalContext.current.getString 不感知配置变化，
    // 语言/字体缩放切换后可能拿到过期值（LocalContextGetResourceValueCall）。
    val jumpToAnotherAppMessage = stringResource(R.string.jump_to_another_app)
    val confirmLabel = stringResource(R.string.confirm)
    val readingLabel = stringResource(R.string.reading)
    val jumpToAnotherApp: (Uri) -> Unit = { uri ->
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = jumpToAnotherAppMessage,
                actionLabel = confirmLabel,
            )
            if (result == SnackbarResult.ActionPerformed) {
                context.openUrl(uri)
            }
        }
    }

    // 状态栏模糊只在全局控件模糊关闭时作为补偿层生效，此时 AppScaffold 不注册模糊源，得自备取样层
    val themeSettings = LocalAppUiConfiguration.current.theme
    val standaloneStatusBarBlur = themeSettings.enableStatusBarBlur && !themeSettings.enableBlur
    val standaloneStatusBarHazeState = remember { HazeState() }

    AppScaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            // 转场期把顶栏抬进共享覆盖层（renderInSharedTransitionScopeOverlay）会让顶栏脱离
            // 页面转场、与滑出动画不同步，2026-09-22 真机否决；封面在标题栏处的沉底闪为已知旧瑕疵。
            Box(modifier = Modifier.fillMaxWidth()) {
                val statusBarHeight =
                    WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                BookInfoTopScrim(
                    statusBarHeight = statusBarHeight,
                    hazeState = standaloneStatusBarHazeState,
                )
                BookInfoTransparentTopAppBar(
                    state = state,
                    onMenuAction = { onIntent(BookInfoIntent.MenuAction(it)) },
                    onBackPressed = onBack,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            if (!state.privateLocked) {
                val fabShape = FloatingActionButtonDefaults.extendedFabShape
                val fabBorderColor = LegadoTheme.colorScheme.onSurface
                val fabContainerColor = if (isEInkTheme) {
                    LegadoTheme.colorScheme.surface
                } else {
                    LegadoTheme.colorScheme.primaryContainer
                }
                val fabContentColor = if (isEInkTheme) {
                    LegadoTheme.colorScheme.onSurface
                } else {
                    LegadoTheme.colorScheme.onPrimaryContainer
                }
                ExtendedFloatingActionButton(
                    onClick = { onIntent(BookInfoIntent.ReadClick) },
                    modifier = Modifier
                        .then(
                            if (isEInkTheme) {
                                // FAB 内部 Surface 会在 user modifier 之后绘制容器色，
                                // 外层 Modifier.border 的描边内侧会被盖住只剩半宽；
                                // 这里在内容绘制之后补描边，保证 1.5dp 黑框完整可见。
                                Modifier.drawWithContent {
                                    drawContent()
                                    drawOutline(
                                        outline = fabShape.createOutline(size, layoutDirection, this),
                                        color = fabBorderColor,
                                        style = Stroke(width = 1.5.dp.toPx()),
                                    )
                                }
                            } else {
                                Modifier
                            }
                        )
                        .semantics {
                            contentDescription = readingLabel
                        },
                    shape = fabShape,
                    containerColor = fabContainerColor,
                    contentColor = fabContentColor,
                    elevation = if (isEInkTheme) {
                        FloatingActionButtonDefaults.elevation(
                            defaultElevation = 0.dp,
                            pressedElevation = 0.dp,
                            focusedElevation = 0.dp,
                            hoveredElevation = 0.dp,
                        )
                    } else {
                        FloatingActionButtonDefaults.elevation()
                    },
                    icon = { AppIcon(Icons.Default.Book, null, tint = fabContentColor) },
                    text = { AppText(stringResource(R.string.reading), color = fabContentColor) },
                )
            }
        },
        alwaysDrawBehindBars = true,
        // 避免把 WebView 简介录入模糊或玻璃的正文采样图层（#2610）。
        disableContentSampling = hasWebIntro,
    ) { paddingValues ->
        val book = state.book
        if (state.privateLocked) {
            // 锁定态：整块内容（背景大图、书名/作者/简介、目录入口）一律不渲染，
            // 只给"验证打开"提示。刻意不走"同布局+糊封面+占位条"，因为那仍会把封面
            // 以模糊形式留在页面上；这里连模糊封面都不出现，脱敏更彻底。
            PrivateLockedPage(
                title = stringResource(R.string.private_locked_book_title),
                description = stringResource(
                    if (state.privateAccess.hasPassword) {
                        R.string.private_locked_book_desc
                    } else {
                        R.string.private_content_no_password
                    }
                ),
                actionText = stringResource(
                    if (state.privateAccess.hasPassword) {
                        R.string.private_verify_and_open
                    } else {
                        R.string.set_local_password
                    }
                ),
                onAction = { onIntent(BookInfoIntent.RequestPrivateUnlock) },
                modifier = Modifier.padding(paddingValues),
            )
        } else if (book == null) {
            Box(modifier = Modifier.fillMaxSize())
        } else {
            val resolvedBackdropStyle = requireNotNull(backdropStyle)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (standaloneStatusBarBlur) {
                            Modifier.hazeSource(standaloneStatusBarHazeState)
                        } else {
                            Modifier
                        }
                    )
            ) {
                BookInfoBackdrop(
                    book = book,
                    style = resolvedBackdropStyle,
                    usesDefaultCover = usesDefaultCover,
                )
                AppPullToRefresh(
                    modifier = Modifier.fillMaxSize(),
                    isRefreshing = state.isTocLoading,
                    onRefresh = { onIntent(BookInfoIntent.MenuAction(BookInfoMenuAction.Refresh)) },
                    topPadding = paddingValues.calculateTopPadding(),
                    scrollBehavior = scrollBehavior
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = paddingValues.calculateTopPadding() + 8.dp,
                            bottom = paddingValues.calculateBottomPadding() + 88.dp,
                        ),
                    ) {
                        item {
                            BookInfoHeader(
                                book = book,
                                highlightedTags = state.highlightedTags,
                                coloredTags = state.coloredTags,
                                groupNames = state.groupNames,
                                wordCountHighlighted = state.wordCountHighlighted,
                                enableCustomTagColors = state.enableCustomTagColors,
                                tagBorder = state.bookshelfTagBorder,
                                onCoverClick = { onIntent(BookInfoIntent.CoverClick) },
                                onCoverLongClick = { onIntent(BookInfoIntent.CoverLongClick) },
                                onAuthorClick = { onIntent(BookInfoIntent.AuthorClick(it)) },
                                onBookNameClick = { onIntent(BookInfoIntent.BookNameClick(it)) },
                                onOriginClick = { onIntent(BookInfoIntent.OriginClick) },
                                onNetworkCoverLoadError = {
                                    onNetworkCoverLoadError(book.coverPath)
                                },
                                usesDefaultCover = usesDefaultCover,
                                applySeedOverlay = resolvedBackdropStyle.applySeedOverlay,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                sharedCoverKey = sharedCoverKey,
                            )
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        color = LegadoTheme.colorScheme.surface
                                    )
                                    .padding(top = 8.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                BookInfoActions(
                                    inBookshelf = state.inBookshelf,
                                    onShelfClick = { onIntent(BookInfoIntent.ShelfClick) },
                                    onTocClick = { onIntent(BookInfoIntent.TocClick) },
                                    onGroupClick = { onIntent(BookInfoIntent.GroupClick) },
                                    onSourceClick = { onIntent(BookInfoIntent.ChangeSourceClick) },
                                    onReadRecordClick = { onIntent(BookInfoIntent.ReadRecordClick) },
                                )
                                // 没有角色/知识/事件时整块分区不渲染（分区头部即四个入口）；
                                // 这种情况由溢出菜单的「AI 识别人物」补入口，否则新书永远进不了人物页。
                                if (
                                    state.characters.isNotEmpty() ||
                                    state.knowledgeEntries.isNotEmpty() ||
                                    state.recentEvents.isNotEmpty()
                                ) {
                                    BookInfoCharacters(
                                        characters = state.characters,
                                        onCharacterClick = {
                                            onIntent(BookInfoIntent.CharacterClick(it))
                                        },
                                        onNetworkClick = {
                                            onIntent(BookInfoIntent.CharacterNetworkClick)
                                        },
                                        onViewAllClick = {
                                            onIntent(BookInfoIntent.CharacterListClick)
                                        },
                                        onKnowledgeClick = {
                                            onIntent(BookInfoIntent.KnowledgeListClick)
                                        },
                                        onEventsClick = {
                                            onIntent(BookInfoIntent.EventListClick)
                                        },
                                    )
                                }
                                BookInfoSummary(
                                    book = book,
                                    tocLoadFailed = state.tocLoadFailed,
                                    onRemarkClick = { onIntent(BookInfoIntent.RemarkClick) },
                                    bookSource = state.bookSource,
                                    onJumpToAnotherApp = jumpToAnotherApp,
                                    onIntroButtonClick = { name, click ->
                                        onIntent(BookInfoIntent.IntroButtonClick(name, click))
                                    },
                                    onIntroImageClick = { click ->
                                        onIntent(BookInfoIntent.IntroImageClick(click))
                                    },
                                    onIntroImageLongClick = { source ->
                                        onIntent(BookInfoIntent.IntroImageLongClick(source))
                                    },
                                )
                                state.relatedBooks.forEach { module ->
                                    RelatedBooksBanner(
                                        title = module.title,
                                        books = module.books,
                                        showMore = module.resolvedUrl.isNotBlank(),
                                        onBookClick = { book, _ ->
                                            onIntent(BookInfoIntent.RelatedBookClick(book))
                                        },
                                        onBookLongClick = { book, _ ->
                                            previewRelatedBook = book
                                        },
                                        onMoreClick = {
                                            onIntent(BookInfoIntent.RelatedBooksMore(module.title, module.resolvedUrl))
                                        },
                                    )
                                }
                                OtherWorksSection(
                                    author = book.author,
                                    scopeNames = otherWorksScopeNames,
                                    state = otherWorksState,
                                    enabledGroups = otherWorksEnabledGroups,
                                    enabledSources = otherWorksEnabledSources,
                                    scopeRaw = otherWorksScopeRaw,
                                    bookshelfState = bookshelfState,
                                    onIntent = onIntent,
                                    onPickScope = { showOtherWorksScopeSheet = true },
                                    onPreview = { previewRelatedBook = it },
                                )
        }
        }
    }
}
                }

            }
        }

    val currentSheet = state.sheet
    var renderedSheet by remember { mutableStateOf<BookInfoSheet>(BookInfoSheet.None) }

    LaunchedEffect(currentSheet) {
        if (currentSheet == BookInfoSheet.None) {
            delay(300)
            renderedSheet = BookInfoSheet.None
        } else {
            renderedSheet = currentSheet
        }
    }

    when (val sheet = renderedSheet) {
        BookInfoSheet.None -> Unit
        BookInfoSheet.CoverPicker -> ChangeCoverSheet(
            show = currentSheet == BookInfoSheet.CoverPicker,
            name = state.book?.name.orEmpty(),
            author = state.book?.author.orEmpty(),
            onDismissRequest = { onIntent(BookInfoIntent.DismissSheet) },
            onSelect = { onIntent(BookInfoIntent.SelectCover(it)) },
        )
        BookInfoSheet.GroupPicker -> {
            GroupSelectSheet(
                show = currentSheet == BookInfoSheet.GroupPicker,
                groups = groups,
                currentGroupId = state.book?.group ?: 0L,
                onDismissRequest = { onIntent(BookInfoIntent.DismissSheet) },
                onConfirm = { onIntent(BookInfoIntent.SelectGroup(it)) },
            )
        }
        is BookInfoSheet.SourcePicker -> {
            ChangeSourceSheet(
                show = currentSheet is BookInfoSheet.SourcePicker,
                oldBook = sheet.oldBook,
                onDismissRequest = { onIntent(BookInfoIntent.DismissSheet) },
                onReplace = { source, newBook, toc, options ->
                    onIntent(BookInfoIntent.ReplaceWithSource(source, newBook, toc, options))
                },
                onAddAsNew = { newBook, toc ->
                    onIntent(BookInfoIntent.AddSourceAsNewBook(newBook, toc))
                },
                onReplaceLocal = { localBook, toc, options ->
                    onIntent(BookInfoIntent.ReplaceWithLocalBook(localBook, toc, options))
                },
                onReplaceConflict = { oldBook, source, newBook, toc, options ->
                    onIntent(
                        BookInfoIntent.ReplaceConflictingBook(
                            oldBook = oldBook,
                            source = source,
                            book = newBook,
                            toc = toc,
                            options = options,
                        )
                    )
                },
            )
        }
        BookInfoSheet.ReadRecord -> BookReadRecordSheet(
            show = currentSheet == BookInfoSheet.ReadRecord,
            totalReadTime = state.readRecordTotalTime,
            timelineDays = state.readRecordTimelineDays,
            onDismissRequest = { onIntent(BookInfoIntent.DismissSheet) },
        )
        is BookInfoSheet.WebFiles -> WebFileSheet(
            show = currentSheet is BookInfoSheet.WebFiles,
            files = state.webFiles,
            title = stringResource(R.string.download_and_import_file),
            onDismissRequest = { onIntent(BookInfoIntent.DismissSheet) },
            onSelect = { onIntent(BookInfoIntent.SelectWebFile(it, sheet.openAfterImport)) },
        )
        is BookInfoSheet.ArchiveEntries -> WebFileSheet(
            show = currentSheet is BookInfoSheet.ArchiveEntries,
            files = sheet.entries.map { BookInfoWebFile(it, it) },
            title = stringResource(R.string.import_select_book),
            onDismissRequest = { onIntent(BookInfoIntent.DismissSheet) },
            onSelect = {
                onIntent(
                    BookInfoIntent.SelectArchiveEntry(
                        archiveUri = sheet.archiveUri,
                        entryName = it.name,
                        openAfterImport = sheet.openAfterImport,
                    )
                )
            },
        )
        is BookInfoSheet.Variable -> VariableEditorSheet(
            state = sheet.editor.takeIf { currentSheet is BookInfoSheet.Variable },
            onValueChange = { onIntent(BookInfoIntent.UpdateVariable(it)) },
            onSave = { onIntent(BookInfoIntent.SaveVariable) },
            onDismissRequest = { onIntent(BookInfoIntent.DismissSheet) },
        )
    }

    SearchBookPreviewSheet(
        data = previewRelatedBook,
        onDismissRequest = { previewRelatedBook = null },
        onOpenDetail = { book, _ ->
            previewRelatedBook = null
            onIntent(BookInfoIntent.RelatedBookClick(book))
        },
        onAddToShelf = { book ->
            previewRelatedBook = null
            onIntent(BookInfoIntent.RelatedBookAddToShelf(book))
        },
    )

    val otherWorksScope = BookSearchScope(otherWorksScopeRaw)
    ScopeSelectSheet(
        show = showOtherWorksScopeSheet,
        onDismissRequest = { showOtherWorksScopeSheet = false },
        isAll = otherWorksScope.isAll,
        onSelectAll = {
            onIntent(
                BookInfoIntent.OtherWorksApplyScope(
                    ScopeSelection(emptyList<String>(), emptyList<BookSourcePart>(), false),
                ),
            )
            showOtherWorksScopeSheet = false
        },
        groups = otherWorksEnabledGroups,
        selectedGroups = otherWorksScope.groupNames,
        onToggleGroup = {},
        sources = otherWorksEnabledSources,
        selectedSources = otherWorksScope.sourceUrls,
        onToggleSource = {},
        isSourceScope = otherWorksScope.isSource,
        title = stringResource(R.string.author_works_scope),
        onApplyScope = { selection ->
            onIntent(BookInfoIntent.OtherWorksApplyScope(selection))
            showOtherWorksScopeSheet = false
        },
    )

    BookInfoDialogs(state = state, onIntent = onIntent)
}

@Composable
private fun BookInfoColorTheme(
    theme: ThemeOverrideState?,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseTheme = LocalLegadoThemeColors.current
    val appThemeSettings = LocalAppUiConfiguration.current.theme
    val appThemeMode = ThemeResolver.resolveThemeMode(appThemeSettings.appTheme)
    val isDark = LegadoTheme.isDark
    // 透明主题下封面取色未到位时不能让 fallback 是透明 surface：封面只铺顶部 480dp，
    // 透明 fallback 会先透出黑底，等取色一到又从透明补间到不透明，整页先黑再变正常。
    // 用透明主题的“不透明等价”（WH）做 fallback，两端 surface 都是不透明，进页不再闪黑，
    // 取色到位后从不透明 WH 平滑补间到封面取色配色，最终落回彩色封面主题。
    val opaqueFallback = remember(
        context, appThemeMode, isDark,
        appThemeSettings.isPureBlack, appThemeSettings.paletteStyle,
        appThemeSettings.materialVersion, appThemeSettings.customContrast,
        appThemeSettings.customPrimary, appThemeSettings.customNightPrimary,
    ) {
        ThemeEngine.getColorScheme(
            context = context,
            mode = AppThemeMode.Transparent,
            darkTheme = isDark,
            isAmoled = appThemeSettings.isPureBlack,
            paletteStyle = appThemeSettings.paletteStyle,
            materialVersion = appThemeSettings.materialVersion,
            forceOpaque = true,
            customSeedColor = if (isDark) appThemeSettings.customNightPrimary else appThemeSettings.customPrimary,
            customContrast = appThemeSettings.customContrast,
        )
    }
    val targetColorScheme = when {
        theme != null -> theme.colorScheme
        appThemeMode == AppThemeMode.Transparent -> opaqueFallback
        else -> baseTheme.colorScheme
    }
    val animationSpec = tween<Color>(
        durationMillis = 400,
        easing = FastOutSlowInEasing,
    )
    val targetSeedColor = theme?.seedColor ?: baseTheme.seedColor
    // 「设备默认取色 → 封面取色」的渐变：整色板 400ms 插值。
    //
    // 代价是明确的：插值期间每帧都会产出新的 ColorScheme/LegadoColorScheme/LocalLegadoThemeColors
    // 并重建 Miuix ThemeController，详情页会在转场期间反复重组 + 强制布局。这里仍然选它，
    // 因为一次性切换会在过渡里闪出一帧平台底色（surface），观感上更差。
    val animatedColorScheme = targetColorScheme.animateColorSchemeAsState(animationSpec)
    val animatedSeedColor by animateColorAsState(
        targetValue = targetSeedColor,
        animationSpec = animationSpec,
        label = "book_info_theme_seed",
    )
    ProvideColorSchemeOverride(
        colorScheme = animatedColorScheme,
        seedColor = animatedSeedColor,
        overrideIsDark = theme?.isDark ?: baseTheme.isDark,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookInfoTransparentTopAppBar(
    state: BookInfoUiState,
    onMenuAction: (BookInfoMenuAction) -> Unit,
    onBackPressed: () -> Unit,
    scrollBehavior: GlassTopAppBarScrollBehavior,
) {
    val hazeState = LocalHazeState.current
    val isMiuix = LegadoTheme.composeEngine == ComposeEngine.Miuix
    val isMochi = LegadoTheme.composeEngine == ComposeEngine.Mochi
    // The M3 host supplies 4dp inside each slot. Complete the engine's outer margin.
    val slotEdgePadding = if (isMochi) MochiButtonDefaults.BarHorizontalPadding - 4.dp else 12.dp
    val collapsedColor = if (isMiuix) {
        GlassTopAppBarDefaults.getMiuixAppBarColor()
    } else {
        GlassTopAppBarDefaults.scrolledContainerColor()
    }
    val isAtTop = scrollBehavior.collapsedFraction <= 0.001f
    val resolvedColor = if (isAtTop) Color.Transparent else collapsedColor
    val topBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = resolvedColor,
        scrolledContainerColor = resolvedColor,
    )

    if (isMiuix) {
        val miuixBehavior = (scrollBehavior as? MiuixGlassScrollBehavior)?.miuixBehavior
        val navigationIcon: @Composable () -> Unit = { TopBarNavigationButton(onClick = onBackPressed) }
        val actions: @Composable RowScope.() -> Unit = {
            BookInfoTopBarActions(state = state, onMenuAction = onMenuAction)
        }
        MiuixNativeTopBar(
            title = "",
            scrollBehavior = miuixBehavior,
            defaultWindowInsetsPadding = true,
            navigationIcon = navigationIcon,
            actions = actions,
        ) {
            MiuixBlurredTopBar(scrollBehavior = miuixBehavior, fixedStyle = true) {
                MiuixTopAppBar(
                    title = "",
                    navigationIcon = navigationIcon,
                    actions = actions,
                    color = resolvedColor,
                    scrollBehavior = miuixBehavior,
                )
            }
        }
    } else {
        if (isMochi) ProvideMochiScrollBlurProgress { scrollBehavior.collapsedFraction }
        MediumFlexibleTopAppBar(
            modifier = hazeState?.let { Modifier.responsiveHazeEffectFixedStyle(it) } ?: Modifier,
            title = { AppText(text = "", maxLines = 1) },
            navigationIcon = {
                // This M3 slot contributes 4dp itself. Complete Mochi's 16dp edge margin.
                TopBarNavigationButton(
                    onClick = onBackPressed,
                    modifier = if (isMochi) {
                        Modifier.padding(start = slotEdgePadding)
                    } else Modifier,
                )
            },
            actions = {
                Box(modifier = Modifier.padding(end = slotEdgePadding)) {
                    TopBarActionsRow {
                        BookInfoTopBarActions(
                            state = state,
                            onMenuAction = onMenuAction,
                        )
                    }
                }
            },
            scrollBehavior = (scrollBehavior as? M3GlassScrollBehavior)?.m3Behavior,
            colors = topBarColors,
        )
    }
}

@Composable
private fun rememberBookInfoColorTheme(
    book: BookInfoBookUi?,
    enabled: Boolean,
    usesDefaultCover: Boolean,
    followCoverColor: Boolean,
    defaultCover: String,
    defaultCoverDark: String,
    loadCoverOnlyOnWifi: Boolean,
): ThemeOverrideState? {
    if (
        book == null ||
        !enabled ||
        !followCoverColor
    ) {
        return null
    }

    val imageLoader = koinInject<ImageLoader>()
    val isNight = LegadoTheme.isDark
    val defaultCoverPaths =
        if (isNight) defaultCoverDark else defaultCover
    val coverPath = remember(
        book.name,
        book.author,
        book.coverPath,
        usesDefaultCover,
        isNight,
        defaultCoverPaths,
    ) {
        if (usesDefaultCover) {
            BookCoverModel.getRandomDefaultPath(
                seed = book.name,
                isNight = isNight,
            )
        } else {
            book.coverPath
        }
    } ?: return null
    val sourceOrigin = if (usesDefaultCover) null else book.origin
    val loadOnlyWifi = !usesDefaultCover && loadCoverOnlyOnWifi
    val requestKey = remember(coverPath, sourceOrigin, loadOnlyWifi) {
        listOf(coverPath, sourceOrigin, loadOnlyWifi)
    }

    val seedColor = rememberImageSeedColor(
        imageLoader = imageLoader,
        data = coverPath,
        requestKey = requestKey,
    ) {
        extras[CoverExtras.SourceOrigin] = sourceOrigin
        extras[CoverExtras.LoadOnlyWifi] = loadOnlyWifi
    }

    return rememberThemeOverride(seedColor)
}

private fun resolveBookInfoBackdropStyle(
    book: BookInfoBookUi,
    usesDefaultCover: Boolean,
    defaultCoverBackground: String,
    networkCoverBackground: String,
    isEInkMode: Boolean,
): BookInfoBackdropStyle {
    val backgroundMode = if (usesDefaultCover) {
        defaultCoverBackground
    } else {
        networkCoverBackground
    }
    return resolveBookInfoBackdropStyle(backgroundMode, isEInkMode = isEInkMode)
}

/** 详情页更多菜单的稳定 ID 前缀：`book_` + `BookInfoMenuAction.name`。 */
private const val MENU_PREFIX = "book_"

@Composable
private fun BookInfoTopBarActions(
    state: BookInfoUiState,
    onMenuAction: (BookInfoMenuAction) -> Unit,
) {
    TopBarActionButton(
        onClick = { onMenuAction(BookInfoMenuAction.ReadingMemory) },
        imageVector = Icons.Default.Timeline,
        contentDescription = "阅读记忆"
    )
    // 书源带自定义按钮时才显示，占标题栏第二位；不再进溢出菜单，避免双入口
    if (state.bookSourceUi?.hasCustomButton == true) {
        TopBarActionButton(
            onClick = { onMenuAction(BookInfoMenuAction.CustomButton) },
            imageVector = Icons.Default.Extension,
            contentDescription = stringResource(R.string.custom_button)
        )
    }
    TopBarActionButton(
        onClick = { onMenuAction(BookInfoMenuAction.Edit) },
        imageVector = Icons.Default.Edit,
        contentDescription = stringResource(R.string.edit)
    )
    BookInfoOverflowAction(
        state = state,
        onMenuAction = onMenuAction,
    )
}

@Composable
private fun BookInfoOverflowAction(
    state: BookInfoUiState,
    onMenuAction: (BookInfoMenuAction) -> Unit,
) {
    val book = state.book
    val source = state.bookSourceUi
    // 条件项保留原有顺序与可见性；ID = 前缀 + 枚举名，分派时无歧义还原成动作。
    TopBarActionMenu(
        groups = persistentListOf(
            AppActionGroup(
                id = "book_info_menu",
                actions = buildList {
                    // 知识/人物分区在角色、知识、事件都为空时整块不渲染，人物页就没有了入口。
                    // 这时补一个「AI 识别人物」直达项：点开即进入人物页并弹出识别面板。
                    if (
                        state.characters.isEmpty() &&
                        state.knowledgeEntries.isEmpty() &&
                        state.recentEvents.isEmpty()
                    ) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.AiIdentifyCharacters.name}",
                                label = stringResource(R.string.ai_identify_characters),
                            )
                        )
                    }
                    if (source?.hasCustomButton == true) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.CustomButton.name}",
                                label = stringResource(R.string.custom_button),
                            )
                        )
                    }
                    if (state.inBookshelf) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.Edit.name}",
                                label = stringResource(R.string.edit),
                            )
                        )
                    }
                    add(
                        AppAction(
                            id = "$MENU_PREFIX${BookInfoMenuAction.Refresh.name}",
                            label = stringResource(R.string.refresh),
                        )
                    )
                    add(
                        AppAction(
                            id = "$MENU_PREFIX${BookInfoMenuAction.ReadRecord.name}",
                            label = stringResource(R.string.read_record),
                        )
                    )
                    if (state.inBookshelf && book != null) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.ToggleReadRecordDisabled.name}",
                                label = stringResource(R.string.book_disable_read_record),
                                checked = book.disableReadRecord,
                            )
                        )
                    }
                    if (book?.isLocal == true) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.SyncRemote.name}",
                                label = stringResource(R.string.re_sync_webdav),
                            )
                        )
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.Upload.name}",
                                label = stringResource(R.string.upload_to_remote),
                            )
                        )
                    }
                    if (source?.hasLogin == true) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.Login.name}",
                                label = stringResource(R.string.login),
                            )
                        )
                    }
                    if (source != null) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.SetSourceVariable.name}",
                                label = stringResource(R.string.set_source_variable),
                            )
                        )
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.SetBookVariable.name}",
                                label = stringResource(R.string.set_book_variable),
                            )
                        )
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.CopyBookUrl.name}",
                                label = stringResource(R.string.copy_book_url),
                            )
                        )
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.CopyTocUrl.name}",
                                label = stringResource(R.string.copy_toc_url),
                            )
                        )
                    }
                    add(
                        AppAction(
                            id = "$MENU_PREFIX${BookInfoMenuAction.Top.name}",
                            label = stringResource(R.string.to_top),
                        )
                    )
                    if (book?.isLocal == false) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.ToggleCanUpdate.name}",
                                label = stringResource(R.string.allow_update),
                                checked = book.canUpdate,
                            )
                        )
                    }
                    if (book?.isLocal == true && book.type and BookType.text > 0) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.ToggleSplitLongChapter.name}",
                                label = stringResource(R.string.split_long_chapter),
                                checked = book.splitLongChapter,
                            )
                        )
                    }
                    add(
                        AppAction(
                            id = "$MENU_PREFIX${BookInfoMenuAction.ToggleDeleteAlert.name}",
                            label = stringResource(R.string.delete_alert),
                            checked = state.deleteAlertEnabled,
                        )
                    )
                    add(
                        AppAction(
                            id = "$MENU_PREFIX${BookInfoMenuAction.ClearCache.name}",
                            label = stringResource(R.string.clear_cache),
                        )
                    )
                    if (book != null && io.legado.app.help.book.supportsOrphanRecovery(book.type)
                    ) {
                        add(
                            AppAction(
                                id = "$MENU_PREFIX${BookInfoMenuAction.CacheRecovery.name}",
                                label = stringResource(R.string.feature_orphan_recovery_book_menu),
                            )
                        )
                    }
                    add(
                        AppAction(
                            id = "$MENU_PREFIX${BookInfoMenuAction.ShowLog.name}",
                            label = stringResource(R.string.log),
                        )
                    )
                    add(
                        AppAction(
                            id = "$MENU_PREFIX${BookInfoMenuAction.TogglePrivate.name}",
                            label = stringResource(
                                if (state.bookPrivate) {
                                    R.string.private_unmark_book
                                } else {
                                    R.string.private_mark_book
                                }
                            ),
                            checked = state.bookPrivate,
                        )
                    )
                }.toImmutableList(),
            ),
        ),
        onAction = { id ->
            BookInfoMenuAction.entries
                .firstOrNull { id == "$MENU_PREFIX${it.name}" }
                ?.let(onMenuAction)
        },
    )
}

@Composable
private fun BookInfoBackdrop(
    book: BookInfoBookUi,
    style: BookInfoBackdropStyle,
    usesDefaultCover: Boolean,
) {
    val backdropState = remember(
        book.name,
        book.author,
        book.coverPath,
        book.origin,
        usesDefaultCover,
        style,
    ) {
        BookInfoBackdropState(
            name = book.name,
            author = book.author,
            coverPath = if (usesDefaultCover) null else book.coverPath,
            sourceOrigin = if (usesDefaultCover) null else book.origin,
            style = style,
        )
    }
    val seedOverlay = lerp(
        LegadoTheme.colorScheme.secondaryContainer,
        LegadoTheme.seedColor,
        0.42f
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clearAndSetSemantics { }
    ) {
        Crossfade(
            targetState = backdropState,
            animationSpec = tween(800),
            label = "BackdropCrossfade"
        ) { currentBook ->
            if (currentBook.style.showCover) {
                BookCoverImage(
                    name = currentBook.name,
                    author = currentBook.author,
                    path = currentBook.coverPath,
                    sourceOrigin = currentBook.sourceOrigin,
                    memoryCacheKey = currentBook.coverPath?.let { "$it#book-info-backdrop" },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(480.dp)
                        .then(
                            when {
                                currentBook.style.washoutCover -> Modifier.alpha(0.18f)
                                currentBook.style.blurCover -> Modifier.blur(24.dp)
                                else -> Modifier
                            }
                        ),
                    contentScale = ContentScale.Crop,
                    showLoadingPlaceholder = false,
                    requestBuilder = {
                        size(Size(384, 384))
                    }
                )
            }
        }
        if (style.applySeedOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(seedOverlay.copy(alpha = 0.34f))
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = if (style.washoutCover) {
                            arrayOf(
                                0f to Color.Transparent,
                                0.30f to LegadoTheme.colorScheme.surface.copy(alpha = 0.25f),
                                0.48f to LegadoTheme.colorScheme.surface.copy(alpha = 0.85f),
                                0.58f to LegadoTheme.colorScheme.surface,
                                1f to LegadoTheme.colorScheme.surface,
                            )
                        } else {
                            arrayOf(
                                0f to Color.Transparent,
                                0.20f to if (style.applySeedOverlay) {
                                    seedOverlay.copy(alpha = 0.10f)
                                } else {
                                    Color.Transparent
                                },
                                0.40f to if (style.applySeedOverlay) {
                                    seedOverlay.copy(alpha = 0.18f)
                                } else {
                                    LegadoTheme.colorScheme.surface.copy(alpha = 0.35f)
                                },
                                0.60f to LegadoTheme.colorScheme.surface.copy(alpha = 0.85f),
                                0.80f to LegadoTheme.colorScheme.surface,
                                1f to LegadoTheme.colorScheme.surface,
                            )
                        }
                    )
                )
        )
    }
}

@Composable
private fun BookInfoTopScrim(statusBarHeight: Dp, hazeState: HazeState) {
    // hazeState 由调用方给出：全局模糊关闭时 LocalHazeState 为 null，
    // 状态栏补偿层要用页面自备的取样层。
    // 模糊框高度即为状态栏高度：渐进 1f→0f 从状态栏顶部满模糊、到底部归零，
    // 与下方无模糊内容自然衔接，不额外外扩。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(statusBarHeight)
            .responsiveHazeEffectStatusBar(hazeState)
    )
}

private data class BookInfoBackdropState(
    val name: String,
    val author: String,
    val coverPath: String?,
    val sourceOrigin: String?,
    val style: BookInfoBackdropStyle,
)

@Composable
private fun BookInfoOverflowMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    state: BookInfoUiState,
    onMenuAction: (BookInfoMenuAction) -> Unit,
) {
    val book = state.book
    RoundDropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest) {
        if (state.bookSourceUi?.hasCustomButton == true) {
            RoundDropdownMenuItem(
                text = stringResource(R.string.custom_button),
                onClick = { onMenuAction(BookInfoMenuAction.CustomButton) }
            )
        }
        if (state.inBookshelf) {
            RoundDropdownMenuItem(
                text = stringResource(R.string.edit),
                onClick = { onMenuAction(BookInfoMenuAction.Edit) }
            )
        }
        RoundDropdownMenuItem(
            text = stringResource(R.string.refresh),
            onClick = { onMenuAction(BookInfoMenuAction.Refresh) }
        )
        RoundDropdownMenuItem(
            text = stringResource(R.string.read_record),
            onClick = { onMenuAction(BookInfoMenuAction.ReadRecord) }
        )
        if (state.inBookshelf && book != null) {
            RoundDropdownMenuItem(
                text = stringResource(R.string.book_disable_read_record),
                onClick = { onMenuAction(BookInfoMenuAction.ToggleReadRecordDisabled) },
                isSelected = book.disableReadRecord,
            )
        }
        if (book?.isLocal == true) {
            RoundDropdownMenuItem(
                text = stringResource(R.string.re_sync_webdav),
                onClick = { onMenuAction(BookInfoMenuAction.SyncRemote) }
            )
            RoundDropdownMenuItem(
                text = stringResource(R.string.upload_to_remote),
                onClick = { onMenuAction(BookInfoMenuAction.Upload) }
            )
        }
        if (state.bookSourceUi?.hasLogin == true) {
            RoundDropdownMenuItem(
                text = stringResource(R.string.login),
                onClick = { onMenuAction(BookInfoMenuAction.Login) }
            )
        }
        if (state.bookSourceUi != null) {
            RoundDropdownMenuItem(
                text = stringResource(R.string.set_source_variable),
                onClick = { onMenuAction(BookInfoMenuAction.SetSourceVariable) }
            )
            RoundDropdownMenuItem(
                text = stringResource(R.string.set_book_variable),
                onClick = { onMenuAction(BookInfoMenuAction.SetBookVariable) }
            )
            RoundDropdownMenuItem(
                text = stringResource(R.string.copy_book_url),
                onClick = { onMenuAction(BookInfoMenuAction.CopyBookUrl) }
            )
            RoundDropdownMenuItem(
                text = stringResource(R.string.copy_toc_url),
                onClick = { onMenuAction(BookInfoMenuAction.CopyTocUrl) }
            )
        }
        RoundDropdownMenuItem(
            text = stringResource(R.string.to_top),
            onClick = { onMenuAction(BookInfoMenuAction.Top) }
        )
        // 与书架多选"标记私密"同一显示口径：没设本地密码时标了也不生效，入口就不出现
        if (state.privateAccess.hasPassword) {
            RoundDropdownMenuItem(
                text = stringResource(
                    if (state.bookPrivate) {
                        R.string.private_unmark_book
                    } else {
                        R.string.private_mark_book
                    }
                ),
                onClick = { onMenuAction(BookInfoMenuAction.TogglePrivate) }
            )
        }
        if (book?.isLocal == false ){
            RoundDropdownMenuItem(
                text = stringResource(R.string.allow_update),
                onClick = { onMenuAction(BookInfoMenuAction.ToggleCanUpdate) },
                isSelected = book.canUpdate
            )
        }
        if (book?.isLocal == true && book.type and BookType.text > 0) {
            RoundDropdownMenuItem(
                text = stringResource(R.string.split_long_chapter),
                onClick = { onMenuAction(BookInfoMenuAction.ToggleSplitLongChapter) },
                isSelected = book.splitLongChapter
            )
        }
        RoundDropdownMenuItem(
            text = stringResource(R.string.delete_alert),
            onClick = { onMenuAction(BookInfoMenuAction.ToggleDeleteAlert) },
            isSelected = state.deleteAlertEnabled
        )
        RoundDropdownMenuItem(
            text = stringResource(R.string.clear_cache),
            onClick = { onMenuAction(BookInfoMenuAction.ClearCache) }
        )
        RoundDropdownMenuItem(
            text = stringResource(R.string.log),
            onClick = { onMenuAction(BookInfoMenuAction.ShowLog) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookInfoHeader(
    book: BookInfoBookUi,
    highlightedTags: List<HighlightedTag>,
    coloredTags: List<BookTagUi>,
    groupNames: String?,
    wordCountHighlighted: Boolean,
    enableCustomTagColors: Boolean,
    tagBorder: Boolean,
    onCoverClick: () -> Unit,
    onCoverLongClick: () -> Unit,
    onAuthorClick: (Boolean) -> Unit,
    onBookNameClick: (Boolean) -> Unit,
    onOriginClick: () -> Unit,
    onNetworkCoverLoadError: () -> Unit,
    usesDefaultCover: Boolean,
    applySeedOverlay: Boolean,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    sharedCoverKey: String?,
) {
    val coverDescription = stringResource(R.string.a11y_book_cover_actions, book.name)
    val coverPath = if (usesDefaultCover) null else book.coverPath
    // “限制封面比例”设置开启（默认）时固定 5:7，与旧版一致；关闭后按原图比例自适应
    val allowCoverRatioAdapt =
        !LocalAppUiConfiguration.current.cover.restrictCoverRatio
    // 初始值优先取该封面已加载过的比例缓存，重进详情页不必先回弹 5:7 再等图重载
    val coverAspectRatioState = remember(allowCoverRatioAdapt, book.bookUrl, coverPath) {
        mutableFloatStateOf(
            if (allowCoverRatioAdapt) {
                cachedCoverAspectRatio(coverPath) ?: BOOK_INFO_COVER_DEFAULT_ASPECT_RATIO
            } else {
                BOOK_INFO_COVER_DEFAULT_ASPECT_RATIO
            }
        )
    }
    val coverHeightDp = bookInfoCoverHeightDp(
        if (allowCoverRatioAdapt) coverAspectRatioState.floatValue
        else BOOK_INFO_COVER_DEFAULT_ASPECT_RATIO
    )
    // 比例合法性已在 BookCoverImage 上报前校验，这里直接写入
    val onCoverImageAspectRatio: ((Float) -> Unit)? = if (allowCoverRatioAdapt) {
        { aspectRatio -> coverAspectRatioState.floatValue = aspectRatio }
    } else null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        if (applySeedOverlay) {
                            lerp(LegadoTheme.colorScheme.surface, LegadoTheme.seedColor, 0.08f)
                                .copy(alpha = 0.5f)
                        } else {
                            LegadoTheme.colorScheme.surface.copy(alpha = 0.5f)
                        },
                        LegadoTheme.colorScheme.surface,
                    )
                )
            )
            .padding(top = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .width(BOOK_INFO_COVER_WIDTH_DP.dp)
                        .height(coverHeightDp.dp)
                        .combinedClickable(onClick = onCoverClick, onLongClick = onCoverLongClick)
                        .semantics {
                            role = Role.Button
                            contentDescription = coverDescription
                        }
                ) {
                    CoilBookCover(
                        name = book.name,
                        author = book.author,
                        path = coverPath,
                        sourceOrigin = if (usesDefaultCover) null else book.origin,
                        // 传 bookUrl 供别名缓存键。详情页故意不设 preferCache：
                        // 在线时仍走完整链路拉新链接并刷新别名，保证封面换图后书架也能更新；
                        // 精确命中时同样不跑脚本。
                        bookUrl = book.bookUrl,
                        onError = onNetworkCoverLoadError,
                        modifier = Modifier.fillMaxSize(),
                        showLoadingPlaceholder = sharedCoverKey == null,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        sharedCoverKey = sharedCoverKey,
                        onImageAspectRatio = onCoverImageAspectRatio,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .align(Alignment.CenterVertically)
                        .padding(top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    var showTitleMenu by remember { mutableStateOf(false) }
                    var isTitleExpanded by rememberSaveable { mutableStateOf(false) }
                    Box {
                        AnimatedTextLine(
                            text = book.name,
                            style = LegadoTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = if (isTitleExpanded) Int.MAX_VALUE else 2,
                            modifier = Modifier.combinedClickable(
                                onClick = { onBookNameClick(false) },
                                onLongClick = { showTitleMenu = true }
                            )
                        )
                        RoundDropdownMenu(
                            expanded = showTitleMenu,
                            onDismissRequest = { showTitleMenu = false }
                        ) {
                            RoundDropdownMenuItem(
                                text = stringResource(R.string.search),
                                onClick = {
                                    showTitleMenu = false
                                    onBookNameClick(true)
                                }
                            )
                            RoundDropdownMenuItem(
                                text = stringResource(if (isTitleExpanded) R.string.collapse else R.string.expand),
                                onClick = {
                                    showTitleMenu = false
                                    isTitleExpanded = !isTitleExpanded
                                }
                            )
                        }
                    }
                    AnimatedTextLine(
                        text = stringResource(R.string.author_show, book.realAuthor),
                        style = LegadoTheme.typography.bodyLarge,
                        color = LegadoTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.combinedClickable(
                            onClick = { onAuthorClick(false) },
                            onLongClick = { onAuthorClick(true) }
                        )
                    )
                    AnimatedTextLine(
                        text = stringResource(R.string.origin_show, book.originName),
                        style = LegadoTheme.typography.labelMedium,
                        color = LegadoTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = onOriginClick)
                    )
                }
            }
            val wordCount = book.wordCount
            val effectiveHighlightedTags =
                if (wordCountHighlighted && !wordCount.isNullOrBlank()) {
                    highlightedTags + HighlightedTag(
                        matchedLabels = listOf(formatWordCount(wordCount)),
                        title = stringResource(R.string.word_count_tag_title),
                    )
                } else {
                    highlightedTags
                }
            if (effectiveHighlightedTags.isNotEmpty()) {
                HighlightTagRow(tags = effectiveHighlightedTags)
            }
            if (coloredTags.isNotEmpty() || !groupNames.isNullOrBlank() || (!wordCountHighlighted && !book.wordCount.isNullOrBlank())) {
                val kindListState = rememberLazyListState()
                LazyRow(
                    state = kindListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fadingEdge(kindListState),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    groupNames?.takeIf { it.isNotBlank() }?.let {
                        item(key = "group-$it") {
                            TagChip(
                                tag = stringResource(R.string.group_s, it),
                                showColoredBorder = tagBorder,
                            )
                        }
                    }
                    items(
                        items = coloredTags,
                        key = { tag -> "colored-${tag.id}-${tag.name}" }
                    ) { tag ->
                        val tagColor = if (enableCustomTagColors && tag.color != 0L) {
                            tag.color
                        } else {
                            null
                        }
                        TagChip(
                            tag = formatWordCount(tag.name),
                            color = tagColor,
                            showColoredBorder = tagBorder,
                        )
                    }
                    book.wordCount?.takeIf { !wordCountHighlighted && it.isNotBlank() }?.let {
                        item(key = "wordcount") {
                            TagChip(
                                tag = formatWordCount(it),
                                showColoredBorder = tagBorder,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookInfoActions(
    inBookshelf: Boolean,
    onShelfClick: () -> Unit,
    onTocClick: () -> Unit,
    onGroupClick: () -> Unit,
    onSourceClick: () -> Unit,
    onReadRecordClick: () -> Unit,
) {
    var awaitingShelfAddition by rememberSaveable { mutableStateOf(false) }
    var showShelfRemoveHint by rememberSaveable { mutableStateOf(false) }
    var showLongPressGroupHint by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(inBookshelf) {
        if (awaitingShelfAddition && inBookshelf) {
            awaitingShelfAddition = false
            showShelfRemoveHint = true
            delay(1000)
            showShelfRemoveHint = false
            showLongPressGroupHint = true
            delay(1000)
            showLongPressGroupHint = false
        } else if (!inBookshelf) {
            awaitingShelfAddition = false
            showShelfRemoveHint = false
            showLongPressGroupHint = false
        }
    }

    val shelfLabel = when {
        showShelfRemoveHint -> stringResource(R.string.click_to_remove)
        showLongPressGroupHint -> stringResource(R.string.long_press_group)
        inBookshelf -> stringResource(R.string.already_in_bookshelf)
        else -> stringResource(R.string.add_to_bookshelf)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
                .background(LegadoTheme.colorScheme.surface)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BookInfoActionCard(
            modifier = Modifier.weight(1f),
            icon = if (inBookshelf) Icons.Outlined.Book else Icons.Default.BookmarkAdd,
            label = shelfLabel,
            onLongClick = onGroupClick,
            onClick = {
                if (!inBookshelf) {
                    awaitingShelfAddition = true
                } else {
                    awaitingShelfAddition = false
                    showShelfRemoveHint = false
                    showLongPressGroupHint = false
                }
                onShelfClick()
            },
        )
        BookInfoActionCard(
            modifier = Modifier.weight(1f),
            icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
            label = stringResource(R.string.view_toc),
            onClick = onTocClick
        )
        BookInfoActionCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Default.Code,
            label = stringResource(R.string.change_origin),
            onClick = onSourceClick
        )
        BookInfoActionCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Default.Timeline,
            label = stringResource(R.string.read_record),
            onClick = onReadRecordClick
        )
    }
}

@Composable
private fun BookInfoActionCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.Button
            // 可见文案由文本节点朗读，这里不覆盖 contentDescription；
            // 在语义块内读取 contentDescription 会直接抛 UnsupportedOperationException。
        },
        onLongClick = onLongClick,
        onClick = onClick,
        containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
        contentColor = LegadoTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(icon, null)
            AnimatedTextLine(
                text = label,
                style = LegadoTheme.typography.bodySmall,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun BookInfoSummary(
    book: BookInfoBookUi,
    tocLoadFailed: Boolean,
    onRemarkClick: () -> Unit,
    bookSource: BookSource?,
    onJumpToAnotherApp: (Uri) -> Unit,
    onIntroButtonClick: (name: String, click: String) -> Unit,
    onIntroImageClick: (click: String) -> Unit,
    onIntroImageLongClick: (source: String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LegadoTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AnimatedTextLine(
            text = stringResource(R.string.toc_s, book.durChapterTitle ?: stringResource(R.string.loading)),
            style = LegadoTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        AnimatedTextLine(
            text = stringResource(R.string.lasted_show, book.latestChapterTitle ?: ""),
            style = LegadoTheme.typography.bodyMedium,
            color = LegadoTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedTextLine(
                text = stringResource(R.string.read_chapter_total, book.totalChapterNum),
                style = LegadoTheme.typography.labelMedium,
                color = LegadoTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            AppText(
                text = "|",
                color = LegadoTheme.colorScheme.secondary
            )
            AnimatedTextLine(
                text = when {
                    book.durChapterIndex == 0 && book.durChapterPos == 0 -> stringResource(R.string.is_unread)
                    book.durChapterIndex + 1 == book.totalChapterNum && book.totalChapterNum > 0 ->
                        stringResource(R.string.is_read_finished)
                    else -> stringResource(R.string.read_chapter_index, book.durChapterIndex + 1)
                },
                style = LegadoTheme.typography.labelMedium,
                color = LegadoTheme.colorScheme.secondary,
            )
            if (tocLoadFailed) {
                AppText(
                    text = " · ",
                    color = LegadoTheme.colorScheme.secondary
                )
                AnimatedTextLine(
                    text = stringResource(R.string.error_load_toc),
                    style = LegadoTheme.typography.labelMedium,
                    color = LegadoTheme.colorScheme.error
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        book.remark?.takeIf { it.isNotBlank() }?.let { remark ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onRemarkClick,
                containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AnimatedTextLine(
                        text = remark,
                        style = LegadoTheme.typography.labelMediumEmphasized
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        BookInfoIntro(
            intro = book.intro,
            baseUrl = book.bookUrl
                .takeIf { it.startsWith("http", true) }
                ?.substringBefore(","),
            bookSource = bookSource,
            onJumpToAnotherApp = onJumpToAnotherApp,
            onButtonClick = onIntroButtonClick,
            onImageClick = onIntroImageClick,
            onImageLongClick = onIntroImageLongClick,
        )
    }
}

/**
 * 上游书籍详情页的简介渲染：
 * - `<useweb>...<` 用 WebView 渲染（注入缓存/书源/Java 桥接 JS，处理 legado/yuedu 等 scheme）
 * - `<usehtml>...<` 用 HTML 渲染（含行内图片/链接/样式）
 * - `<md>...<` 用 Markdown 渲染
 * - 其余纯文本
 */
@Composable
private fun BookInfoIntro(
    intro: String?,
    baseUrl: String?,
    bookSource: BookSource?,
    onJumpToAnotherApp: (Uri) -> Unit,
    onButtonClick: (name: String, click: String) -> Unit,
    onImageClick: (click: String) -> Unit,
    onImageLongClick: (source: String) -> Unit,
) {
    val context = LocalContext.current
    val content = remember(intro) { parseBookInfoIntro(intro) }
    if (content == null) {
        AnimatedTextLine(
            text = stringResource(R.string.intro_show_null),
            style = LegadoTheme.typography.bodyMedium,
        )
        return
    }
    var expanded by rememberSaveable(intro) { mutableStateOf(false) }
    val collapsedMaxHeight = 132.dp
    val density = LocalDensity.current
    var isOverflowing by remember(intro) { mutableStateOf(false) }

    val introContent: @Composable () -> Unit = {
        when (val c = content) {
            is BookInfoIntroContent.Web -> BookInfoWebIntro(
                html = c.html,
                baseUrl = baseUrl,
                bookSource = bookSource,
                onJumpToAnotherApp = onJumpToAnotherApp,
            )

            is BookInfoIntroContent.Html -> HtmlContent(
                html = c.html,
                interactive = true,
                onButtonClick = onButtonClick,
                onImageClick = onImageClick,
                onImageLongClick = onImageLongClick,
                imageModel = { imageUrl ->
                    buildCoverImageRequest(
                        context = context,
                        data = imageUrl,
                        sourceOrigin = bookSource?.bookSourceUrl,
                        loadOnlyWifi = false,
                    )
                },
            )

            is BookInfoIntroContent.Markdown -> MarkdownBlock(
                content = c.markdown,
                imageModel = { imageUrl ->
                    buildCoverImageRequest(
                        context = context,
                        data = imageUrl,
                        sourceOrigin = bookSource?.bookSourceUrl,
                        loadOnlyWifi = false,
                    )
                },
                onImageClick = onImageClick,
                onImageLongClick = onImageLongClick,
            )

            is BookInfoIntroContent.Plain -> AnimatedTextLine(
                text = c.text,
                style = LegadoTheme.typography.bodyMedium,
            )
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    enabled = isOverflowing,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                ) { expanded = !expanded }
        ) {
            SelectionContainer {
                IntroCollapsibleLayout(
                    expanded = expanded,
                    collapsedMaxHeight = collapsedMaxHeight,
                    density = density,
                    onOverflowingChange = { isOverflowing = it },
                    modifier = Modifier.fillMaxWidth(),
                    content = introContent,
                )
            }
            if (!expanded && isOverflowing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(36.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    LegadoTheme.colorScheme.surface,
                                )
                            )
                        )
                )
            }
        }
    }
}

/**
 * 简介折叠容器：先以不限制最大高度的约束测量内容自然高度，判断是否超出折叠高度，
 * 再决定实际展示高度（展开=自然高度，折叠且未超出=自然高度，折叠且超出=折叠高度并截断）。
 * 这样折叠态下的溢出检测不再被 heightIn 约束干扰，展开/收起按钮能正常出现。
 */
@Composable
private fun IntroCollapsibleLayout(
    expanded: Boolean,
    collapsedMaxHeight: Dp,
    density: Density,
    onOverflowingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val maxHeightPx = with(density) { collapsedMaxHeight.roundToPx() }
    val lastOverflowing = remember { mutableStateOf(false) }
    // 同一 Measurable 只能 measure 一次，折叠态溢出用裁剪截断，不能再 measure 一次。
    Layout(
        content = content,
        modifier = modifier.clipToBounds(),
    ) { measurables, constraints ->
        val measurable = measurables.first()
        val natural = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
        val overflowing = natural.height > maxHeightPx
        val finalHeight = when {
            expanded -> natural.height
            !overflowing -> natural.height
            else -> maxHeightPx
        }
        if (overflowing != lastOverflowing.value) {
            lastOverflowing.value = overflowing
            onOverflowingChange(overflowing)
        }
        layout(natural.width, finalHeight) {
            natural.placeRelative(0, 0)
        }
    }
}

private sealed interface BookInfoIntroContent {
    data class Web(val html: String) : BookInfoIntroContent
    data class Html(val html: String) : BookInfoIntroContent
    data class Markdown(val markdown: String) : BookInfoIntroContent
    data class Plain(val text: String) : BookInfoIntroContent
}

/**
 * 解析简介前缀，与上游 showBookIntro 一致：
 * 前缀 `<useweb>`/`<usehtml>`/`<md>`（忽略大小写）后直到最后一个 `<` 之间的内容为待渲染文本；
 * 前缀残缺时按纯文本回退。
 */
private fun parseBookInfoIntro(intro: String?): BookInfoIntroContent? {
    if (intro.isNullOrBlank()) return null
    return when {
        intro.startsWith("<useweb>", ignoreCase = true) -> {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 8) {
                BookInfoIntroContent.Plain(HtmlFormatter.formatDisplayText(intro))
            } else {
                BookInfoIntroContent.Web(intro.substring(8, lastIndex))
            }
        }

        intro.startsWith("<usehtml>", ignoreCase = true) -> {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 9) {
                BookInfoIntroContent.Plain(HtmlFormatter.formatDisplayText(intro))
            } else {
                BookInfoIntroContent.Html(intro.substring(9, lastIndex))
            }
        }

        intro.startsWith("<md>", ignoreCase = true) -> {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 4) {
                BookInfoIntroContent.Plain(HtmlFormatter.formatDisplayText(intro))
            } else {
                BookInfoIntroContent.Markdown(intro.substring(4, lastIndex))
            }
        }

        else -> BookInfoIntroContent.Plain(HtmlFormatter.formatDisplayText(intro))
    }
}

/**
 * `<useweb>` 简介：用 WebView 渲染，注入与上游一致的 JS 桥接
 * （WebCacheManager 缓存、书源对象、WebJsExtensions），
 * 并处理 legado/yuedu scheme（导入）与其他 scheme（确认后跳转）。
 *
 * WebView 经 [WebViewContainerCompose] 的 FrameLayout 间接挂载（#2468）。
 */
@Composable
private fun BookInfoWebIntro(
    html: String,
    baseUrl: String?,
    bookSource: BookSource?,
    onJumpToAnotherApp: (Uri) -> Unit,
) {
    val context = LocalContext.current
    // 初始高度先给一屏，否则 WebView 在 0 高度下不会被布局，也就无法测量内容高度
    // 分屏/折叠屏下物理屏高不等于容器高，初始占位高度按窗口容器算
    val pageHeight = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }.coerceAtLeast(320.dp)
    val textColor = LegadoTheme.colorScheme.onSurface
    val textColorHex = remember(textColor) {
        ColorUtils.intToString(textColor.toArgb())
    }
    val wrappedHtml = remember(html, textColorHex) {
        buildBookInfoWebIntroHtml(html, textColorHex)
    }
    val loadKey = remember(baseUrl, wrappedHtml) { "${baseUrl.orEmpty()}\n$wrappedHtml" }
    val contentHeightState = remember(loadKey) { mutableStateOf<Dp?>(null) }
    val loadedKeyState = remember { mutableStateOf<String?>(null) }
    val isCurrentLoad = { loadedKeyState.value == loadKey }
    val jumpToAnotherApp by rememberUpdatedState(onJumpToAnotherApp)
    // 首次测量立即收起整屏占位；后续内容变化（图片加载等）防抖后一次性提交，
    // 减少加载后的 resize 次数
    val pendingCssHeightState = remember(loadKey) { mutableStateOf<Float?>(null) }
    // evaluateJavascript 返回的是 CSS px，与 Compose dp 等值，不能再乘/除 density
    val onCssHeight: (Float) -> Unit = { cssHeight ->
        if (contentHeightState.value == null) {
            contentHeightState.value = cssHeight.dp
        } else {
            pendingCssHeightState.value = cssHeight
        }
    }
    LaunchedEffect(pendingCssHeightState.value) {
        val cssHeight = pendingCssHeightState.value ?: return@LaunchedEffect
        delay(400)
        val next = cssHeight.dp
        val current = contentHeightState.value
        if (current == null || abs(current.value - next.value) > 8f) {
            contentHeightState.value = next
        }
    }
    // 书源变化（关联书籍换源等）时整体重建：JavascriptInterface 绑定了源对象
    key(bookSource?.bookSourceUrl) {
        WebViewContainerCompose(
            modifier = Modifier
                .fillMaxWidth()
                .height(contentHeightState.value ?: pageHeight),
            createWebView = { context ->
                createBookInfoWebIntroWebView(context, bookSource)
            },
            update = { webView ->
                if (loadedKeyState.value != loadKey) {
                    loadedKeyState.value = loadKey
                    // client 与触摸监听持有本次加载的状态闭包，只在换载时重建，
                    // 不随每次重组重复创建
                    webView.webViewClient = buildBookInfoWebIntroClient(
                        context = context,
                        isCurrentLoad = isCurrentLoad,
                        onCssHeight = onCssHeight,
                        onJumpToAnotherApp = { jumpToAnotherApp(it) },
                    )
                    webView.setOnTouchListener { _, event ->
                        if (
                            event.action == MotionEvent.ACTION_UP ||
                            event.action == MotionEvent.ACTION_CANCEL
                        ) {
                            scheduleBookInfoWebIntroHeightMeasure(
                                webView = webView,
                                isCurrentLoad = isCurrentLoad,
                                onCssHeight = onCssHeight,
                                delays = bookInfoWebIntroTouchMeasureDelays,
                            )
                        }
                        false
                    }
                    webView.stopLoading()
                    webView.loadDataWithBaseURL(baseUrl, wrappedHtml, "text/html", "utf-8", baseUrl)
                }
            },
        )
    }
}

/**
 * 详情页 `<useweb>` 简介的 WebView：实例级配置（settings、JS 桥接、ChromeClient），
 * 随 [WebViewContainerCompose] 的 factory 创建。
 */
@SuppressLint("SetJavaScriptEnabled")
private fun createBookInfoWebIntroWebView(context: Context, bookSource: BookSource?): WebView =
    WebView(context).apply {
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            blockNetworkImage = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            mediaPlaybackRequiresUserGesture = false
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
        }
        // useweb 简介可能是整页 HTML：禁用 overscroll 与滚动条，滚动交给外层 LazyColumn
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        webChromeClient = buildBookInfoWebChromeClient()
        addJavascriptInterface(WebCacheManager, WebJsExtensions.nameCache)
        bookSource?.let { source ->
            addJavascriptInterface(source as BaseSource, WebJsExtensions.nameSource)
            addJavascriptInterface(
                WebJsExtensions(source, null, this),
                WebJsExtensions.nameJava
            )
        }
    }

/**
 * `<useweb>` 简介的 HTML 外壳：透明背景 + viewport + 主题文字色。
 * 缺少 viewport 时 WebView 会按 980px 视口布局，简介排版会塌缩。
 */
private fun buildBookInfoWebIntroHtml(html: String, textColorHex: String): String = """
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <style>
        html, body {
          background: transparent !important;
          color: $textColorHex;
          margin: 0;
          padding: 0;
          font-size: 14px;
          line-height: 1.7;
          word-break: break-word;
          -webkit-user-select: text !important;
          user-select: text !important;
        }
        body * {
          -webkit-user-select: text !important;
          user-select: text !important;
        }
        img, video, iframe {
          max-width: 100%;
          height: auto;
        }
      </style>
    </head>
    <body>$html</body>
    </html>
""".trimIndent()

// MissingOnRenderProcessGone：该规则按 Java PSI 查构造调用，看不到 Kotlin 匿名对象里的 override。
@SuppressLint("MissingOnRenderProcessGone")
private fun buildBookInfoWebIntroClient(
    context: Context,
    isCurrentLoad: () -> Boolean,
    onCssHeight: (Float) -> Unit,
    onJumpToAnotherApp: (Uri) -> Unit,
): WebViewClient = object : WebViewClient() {

    private val injectionString = WebJsExtensions.getInjectionString

    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?,
    ): Boolean {
        val url = request?.url ?: return super.shouldOverrideUrlLoading(view, request)
        return when (url.scheme) {
            "http", "https" -> false
            "legado", "yuedu" -> {
                context.startActivity(
                    Intent(context, OnLineImportActivity::class.java).apply {
                        data = url
                    }
                )
                true
            }

            else -> {
                onJumpToAnotherApp(url)
                true
            }
        }
    }

    // 渲染进程被系统回收时默认会连带杀掉宿主进程
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean =
        view.handleRenderProcessGone()

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        view?.let { runCatching { it.evaluateJavascript(injectionString, null) } }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        val webView = view ?: return
        runCatching { webView.evaluateJavascript(injectionString, null) }
        scheduleBookInfoWebIntroHeightMeasure(
            webView = webView,
            isCurrentLoad = isCurrentLoad,
            onCssHeight = onCssHeight,
            delays = bookInfoWebIntroPageLoadMeasureDelays,
        )
    }
}

// MissingOnRenderProcessGone：onCreateWindow 里的弹窗 WebViewClient 已实现该回调，
// 但规则按 Java PSI 查构造调用，看不到 Kotlin 匿名对象里的 override。
@SuppressLint("SetJavaScriptEnabled", "MissingOnRenderProcessGone")
private fun buildBookInfoWebChromeClient(): WebChromeClient = object : WebChromeClient() {

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?,
    ): Boolean {
        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
        val host = view ?: return false
        val popup = WebView(host.context).apply {
            settings.javaScriptEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail,
                ): Boolean = view.handleRenderProcessGone()

                override fun shouldOverrideUrlLoading(
                    popupView: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    request?.url?.let { host.loadUrl(it.toString()) }
                    popupView?.post { popupView.destroy() }
                    return true
                }
            }
        }
        transport.webView = popup
        resultMsg.sendToTarget()
        return true
    }
}

private val bookInfoWebIntroPageLoadMeasureDelays = longArrayOf(0L, 120L, 360L, 720L, 1200L)

private val bookInfoWebIntroTouchMeasureDelays = longArrayOf(120L, 360L, 720L)

/**
 * 读取文档真实高度（CSS px）。只统计可见子元素底部，避免 useweb 页面把 body 撑满视口
 * 导致高度被拉到整屏。
 */
private val bookInfoWebIntroHeightJs = """
    (function() {
      var body = document.body;
      var doc = document.documentElement;
      var bottom = 0;
      if (body) {
        Array.prototype.forEach.call(body.children || [], function(el) {
          var style = window.getComputedStyle ? window.getComputedStyle(el) : null;
          if (style && (style.display === 'none' || style.visibility === 'hidden')) return;
          var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
          if (!rect) return;
          bottom = Math.max(bottom, rect.bottom + window.pageYOffset);
        });
      }
      var documentHeight = Math.max(
        body ? body.scrollHeight || 0 : 0,
        body ? body.offsetHeight || 0 : 0,
        doc ? doc.scrollHeight || 0 : 0,
        doc ? doc.offsetHeight || 0 : 0
      );
      return bottom > 1 ? bottom : documentHeight;
    })();
""".trimIndent()

private fun scheduleBookInfoWebIntroHeightMeasure(
    webView: WebView,
    isCurrentLoad: () -> Boolean,
    onCssHeight: (Float) -> Unit,
    delays: LongArray,
) {
    if (!isCurrentLoad()) return
    delays.forEach { delayMillis ->
        webView.postDelayed({
            if (!isCurrentLoad() || webView.handler == null || !webView.isAttachedToWindow) {
                return@postDelayed
            }
            runCatching {
                webView.evaluateJavascript(bookInfoWebIntroHeightJs) { result ->
                    if (!isCurrentLoad()) return@evaluateJavascript
                    val cssHeight = result?.trim()?.trim('"')?.toFloatOrNull()
                        ?: return@evaluateJavascript
                    if (cssHeight > 1f) {
                        onCssHeight(cssHeight)
                    }
                }
            }
        }, delayMillis)
    }
}
@Composable
private fun BookInfoDialogs(
    state: BookInfoUiState,
    onIntent: (BookInfoIntent) -> Unit,
) {
    val dialog = state.dialog
    var remarkText by remember(dialog) { mutableStateOf((dialog as? BookInfoDialog.EditRemark)?.remark.orEmpty()) }
    var deleteOriginal by remember(dialog, state.deleteOriginal) { mutableStateOf(state.deleteOriginal) }

    BookDeleteConfirmDialog(
        show = dialog is BookInfoDialog.DeleteBook,
        isLocal = (dialog as? BookInfoDialog.DeleteBook)?.isLocal == true,
        initialDeleteOriginal = deleteOriginal,
        onDismissRequest = { onIntent(BookInfoIntent.DismissDialog) },
        onDelete = { deleteOriginal ->
            onIntent(BookInfoIntent.ConfirmDelete(deleteOriginal))
        },
        onDeleteAndAbandon = { deleteOriginal ->
            onIntent(BookInfoIntent.ConfirmDelete(deleteOriginal, abandoned = true))
        },
    )

    AppAlertDialog(
        data = dialog as? BookInfoDialog.EditRemark,
        onDismissRequest = { onIntent(BookInfoIntent.DismissDialog) },
        title = stringResource(R.string.edit_remark),
        confirmText = stringResource(android.R.string.ok),
        onConfirm = { onIntent(BookInfoIntent.UpdateRemark(remarkText)) },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = { onIntent(BookInfoIntent.DismissDialog) },
        content = {
            AppTextField(
                value = remarkText,
                onValueChange = { remarkText = it },
                label = stringResource(R.string.book_remark),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    )

    val unsupportedWebFile = dialog as? BookInfoDialog.UnsupportedWebFile
    AppAlertDialog(
        data = unsupportedWebFile,
        onDismissRequest = { onIntent(BookInfoIntent.DismissDialog) },
        title = stringResource(R.string.draw),
        text = unsupportedWebFile?.let {
            stringResource(
                R.string.file_not_supported,
                it.webFile.name
            )
        },
        confirmText = stringResource(R.string.open_fun),
        onConfirm = { onIntent(BookInfoIntent.OpenUnsupportedWebFile(it.webFile)) },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = { onIntent(BookInfoIntent.DismissDialog) },
    )

    AppAlertDialog(
        data = dialog as? BookInfoDialog.PhotoPreview,
        onDismissRequest = { onIntent(BookInfoIntent.DismissDialog) },
        title = stringResource(R.string.img_cover),
        confirmText = "保存到相册",
        onConfirm = { d ->
            onIntent(BookInfoIntent.SaveCover(d.path))
            onIntent(BookInfoIntent.DismissDialog)
        },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = { onIntent(BookInfoIntent.DismissDialog) },
        content = { d ->
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CoilBookCover(
                    name = state.book?.name,
                    author = state.book?.author,
                    path = d.path,
                    sourceOrigin = state.book?.origin,
                    ignoreUseDefaultCover = true,
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .fillMaxWidth(0.6f)
                )
            }
        }
    )

    AppAlertDialog(
        show = state.isBusy,
        onDismissRequest = {},
        content = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AppCircularProgressIndicator()
            }
        }
    )

    AppLogSheet(show = state.showAppLogSheet, onDismissRequest = { onIntent(BookInfoIntent.DismissAppLogSheet) })
}

@Composable
private fun RelatedBooksBanner(
    title: String,
    books: ImmutableList<SearchBook>,
    onBookClick: (SearchBook, String?) -> Unit,
    onBookLongClick: (SearchBook, String?) -> Unit,
    onMoreClick: () -> Unit,
    showMore: Boolean = true,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
    ) {
        if (title.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 0.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(
                    text = title,
                    style = LegadoTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (showMore) {
                    SmallTonalButton(
                        onClick = onMoreClick,
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.a11y_related_books_more, title),
                    )
                }
            }
        }
        // 书源 relatedBooks 保留原轮播样式：它是书源的个性化（可能是相关推荐等），
        // 不视为「其他作品」，不再与作者管理页的列表混用。
        BannerModule(
            books = books.map { io.legado.app.ui.main.homepage.HomepageBookItemUi(book = it) }
                .toImmutableList(),
            onClick = onBookClick,
            onLongClick = onBookLongClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
    }
}

/**
 * 固定「其他作品」板块：按作者跨书源搜索，独立于书源 relatedBooks。
 * 只在点搜索按钮时联网；换源、下拉刷新、改范围都不自动搜。结果固化在页面上。
 */
@Composable
private fun OtherWorksSection(
    author: String,
    scopeNames: ImmutableList<String>,
    state: OtherWorksState,
    enabledGroups: ImmutableList<String>,
    enabledSources: ImmutableList<BookSourcePart>,
    scopeRaw: String,
    bookshelfState: Set<BookShelfKey>,
    onIntent: (BookInfoIntent) -> Unit,
    onPickScope: () -> Unit,
    onPreview: (SearchBook) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (author.isBlank()) return
    val resolveShelfState = koinInject<ResolveBookShelfStateUseCase>()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        OtherWorksHeader(
            scopeNames = scopeNames,
            onRefresh = { onIntent(BookInfoIntent.OtherWorksSearch) },
            onPickScope = onPickScope,
        )
        when (val s = state) {
            OtherWorksState.Idle -> { /* 未发起搜索时不显示提示语 */ }
            is OtherWorksState.Searching -> WorksHint(
                stringResource(R.string.author_works_searching, s.processed, s.total),
            )
            OtherWorksState.Empty -> WorksHint(stringResource(R.string.author_works_empty))
            is OtherWorksState.Error -> WorksHint(
                stringResource(R.string.author_works_error, s.message),
            )
            is OtherWorksState.Success -> Column(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                s.books.forEach { book ->
                    SearchBookListItem(
                        book = book,
                        shelfState = resolveShelfState.execute(
                            name = book.name,
                            author = book.author,
                            url = book.bookUrl,
                            shelf = bookshelfState,
                        ),
                        onClick = { onIntent(BookInfoIntent.RelatedBookClick(book)) },
                        onLongClick = { b, _ -> onPreview(b) },
                        showPadding = false,
                    )
                }
            }
        }
    }
}

/** 「其他作品」分区标题：范围按钮 + 搜索按钮。不自动联网，必须点搜索按钮才发请求。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OtherWorksHeader(
    scopeNames: ImmutableList<String>,
    onRefresh: () -> Unit,
    onPickScope: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AppText(
            text = stringResource(R.string.author_other_works),
            style = LegadoTheme.typography.titleMedium,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(end = 2.dp),
        )
        SmallTonalButton(
            onClick = onPickScope,
            text = scopeNames.takeIf { it.isNotEmpty() }?.joinToString("/")
                ?: stringResource(R.string.author_works_scope_all),
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .height(32.dp),
        )
        SmallTonalButton(
            onClick = onRefresh,
            icon = Icons.Default.Search,
            contentDescription = stringResource(R.string.author_works_search),
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .height(32.dp),
        )
    }
}

/** 其他作品的空/进度/错误提示，占位样式统一。 */
@Composable
private fun WorksHint(text: String) {
    AppText(
        text = text,
        style = LegadoTheme.typography.bodySmall,
        color = LegadoTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    )
}

@Composable
private fun BookInfoCharacters(
    characters: ImmutableList<BookInfoCharacterUi>,
    onCharacterClick: (String) -> Unit,
    onNetworkClick: () -> Unit,
    onViewAllClick: () -> Unit,
    onKnowledgeClick: () -> Unit,
    onEventsClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LegadoTheme.colorScheme.surface),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = stringResource(R.string.book_info_knowledge),
                style = LegadoTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            SmallTonalButton(
                onClick = onViewAllClick,
                icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                contentDescription = stringResource(R.string.book_characters),
            )
            Spacer(modifier = Modifier.width(4.dp))
            SmallTonalButton(
                onClick = onNetworkClick,
                icon = Icons.Default.Group,
                contentDescription = stringResource(R.string.character_network),
            )
            Spacer(modifier = Modifier.width(4.dp))
            SmallTonalButton(
                onClick = onKnowledgeClick,
                icon = Icons.Default.Book,
                contentDescription = stringResource(R.string.book_knowledge),
            )
            Spacer(modifier = Modifier.width(4.dp))
            SmallTonalButton(
                onClick = onEventsClick,
                icon = Icons.Default.Timeline,
                contentDescription = stringResource(R.string.plot_events),
            )
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = characters,
                key = { it.id },
            ) { character ->
                CharacterEntryCard(
                    character = character,
                    onClick = { onCharacterClick(character.id) },
                )
            }
        }
    }
}

@Composable
private fun CharacterEntryCard(
    character: BookInfoCharacterUi,
    onClick: () -> Unit,
) {
    val avatarLoadFailed = remember(character.avatarUri) { mutableStateOf(false) }
    val roleDisplayName = when (character.role) {
        io.legado.app.data.entities.BookCharacterProfile.ROLE_MALE_LEAD -> stringResource(R.string.role_male_lead)
        io.legado.app.data.entities.BookCharacterProfile.ROLE_FEMALE_LEAD -> stringResource(R.string.role_female_lead)
        io.legado.app.data.entities.BookCharacterProfile.ROLE_MALE_SUPPORTING -> stringResource(R.string.role_male_supporting)
        io.legado.app.data.entities.BookCharacterProfile.ROLE_FEMALE_SUPPORTING -> stringResource(R.string.role_female_supporting)
        io.legado.app.data.entities.BookCharacterProfile.ROLE_SUPPORTING -> stringResource(R.string.role_supporting)
        else -> ""
    }

    GlassCard(
        modifier = Modifier.width(160.dp),
        onClick = onClick,
        containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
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
                            modifier = Modifier.size(18.dp),
                            tint = LegadoTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    AnimatedTextLine(
                        text = character.name,
                        style = LegadoTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                    if (roleDisplayName.isNotBlank()) {
                        AnimatedTextLine(
                            text = roleDisplayName,
                            style = LegadoTheme.typography.labelSmall,
                            color = LegadoTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (character.tags.isNotBlank()) {
                AnimatedTextLine(
                    text = character.tags,
                    style = LegadoTheme.typography.labelSmall,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun BookInfoKnowledge(
    entries: ImmutableList<BookInfoKnowledgeUi>,
    onViewAllClick: () -> Unit,
) {
    if (entries.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LegadoTheme.colorScheme.surface)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = stringResource(R.string.book_knowledge),
                style = LegadoTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            SmallTonalButton(
                onClick = onViewAllClick,
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.view_all),
            )
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = entries,
                key = { it.id },
            ) { entry ->
                KnowledgeInfoCard(
                    title = entry.title,
                    summary = entry.summary,
                )
            }
        }
    }
}

@Composable
private fun KnowledgeInfoCard(
    title: String,
    summary: String,
) {
    GlassCard(
        modifier = Modifier.width(140.dp),
        containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AnimatedTextLine(
                text = title,
                style = LegadoTheme.typography.titleSmall,
                maxLines = 1,
            )
            AnimatedTextLine(
                text = summary.ifBlank { stringResource(R.string.knowledge_content) },
                style = LegadoTheme.typography.bodySmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun BookInfoEvents(
    events: ImmutableList<BookInfoEventUi>,
    onViewAllClick: () -> Unit,
) {
    if (events.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LegadoTheme.colorScheme.surface)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = stringResource(R.string.plot_events),
                style = LegadoTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            SmallTonalButton(
                onClick = onViewAllClick,
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.view_all),
            )
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = events,
                key = { it.id },
            ) { event ->
                EventInfoCard(
                    title = listOfNotNull(
                        event.characterName.takeIf { it.isNotBlank() },
                        event.chapterTitle.takeIf { it.isNotBlank() },
                    ).joinToString(" · ").ifBlank { stringResource(R.string.event_detail) },
                    content = event.content,
                )
            }
        }
    }
}

@Composable
private fun EventInfoCard(
    title: String,
    content: String,
) {
    GlassCard(
        modifier = Modifier.width(160.dp),
        containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AnimatedTextLine(
                text = title,
                style = LegadoTheme.typography.titleSmall,
                maxLines = 1,
            )
            AnimatedTextLine(
                text = content.ifBlank { stringResource(R.string.event_content) },
                style = LegadoTheme.typography.bodySmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

/** 格式化字数标签：将原始数字转换为万字单位，与书架保持一致 */
private fun formatWordCount(name: String): String {
    if (name.isBlank()) return name
    if (name.contains("万")) return name
    val digits = name.filter { it.isDigit() }
    if (digits.isEmpty()) return name
    val count = digits.toLongOrNull() ?: return name
    val suffix = name.substringAfterLast(digits)
    val unit = suffix.ifBlank { "字" }
    return when {
        count >= 10000 -> {
            val wan = count.toFloat() / 10000
            if (wan % 1 == 0f) "${wan.toLong()}万$unit" else String.format("%.1f万$unit", wan)
        }
        else -> "${count}$unit"
    }
}
