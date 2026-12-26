package io.legado.app.ui.book.readaloud.player

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.constant.EventBus
import io.legado.app.constant.PreferKey
import io.legado.app.constant.ReadAloudBgMode
import io.legado.app.data.repository.ReadAloudSettingsRepository
import io.legado.app.domain.gateway.AiProfileGateway
import io.legado.app.domain.gateway.ReadAloudSettingsGateway
import io.legado.app.domain.gateway.ReadSettingsGateway
import io.legado.app.domain.gateway.ReadStyleGateway
import io.legado.app.domain.model.AiReasoningLevel
import io.legado.app.domain.model.AiTaskType
import io.legado.app.model.ReadBook
import io.legado.app.domain.model.readaloud.ReadAloudContentSplitSetting
import io.legado.app.domain.model.readaloud.ReadAloudSplitSymbol
import io.legado.app.domain.model.readaloud.SpeechAttributionStrictness
import io.legado.app.domain.model.settings.ReadAloudSettings
import io.legado.app.domain.model.settings.ReadAloudTimerMode
import io.legado.app.domain.model.settings.ReadSettings
import io.legado.app.help.config.AppConfigStore
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.compatDsInt
import io.legado.app.model.ReadAloudSessionStore
import io.legado.app.service.BaseReadAloudService
import io.legado.app.ui.widget.components.player.PlayerChapterUi
import io.legado.app.utils.TTSCacheUtils
import io.legado.app.utils.postEvent
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ReadAloudPlayerViewModel(
    private val coordinator: ReadAloudPlayerCoordinator,
    private val readAloudSettingsGateway: ReadAloudSettingsGateway,
    private val readSettingsGateway: ReadSettingsGateway,
    private val readStyleGateway: ReadStyleGateway,
    private val application: Application,
    private val readAloudSessionStore: ReadAloudSessionStore,
    private val aiProfileGateway: AiProfileGateway,
) : ViewModel() {

    private val activeSheet = MutableStateFlow<ReadAloudPlayerSheet?>(null)

    /**
     * 朗读设置快照。
     *
     * 听书播放界面是独立目的地，不依赖阅读器 ViewModel，所以设置直接从全局设置源投影；
     * 阅读界面里的配置卡片仍用 `ReadBookUiState`（内容相同，只是宿主不同）。
     */
    val readAloudSettings = combine(
        readAloudSettingsGateway.settings,
        readSettingsGateway.settings,
    ) { aloud, read ->
        toReadAloudSettingsUiState(aloud, read)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = toReadAloudSettingsUiState(
            aloud = readAloudSettingsGateway.currentSettings,
            read = readSettingsGateway.currentSettings,
        ),
    )

    val uiState = combine(
        coordinator.state,
        AppConfigStore.observeInt(PreferKey.readAloudPlayerBgMode),
        activeSheet,
        // 排版变更（字号/行距等）唯一通知：revision 递增即重建快照，
        // 正文行字号跟随阅读页当前排版样式（与 ReadBookViewModel.collectReadStyle 同源约定）。
        readStyleGateway.state,
    ) { source, bgMode, sheet, _ ->
        toUiState(source, bgMode ?: ReadAloudBgMode.Blur, sheet)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = toUiState(coordinator.snapshot(), readBgMode(), null),
    )

    private val _effects = MutableSharedFlow<ReadAloudPlayerEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    fun onIntent(intent: ReadAloudPlayerIntent) {
        when (intent) {
            ReadAloudPlayerIntent.Refresh -> coordinator.refresh()
            ReadAloudPlayerIntent.TogglePause -> coordinator.togglePause()
            ReadAloudPlayerIntent.StopReadAloud -> coordinator.stop()
            ReadAloudPlayerIntent.PreviousParagraph -> coordinator.previousParagraph()
            ReadAloudPlayerIntent.NextParagraph -> coordinator.nextParagraph()
            ReadAloudPlayerIntent.PreviousChapter -> coordinator.previousChapter()
            ReadAloudPlayerIntent.NextChapter -> coordinator.nextChapter()
            ReadAloudPlayerIntent.SwitchToClassic ->
                effect(ReadAloudPlayerEffect.ReturnToClassic(uiState.value.bookUrl))
            ReadAloudPlayerIntent.CycleBgMode -> cycleBgMode()
            is ReadAloudPlayerIntent.SelectChapter -> coordinator.selectChapter(intent.index)
            is ReadAloudPlayerIntent.SetBgMode -> AppConfigStore.putInt(
                PreferKey.readAloudPlayerBgMode,
                intent.value,
            )
            is ReadAloudPlayerIntent.SetSpeed -> viewModelScope.launch {
                coordinator.setSpeed(intent.value)
            }
            is ReadAloudPlayerIntent.SetBgmVolume -> viewModelScope.launch {
                coordinator.setBgmVolume(intent.value)
            }
            is ReadAloudPlayerIntent.SetTtsFollowSys -> viewModelScope.launch {
                coordinator.setFollowSys(intent.value)
            }
            is ReadAloudPlayerIntent.SetTimer -> viewModelScope.launch {
                coordinator.setTimer(intent.minutes)
            }
            is ReadAloudPlayerIntent.SetTimerMode -> viewModelScope.launch {
                coordinator.setTimerMode(ReadAloudTimerMode.fromStorage(intent.value))
            }

            is ReadAloudPlayerIntent.SetTimerChapters -> viewModelScope.launch {
                coordinator.setTimerChapters(intent.value)
            }
            is ReadAloudPlayerIntent.SetFinishCurrentChapterAfterTimer ->
                viewModelScope.launch {
                    coordinator.setFinishCurrentChapterAfterTimer(intent.value)
                }
            is ReadAloudPlayerIntent.OpenSheet -> activeSheet.value = intent.sheet
            ReadAloudPlayerIntent.DismissSheet -> activeSheet.value = null
            ReadAloudPlayerIntent.LeavingToReader -> coordinator.notifyReaderToFollowVoice()
            is ReadAloudPlayerIntent.SeekTo -> coordinator.seekTo(
                chapterPosition = intent.chapterPosition,
                chapterLength = uiState.value.chapterLength,
            )

            // 没有书就没法按书分配角色，跳了只会让用户点了没反应。
            // bookUrl 取「正在读的书」优先：换书后旧朗读会话还挂着时，快照里是上一本书
            ReadAloudPlayerIntent.OpenVoiceCasting -> {
                val bookUrl = ReadBook.book?.bookUrl?.takeIf(String::isNotBlank)
                    ?: uiState.value.bookUrl
                if (bookUrl.isNotBlank()) {
                    effect(ReadAloudPlayerEffect.OpenBookVoiceCasting(bookUrl))
                }
            }
        }
    }

    /** 听书页配置卡片的设置写入；与阅读界面共用同一份设置语义。 */
    fun onConfigIntent(
        option: ReadAloudConfigOption,
        value: String = "",
        selected: Boolean = false,
        intValue: Int = 0,
    ) {
        viewModelScope.launch {
            when (option) {
                ReadAloudConfigOption.DefaultInterface -> readAloudSettingsGateway.update {
                    it.copy(
                        defaultInterface = value.takeIf { candidate ->
                            candidate in ReadAloudSettingsRepository.AVAILABLE_INTERFACES
                        } ?: ReadAloudSettingsRepository.DEFAULT_INTERFACE_CLASSIC
                    )
                }

                ReadAloudConfigOption.ShowCapsule ->
                    readAloudSettingsGateway.update { it.copy(showReadAloudCapsule = selected) }

                ReadAloudConfigOption.CapsuleAutoCollapse ->
                    readAloudSettingsGateway.update { it.copy(capsuleAutoCollapse = selected) }

                ReadAloudConfigOption.IgnoreAudioFocus ->
                    readAloudSettingsGateway.update { it.copy(ignoreAudioFocus = selected) }

                ReadAloudConfigOption.PauseOnPhoneCall -> readAloudSettingsGateway.update {
                    it.copy(pauseReadAloudWhilePhoneCalls = selected)
                }

                ReadAloudConfigOption.WakeLock ->
                    readAloudSettingsGateway.update { it.copy(readAloudWakeLock = selected) }

                ReadAloudConfigOption.KeepOnExit ->
                    readAloudSettingsGateway.update { it.copy(keepReadAloudOnExit = selected) }

                ReadAloudConfigOption.MediaButtonPerNext ->
                    readAloudSettingsGateway.update { it.copy(mediaButtonPerNext = selected) }

                ReadAloudConfigOption.AndroidMediaControl -> readAloudSettingsGateway.update {
                    it.copy(androidMediaControlEnabled = selected)
                }

                ReadAloudConfigOption.SystemMediaCompat -> readAloudSettingsGateway.update {
                    it.copy(systemMediaControlCompatibilityChange = selected)
                }

                ReadAloudConfigOption.LoudnessBalance ->
                    readAloudSettingsGateway.update { it.copy(readAloudLoudnessBalance = selected) }

                ReadAloudConfigOption.StreamAudio -> {
                    readAloudSettingsGateway.update { it.copy(streamReadAloudAudio = selected) }
                    // 流式输出与耳机媒体键播报互斥，打开流式即关掉媒体键转发
                    if (selected) postEvent(EventBus.MEDIA_BUTTON, false)
                }

                ReadAloudConfigOption.SpeechAnalysisMode -> {
                    // 非规则模式要求已配置 AI 模型，否则拒绝切换并提示
                    if (value != "rule") {
                        val configured = aiProfileGateway.getTaskPreset(AiTaskType.ANALYZE_SPEECH)
                            ?: aiProfileGateway.getTaskPreset(AiTaskType.CHAT)
                        if (configured == null) {
                            effect(ReadAloudPlayerEffect.SpeechAnalysisAiModelRequired)
                            return@launch
                        }
                    }
                    readAloudSettingsGateway.update { it.copy(speechAnalysisMode = value) }
                    // 重启只为了**还没跑过的章**：不重播一遍当前章，下一章仍会拿着切换前的
                    // 口径去跑。已经分析过的章不动，那一份还是原来那一份
                    restartReadAloudPipeline(readAloudSessionStore, application)
                }

                ReadAloudConfigOption.SpeechAnalysisReasoningLevel -> {
                    // 关闭思考模式是 AI 朗读分析的默认值：默认思考的模型（智谱 GLM 等）
                    // 只把内容放在 reasoning_content 里，分析会直接失败。
                    val level = AiReasoningLevel.fromStorage(value, AiReasoningLevel.OFF)
                    readAloudSettingsGateway.update {
                        it.copy(speechAnalysisReasoningLevel = level.storageValue)
                    }
                    restartReadAloudPipeline(readAloudSessionStore, application)
                }

                ReadAloudConfigOption.SpeechAttributionStrictness -> {
                    // 换的是发给模型的归因口径，只对**还没跑过的章**生效：已经判过的章那一份照旧。
                    // 仍要重启一次，不然这一轮往后各章还会拿切换前的口径去跑新分析。
                    val strictness = SpeechAttributionStrictness.fromStorage(value)
                    readAloudSettingsGateway.update {
                        it.copy(speechAttributionStrictness = strictness.storageValue)
                    }
                    restartReadAloudPipeline(readAloudSessionStore, application)
                }

                ReadAloudConfigOption.SpeechAheadAnalysisChapters -> {
                    // 上限 50：往后每多一章就是多一次整章 AI 归因，这个数直接决定 token 花销。
                    // 不重启朗读：它只决定"接下来顺带多分析几章"，不改变当前这一章怎么判。
                    readAloudSettingsGateway.update {
                        it.copy(speechAheadAnalysisChapters = intValue.coerceIn(0, 50))
                    }
                }

                ReadAloudConfigOption.UseMultiSpeaker -> {
                    // 正在朗读时必须重启朗读服务才能换掉合成管线；
                    // 重启前记住页内位置，等服务真的回到 Idle 再重放，避免新旧管线叠音。
                    readAloudSettingsGateway.update { it.copy(useMultiSpeaker = selected) }
                    restartReadAloudPipeline(readAloudSessionStore, application)
                }

                // 这两项改正文渲染（角色标记注入、♪ 配乐胶囊）也改朗读计划，
                // 光写设置等于开关变了但什么都没发生
                ReadAloudConfigOption.MultiRoleCast -> {
                    readAloudSettingsGateway.update { it.copy(multiRoleCast = selected) }
                    applyReaderRenderedSwitch(readAloudSessionStore, application)
                }

                ReadAloudConfigOption.BgmAssign -> {
                    readAloudSettingsGateway.update { it.copy(bgmAssign = selected) }
                    applyReaderRenderedSwitch(readAloudSessionStore, application)
                }

                ReadAloudConfigOption.ReadChapterTitle ->
                    readAloudSettingsGateway.update { it.copy(readChapterTitle = selected) }

                ReadAloudConfigOption.ContentSplit -> {
                    val (mode, symbols) = ReadAloudContentSplitSetting.decode(value)
                    readAloudSettingsGateway.update {
                        it.copy(
                            contentSplitMode = mode.storageValue,
                            contentSplitSymbols = ReadAloudSplitSymbol.storageValues(symbols),
                        )
                    }
                    // 划分方式只管**还没切过的章**：已经存下来的那一份照旧念，不会因为换了粒度
                    // 重切重分析。重启一次是让往后各章立刻按新粒度跑
                    restartReadAloudPipeline(readAloudSessionStore, application)
                }

                ReadAloudConfigOption.PreDownloadNum ->
                    readSettingsGateway.update { it.copy(preDownloadNum = intValue) }

                ReadAloudConfigOption.AudioPreDownloadNum -> readAloudSettingsGateway.update {
                    // 上限 30：再大就是让服务同时攥着几十章的音频文件，磁盘与线程都吃不住
                    it.copy(audioPreDownloadNum = intValue.coerceIn(0, 30))
                }

                ReadAloudConfigOption.PreSynthesisConcurrency -> readAloudSettingsGateway.update {
                    it.copy(ttsPreSynthesisConcurrency = intValue.coerceIn(1, 8))
                }

                ReadAloudConfigOption.ParagraphInterval -> readAloudSettingsGateway.update {
                    it.copy(ttsParagraphInterval = intValue)
                }

                ReadAloudConfigOption.AudioCacheCleanTime -> readAloudSettingsGateway.update {
                    it.copy(audioCacheCleanTime = intValue)
                }

                ReadAloudConfigOption.ResetCapsulePosition -> readAloudSettingsGateway.update {
                    it.copy(capsuleOffsetX = 0f, capsuleOffsetY = 0f)
                }
            }
        }
    }

    /** 清除朗读音频缓存；语义与阅读器宿主 ReadAloudDelegate.clearTtsCache 一致。 */
    fun clearTtsCache() {
        TTSCacheUtils.clearTtsCache()
        effect(ReadAloudPlayerEffect.TtsCacheCleared)
    }

    private fun cycleBgMode() {
        val next = when (readBgMode()) {
            ReadAloudBgMode.Solid -> ReadAloudBgMode.Blur
            ReadAloudBgMode.Blur -> ReadAloudBgMode.FlowingLight
            ReadAloudBgMode.FlowingLight -> ReadAloudBgMode.Transparent
            else -> ReadAloudBgMode.Solid
        }
        AppConfigStore.putInt(PreferKey.readAloudPlayerBgMode, next)
    }

    /**
     * 目录列表映射缓存。
     *
     * `toUiState` 会随每个 TTS 进度事件（逐词回调）重跑，但目录只在 Room 章节流发新值时变化；
     * 长书上每次重映射几千个章节是纯浪费。
     */
    private var chaptersCacheSource: ImmutableList<ReadAloudChapterSourceState>? = null
    private var chaptersCache: ImmutableList<PlayerChapterUi> = persistentListOf()

    private fun chaptersOf(
        source: ImmutableList<ReadAloudChapterSourceState>,
    ): ImmutableList<PlayerChapterUi> {
        chaptersCacheSource?.takeIf { it == source }?.let { return chaptersCache }
        return source.map { chapter ->
            PlayerChapterUi(
                index = chapter.index,
                title = chapter.title,
                isVolume = chapter.isVolume,
                tocLevel = chapter.tocLevel,
            )
        }.toImmutableList().also {
            chaptersCacheSource = source
            chaptersCache = it
        }
    }

    private fun toUiState(
        source: ReadAloudPlayerSourceState,
        bgMode: Int,
        sheet: ReadAloudPlayerSheet?,
    ): ReadAloudPlayerUiState {
        // 服务没在跑（还没点过播放）时，会话里的进度和当前朗读句属于上一本书的残留，
        // 不能拿来给本页正文定位：进度归零，当前句也不回退到旧会话的文本。
        val readAloudRunning = BaseReadAloudService.isRun
        val chapterPosition =
            if (readAloudRunning) source.chapterPosition else 0
        val activeIndex = source.textLines.indexOfLast {
            it.chapterPosition <= chapterPosition
        }
        val chapters = chaptersOf(source.chapters)
        return ReadAloudPlayerUiState(
            bookUrl = source.bookUrl,
            bookName = source.bookName,
            author = source.author,
            coverPath = source.coverPath,
            sourceOrigin = source.sourceOrigin,
            chapterIndex = source.chapterIndex,
            chapterTitle = source.chapterTitle,
            chapters = chapters,
            chapterText = source.chapterText,
            textLines = source.textLines,
            activeTextLine = activeIndex,
            currentText = source.textLines.getOrNull(activeIndex)?.text
                ?: source.playbackText.takeIf { readAloudRunning }.orEmpty(),
            nextText = source.textLines.getOrNull(activeIndex + 1)?.text.orEmpty(),
            chapterPosition = chapterPosition,
            chapterLength = source.chapterLength,
            voiceLabel = source.voiceLabel,
            voiceStatus = source.voiceStatus,
            voiceStatusReason = source.voiceStatusReason,
            speakerName = source.speakerName,
            isPaused = source.isPaused,
            isPreparing = source.isPreparing,
            readAloudRunning = readAloudRunning,
            speed = source.speed,
            ttsFollowSys = source.ttsFollowSys,
            maxPlaybackSpeed = source.maxPlaybackSpeed,
            supportsLoudnessBalance = source.supportsLoudnessBalance,
            timerMinutes = source.timerMinutes,
            timerMode = source.timerMode,
            timerChapters = source.timerChapters,
            finishCurrentChapterAfterTimer = source.finishCurrentChapterAfterTimer,
            bgMode = bgMode,
            activeSheet = sheet,
            bodyTextSize = ReadBookConfig.textSize,
            bgmVolume = source.bgmVolume,
        )
    }

    // internal：配置卡片意图映射（ReadAloudConfigIntentMapper）在类外发跳页 Effect。
    internal fun effect(value: ReadAloudPlayerEffect) {
        _effects.tryEmit(value)
    }

    private fun readBgMode(): Int {
        return AppConfigStore.preferences.compatDsInt(PreferKey.readAloudPlayerBgMode)
            ?: ReadAloudBgMode.Blur
    }

}

