package io.legado.app.ui.main.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.constant.EventBus
import io.legado.app.data.repository.BookRepository
import io.legado.app.domain.gateway.BackupSettingsGateway
import io.legado.app.domain.model.BackupRestoreStage
import io.legado.app.domain.model.HomeBookNewsBook
import io.legado.app.domain.model.HomeDashboardSection
import io.legado.app.domain.model.HomeReadingBook
import io.legado.app.domain.model.HomepageLayoutMode
import io.legado.app.domain.model.WebDavBackup
import io.legado.app.domain.model.settings.BookshelfHeaderStyle
import io.legado.app.domain.usecase.BackupRestoreUseCase
import io.legado.app.domain.usecase.HomeDashboardUseCase
import io.legado.app.domain.usecase.WebDavBackupUseCase
import io.legado.app.help.classifyWebDavFailure
import io.legado.app.help.messageRes
import io.legado.app.utils.eventBus.FlowEventBus
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HomeViewModel(
    private val homeDashboardUseCase: HomeDashboardUseCase,
    private val bookRepository: BookRepository,
    private val webDavBackupUseCase: WebDavBackupUseCase,
    private val backupRestoreUseCase: BackupRestoreUseCase,
    private val backupSettingsGateway: BackupSettingsGateway,
) : ViewModel() {

    private val _backupState = MutableStateFlow(HomeBackupState())
    private val _activeDialog = MutableStateFlow<HomeDialog?>(null)
    private val _activeSheet = MutableStateFlow<HomeSheet?>(null)
    private val _effects = MutableSharedFlow<HomeEffect>(extraBufferCapacity = 16)
    val effects = _effects.asSharedFlow()
    private var backupRefreshJob: Job? = null
    @Volatile
    private var backupRefreshToken: Long = 0L

    private val bookNewsData = homeDashboardUseCase.observeBookNews()
        .map<List<HomeBookNewsBook>, HomeBookNewsData> { HomeBookNewsData(loaded = true, books = it) }
        .onStart { emit(HomeBookNewsData()) }

    private val dashboardData = combine(
        homeDashboardUseCase.observe(),
        homeDashboardUseCase.observeSelectedSourceSetUrl(),
        homeDashboardUseCase.observeVisibleSections(),
        homeDashboardUseCase.observeLayoutMode(),
        bookNewsData,
    ) { dashboard, selectedSourceUrl, visibleSections, layoutMode, bookNews ->
        DashboardData(dashboard, selectedSourceUrl, visibleSections, layoutMode, bookNews)
    }

    val uiState = combine(
        dashboardData,
        _backupState,
        _activeDialog,
        _activeSheet,
        homeDashboardUseCase.observeHeaderStyle(),
    ) { dashboardData, backup, dialog, sheet, headerStyle ->
        val (dashboard, selectedSourceUrl, visibleSections, layoutMode, bookNews) = dashboardData
        val recentBooks = dashboard.recentBooks.take(7)
        HomeUiState(
            totalReadBooks = dashboard.totalReadBooks,
            totalReadTimeMillis = dashboard.totalReadTimeMillis,
            todayReadTimeMillis = dashboard.todayReadTimeMillis,
            dailyGoalMinutes = dashboard.dailyGoalMinutes,
            recentBook = recentBooks.firstOrNull()?.toUi(),
            recentBooks = recentBooks
                .drop(1)
                .map { it.toUi() }
                .toImmutableList(),
            bookNews = bookNews.books.map { it.toUi() }.toImmutableList(),
            isBookNewsLoaded = bookNews.loaded,
            headerStyle = headerStyle,
            headerBooks = if (headerStyle != BookshelfHeaderStyle.Hidden) {
                val headerCandidates = if (headerStyle == BookshelfHeaderStyle.Diagonal) {
                    dashboard.recentBooks
                } else {
                    recentBooks
                }
                headerCandidates
                    .filter { !it.isPrivate && !it.bookUrl.isNullOrBlank() }
                    .distinctBy { it.bookUrl }
                    .map { it.toUi() }
                    .toImmutableList()
            } else {
                persistentListOf()
            },
            selectedSourceSetUrl = selectedSourceUrl,
            layoutMode = layoutMode,
            visibleSections = visibleSections.toImmutableSet(),
            latestBackup = backup.latest?.toUi(),
            isBackupLoading = backup.isLoading,
            isBackupLoadError = backup.isLoadError,
            backupLoadErrorRes = backup.loadErrorRes,
            activeDialog = dialog,
            activeSheet = sheet,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    init {
        val backupSectionVisible = homeDashboardUseCase.observeVisibleSections()
            .map { HomeDashboardSection.WebDavBackup in it }
            .distinctUntilChanged()
        val webDavConfigSignature = backupSettingsGateway.settings
            .map { listOf(it.webDavUrl, it.webDavDir, it.webDavAccount, it.webDavPassword) }
            .distinctUntilChanged()
        val backupCompletedTicks = backupRestoreUseCase.progressEvents
            .filter { it.stage == BackupRestoreStage.COMPLETE }
            .map { it.operationId }
            .onStart { emit("") }
        viewModelScope.launch {
            combine(
                backupSectionVisible,
                webDavConfigSignature,
                backupCompletedTicks,
            ) { visible, _, _ -> visible }
                .collect { visible ->
                    if (visible) {
                        refreshLatestBackup()
                    } else {
                        backupRefreshJob?.cancel()
                        _backupState.update { it.copy(isLoading = false) }
                    }
                }
        }
    }

    fun onIntent(intent: HomeIntent) {
        when (intent) {
            is HomeIntent.RecentHistoryBookClick -> openBook(intent.bookUrl)
            is HomeIntent.BookNewsBookClick -> openBook(intent.bookUrl)
            HomeIntent.BookNewsRefreshClick -> refreshBookNews()
            is HomeIntent.SelectSourceSet -> selectSourceSet(intent.sourceUrl)
            is HomeIntent.SetLayoutMode -> setLayoutMode(intent.mode)
            HomeIntent.DashboardSettingsClick -> {
                _activeSheet.value = HomeSheet.DashboardSettings
            }
            is HomeIntent.SetHeaderStyle -> viewModelScope.launch {
                homeDashboardUseCase.updateHeaderStyle(intent.style)
            }

            is HomeIntent.SetSectionVisible -> {
                setSectionVisible(intent.section, intent.visible)
            }
            HomeIntent.ReadingGoalClick -> {
                _activeDialog.value = HomeDialog.SetReadingGoal(
                    uiState.value.dailyGoalMinutes
                )
            }

            is HomeIntent.UpdateReadingGoal -> updateReadingGoal(intent.minutes)
            HomeIntent.BackupClick,
            HomeIntent.RestoreClick -> Unit

            HomeIntent.BackupSettingsClick -> {
                _effects.tryEmit(HomeEffect.OpenBackupSettings)
            }

            HomeIntent.RetryBackupInfo -> refreshLatestBackup()
            HomeIntent.DismissDialog -> _activeDialog.value = null
            HomeIntent.DismissSheet -> _activeSheet.value = null
        }
    }

    private fun openBook(bookUrl: String) {
        viewModelScope.launch {
            bookRepository.getBook(bookUrl)?.let {
                _effects.emit(HomeEffect.OpenBook(it))
            }
        }
    }

    /** 借道书架既有的全量检查队列；队列常驻（主导航 Pager 预组全部分页） */
    private fun refreshBookNews() {
        FlowEventBus.post(EventBus.UP_ALL_BOOK_TOC, Unit)
    }

    private fun updateReadingGoal(minutes: Int) {
        _activeDialog.value = null
        viewModelScope.launch {
            homeDashboardUseCase.updateDailyGoal(minutes)
        }
    }

    private fun selectSourceSet(sourceUrl: String) {
        viewModelScope.launch {
            homeDashboardUseCase.updateSelectedSourceSetUrl(sourceUrl)
        }
    }

    private fun setLayoutMode(mode: HomepageLayoutMode) {
        viewModelScope.launch {
            homeDashboardUseCase.updateLayoutMode(mode)
        }
    }

    private fun setSectionVisible(
        section: HomeDashboardSection,
        visible: Boolean,
    ) {
        val sections = uiState.value.visibleSections.toMutableSet().apply {
            if (visible) add(section) else remove(section)
        }
        viewModelScope.launch {
            homeDashboardUseCase.updateVisibleSections(sections)
        }
    }

    private fun refreshLatestBackup() {
        val token = ++backupRefreshToken
        backupRefreshJob?.cancel()
        backupRefreshJob = viewModelScope.launch(Dispatchers.IO) {
            loadLatestBackup(token)
        }
    }

    private suspend fun loadLatestBackup(token: Long) {
        _backupState.update {
            it.copy(
                isLoading = true,
                isLoadError = false,
                loadErrorRes = null,
            )
        }
        try {
            val latest = webDavBackupUseCase.getLatestBackup()
            if (token != backupRefreshToken || !currentCoroutineContext().isActive) return
            _backupState.update {
                it.copy(
                    latest = latest,
                    isLoading = false,
                    isLoadError = false,
                    loadErrorRes = null,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (token != backupRefreshToken || !currentCoroutineContext().isActive) return
            _backupState.update {
                it.copy(
                    latest = null,
                    isLoading = false,
                    isLoadError = true,
                    loadErrorRes = classifyWebDavFailure(error).kind.messageRes(),
                )
            }
        }
    }

    private data class HomeBackupState(
        val latest: WebDavBackup? = null,
        val isLoading: Boolean = true,
        val isLoadError: Boolean = false,
        @StringRes val loadErrorRes: Int? = null,
    )

    private fun WebDavBackup.toUi() = HomeBackupUi(
        name = name,
        lastModify = lastModify,
    )

    private fun HomeReadingBook.toUi() = HomeRecentBookUi(
        bookUrl = bookUrl,
        name = name,
        author = author,
        origin = origin,
        coverPath = coverPath,
        chapterTitle = chapterTitle,
        chapterProgress = chapterProgress,
    )

    private fun HomeBookNewsBook.toUi() = HomeBookNewsUi(
        bookUrl = bookUrl,
        name = name,
        author = author,
        origin = origin,
        coverPath = coverPath,
        updatedChapterCount = updatedChapterCount,
    )

    private data class HomeBookNewsData(
        val loaded: Boolean = false,
        val books: List<HomeBookNewsBook> = emptyList(),
    )

    private data class DashboardData(
        val dashboard: io.legado.app.domain.model.HomeDashboard,
        val selectedSourceUrl: String?,
        val visibleSections: Set<HomeDashboardSection>,
        val layoutMode: HomepageLayoutMode,
        val bookNews: HomeBookNewsData,
    )
}