private fun toReadAloudSettingsUiState(
    aloud: ReadAloudSettings,
    read: ReadSettings,
): ReadAloudSettingsUiState = ReadAloudSettingsUiState(
    defaultReadAloudInterface = aloud.defaultInterface,
    showReadAloudCapsule = aloud.showReadAloudCapsule,
    capsuleAutoCollapse = aloud.capsuleAutoCollapse,
    readAloudIgnoreAudioFocus = aloud.ignoreAudioFocus,
    readAloudPauseOnPhoneCall = aloud.pauseReadAloudWhilePhoneCalls,
    readAloudWakeLock = aloud.readAloudWakeLock,
    readAloudKeepOnExit = aloud.keepReadAloudOnExit,
    readAloudMediaButtonPerNext = aloud.mediaButtonPerNext,
    readAloudAndroidMediaControl = aloud.androidMediaControlEnabled,
    readAloudSystemMediaCompat = aloud.systemMediaControlCompatibilityChange,
    readAloudStreamAudio = aloud.streamReadAloudAudio,
    readAloudLoudnessBalance = aloud.readAloudLoudnessBalance,
    speechAnalysisMode = aloud.speechAnalysisMode,
    speechAnalysisReasoningLevel = aloud.speechAnalysisReasoningLevel,
    speechAttributionStrictness = aloud.speechAttributionStrictness,
    useMultiSpeaker = aloud.useMultiSpeaker,
    multiRoleCast = aloud.multiRoleCast,
    bgmAssign = aloud.bgmAssign,
    readChapterTitle = aloud.readChapterTitle,
    readAloudContentSplitMode = aloud.contentSplitMode,
    readAloudContentSplitSymbols = aloud.contentSplitSymbols,
    preDownloadNum = read.preDownloadNum,
    audioPreDownloadNum = aloud.audioPreDownloadNum,
    speechAheadAnalysisChapters = aloud.speechAheadAnalysisChapters,
    preSynthesisConcurrency = aloud.ttsPreSynthesisConcurrency,
    readAloudParagraphInterval = aloud.ttsParagraphInterval,
    audioCacheCleanTime = aloud.audioCacheCleanTime,
)
