@file:Suppress("DEPRECATION")

package io.legado.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.annotation.CallSuper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.lifecycleScope
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import io.legado.app.R
import io.legado.app.base.BaseService
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.EventBus
import io.legado.app.constant.IntentAction
import io.legado.app.constant.NotificationId
import io.legado.app.constant.PreferKey
import io.legado.app.constant.Status
import io.legado.app.domain.gateway.PlaybackCapsuleGateway
import io.legado.app.domain.model.PlaybackCapsuleSource
import io.legado.app.domain.model.PlaybackTimer
import io.legado.app.domain.model.readaloud.CanonicalSpeechParagraph
import io.legado.app.domain.model.readaloud.ContentSplitPolicies
import io.legado.app.domain.model.readaloud.ContentSplitPolicy
import io.legado.app.domain.model.readaloud.ReadAloudPlaybackCursor
import io.legado.app.domain.model.readaloud.ReadAloudPlaybackInfo
import io.legado.app.domain.model.readaloud.ReadAloudPlaybackQueue
import io.legado.app.domain.model.readaloud.ReadAloudSessionStatus
import io.legado.app.domain.model.readaloud.SpeechPlanItem
import io.legado.app.domain.model.readaloud.SpeechVoiceOutcome
import io.legado.app.domain.model.readaloud.SpeechVoiceSelection
import io.legado.app.domain.model.readaloud.SpeechVoiceStatus
import io.legado.app.domain.model.readaloud.resolveReadAloudStartPosition
import io.legado.app.domain.model.settings.ReadAloudContentSplitMode
import io.legado.app.domain.model.settings.ReadAloudTimerMode
import io.legado.app.domain.usecase.BuildSpeechPlanUseCase
import io.legado.app.domain.usecase.ResolveEffectiveSpeechPlanUseCase
import io.legado.app.feature.reader.core.cast.CastMarkers
import io.legado.app.feature.reader.core.readaloud.ReaderReadAloudChapter
import io.legado.app.feature.reader.core.readaloud.isBlankReadAloudUnit
import io.legado.app.help.MediaHelp
import io.legado.app.help.config.AppConfigStore
import io.legado.app.help.coroutine.ActivelyCancelException
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.glide.ImageLoader
import io.legado.app.help.readaloud.cast.RegexCastSplitter
import io.legado.app.lib.permission.Permissions
import io.legado.app.lib.permission.PermissionsCompat
import io.legado.app.model.ReadAloud
import io.legado.app.model.ReadAloudSessionStore
import io.legado.app.model.ReadBook
import io.legado.app.receiver.MediaButtonReceiver
import io.legado.app.service.readaloud.ReadAloudOverlayWindow
import io.legado.app.ui.config.readConfig.ReadConfig
import io.legado.app.ui.main.MainActivity
import io.legado.app.utils.LogUtils
import io.legado.app.utils.activityPendingIntent
import io.legado.app.utils.isNightMode
import io.legado.app.utils.observeEvent
import io.legado.app.utils.postEvent
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.Main
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.java.KoinJavaComponent.get
import splitties.init.appCtx
import splitties.systemservices.audioManager
import splitties.systemservices.notificationManager
import splitties.systemservices.powerManager
import splitties.systemservices.telephonyManager
import splitties.systemservices.wifiManager

/**
 * 朗读服务
 */
abstract class BaseReadAloudService : BaseService(),
    AudioManager.OnAudioFocusChangeListener {

    private var capsuleOverlayWindow: ReadAloudOverlayWindow? = null

    companion object {

        @JvmStatic
        @Volatile
        var isRun = false
            private set

        /** requestStop clears isRun immediately; teardown must finish before replacing the service. */
        @Volatile
        var isAlive = false
            private set

        @JvmStatic
        @Volatile
        var pause = true
            private set

        /**
         * 正在生成朗读计划（AI 分析可能几十秒），此时 [isRun] 已经是 true 但还没出声。
         * 界面据此显示「准备中」，点一下就是取消准备而不是暂停。
         */
        @JvmStatic
        @Volatile
        var isPreparing = false
            private set

        @Volatile
        private var stopRequested = false

        /**
         * 当前活跃的朗读服务实例——系统(TTS)与云端(Http)是两个服务类，任何时刻只应有一个活着。
         *
         * 双实例并存时旧实例会继续念自己的章节、并把 companion 快照(currentChapterIndex)
         * 反复盖回旧章号，补发判据永远判"脱节"；且控制意图只发给当前 aloudClass，
         * 残留声音连停止都够不着。现场即"文字已是下一章、声音永远停在上一章"。
         */
        @JvmStatic
        @Volatile
        private var activeInstance: BaseReadAloudService? = null

        /** 让停止意图在服务异步销毁前即可被阅读器观察到，避免重排正文时重新启动朗读。 */
        @JvmStatic
        @Synchronized
        fun requestStop(): Boolean {
            if (!isRun || stopRequested) return false
            stopRequested = true
            isRun = false
            pause = true
            return true
        }

        @JvmStatic
        var timeMinute: Int = 0
            private set(value) {
                field = PlaybackTimer.normalize(value)
            }

        @JvmStatic
        @Volatile
        var currentChapterIndex: Int = -1
            private set

        /**
         * 当前有一轮「准备」正在为哪一章干活，-1 表示没有轮次在飞。
         *
         * [currentChapterIndex] 只有一轮准备完整跑完才更新，排版批次若只比对它，
         * 会把在飞的轮次一轮轮掐死（自动补发起播 → cancel 旧轮 → 再补发）。
         * 起播一开始就记上章号，让 [io.legado.app.model.ReadBook] 的重启判据看到「已有人在弄本章」。
         */
        @JvmStatic
        @Volatile
        var preparingChapterIndex: Int = -1
            private set

        @JvmStatic
        @Volatile
        var currentProgress: Int = 0
            private set

        /**
         * 朗读服务自身驱动页面移动（按页朗读、进度翻页、换章）时为 true；
         * 供 [io.legado.app.model.ReadBook] 区分「朗读驱动翻页」与「用户手动导航」，
         * 避免朗读推进被误判为手动脱离。
         */
        @JvmStatic
        @Volatile
        var speechDrivingNavigation: Boolean = false
            private set

        /** 在朗读驱动的页面移动/同步外侧调用，期间 [speechDrivingNavigation] 为 true。 */
        @JvmStatic
        fun <T> withSpeechNavigation(block: () -> T): T {
            speechDrivingNavigation = true
            return try {
                block()
            } finally {
                speechDrivingNavigation = false
            }
        }

        fun isPlay(): Boolean {
            return isRun && !pause
        }

        private const val TAG = "BaseReadAloudService"
        private const val ACTION_ADD_TIMER = "io.legado.app.action.ADD_READ_ALOUD_TIMER"
        private const val ACTION_OPEN_MEDIA_CONTROL_READER =
            "io.legado.app.action.OPEN_READ_ALOUD_MEDIA_CONTROL"

        /**
         * 语速 1.0x 时的每秒朗读字数估算值, 用于把字符进度换算成媒体播放器时间轴
         */
        private const val ESTIMATED_CHARS_PER_SECOND = 4f

    }

    private val sessionStore: ReadAloudSessionStore by lazy {
        get(ReadAloudSessionStore::class.java)
    }
    protected val bookSession get() = ReadAloud.bookSession

    private val useWakeLock = ReadConfig.readAloudWakeLock
    private val wakeLock by lazy {
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "legado:ReadAloudService")
            .apply {
                this.setReferenceCounted(false)
            }
    }
    private val wifiLock by lazy {
        @Suppress("DEPRECATION")
        wifiManager?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "legado:AudioPlayService")
            ?.apply {
                setReferenceCounted(false)
            }
    }
    private val mFocusRequest: AudioFocusRequestCompat by lazy {
        MediaHelp.buildAudioFocusRequestCompat(this)
    }
    private val mediaSessionCompat: MediaSessionCompat by lazy {
        MediaSessionCompat(this, "readAloud")
    }
    private val phoneStateListener by lazy {
        ReadAloudPhoneStateListener()
    }
    internal var contentList = emptyList<String>()
    private var contentChapterPositions = emptyList<Int?>()
    internal var playbackQueue = ReadAloudPlaybackQueue.Empty
    internal var playbackCursor: ReadAloudPlaybackCursor? = null
    /**
     * 当前播放单元**实际**送进引擎的音色结算结果。
     *
     * 由播放后端在真正发声前调 [reportEffectiveVoice] 回填。带着 cue 下标是为了甩掉
     * 上一句的残留：发声是异步的，上报时游标可能已经走进下一句。
     */
    @Volatile
    private var effectiveVoiceOutcome: Pair<Int, SpeechVoiceOutcome>? = null
    internal var nowSpeak: Int = 0
    internal var readAloudNumber: Int = 0
    internal var readerReadAloudChapter: ReaderReadAloudChapter? = null
    internal var pageIndex = 0
    private var needResumeOnAudioFocusGain = false
    private var needResumeOnCallStateIdle = false
    private var registeredPhoneStateListener = false
    private var dsJob: Job? = null
    private var upNotificationJob: Job? = null
    private var upMediaProgressJob: Job? = null
    private var lastMediaSessionState = PlaybackStateCompat.STATE_NONE
    private var lastMediaSessionPositionMs = -1L
    private var lastMediaSessionUpdateElapsedMs = 0L
    /** 媒体键「上一/下一」是切章还是切段，跟随 mediaButtonPerNext 偏好实时更新。 */
    @Volatile
    private var navigateByChapter = ReadConfig.mediaButtonPerNext
    @Volatile
    private var systemMediaCompatibilityEnabled =
        ReadConfig.systemMediaControlCompatibilityChange
    @Volatile
    private var androidMediaControlEnabled = ReadConfig.androidMediaControlEnabled
    private val finishChapterTimerLock = Any()
    private var finishChapterAtIndex = NO_FINISH_CHAPTER

    /**
     * 章节定时的剩余章数；`null` 表示未开启。
     *
     * 与 [finishChapterAtIndex] 一样只在 [finishChapterTimerLock] 下读写：两者在同一处
     * 章末判定里一起被消费，分开加锁会出现「臂标已清除但计数没减」的中间态。
     */
    private var chapterQuota: Int? = null
    private var prepareReadAloudJob: Coroutine<*>? = null
    private var prepareReadAloudGeneration = 0L

    /** 进入「准备中」之前的状态，准备被取消或失败时要还原回去 */
    @Volatile
    private var statusBeforePreparing: ReadAloudSessionStatus? = null
    private var cover: Bitmap =
        BitmapFactory.decodeResource(appCtx.resources, R.drawable.ic_launcher)
    var pageChanged = false
    private var toLast = false
    var paragraphStartPos = 0

    /** 当前朗读段在章节语义文本中的绝对起始位置；页内切段不引入换行符，进度必须以它为准 */
    protected fun paragraphChapterPositionAt(index: Int): Int? =
        contentChapterPositions.getOrNull(index)

    protected fun isChapterTitleAt(index: Int): Boolean =
        index in contentChapterPositions.indices && contentChapterPositions[index] == null
    protected open val useSpeechPlaybackQueue: Boolean = false

    /**
     * newReadAloud 整体替换本章播放状态(队列/游标/段落)后回调,
     * 引擎实现用它作废旧章节发言的迟到回调
     */
    protected open fun onPlaybackStateReplaced() {}
    protected val hasSpeechPlaybackQueue: Boolean
        get() = useSpeechPlaybackQueue && !playbackQueue.isEmpty

    /** 当前朗读倍速, 用于把字符进度估算成媒体播放器时间轴 */
    protected open val currentSpeechRate: Float
        get() = 1f

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY == intent.action) {
                pauseReadAloud()
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    override fun onCreate() {
        super.onCreate()
        // 单实例接管：见 [activeInstance]。残留实例继续念旧章、盖快照，控制意图又够不着它，
        // 是"文字已换章、声音永远停在上一章"的最自洽解释——发现即销毁。
        val stale = activeInstance
        if (stale != null && stale !== this) {
            AppLog.put("朗读服务残留实例未销毁，已强制回收: ${stale.javaClass.simpleName}")
            stale.stopSelf()
        }
        activeInstance = this
        isAlive = true
        stopRequested = false
        isRun = true
        pause = false
        get<PlaybackCapsuleGateway>(PlaybackCapsuleGateway::class.java).setSessionAvailable(
            PlaybackCapsuleSource.ReadAloud,
            true
        )
        capsuleOverlayWindow = ReadAloudOverlayWindow(this)
        // 新朗读会话默认跟随当前显示页（用户手动翻页脱离后由阅读界面负责恢复）
        sessionStore.restoreReadAloudFollow()
        observeLiveBus()
        initMediaSession()
        observeMediaControlSettings()
        initBroadcastReceiver()
        initPhoneStateListener()
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PLAYING)
        applyPersistedTimer()
        execute {
            ImageLoader
                .loadBitmap(this@BaseReadAloudService, bookSession.book?.getDisplayCover())
                .submit()
                .get()
        }.onSuccess {
            if (it.width > 16 && it.height > 16) {
                cover = it
                upMediaMetadata()
                upReadAloudNotification()
            }
        }
    }

    fun observeLiveBus() {
        observeEvent<String>(EventBus.ALOUD_AI_FALLBACK) { message ->
            // AI 分析失败回落规则必须让用户知道，否则听半天单角色还以为 AI 生效了
            toastOnUi(message)
        }
        observeEvent<Bundle>(EventBus.READ_ALOUD_PLAY) {
            val play = it.getBoolean("play")
            val pageIndex = it.getInt("pageIndex")
            val startPos = it.getInt("startPos")
            val chapterPosition = it.getInt("chapterPosition", -1).takeIf { position -> position >= 0 }
            newReadAloud(play, pageIndex, startPos, chapterPosition)
        }
        lifecycleScope.launch {
            merge(
                AppConfigStore.observeBoolean(PreferKey.ignoreAudioFocus).drop(1),
                AppConfigStore.observeBoolean(PreferKey.pauseReadAloudWhilePhoneCalls).drop(1),
            ).collect {
                initPhoneStateListener()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        capsuleOverlayWindow?.onConfigurationChanged()
    }

    override fun onDestroy() {
        get<PlaybackCapsuleGateway>(PlaybackCapsuleGateway::class.java).setSessionAvailable(
            PlaybackCapsuleSource.ReadAloud,
            false
        )
        capsuleOverlayWindow?.close()
        capsuleOverlayWindow = null
        // 配乐是第二条音轨：服务销毁前必须自己收掉，否则留下停不下来的音乐
        readAloudBgm.release()
        readAloudEffect.release()
        bookSession.upReadTime()
        bookSession.updateProgress(currentProgress, forceSave = true, expectedChapterIndex = currentChapterIndex)
        super.onDestroy()
        prepareReadAloudGeneration++
        // 取消带原因：沿协程树传进 AI 请求的日志，"已取消"不再是没法排查的天书
        prepareReadAloudJob?.cancel(ActivelyCancelException("朗读服务销毁（停止朗读/关闭应用）"))
        if (useWakeLock) {
            wakeLock.release()
            wifiLock?.release()
        }
        // 全局状态只属于当前活跃实例：被回收的残留实例后到的 onDestroy 不得抹掉/改写
        // 新实例刚立的 isRun、快照、会话与停止广播，否则新声音在播而判据一路失真。
        val ownsGlobals = activeInstance === this
        if (ownsGlobals) {
            activeInstance = null
            isRun = false
            pause = true
            isPreparing = false
            sessionStore.stop()
            currentChapterIndex = -1
            preparingChapterIndex = -1
            currentProgress = 0
        }
        statusBeforePreparing = null
        abandonFocus()
        unregisterReceiver(broadcastReceiver)
        if (ownsGlobals) {
            postEvent(EventBus.ALOUD_STATE, Status.STOP)
            notificationManager.cancel(NotificationId.ReadAloudService)
        }
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_STOPPED)
        systemMediaCompatibilityEnabled = false
        androidMediaControlEnabled = false
        mediaSessionCompat.isActive = false
        mediaSessionCompat.release()
        bookSession.uploadProgress()
        unregisterPhoneStateListener(phoneStateListener)
        if (!ReadBook.isUiActive) {
            ReadBook.stopAutoSaveSession()
            ReadBook.commitReadSession()
        }
        bookSession.finishReadTime()
        if (ownsGlobals) {
            upNotificationJob?.invokeOnCompletion {
                notificationManager.cancel(NotificationId.ReadAloudService)
            }
        }
        isAlive = false
        sessionStore.stop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            IntentAction.play -> {
                startForegroundNotification()
                if (intent.hasExtra("sessionGeneration") &&
                    intent.getLongExtra("sessionGeneration", -1) != bookSession.state.value.generation
                ) return super.onStartCommand(intent, flags, startId)
                if (intent.hasExtra("chapterIndex")) {
                    switchChapter(intent.getIntExtra("chapterIndex", -1),
                        intent.getBooleanExtra("play", true))
                } else newReadAloud(
                    intent.getBooleanExtra("play", true),
                    intent.getIntExtra("pageIndex", pageIndex),
                    intent.getIntExtra("startPos", 0),
                    intent.getIntExtra("chapterPosition", -1).takeIf { it >= 0 },
                )
            }

            IntentAction.pause -> pauseReadAloud()
            IntentAction.resume -> resumeReadAloud()
            IntentAction.upTtsSpeechRate -> upSpeechRate(true)
            IntentAction.syncReadAloudLayout -> syncReaderLayout()
            IntentAction.refreshReadAloudCast -> refreshCastInPlace()
            IntentAction.prevParagraph -> prevP()
            IntentAction.nextParagraph -> nextP()
            IntentAction.prev -> prevChapter()
            IntentAction.next -> nextChapter()
            IntentAction.addTimer -> addTimer()
            IntentAction.setTimer -> setTimer(intent.getIntExtra("minute", 0))
            IntentAction.setTimerChapters ->
                setTimerChapters(intent.getIntExtra("chapters", 0))
            IntentAction.stop -> stopReadAloudService()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun stopReadAloudService() {
        requestStop()
        // 配乐是第二条 MediaPlayer，不受朗读停止意图影响：这里先按停，
        // 不然 onDestroy 之前那一小段还在放，用户看到的就是「朗读停了 BGM 还在播」
        readAloudBgm.pause()
        stopSelf()
    }

    private fun newReadAloud(
        play: Boolean,
        requestedPageIndex: Int,
        requestedStartPos: Int,
        requestedChapterPosition: Int?,
    ) {
        // 每次"从指定位置开始朗读"都是新会话：恢复页面跟随朗读（手动脱离后点"从此处朗读"等）
        sessionStore.restoreReadAloudFollow()
        clearFinishChapterTimerIfChapterChanged(bookSession.chapterIndex)
        val generation = ++prepareReadAloudGeneration
        // 取消带原因：旧轮里在飞的 AI 分析（整章动辄五六十秒）会记进 AI 日志，
        // 让"为什么取消"在日志里一眼可见，而不是一个协程名 "y1 was cancelled"
        prepareReadAloudJob?.cancel(
            ActivelyCancelException("被新一轮起播取代（第${ReadBook.durChapterIndex + 1}章，播=$play）")
        )
        // 先把「本章有人在准备」记上；若等轮次跑完才更新，排版批次会一路补发起播掐死在飞轮次
        preparingChapterIndex = ReadBook.durChapterIndex
        if (play) {
            upPreparingState(true)
            // 准备期旧章声音原样在播：AI 分析一卡就是几十秒（超时 30s 才回落规则），
            // 这期间"文字已换章、声音还在上一章"是跳章脱节的最后一道缝——早退哑声
            // 够不到"没早退、只是慢"的轮次。超阈值声音侧仍没换到本章就先哑声等交接；
            // 规则划分的快路径在阈值内就完成换声，音画连续性不受影响。
            lifecycleScope.launch {
                delay(3000)
                if (generation == prepareReadAloudGeneration) muteStaleAudioForHandoff()
            }
        }
        prepareReadAloudJob = execute(executeContext = IO) {
            val input = ReadBook.readerChapterInputWindow.current
            if (input == null) {
                muteStaleAudioForHandoff()
                scheduleEarlyExitRetry(generation)
                return@execute
            }
            val pagination = ReadBook.readerPagination(input.chapter.index) ?: run {
                AppLog.put("启动朗读失败：章节分页未完成 chapterIndex=${input.chapter.index}")
                muteStaleAudioForHandoff()
                scheduleEarlyExitRetry(generation)
                return@execute
            }
            val contentSplitMode = resolveContentSplitMode()
            val preparedChapter = ReaderReadAloudChapter.create(
                chapterIndex = input.chapter.index,
                title = input.displayTitle,
                semanticContent = input.source.semanticContent,
                pageStarts = pagination.pageStarts,
                contentSplitMode = contentSplitMode,
            )
            val splitPolicy = contentSplitPolicy(contentSplitMode)
            val start = resolveReadAloudStartPosition(
                requestedPageIndex = requestedPageIndex,
                requestedOffsetInPage = requestedStartPos,
                requestedChapterPosition = requestedChapterPosition,
                pageIndexAt = preparedChapter::pageIndexAt,
                pageStart = preparedChapter::pageStart,
            )
            val pageIndex = start.pageIndex
            val startPos = start.offsetInPage
            val preparedReadAloudByPage =
                contentSplitMode == ReadAloudContentSplitMode.Page
            var preparedReadAloudNumber = preparedChapter.pageStart(pageIndex) + startPos
            val startsAtChapterBeginning = preparedReadAloudNumber == 0
            // 不发声的段（空白/纯符号）不进朗读单元集合：游标落在这种段上时高亮停住不动，
            // 而引擎入队又跳过它，回调下标与 nowSpeak 就整条错开（见 readAloudParagraphs）
            val preparedParagraphs = preparedChapter.readAloudParagraphs(
                splitByPage = preparedReadAloudByPage,
                policy = splitPolicy,
            )
            // 偏移按含标记的正文算，所以这一份保留标记；去掉标记是送进引擎前的最后一步
            var preparedContentList = preparedParagraphs
                .map { it.text }
            var preparedContentChapterPositions: List<Int?> =
                preparedParagraphs.map { it.chapterPosition }
            val preparedSpeechPlan = buildSpeechPlan(
                bookUrl = bookSession.book?.bookUrl.orEmpty(),
                chapterIndex = input.chapter.index,
                paragraphs = preparedChapter.canonicalSpeechParagraphs(
                    splitByPage = preparedReadAloudByPage,
                    policy = splitPolicy,
                ),
                splitPolicy = splitPolicy,
            )
            if (generation != prepareReadAloudGeneration) return@execute
            var preparedPlaybackQueue = buildPlaybackQueue(
                bookSession.book?.bookUrl.orEmpty(), preparedSpeechPlan,
            )
            var preparedPlaybackCursor = preparedPlaybackQueue.cursorAt(preparedReadAloudNumber)
            var pos = startPos
            val usePreparedPlaybackQueue = useSpeechPlaybackQueue && !preparedPlaybackQueue.isEmpty
            var preparedNowSpeak = preparedChapter.paragraphIndexAtOrAfter(
                preparedReadAloudNumber + 1,
                splitByPage = preparedReadAloudByPage,
                policy = splitPolicy,
            )
            if (!usePreparedPlaybackQueue && preparedNowSpeak !in preparedContentList.indices) {
                AppLog.put(
                    "启动朗读失败：无法定位朗读段落 position=$preparedReadAloudNumber " +
                        "pageIndex=$pageIndex startPos=$startPos"
                )
                return@execute
            }
            val moveToLast = toLast
            if (moveToLast) {
                preparedReadAloudNumber = preparedParagraphs.last().chapterPosition
                preparedNowSpeak = preparedContentList.lastIndex
                pos = 0
            }
            // startPos 是页内偏移，需换算为目标朗读段内的偏移
            if (!usePreparedPlaybackQueue && !moveToLast &&
                preparedNowSpeak in preparedParagraphs.indices
            ) {
                val target = preparedParagraphs[preparedNowSpeak]
                pos = (preparedReadAloudNumber - target.chapterPosition)
                    .coerceIn(0, target.text.length)
                preparedReadAloudNumber = target.chapterPosition
            }
            var preparedParagraphStartPos = pos
            if (usePreparedPlaybackQueue) {
                preparedPlaybackQueue.cursorAt(preparedReadAloudNumber)?.let { cursor ->
                    preparedPlaybackCursor = cursor
                    preparedContentList = preparedPlaybackQueue.cues.map { it.text }
                    preparedNowSpeak = cursor.cueIndex
                    preparedParagraphStartPos = cursor.offset
                    preparedReadAloudNumber = preparedPlaybackQueue.cues[cursor.cueIndex].chapterStart
                }
            }
            val shouldReadChapterTitle = !moveToLast && startsAtChapterBeginning &&
                    preparedChapter.title.isNotBlank()
            if (shouldReadChapterTitle) {
                if (usePreparedPlaybackQueue) {
                    preparedPlaybackQueue =
                        preparedPlaybackQueue.withChapterTitle(preparedChapter.title)
                    preparedPlaybackCursor = ReadAloudPlaybackCursor(0, 0)
                    preparedContentList = preparedPlaybackQueue.cues.map { it.text }
                    preparedContentChapterPositions = preparedPlaybackQueue.cues.map { cue ->
                        cue.chapterStart.takeUnless { cue.isChapterTitle }
                    }
                } else {
                    preparedContentList = listOf(preparedChapter.title.trim()) + preparedContentList
                    preparedContentChapterPositions = listOf(null) + preparedContentChapterPositions
                }
                preparedNowSpeak = 0
                preparedParagraphStartPos = 0
                preparedReadAloudNumber = 0
            } else if (usePreparedPlaybackQueue) {
                preparedContentChapterPositions = preparedPlaybackQueue.cues.map { it.chapterStart }
            }
            if (generation != prepareReadAloudGeneration) return@execute
            this@BaseReadAloudService.pageIndex = pageIndex
            readerReadAloudChapter = preparedChapter
            // 换声即写补发判据读的快照: 以前要等收口后的进度回调才更新, 这个窗口里
            // 每个排版批次/按位置重锚都会判"页面cX 声音cY 脱节"再补发一轮,
            // 新轮掐旧轮(y1 was cancelled)、反复从新章段0重放——补发风暴。
            currentChapterIndex = preparedChapter.chapterIndex
            // 声音侧已追平本章：等交接结束，转圈交还给起播（play=true 时随后的
            // play() 呈现播放态；play=false 时由本轮 onFinally 摘回暂停态）
            handoffAwaitSwap = false
            // 变声器快照：每章准备时刷一次，写库后版本号变了才真的重取
            io.legado.app.help.readaloud.effect.VoiceEffectStore.refresh()
            readAloudBgm.onChapter(
                bookUrl = bookSession.book?.bookUrl.orEmpty(),
                chapterIndex = preparedChapter.chapterIndex,
                positions = io.legado.app.help.readaloud.cast.BgmSceneStore.positionsToOrdinals(
                    input.source.semanticContent,
                ),
            )
            contentList = preparedContentList
            contentChapterPositions = preparedContentChapterPositions
            playbackQueue = preparedPlaybackQueue
            playbackCursor = preparedPlaybackCursor
            // 队列换了，cue 下标全部失效：上一章的音色结算必须清掉，否则新游标可能
            // 撞上同一个下标把别人的结算显示出来
            clearEffectiveVoiceOutcome()
            nowSpeak = preparedNowSpeak
            readAloudNumber = preparedReadAloudNumber
            paragraphStartPos = preparedParagraphStartPos
            updateReadAloudProgressSnapshot(preparedReadAloudNumber + preparedParagraphStartPos + 1)
            onPlaybackStateReplaced()
            if (moveToLast) toLast = false
            preparedPlaybackCursor?.takeIf { hasSpeechPlaybackQueue }?.let(::publishPlaybackInfo)
            withContext(NonCancellable + Main) {
                if (generation != prepareReadAloudGeneration) return@withContext
                syncReaderToPlaybackPage()
                upMediaMetadata()
                if (play) play() else pageChanged = true
            }
        }.onError {
            AppLog.put("启动朗读出错\n${it.localizedMessage}", it, true)
            launch(Main) { if (generation == prepareReadAloudGeneration) pauseReadAloud() }
        }.onFinally {
            // 提前返回 / 出错时 play() 不会执行, 这里兜底把「准备中」摘掉, 否则界面一直转圈
            if (generation == prepareReadAloudGeneration) {
                // 本轮已交账（成功或被更早放弃）：清掉记账，让「分页未完成」等早退路径
                // 仍能被下一个排版批次重试，恢复换章兜底的原职责
                preparingChapterIndex = -1
                // 哑声等交接窗口例外：转圈就是这一阶段的正确呈现，静态暂停只会诱导用户
                // 点播放复活旧章；解铃还须系铃人——成功起播(play)或重试盯梢放弃时摘
                if (!handoffAwaitSwap) upPreparingState(false)
            }
        }
    }

    /**
     * 声音侧还停在旧章、页面已翻篇时把旧声音哑掉（两个触发口：补发轮早退、准备期超阈值）。
     *
     * 旧章声音若原样继续，听感就是"文字已是下一章、声音还在念上一章"，而且旧章的
     * 引擎回调还会拖着新章的阅读页逐段前进（读一段跳一段，字音完全对不上）。
     * 先把旧声音暂停哑掉，新章轮次换声成功以 play=true 起播自动解除；
     * 成功轮始终不来时保持暂停，交由用户决定。
     *
     * 哑声窗口标成 [handoffAwaitSwap]：界面停在"暂停"是静态的，用户会以为按播放就能继续，
     * 一按就把旧章复活；这段时间语义上是"还在等新章"，必须保持"准备中"转圈。
     */
    private fun muteStaleAudioForHandoff() {
        val voiceChapter = readerReadAloudChapter ?: return
        if (voiceChapter.chapterIndex == ReadBook.durChapterIndex) return
        // 同步置位：onFinally 与下面的 Main 块不分先后，靠这个标志保证转圈不被摘
        handoffAwaitSwap = true
        lifecycleScope.launch(Main) {
            if (!pause) {
                playStop()
                pauseReadAloud(abandonFocus = false)
            }
            upPreparingState(true)
        }
    }

    /**
     * 哑声等交接窗口是否仍在等（新章成功起播或重试盯梢放弃时清除）。
     * 置位期间 onFinally 不得把「准备中」摘回静态暂停态。
     */
    @Volatile
    private var handoffAwaitSwap = false

    /**
     * "播放/继续"落到引擎前的落后闸门（听书页按钮、通知、媒体键都走这里）：
     * 哑声等交接的窗口里引擎状态还指着旧章，原样起播就是"点播放却读上一章"的案发现场。
     * 跟随开着且声音章**落后**阅读页章时不起旧章，按"从你看的页读"重起一轮交接；
     * 声音领先页面时绝不按页面重起——那是"返回阅读页把听书拽回旧页页首重读"的引爆器，
     * 正确方向是页面追声音（curPageChanged 的同章追页分支 / 回到朗读位置）。
     * 本章已有在飞轮次就只止步，不再叠第二轮。返回 true 表示本轮起播已被接管。
     */
    protected fun stalePlayGuard(): Boolean {
        val voiceChapter = readerReadAloudChapter ?: return false
        if (voiceChapter.chapterIndex >= ReadBook.durChapterIndex) return false
        if (!sessionStore.state.value.followReadAloudPosition) return false
        if (preparingChapterIndex != ReadBook.durChapterIndex) {
            ReadBook.readAloud()
        }
        return true
    }

    /**
     * 早退轮（正文窗口空/未分页）不是放弃：补发要等下一个排版批次，阅读页压在听书页
     * 后面排版时这一等就是好几秒（实测 ~4.7s 的哑声窗口）。早退后替这一轮盯着：
     * 本章分页一就绪立刻重起；起了新轮(generation 变化)就静默退出。
     */
    private fun scheduleEarlyExitRetry(generation: Long) {
        lifecycleScope.launch {
            repeat(40) {
                delay(500)
                if (generation != prepareReadAloudGeneration) return@launch
                if (ReadBook.readerPagination(ReadBook.durChapterIndex) != null) {
                    ReadBook.readAloud()
                    return@launch
                }
            }
            // 盯满仍没等到分页：转圈承诺到此为止，摘回暂停态交由用户决定
            handoffAwaitSwap = false
            upPreparingState(false)
        }
    }

    /**
     * 生成朗读计划期间对外报「准备中」。
     *
     * 服务在 onCreate 里就把 [isRun] 置成 true、[pause] 置成 false, 所以准备阶段不能靠这两个
     * 静态标志判断，只能单独记一档状态，否则界面会把「还在分析」显示成「正在朗读」或「已停止」。
     */
    private fun upPreparingState(preparing: Boolean) {
        isPreparing = preparing
        val current = sessionStore.state.value.status
        if (preparing) {
            if (current != ReadAloudSessionStatus.Preparing) statusBeforePreparing = current
            sessionStore.setStatus(ReadAloudSessionStatus.Preparing)
        } else {
            if (current == ReadAloudSessionStatus.Preparing) {
                sessionStore.setStatus(statusBeforePreparing ?: ReadAloudSessionStatus.Idle)
            }
            statusBeforePreparing = null
        }
    }

    /** 实时朗读与预下载共用：标题声线直接取配置，正文仍保留各自的正则覆盖。 */
    protected suspend fun buildPlaybackQueue(bookUrl: String, plan: List<SpeechPlanItem>): ReadAloudPlaybackQueue {
        if (plan.isEmpty()) return ReadAloudPlaybackQueue.Empty
        val narration = try {
            val buildSpeechPlan: BuildSpeechPlanUseCase = get(BuildSpeechPlanUseCase::class.java)
            buildSpeechPlan.narrationVoice(bookUrl, useMultiSpeaker = ReadConfig.useMultiSpeaker)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.put("读取章标题音色失败，标题使用默认引擎\n${e.localizedMessage}", e)
            SpeechVoiceSelection()
        }
        return runCatching {
            ReadAloudPlaybackQueue.from(plan, narration)
        }.onFailure {
            AppLog.put("创建多角色播放队列失败，使用原朗读方式\n${it.localizedMessage}", it)
        }.getOrDefault(ReadAloudPlaybackQueue.Empty)
    }

    /**
     * 「这一章该怎么念」的唯一入口。
     *
     * 编排（分段 → 说话人 → 选音 → 分配表覆盖）搬到了 [ResolveEffectiveSpeechPlanUseCase]，
 * 因为分镜页必须算出同一份计划：以前它只截取中间两步，显示的音色和实际发声的音色因此
 * 长期对不上（分配表覆盖之后再切一刀更是连分段都不同）。
 */
protected suspend fun buildSpeechPlan(
        bookUrl: String,
        chapterIndex: Int,
        paragraphs: List<CanonicalSpeechParagraph>,
        splitPolicy: ContentSplitPolicy,
        source: String = "朗读",
    ): List<SpeechPlanItem> {
        val resolvePlan: ResolveEffectiveSpeechPlanUseCase =
            get(ResolveEffectiveSpeechPlanUseCase::class.java)
        return resolvePlan(
            bookUrl = bookUrl,
            chapterIndex = chapterIndex,
            paragraphs = paragraphs,
            splitPolicy = splitPolicy,
            source = source,
        )
    }

    /**
     * 马上要送去发声的那一份文本里，多角色标记 `<<角色（声音池）>>` 怎么处理。
     *
     * 必须在偏移（`paragraphStartPos` 等）用完之后才调用，且只作用于这一句：
     * [contentList] 与播放队列里存的那一份要保留标记，删字符会让进度定位全线错位。
     *
     * 默认整段删掉标记：文件合成那条是我们自己按播放单元挑音色，标记留在文本里
     * 云端/HTTP 引擎会把「小于号 角色名 括号……」念出来，换成空格又会先静音一拍。
     */
    protected open fun speechText(text: String): String = spokenFor(text).text

    /**
     * [speechText] 的那一份文本 + **引擎回传下标 → [text] 之前下标**的还原表。
     *
     * 删掉标记就等于把整句往前挪若干字符，引擎回来的 `onRangeStart` 下标因此对不上正文；
     * 直读路径要靠它算朗读进度和「从半句接着念」的偏移，所以送出去时必须把这张表留着。
     * [base] 传这一句在段落里的起点，[CastMarkers.Spoken.storedOf] 就直接给出段内绝对偏移。
     */
    protected open fun spokenFor(storedTail: String, base: Int = 0): CastMarkers.Spoken =
        if (ReadConfig.useMultiSpeaker) {
            CastMarkers.stripKeepingOffsets(storedTail, base)
        } else {
            CastMarkers.Spoken.passThrough(storedTail, base)
        }

    /**
     * 把用户选择的划分方式解析成实际生效的划分方式。
     *
     * 章节划分与播放单元划分都必须经这里解析：`ReaderReadAloudChapter.create` 的切分在
     * 建章节时完成，若它拿到未解析的「默认」而 `paragraphs(policy)` 拿到解析后的整段，
     * 两侧粒度就会不一致（多角色开关变化后尤其明显）。
     */
    protected fun resolveContentSplitMode(
        mode: ReadAloudContentSplitMode = ReadAloudContentSplitMode.fromStorage(
            ReadConfig.contentSplitMode
        ),
    ): ReadAloudContentSplitMode =
        ContentSplitPolicies.resolve(
            mode,
            // 划分方式跟着「多角色朗读」走（与设置页那行文案同一口径）；
            // 「多角色分配」只显示胶囊，不改变朗读单元的粒度。
            ReadConfig.useMultiSpeaker,
        )

    /** 当前生效的内容划分策略，供朗读服务与预合成共用。 */
    protected fun contentSplitPolicy(
        mode: ReadAloudContentSplitMode = ReadAloudContentSplitMode.fromStorage(
            ReadConfig.contentSplitMode
        ),
    ): ContentSplitPolicy =
        ContentSplitPolicies.forMode(
            mode = resolveContentSplitMode(mode),
            storedSymbols = ReadConfig.contentSplitSymbols,
        )

    @SuppressLint("WakelockTimeout")
    open fun play() {
        readAloudBgm.resume()
        if (stopRequested) return
        // 声音真的起播了：哑声等交接的"准备中"承诺交回给播放态
        handoffAwaitSwap = false
        if (useWakeLock) {
            wakeLock.acquire()
            wifiLock?.acquire()
        }
        isRun = true
        pause = false
        isPreparing = false
        needResumeOnAudioFocusGain = false
        needResumeOnCallStateIdle = false
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PLAYING)
        upMediaProgress()
        upReadAloudNotification()
        sessionStore.setStatus(ReadAloudSessionStatus.Playing)
        postEvent(EventBus.ALOUD_STATE, Status.PLAY)
        bookSession.upReadTime()
    }

    abstract fun playStop()

    @CallSuper
    open fun pauseReadAloud(abandonFocus: Boolean = true) {
        readAloudBgm.pause()
        bookSession.upReadTime()
        bookSession.updateProgress(currentProgress, forceSave = true, expectedChapterIndex = currentChapterIndex)
        if (useWakeLock) {
            wakeLock.release()
            wifiLock?.release()
        }
        pause = true
        if (abandonFocus) {
            abandonFocus()
        }
        upMediaProgressJob?.cancel()
        upReadAloudNotification()
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PAUSED)
        sessionStore.setStatus(ReadAloudSessionStatus.Paused)
        postEvent(EventBus.ALOUD_STATE, Status.PAUSE)
        bookSession.uploadProgress()
        doDs()
        bookSession.finishReadTime()
    }

    @SuppressLint("WakelockTimeout")
    @CallSuper
    open fun resumeReadAloud() {
        resumeReadAloudInternal()
    }

    private fun resumeReadAloudInternal() {
        pause = false
        needResumeOnAudioFocusGain = false
        needResumeOnCallStateIdle = false
        upReadAloudNotification()
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PLAYING)
        upMediaProgress()
        sessionStore.setStatus(ReadAloudSessionStatus.Playing)
        postEvent(EventBus.ALOUD_STATE, Status.PLAY)
        bookSession.upReadTime()
    }

    abstract fun upSpeechRate(reset: Boolean = false)

    fun upTtsProgress(progress: Int) {
        bookSession.upReadTime()
        val chapterPosition = progress.coerceAtLeast(0)
        if (hasSpeechPlaybackQueue) {
            playbackQueue.cursorAt(chapterPosition)?.let(::publishPlaybackInfo)
        } else {
            val chapterLength = readerReadAloudChapter?.chapterLength ?: chapterPosition
            sessionStore.updatePlayback(
                ReadAloudPlaybackInfo(
                    chapterTitle = readerReadAloudChapter?.title.orEmpty(),
                    chapterIndex = readerReadAloudChapter?.chapterIndex ?: -1,
                    chapterPosition = chapterPosition,
                    chapterLength = chapterLength.coerceAtLeast(1),
                    text = contentList.getOrNull(nowSpeak).orEmpty(),
                )
            )
            refreshMediaSessionPlaybackState()
        }
        updateReadAloudProgressSnapshot(progress)
        postEvent(EventBus.TTS_PROGRESS, progress)
    }

    /**
     * 背景配乐轨：与 TTS 并行的第二条 MediaPlayer，只读正文场景标记，不参与朗读内容。
     * 开关关闭时只 pause 不 release——用户随时可能再打开。
     */
    protected val readAloudBgm: io.legado.app.help.readaloud.playback.ReadAloudBgmPlayer by lazy {
        io.legado.app.help.readaloud.playback.ReadAloudBgmPlayer(applicationContext)
    }

    /**
     * 第三条音轨：正则角色里「命中不念、改放音频」那一种放的那一下。
     * 与朗读、背景音乐并行，不抢音频焦点。
     */
    protected val readAloudEffect: io.legado.app.help.readaloud.playback.ReadAloudEffectPlayer by lazy {
        io.legado.app.help.readaloud.playback.ReadAloudEffectPlayer(applicationContext)
    }

    /** 同一个音效单元只响一次的判据（[takeCueSounds] 消费这里）。 */
    private var soundedCue: io.legado.app.domain.model.readaloud.ReadAloudPlaybackCue? = null

    /**
     * 解析这一朗读单元身上挂的音效串，取出 `(路径, 延迟千分位)`；同一个单元只给一次。
     *
     * 串的格式契约在 [io.legado.app.help.readaloud.cast.RegexCastSplitter] 底部
     * （SOUND_SEPARATOR / OFFSET_SEPARATOR）：生产方 RegexCastSplitter.split →
     * SpeechPlanItem.soundEffect → ReadAloudPlaybackCue.soundEffect，本函数是唯一解析端，
     * 分隔符必须与那边一致。
     *
     * 音效**不另起朗读单元**：一个单元就是一次串行的 TTS 合成请求，多一个单元多一次串行等待。
     * 因此千分位只能按命中字符在单元内的占比估算，不是精确时长。
     * 消费方：Http 路由子类 scheduleCueSounds（媒体时钟定位）；系统 TTS 直读走 [playCueSounds]。
     */
    protected fun takeCueSounds(index: Int): List<Pair<String, Int>> {
        val cue = playbackQueue.cues.getOrNull(index) ?: return emptyList()
        if (cue.soundEffect.isBlank() || cue === soundedCue) return emptyList()
        soundedCue = cue
        return cue.soundEffect
            .split(RegexCastSplitter.SOUND_SEPARATOR)
            .filter { it.isNotBlank() }
            .map { entry ->
                val at = entry.indexOf(RegexCastSplitter.OFFSET_SEPARATOR)
                val path = if (at > 0) entry.substring(0, at) else entry
                val permille = if (at > 0) entry.substring(at + 1).toIntOrNull() ?: 0 else 0
                path to permille
            }
    }

    /** 系统 TTS 直读那条路没有文件时长可依据，命中就立刻响。 */
    protected fun playCueSounds(index: Int) {
        takeCueSounds(index).forEach { (path, _) -> readAloudEffect.play(path) }
    }

    private fun syncBgmToProgress(chapterPosition: Int) {
        if (!io.legado.app.ui.config.readConfig.ReadConfig.bgmAssign) {
            readAloudBgm.pause()
            return
        }
        readAloudBgm.syncTo(chapterPosition, onTitle = isChapterTitleAt(nowSpeak))
    }


    protected fun updateReadAloudProgressSnapshot(progress: Int) {
        currentChapterIndex = readerReadAloudChapter?.chapterIndex ?: currentChapterIndex
        val newProgress = progress.coerceAtLeast(0)
        if (newProgress < currentProgress) {
            // 进度回退(上一段/上一章等), 重置媒体进度锚点, 允许进度条跟随回退
            lastMediaSessionPositionMs = -1L

        }
        // 背景配乐轨跟着朗读位置走：标题段静音，正文段按场景换曲（第二条音轨，不抢焦点）。
        // 只能在进度前进时生效，所以不能塞进上面的回退分支里。
        syncBgmToProgress(newProgress)
        currentProgress = newProgress
        bookSession.updateProgress(newProgress, expectedChapterIndex = currentChapterIndex)
    }

    protected fun followsReader(): Boolean =
        bookSession.owns(ReadBook.book?.bookUrl) && sessionStore.state.value.followReadAloudPosition

    protected fun syncReaderToPlaybackPage() {
        if (!followsReader()) return
        val chapter = readerReadAloudChapter ?: return
        val position = chapter.pageStart(pageIndex)
        if (ReadBook.durChapterIndex != chapter.chapterIndex) {
            withSpeechNavigation {
                ReadBook.openChapter(chapter.chapterIndex, position, preserveReadAloudPosition = true)
            }
        } else {
            ReadBook.syncReadAloudPage(chapter.chapterIndex, position)
        }
    }

    private fun switchChapter(index: Int, play: Boolean) {
        if (index < 0) return
        val bookUrl = bookSession.book?.bookUrl ?: return
        val generation = ++prepareReadAloudGeneration
        prepareReadAloudJob?.cancel()
        playStop()
        prepareReadAloudJob = execute(executeContext = IO) {
            io.legado.app.data.appDb.bookChapterDao.getChapter(bookUrl, index) != null
        }.onSuccess { exists ->
            if (generation != prepareReadAloudGeneration || bookSession.book?.bookUrl != bookUrl) return@onSuccess
            if (!exists) {
                stopReadAloudService()
            } else {
                bookSession.updateProgress(currentProgress, forceSave = true, expectedChapterIndex = currentChapterIndex)
                bookSession.selectChapter(index)
                // newReadAloud 开头会 cancel 这个 prepareReadAloudJob，而这段回调正跑在它里面：
                // 直接调用等于取消掉自己脚下这份作业，下一章一帧都不准备（切章后没声也不报错）。
                launch(Main) { newReadAloud(play, 0, 0, 0) }
            }
        }.onError {
            AppLog.put("加载朗读章节失败", it, true)
            pauseReadAloud()
        }
    }

    /**
     * 重跑本章准备（朗读列表还空着时的兜底），只重跑本会话这本书。
     *
     * 已经在准备中就不能再起一次：`play()` 会在 contentList 填好之前被调到，那时
     * pageIndex 与 currentProgress 都还是 0，重起会把「从当前页开始」冲成章首。
     */
    protected fun preparePlayback() {
        if (prepareReadAloudJob?.isActive == true) return
        newReadAloud(!pause, pageIndex, 0, currentProgress)
    }

    protected fun moveToReadAloudPage(chapterPosition: Int): Boolean {
        val chapter = readerReadAloudChapter ?: return false
        val targetPageIndex = findReadAloudPageIndex(
            currentPageIndex = pageIndex,
            chapterPosition = chapterPosition,
            pageCount = chapter.pageCount,
            pageStart = chapter::pageStart,
        )
        if (targetPageIndex == pageIndex) return false
        // 页面脱离朗读位置（用户手动翻页）后不再驱动可见页面，仅推进朗读内部页游标
        val follow = followsReader()
        repeat(targetPageIndex - pageIndex) {
            pageIndex++
            if (follow) {
                syncReaderToPlaybackPage()
            }
        }
        return true
    }

    /**
     * 分配改了但朗读不该打断：按当前朗读位置把这一章重新准备一遍。
     *
     * 队列、音色路由、段级变声器都在 `newReadAloud` 里从库里现读，所以换角色/加变声器从
     * 下一句开始生效；起始位置用 currentProgress，读过的半句会被跳过而不是回章首。
     * 不能直接改 exoPlayer 已有的媒体项：分配一变，朗读单元的切分和它们的下标就错位了。
     */
    private fun refreshCastInPlace() {
        val chapter = readerReadAloudChapter
        if (chapter == null) {
            // 还没起播就改分配：本次改动没有要重排的对象，留给下次起播生效
            AppLog.put("多角色分配已改动，当前没有正在准备的章节，将在下次起播时生效")
            return
        }
        bookSession.syncReaderInput()
        if (chapter.chapterIndex != bookSession.chapterIndex) {
            // 阅读器已经翻到别的章：重排的是朗读正在读的那一章，两者不一致时静默丢掉
            // 用户改完看不到任何反应，只能当成"改了没用"
            AppLog.put(
                "多角色分配已改动，但阅读页已经翻到别的章，本次改动将在朗读切章后生效"
            )
            return
        }
        val input = bookSession.input
        val start = castAnchorPosition(input?.source?.semanticContent)
        newReadAloud(!pause, pageIndex, 0, start)
    }

    /**
     * 把「读到哪儿了」换算到**改过标记的新正文**上，找回同一句话。
     *
     * [currentProgress] 是含角色标记的那份正文里的下标，而标记的长短跟着分配变：某句新增
     * 角色后标记多出若干字，同一个旧下标在新正文里就落到后面几句上，不能直接把它交给新会话。
     *
     * 锚点取**当前这句去掉标记的原文**：标记怎么增删都不影响它，在新正文（同样去过标记）
     * 里找到离旧下标最近的那一处，再用还原表换回含标记的下标。找不到（比如同时改了替换规则）
     * 才退回旧下标，宁可重读一句也不要跳句。
     */
    private fun castAnchorPosition(newSemantic: String?): Int? {
        val cue = playbackQueue.cues.getOrNull(nowSpeak) ?: return null
        if (newSemantic.isNullOrEmpty()) return null
        val anchor = CastMarkers.strip(cue.text).trim()
        if (anchor.isEmpty()) return null
        val spoken = CastMarkers.stripKeepingOffsets(newSemantic)
        var bestStart = -1
        var bestDistance = Int.MAX_VALUE
        var found = spoken.text.indexOf(anchor)
        while (found >= 0) {
            // 用句首的正文下标比距离，重复句里挑离当前进度最近的那一句
            val distance = kotlin.math.abs(spoken.storedOf(found) - currentProgress)
            if (distance < bestDistance) {
                bestDistance = distance
                bestStart = found
            }
            found = spoken.text.indexOf(anchor, found + anchor.length)
        }
        if (bestStart < 0) return null
        val offset = (playbackCursor?.offset ?: 0).coerceIn(0, cue.text.length)
        // 进度正好落在标记中间就当这句还没开口，整句重来
        if (CastMarkers.markerRanges(cue.text).any { it.first < offset && offset < it.second }) {
            return spoken.storedOf(bestStart)
        }
        val spokenSoFar = CastMarkers.strip(cue.text.substring(0, offset)).length
        return spoken.storedOf(bestStart + spokenSoFar)
    }

    private fun syncReaderLayout() {
        if (!bookSession.owns(ReadBook.book?.bookUrl)) return
        bookSession.syncReaderInput()
        val input = ReadBook.readerChapterInputWindow.current ?: return
        val serviceChapter = readerReadAloudChapter ?: return
        if (input.chapter.index != serviceChapter.chapterIndex) return
        val pagination = ReadBook.readerPagination(input.chapter.index) ?: return
        val latestChapter = ReaderReadAloudChapter.create(
            chapterIndex = input.chapter.index,
            title = input.displayTitle,
            semanticContent = input.source.semanticContent,
            pageStarts = pagination.pageStarts,
            contentSplitMode = readerReadAloudChapter?.contentSplitMode
                ?: resolveContentSplitMode(),
        )
        val latestPageIndex = latestChapter.pageIndexAt((currentProgress - 1).coerceAtLeast(0))
        readerReadAloudChapter = latestChapter
        pageIndex = latestPageIndex
        if (followsReader()) {
            ReadBook.syncReadAloudPage(
                chapterIndex = latestChapter.chapterIndex,
                chapterPos = latestChapter.pageStart(latestPageIndex),
            )
        }
        upTtsProgress(currentProgress)
    }

    private fun prevP() {
        bookSession.upReadTime()
        if (hasSpeechPlaybackQueue) {
            val current = playbackCursor ?: ReadAloudPlaybackCursor(nowSpeak, paragraphStartPos)
            playbackQueue.previous(current)?.let { previous ->
                playStop()
                moveToPlaybackCursor(previous)
                play()
            } ?: run {
                toLast = true
                switchChapter(bookSession.chapterIndex - 1, !pause)
            }
            return
        }
        if (nowSpeak > 0) {
            playStop()
            var foundPreviousReadableParagraph = false
            do {
                nowSpeak--
                readAloudNumber -= contentList[nowSpeak].length + 1 + paragraphStartPos
                paragraphStartPos = 0
                foundPreviousReadableParagraph =
                    !contentList[nowSpeak].isBlankReadAloudUnit()
            } while (!foundPreviousReadableParagraph && nowSpeak > 0)
            if (!foundPreviousReadableParagraph) {
                toLast = true
                switchChapter(bookSession.chapterIndex - 1, !pause)
                return
            }
            readerReadAloudChapter?.let {
                readAloudNumber = paragraphChapterPositionAt(nowSpeak) ?: 0
                if (readAloudNumber < it.pageStart(pageIndex)) {
                    pageIndex--
                    syncReaderToPlaybackPage()
                }
            }
            upTtsProgress(readAloudNumber + 1)
            upMediaMetadata(showContent = true)
            play()
        } else {
            toLast = true
            switchChapter(bookSession.chapterIndex - 1, !pause)
        }
    }

    private fun nextP() {
        if (hasSpeechPlaybackQueue) {
            val current = playbackCursor ?: ReadAloudPlaybackCursor(nowSpeak, paragraphStartPos)
            playbackQueue.next(current)?.let { next ->
                playStop()
                moveToPlaybackCursor(next)
                play()
            } ?: nextChapter()
            return
        }
        if (nowSpeak < contentList.size - 1) {
            playStop()
            readAloudNumber += contentList[nowSpeak].length.plus(1) - paragraphStartPos
            paragraphStartPos = 0
            nowSpeak++
            readerReadAloudChapter?.let {
                readAloudNumber = paragraphChapterPositionAt(nowSpeak) ?: 0
                if (pageIndex + 1 < it.pageCount
                    && readAloudNumber >= it.pageStart(pageIndex + 1)
                ) {
                    pageIndex++
                    syncReaderToPlaybackPage()
                }
            }
            upTtsProgress(readAloudNumber + 1)
            upMediaMetadata(showContent = true)
            play()
        } else {
            nextChapter()
        }
    }

    protected fun moveToPlaybackCursor(cursor: ReadAloudPlaybackCursor) {
        val cue = playbackQueue.cues[cursor.cueIndex]
        playbackCursor = cursor
        nowSpeak = cursor.cueIndex
        paragraphStartPos = cursor.offset
        readAloudNumber = cue.chapterStart
        publishPlaybackInfo(cursor)
        readerReadAloudChapter?.let { chapter ->
            val targetPosition = cue.chapterStart + cursor.offset
            val targetPage = chapter.pageIndexAt(targetPosition)
            while (pageIndex < targetPage) {
                pageIndex++
                syncReaderToPlaybackPage()
            }
            while (pageIndex > targetPage) {
                pageIndex--
                syncReaderToPlaybackPage()
            }
            if (cue.isChapterTitle) {
                updateReadAloudProgressSnapshot(0)
            } else {
                upTtsProgress(targetPosition + 1)
            }
        }
        upMediaMetadata(showContent = true)
    }

    /**
     * 上报当前播放单元实际用到的音色。
     *
     * 计划音色只是意图：路由器会按引擎能力换掉它，引擎又可能拒绝执行它，两者过去都不
     * 回到界面上，于是听书页写着一个音色名、耳朵里是另一个声音。播放后端是唯一知道
     * 实际结果的地方，由它在这里补报；没上报时 [publishPlaybackInfo] 退回计划值。
     */
    protected fun reportEffectiveVoice(cueIndex: Int, outcome: SpeechVoiceOutcome) {
        effectiveVoiceOutcome = cueIndex to outcome
    }

    /** 换章重建队列时清掉上一章的结算结果，避免被新游标读到。 */
    protected fun clearEffectiveVoiceOutcome() {
        effectiveVoiceOutcome = null
    }

    private fun publishPlaybackInfo(cursor: ReadAloudPlaybackCursor) {
        val cue = playbackQueue.cues.getOrNull(cursor.cueIndex) ?: return
        val outcome = effectiveVoiceOutcome?.takeIf { it.first == cursor.cueIndex }?.second
        sessionStore.updatePlayback(ReadAloudPlaybackInfo(
            chapterTitle = readerReadAloudChapter?.title.orEmpty(),
            chapterIndex = readerReadAloudChapter?.chapterIndex ?: -1,
            chapterPosition = cue.chapterStart + cursor.offset,
            chapterLength = playbackQueue.cues.lastOrNull()?.chapterEnd ?: cue.chapterEnd,
            // 这一份是给人看的，标记整段去掉（通知栏/悬浮窗里都不该出现 <<…>> 或一串空格）
            text = CastMarkers.strip(cue.text),
            effectiveVoiceLabel = outcome?.effectiveLabel.orEmpty(),
            plannedVoiceLabel = (outcome?.plannedVoice ?: cue.voice)?.voiceLabel.orEmpty(),
            voiceStatus = outcome?.status ?: SpeechVoiceStatus.Applied,
            voiceStatusReason = outcome?.reason.orEmpty(),
            characterName = cue.characterName,
            roleType = cue.roleType,
        ))
        refreshMediaSessionPlaybackState()
    }

    /**
     * 按持久化设置恢复定时。
     *
     * 两种模式互斥：分钟模式起倒计时，章节模式只装剩余章数（到数后停在章末，由
     * [completeCurrentChapter] 消费），因此这里不需要清另一侧的臂标。
     */
    private fun applyPersistedTimer() {
        when (ReadAloudTimerMode.fromStorage(ReadConfig.readAloudTimerMode)) {
            ReadAloudTimerMode.Minute -> {
                val minutes = PlaybackTimer.normalize(ReadConfig.ttsTimer)
                timeMinute = minutes
                doDs()
                if (minutes > 0) {
                    toastOnUi(appCtx.getString(R.string.timer_m, minutes))
                }
            }

            ReadAloudTimerMode.Chapter -> {
                val chapters = PlaybackTimer.normalizeChapters(ReadConfig.readAloudTimerChapters)
                synchronized(finishChapterTimerLock) { chapterQuota = chapters.takeIf { it > 0 } }
                sessionStore.updateTimer(PlaybackTimer.MIN_MINUTES)
                if (chapters > 0) {
                    toastOnUi(appCtx.getString(R.string.timer_chapters, chapters))
                }
            }
        }
    }

    /**
     * 设置分钟倒计时。
     *
     * 只清章节配额（两种模式互斥），**不碰** [finishChapterAtIndex]：「读完本章再停」是
     * 分钟模式的修饰项，用户调分钟数不应顺手取消一个已经在等的章末停读。
     */
    private fun setTimer(minute: Int) {
        synchronized(finishChapterTimerLock) { chapterQuota = null }
        sessionStore.updateTimerChapters(0)
        timeMinute = minute
        doDs()
    }

    private fun addTimer() {
        synchronized(finishChapterTimerLock) { chapterQuota = null }
        sessionStore.updateTimerChapters(0)
        timeMinute = PlaybackTimer.addIncrement(timeMinute)
        doDs()
    }

    /**
     * 章节定时剩余章数。
     *
     * 只动配额、不清 [finishChapterAtIndex]：章节模式的语义是「再读 N 章就停」，
     * 换章不算取消。用户改用分钟模式时才交给 [setTimer] 一起清。
     */
    private fun setTimerChapters(chapters: Int) {
        val quota = PlaybackTimer.normalizeChapters(chapters).takeIf { it > 0 }
        synchronized(finishChapterTimerLock) {
            chapterQuota = quota
        }
        sessionStore.updateTimerChapters(quota ?: 0)
    }

    /**
     * 分钟倒计时。
     *
     * 到点时若用户勾了「读完本章再停」，就给 [finishChapterAtIndex] 装臂标，由
     * [completeCurrentChapter] 在章末停；否则立刻停。章节模式是另一条独立路径
     * （[chapterQuota]），两者不会互相清除。
     */
    @Synchronized
    private fun doDs() {
        sessionStore.updateTimer(timeMinute)
        postEvent(EventBus.READ_ALOUD_DS, timeMinute)
        upReadAloudNotification()
        dsJob?.cancel()
        dsJob = null
        if (timeMinute == PlaybackTimer.MIN_MINUTES) return
        dsJob = lifecycleScope.launch {
            while (isActive) {
                delay(60000)
                if (timeMinute == PlaybackTimer.MIN_MINUTES) break
                if (!pause) {
                    val finishChapter = synchronized(finishChapterTimerLock) {
                        timeMinute--
                        if (timeMinute == PlaybackTimer.MIN_MINUTES &&
                            ReadConfig.finishCurrentChapterAfterTimer
                        ) {
                            // 臂标锚定正在朗读的章节：脱离（手动翻到后章）时 durChapterIndex
                            // 已领先，"读完本章"指正在读的这章，不是页面停留的章节
                            finishChapterAtIndex = BaseReadAloudService.currentChapterIndex
                                .takeIf { it >= 0 }
                                ?: bookSession.chapterIndex
                            finishChapterAtIndex != NO_FINISH_CHAPTER
                        } else {
                            false
                        }
                    }
                    if (timeMinute == PlaybackTimer.MIN_MINUTES) {
                        if (!finishChapter) {
                            ReadAloud.stop(this@BaseReadAloudService)
                        }
                        sessionStore.updateTimer(timeMinute)
                        postEvent(EventBus.READ_ALOUD_DS, timeMinute)
                        upReadAloudNotification()
                        break
                    }
                }
                sessionStore.updateTimer(timeMinute)
                postEvent(EventBus.READ_ALOUD_DS, timeMinute)
                upReadAloudNotification()
            }
        }
    }

    /**
     * 请求音频焦点
     * @return 音频焦点
     */
    fun requestFocus(): Boolean {
        if (ReadConfig.ignoreAudioFocus) {
            return true
        }
        val requestFocus = MediaHelp.requestFocus(mFocusRequest)
        if (!requestFocus) {
            pauseReadAloud(false)
            toastOnUi("未获取到音频焦点")
        }
        return requestFocus
    }

    /**
     * 放弃音频焦点
     */
    private fun abandonFocus() {
        AudioManagerCompat.abandonAudioFocusRequest(audioManager, mFocusRequest)
    }

    /**
     * 通知栏按钮与系统媒体控件的「上一/下一」目标。
     *
     * 两处必须同源：Android 13+ 会把带 MediaSession 的通知重绘成系统媒体控件，用户实际
     * 点的是 [PlaybackStateCompat] 声明的动作，而不是通知里 addAction 的那几个。以前通知
     * 硬编码「下一章」、会话按 mediaButtonPerNext 走「下一段」，点下去就是 issue #2604。
     */
    private fun skipAction(forward: Boolean): ReadAloudSkipAction =
        readAloudSkipAction(
            forward = forward,
            navigateByChapter = navigateByChapter,
        )

    /**
     * 更新媒体状态
     */
    private fun upMediaSessionPlaybackState(state: Int) {
        val now = SystemClock.elapsedRealtime()
        val position = nextMediaSessionPositionMs(
            state = state,
            lastState = lastMediaSessionState,
            estimate = mediaProgressPositionMs(),
            lastPosition = lastMediaSessionPositionMs,
            nowElapsedRealtime = now,
            lastUpdateElapsedRealtime = lastMediaSessionUpdateElapsedMs,
        )
        if (state == lastMediaSessionState && position == lastMediaSessionPositionMs) {
            return
        }
        lastMediaSessionState = state
        lastMediaSessionPositionMs = position
        lastMediaSessionUpdateElapsedMs = now
        val mediaSessionActions = readAloudMediaSessionActions(navigateByChapter)
        val playbackState = PlaybackStateCompat.Builder()
            .setActions(mediaSessionActions.playbackActions)
            // TTS 没有真实时间轴, 位置按字符进度与语速估算为毫秒时间
            .setState(
                state,
                position,
                if (state == PlaybackStateCompat.STATE_PLAYING) 1f else 0f,
            )
        mediaSessionActions.customActions.forEach {
            playbackState.addCustomAction(it.mediaAction, getString(it.labelRes), it.iconRes)
        }
        if (androidMediaControlEnabled) {
            playbackState.addCustomAction(
                PlaybackStateCompat.CustomAction.Builder(
                    ACTION_ADD_TIMER,
                    getString(R.string.set_timer),
                    R.drawable.ic_time_add_24dp,
                ).build()
            )
        }
        mediaSessionCompat.setPlaybackState(playbackState.build())
    }

    private fun refreshMediaSessionPlaybackState() {
        upMediaSessionPlaybackState(
            if (pause) PlaybackStateCompat.STATE_PAUSED else PlaybackStateCompat.STATE_PLAYING
        )
    }

    /**
     * 播放时每秒推送一次媒体进度, 系统媒体播放器进度条随朗读推进
     */
    private fun upMediaProgress() {
        upMediaProgressJob?.cancel()
        upMediaProgressJob = lifecycleScope.launch {
            while (isActive) {
                refreshMediaSessionPlaybackState()
                delay(1000)
            }
        }
    }

    private fun mediaProgressPositionMs(): Long {
        val chapterLength = currentChapterLength()
        val charsPerSecond = currentCharsPerSecond()
        if (chapterLength <= 0 || charsPerSecond <= 0f) return 0L
        return estimatedReadAloudTimeMs(
            currentProgress.coerceIn(0, chapterLength),
            charsPerSecond,
        )
    }

    /**
     * 当前章节按语速估算的朗读总时长, TTS 没有真实时间轴
     */
    private fun mediaProgressDurationMs(): Long {
        val chapterLength = currentChapterLength()
        val charsPerSecond = currentCharsPerSecond()
        if (chapterLength <= 0 || charsPerSecond <= 0f) return 0L
        return estimatedReadAloudTimeMs(chapterLength, charsPerSecond)
    }

    private fun currentChapterLength(): Int = readerReadAloudChapter?.chapterLength ?: 0

    private fun currentCharsPerSecond(): Float =
        (ESTIMATED_CHARS_PER_SECOND * currentSpeechRate).coerceAtLeast(0.1f)

    /** 在已准备好的本章队列中定位，保留暂停状态和章节定时，不重新分析或切换章节。 */
    internal fun seekToMediaPosition(positionMs: Long) {
        if (stopRequested) return
        val chapter = readerReadAloudChapter ?: return
        val target = resolveReadAloudMediaSeek(
            positionMs = positionMs,
            charsPerSecond = currentCharsPerSecond(),
            chapterLength = chapter.chapterLength,
            content = contentList,
            chapterPositions = contentChapterPositions,
        ) ?: return
        val wasPaused = pause
        ++prepareReadAloudGeneration
        prepareReadAloudJob?.cancel()
        playStop()
        onPlaybackStateReplaced()
        nowSpeak = target.paragraphIndex
        paragraphStartPos = target.offset
        readAloudNumber = target.chapterPosition - target.offset
        playbackCursor = if (hasSpeechPlaybackQueue) {
            ReadAloudPlaybackCursor(target.paragraphIndex, target.offset)
        } else {
            null
        }
        toLast = false
        pageIndex = chapter.pageIndexAt(target.chapterPosition)
        // 主动定位允许前进或后退；暂停时也必须舍弃原来冻结的媒体时间。
        lastMediaSessionPositionMs = -1L
        updateReadAloudProgressSnapshot(target.chapterPosition)
        upTtsProgress(target.chapterPosition)
        upMediaMetadata(showContent = true)
        if (followsReader() &&
            ReadBook.durChapterIndex == chapter.chapterIndex
        ) {
            ReadBook.syncReadAloudPage(chapter.chapterIndex, chapter.pageStart(pageIndex))
        }
        if (wasPaused) {
            // HTTP 引擎恢复时重新生成目标段音频，不能恢复已作废的播放器队列。
            pageChanged = true
            upReadAloudNotification()
        } else {
            play()
        }
    }

    /**
     * 更新媒体元数据, 用于车机蓝牙显示
     * @param showContent 是否显示当前朗读内容作为歌词
     */
    internal fun upMediaMetadata(showContent: Boolean = false) {
        val currentContent = if (showContent && nowSpeak in contentList.indices) {
            // 通知栏/媒体会话显示的是给人看的文字，标记要抹掉（送进引擎的那份保留）
            CastMarkers.strip(contentList[nowSpeak])
        } else {
            null
        }
        val metadata = MediaMetadataCompat.Builder()
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ART, cover)
            .putText(MediaMetadataCompat.METADATA_KEY_TITLE, bookSession.book?.name ?: "")
            .putText(MediaMetadataCompat.METADATA_KEY_ARTIST, readerReadAloudChapter?.title ?: "")
            .putText(MediaMetadataCompat.METADATA_KEY_ALBUM, bookSession.book?.author ?: "")
            .putText(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, currentContent ?: "")
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, mediaProgressDurationMs())
            .build()
        mediaSessionCompat.setMetadata(metadata)
    }

    /**
     * 初始化MediaSession, 注册多媒体按钮
     */
    @SuppressLint("UnspecifiedImmutableFlag")
    private fun initMediaSession() {
        mediaSessionCompat.setSessionActivity(readAloudMediaControlActivityPendingIntent())
        mediaSessionCompat.setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() {
                resumeReadAloud()
            }

            override fun onPause() {
                pauseReadAloud()
            }

            override fun onSkipToNext() {
                if (ReadConfig.mediaButtonPerNext) {
                    nextChapter()
                } else {
                    nextP()
                }
            }

            override fun onSkipToPrevious() {
                if (ReadConfig.mediaButtonPerNext) {
                    prevChapter()
                } else {
                    prevP()
                }
            }

            override fun onFastForward() {
                if (!navigateByChapter) nextP()
            }

            override fun onRewind() {
                if (!navigateByChapter) prevP()
            }

            override fun onStop() {
                stopReadAloudService()
            }

            override fun onSeekTo(pos: Long) {
                if (androidMediaControlEnabled) seekToMediaPosition(pos)
            }

            override fun onCustomAction(action: String, extras: Bundle?) {
                when (action) {
                    // 切句动作只在段落模式发布；切到章节模式后残留的点击按无操作处理。
                    ACTION_PREV_SENTENCE -> onRewind()
                    ACTION_NEXT_SENTENCE -> onFastForward()
                    ACTION_ADD_TIMER -> addTimer()
                }
            }

            override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
                return MediaButtonReceiver.handleIntent(
                    this@BaseReadAloudService, mediaButtonEvent
                )
            }
        })
        updateMediaSessionActivation()
    }

    private fun observeMediaControlSettings() {
        lifecycleScope.launch {
            AppConfigStore.observeBoolean(PreferKey.readAloudAndroidMediaControl).collect {
                setAndroidMediaControlEnabled(it == true)
            }
        }
        lifecycleScope.launch {
            AppConfigStore.observeBoolean(
                PreferKey.systemMediaControlCompatibilityChange
            ).collect {
                setSystemMediaCompatibilityEnabled(it ?: true)
            }
        }
        lifecycleScope.launch {
            AppConfigStore.observeBoolean(PreferKey.mediaButtonPerNext)
                .drop(1)
                .collect {
                    navigateByChapter = it == true
                    // 切换时同时刷新系统媒体卡片的标准动作和自定义动作。
                    lastMediaSessionState = PlaybackStateCompat.STATE_NONE
                    refreshMediaSessionPlaybackState()
                    upReadAloudNotification()
                }
        }
    }

    private fun setAndroidMediaControlEnabled(enabled: Boolean) {
        val changed = androidMediaControlEnabled != enabled
        androidMediaControlEnabled = enabled
        updateMediaSessionActivation()
        if (enabled) {
            upMediaMetadata()
        }
        // 强制重新推送, 让新的媒体按键集合生效
        lastMediaSessionState = PlaybackStateCompat.STATE_NONE
        refreshMediaSessionPlaybackState()
        if (changed || enabled) {
            upReadAloudNotification()
        }
    }

    private fun setSystemMediaCompatibilityEnabled(enabled: Boolean) {
        if (systemMediaCompatibilityEnabled == enabled) {
            updateMediaSessionActivation()
            return
        }
        systemMediaCompatibilityEnabled = enabled
        updateMediaSessionActivation()
        refreshMediaSessionPlaybackState()
        upReadAloudNotification()
    }

    private fun updateMediaSessionActivation() {
        mediaSessionCompat.isActive =
            systemMediaCompatibilityEnabled || androidMediaControlEnabled
    }

    /**
     * 注册多媒体按钮监听
     */
    private fun initBroadcastReceiver() {
        val intentFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        registerReceiver(broadcastReceiver, intentFilter)
    }

    /**
     * 音频焦点变化
     */
    override fun onAudioFocusChange(focusChange: Int) {
        if (ReadConfig.ignoreAudioFocus) {
            AppLog.put("忽略音频焦点处理(TTS)")
            return
        }
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (needResumeOnAudioFocusGain) {
                    AppLog.put("音频焦点获得,继续朗读")
                    resumeReadAloud()
                } else {
                    AppLog.put("音频焦点获得")
                }
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                AppLog.put("音频焦点丢失,暂停朗读")
                pauseReadAloud()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                AppLog.put("音频焦点暂时丢失并会很快再次获得,暂停朗读")
                if (!pause) {
                    needResumeOnAudioFocusGain = true
                    pauseReadAloud(false)
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // 短暂丢失焦点，这种情况是被其他应用申请了短暂的焦点希望其他声音能压低音量（或者关闭声音）凸显这个声音（比如短信提示音），
                AppLog.put("音频焦点短暂丢失,不做处理")
            }
        }
    }

    private fun upReadAloudNotification() {
        upNotificationJob = lifecycleScope.launch(Main.immediate) {
            try {
                val notification = createForegroundNotification()
                notificationManager.notify(NotificationId.ReadAloudService, notification.build())
            } catch (e: Exception) {
                AppLog.put("创建朗读通知出错,${e.localizedMessage}", e, true)
            }
        }
    }

    private fun choiceMediaStyle(): androidx.media.app.NotificationCompat.MediaStyle {
        val mediaStyle = androidx.media.app.NotificationCompat.MediaStyle()
            .setShowActionsInCompactView(1, 2, 4)
        if (systemMediaCompatibilityEnabled && !androidMediaControlEnabled) {
            mediaStyle.setMediaSession(mediaSessionCompat.sessionToken)
        }
        return mediaStyle
    }

    private fun createNotification(): NotificationCompat.Builder {
        var nTitle: String = when {
            pause -> getString(R.string.read_aloud_pause)
            timeMinute > 0 -> getString(
                R.string.read_aloud_timer,
                timeMinute
            )

            else -> getString(R.string.read_aloud_t)
        }
        nTitle += ": ${bookSession.book?.name}"
        var nSubtitle = readerReadAloudChapter?.title
        if (nSubtitle.isNullOrBlank())
            nSubtitle = getString(R.string.read_aloud_s)
        val builder = NotificationCompat
            .Builder(this, AppConst.channelIdReadAloud)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setSmallIcon(R.drawable.ic_volume_up)
            .setSubText(getString(R.string.read_aloud))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(nTitle)
            .setContentText(nSubtitle)
            .setContentIntent(readAloudActivityPendingIntent())
            .setVibrate(null)
            .setSound(null)
            .setLights(0, 0, 0)
        builder.setLargeIcon(cover)
        // 按钮定义：上一章、播放、停止、下一章、定时
        builder.addAction(
            R.drawable.ic_skip_previous,
            getString(R.string.previous_chapter),
            aloudServicePendingIntent(IntentAction.prev)
        )
        if (pause) {
            builder.addAction(
                R.drawable.ic_play,
                getString(R.string.resume),
                aloudServicePendingIntent(IntentAction.resume)
            )
        } else {
            builder.addAction(
                R.drawable.ic_pause,
                getString(R.string.pause),
                aloudServicePendingIntent(IntentAction.pause)
            )
        }
        builder.addAction(
            R.drawable.ic_stop_black_24dp,
            getString(R.string.stop),
            aloudServicePendingIntent(IntentAction.stop)
        )
        builder.addAction(
            R.drawable.ic_skip_next,
            getString(R.string.next_chapter),
            aloudServicePendingIntent(IntentAction.next)
        )
        builder.addAction(
            R.drawable.ic_time_add_24dp,
            getString(R.string.set_timer),
            aloudServicePendingIntent(IntentAction.addTimer)
        )
        builder.setStyle(choiceMediaStyle())
        return builder
    }

    private fun createForegroundNotification(): NotificationCompat.Builder =
        if (androidMediaControlEnabled) {
            createAndroidMediaControlNotification()
        } else {
            createNotification()
        }

    private fun createAndroidMediaControlNotification(): NotificationCompat.Builder {
        val navigateByChapter = ReadConfig.mediaButtonPerNext
        val previousAction = if (navigateByChapter) {
            IntentAction.prev
        } else {
            IntentAction.prevParagraph
        }
        val nextAction = if (navigateByChapter) IntentAction.next else IntentAction.nextParagraph
        val previousLabel = getString(
            if (navigateByChapter) R.string.previous_chapter else R.string.prev_sentence
        )
        val nextLabel = getString(
            if (navigateByChapter) R.string.next_chapter else R.string.next_sentence
        )
        val chapterTitle = readerReadAloudChapter?.title
            ?.takeIf { it.isNotBlank() }
            ?: getString(R.string.read_aloud_s)
        return NotificationCompat.Builder(this, AppConst.channelIdReadAloud)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setSmallIcon(R.drawable.ic_volume_up)
            .setSubText(bookSession.book?.author ?: getString(R.string.read_aloud))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(bookSession.book?.name ?: getString(R.string.read_aloud))
            .setContentText(chapterTitle)
            .setContentIntent(readAloudMediaControlActivityPendingIntent())
            .setLargeIcon(cover)
            .setVibrate(null)
            .setSound(null)
            .setLights(0, 0, 0)
            .apply {
                if (!resources.configuration.isNightMode) {
                    // Some OEM media controls derive a white progress tint from light artwork.
                    // Keep the system surface and provide a contrasting accent in light mode.
                    setColor(Color.BLACK)
                    setColorized(false)
                }
            }
            .addAction(
                R.drawable.ic_skip_previous,
                previousLabel,
                aloudServicePendingIntent(previousAction),
            )
            .addAction(
                if (pause) R.drawable.ic_play else R.drawable.ic_pause,
                getString(if (pause) R.string.resume else R.string.pause),
                aloudServicePendingIntent(
                    if (pause) IntentAction.resume else IntentAction.pause
                ),
            )
            .addAction(
                R.drawable.ic_skip_next,
                nextLabel,
                aloudServicePendingIntent(nextAction),
            )
            .addAction(
                R.drawable.ic_time_add_24dp,
                getString(R.string.set_timer),
                aloudServicePendingIntent(IntentAction.addTimer),
            )
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(mediaSessionCompat.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
    }

    private fun readAloudActivityPendingIntent(): PendingIntent? = activityPendingIntent(
        // 跨文件依赖：MainActivity 在 Manifest 里没有 launchMode（即 standard）。不带这两个 flag 时，
        // 每次从通知点回来都是再开一个 MainActivity，阅读页随之叠加，返回要按同样次数才回得到书架。
        MainActivity.createReadBookIntent(this, bookUrl = bookSession.book?.bookUrl, readAloud = true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        "activity",
    )

    private fun readAloudMediaControlActivityPendingIntent(): PendingIntent? = activityPendingIntent(
        MainActivity.createReadBookMediaControlIntent(this),
        ACTION_OPEN_MEDIA_CONTROL_READER,
    )

    /**
     * 更新通知
     */
    override fun startForegroundNotification() {
        try {
            val notification = createForegroundNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NotificationId.ReadAloudService,
                    notification.build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NotificationId.ReadAloudService, notification.build())
            }
        } catch (e: Exception) {
            AppLog.put("创建朗读通知出错,${e.localizedMessage}", e, true)
            //创建通知出错不结束服务就会崩溃,服务必须绑定通知
            stopReadAloudService()
        }
    }

    abstract fun aloudServicePendingIntent(actionStr: String): PendingIntent?

    open fun prevChapter() {
        // 只清分钟模式装的章末臂标；章节配额的计数跨章保留，否则「读 N 章」永远数不满
        clearFinishChapterFlag()
        bookSession.upReadTime()
        toLast = false
        resumeReadAloudInternal()
        switchChapter(bookSession.chapterIndex - 1, true)
    }

    open fun nextChapter() {
        clearFinishChapterFlag()
        bookSession.upReadTime()
        AppLog.putDebug("${readerReadAloudChapter?.title} 朗读结束跳转下一章并朗读")
        resumeReadAloudInternal()
        switchChapter(bookSession.chapterIndex + 1, true)
    }

    /** Handles a playback engine's natural chapter boundary atomically with timer expiry. */
    protected fun completeCurrentChapter() {
        synchronized(finishChapterTimerLock) {
            val chapterIndex = readerReadAloudChapter?.chapterIndex ?: currentChapterIndex
            val decision = decideChapterCompletion(
                durChapterIndex = bookSession.chapterIndex,
                finishedChapterIndex = chapterIndex,
                finishChapterAtIndex = finishChapterAtIndex,
                chapterQuota = chapterQuota,
            )
            if (decision.clearTimer) {
                finishChapterAtIndex = NO_FINISH_CHAPTER
            }
            if (decision.remainingChapters != null) {
                chapterQuota = decision.remainingChapters
                sessionStore.updateTimerChapters(decision.remainingChapters ?: 0)
            }
            when (decision.action) {
                ChapterCompletionAction.STOP -> {
                    // 先标记停止，避免提交末页触发重排时重新启动朗读。章末不是最后一次
                    // TTS/音频进度回调的位置：引擎可能只上报段首，或已把下一段游标归零。
                    requestStop()
                    if (bookSession.chapterIndex == chapterIndex) {
                        val end = ((readerReadAloudChapter?.chapterLength ?: 1) - 1).coerceAtLeast(0)
                        currentProgress = end
                        bookSession.updateProgress(end, forceSave = true)
                    }
                    if (followsReader()) {
                        readerReadAloudChapter?.let { chapter ->
                            ReadBook.syncReadAloudPage(
                                chapterIndex = chapter.chapterIndex,
                                chapterPos = (chapter.chapterLength - 1).coerceAtLeast(0),
                            )
                        }
                    }
                    stopSelf()
                }

                ChapterCompletionAction.ADVANCE -> {
                    // synchronized is reentrant, so nextChapter() may clear the same state safely.
                    nextChapter()
                }

                ChapterCompletionAction.SKIP -> Unit
            }
        }
    }

    /** 清掉分钟模式装的章末臂标；章节配额不动。 */
    private fun clearFinishChapterFlag() {
        synchronized(finishChapterTimerLock) {
            finishChapterAtIndex = NO_FINISH_CHAPTER
        }
    }

    /** 两种定时一起清：取消定时或切换模式时用。 */
    private fun clearFinishChapterTimer() {
        synchronized(finishChapterTimerLock) {
            finishChapterAtIndex = NO_FINISH_CHAPTER
            chapterQuota = null
        }
        sessionStore.updateTimerChapters(0)
    }

    private fun clearFinishChapterTimerIfChapterChanged(chapterIndex: Int) {
        synchronized(finishChapterTimerLock) {
            if (finishChapterAtIndex != NO_FINISH_CHAPTER &&
                finishChapterAtIndex != chapterIndex
            ) {
                finishChapterAtIndex = NO_FINISH_CHAPTER
            }
        }
    }

    private fun initPhoneStateListener() {
        val needRegister = ReadConfig.ignoreAudioFocus && ReadConfig.pauseReadAloudWhilePhoneCalls
        if (needRegister && registeredPhoneStateListener) {
            return
        }
        if (needRegister) {
            registerPhoneStateListener(phoneStateListener)
        } else {
            unregisterPhoneStateListener(phoneStateListener)
        }
    }

    private fun unregisterPhoneStateListener(l: PhoneStateListener) {
        if (registeredPhoneStateListener) {
            withReadPhoneStatePermission {
                telephonyManager.listen(l, PhoneStateListener.LISTEN_NONE)
                registeredPhoneStateListener = false
            }
        }
    }

    private fun registerPhoneStateListener(l: PhoneStateListener) {
        withReadPhoneStatePermission {
            telephonyManager.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
            registeredPhoneStateListener = true
        }
    }

    private fun withReadPhoneStatePermission(block: () -> Unit) {
        try {
            block.invoke()
        } catch (_: SecurityException) {
            PermissionsCompat.Builder()
                .addPermissions(Permissions.READ_PHONE_STATE)
                .rationale(R.string.read_aloud_read_phone_state_permission_rationale)
                .onGranted {
                    try {
                        block.invoke()
                    } catch (_: SecurityException) {
                        LogUtils.d(TAG, "Grant read phone state permission fail.")
                    }
                }
                .request()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    inner class ReadAloudPhoneStateListener : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            super.onCallStateChanged(state, phoneNumber)
            when (state) {
                TelephonyManager.CALL_STATE_IDLE -> {
                    if (needResumeOnCallStateIdle) {
                        AppLog.put("来电结束,继续朗读")
                        resumeReadAloud()
                    } else {
                        AppLog.put("来电结束")
                    }
                }

                TelephonyManager.CALL_STATE_RINGING -> {
                    if (!pause) {
                        AppLog.put("来电响铃,暂停朗读")
                        needResumeOnCallStateIdle = true
                        pauseReadAloud()
                    } else {
                        AppLog.put("来电响铃")
                    }
                }

                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    AppLog.put("来电接听,不做处理")
                }
            }
        }
    }

}

/** 系统媒体卡片的自定义动作 ID；与通知的 Intent action 分开，避免两套语义共用字符串。 */
internal const val ACTION_PREV_SENTENCE = "io.legado.app.action.PREV_READ_ALOUD_SENTENCE"
internal const val ACTION_NEXT_SENTENCE = "io.legado.app.action.NEXT_READ_ALOUD_SENTENCE"

/**
 * 通知按钮与系统媒体控件共用的「上一/下一」定义。
 *
 * 章节模式用 SKIP_TO_PREVIOUS/SKIP_TO_NEXT（⏮/⏭），段落模式用 REWIND/FAST_FORWARD。
 * 系统按 [ReadAloudSkipAction.playbackAction] 决定卡片按钮的语义，声明一个却执行另一个
 * 就会出现「按钮写着下一章、点了变下一段」（issue #2604），所以两者必须始终同源。
 *
 * [mediaAction] 只用于段落模式发布到系统卡片的自定义动作：Android 13+ 不会为
 * REWIND/FAST_FORWARD 生成按钮，切句只能靠自定义动作露出来。
 */
internal data class ReadAloudSkipAction(
    val intentAction: String,
    val iconRes: Int,
    val labelRes: Int,
    val playbackAction: Long,
    /** 系统媒体卡片的自定义动作 ID。章节模式不发布自定义动作，默认沿用通知动作。 */
    val mediaAction: String = intentAction,
)

internal fun readAloudSkipAction(
    forward: Boolean,
    navigateByChapter: Boolean,
): ReadAloudSkipAction =
    if (navigateByChapter) {
        ReadAloudSkipAction(
            intentAction = if (forward) IntentAction.next else IntentAction.prev,
            iconRes = if (forward) R.drawable.ic_skip_next else R.drawable.ic_skip_previous,
            labelRes = if (forward) R.string.next_chapter else R.string.previous_chapter,
            playbackAction = if (forward) {
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT
            } else {
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            },
        )
    } else {
        ReadAloudSkipAction(
            intentAction = if (forward) IntentAction.nextParagraph else IntentAction.prevParagraph,
            iconRes = if (forward) R.drawable.ic_fast_forward else R.drawable.ic_fast_rewind,
            labelRes = if (forward) R.string.next_sentence else R.string.prev_sentence,
            playbackAction = if (forward) {
                PlaybackStateCompat.ACTION_FAST_FORWARD
            } else {
                PlaybackStateCompat.ACTION_REWIND
            },
            mediaAction = if (forward) ACTION_NEXT_SENTENCE else ACTION_PREV_SENTENCE,
        )
    }

/**
 * 朗读媒体会话的固定动作。
 *
 * 系统按 PlaybackState.actions 决定卡片画什么按钮：SKIP_TO_NEXT 就表示「切章」，
 * 段落模式绝不能声明它（issue #2604）。固定动作里因此不含上一/下一，由
 * [readAloudMediaSessionActions] 按当前模式补上。
 */
private val READ_ALOUD_MEDIA_SESSION_BASE_ACTIONS =
    (PlaybackStateCompat.ACTION_PLAY
            or PlaybackStateCompat.ACTION_PAUSE
            or PlaybackStateCompat.ACTION_PLAY_PAUSE
            or PlaybackStateCompat.ACTION_STOP
            or PlaybackStateCompat.ACTION_SEEK_TO)

/**
 * 一次媒体状态发布使用的标准动作与自定义动作。
 *
 * 段落模式没有 SKIP_TO_*，Android 13+ 也不会为 REWIND/FAST_FORWARD 画按钮，
 * 所以额外发布两条切句自定义动作，复用通知按钮的图标与本地化文案。
 */
internal data class ReadAloudMediaSessionActions(
    val playbackActions: Long,
    val customActions: List<ReadAloudSkipAction>,
)

internal fun readAloudMediaSessionActions(
    navigateByChapter: Boolean,
): ReadAloudMediaSessionActions {
    val previous = readAloudSkipAction(forward = false, navigateByChapter = navigateByChapter)
    val next = readAloudSkipAction(forward = true, navigateByChapter = navigateByChapter)
    return ReadAloudMediaSessionActions(
        playbackActions = READ_ALOUD_MEDIA_SESSION_BASE_ACTIONS or
            previous.playbackAction or next.playbackAction,
        // 先加前一句再加后一句：AOSP SystemUI 按添加顺序排列卡片按钮，切句落在两端。
        // 位置只是观感，点击语义由 mediaAction 决定，不依赖具体 ROM 的布局。
        customActions = if (navigateByChapter) emptyList() else listOf(previous, next),
    )
}

/**
 * 把已朗读字符数按每秒朗读字数估算为媒体播放器时间轴毫秒值
 */
internal fun estimatedReadAloudTimeMs(
    chars: Int,
    charsPerSecond: Float,
): Long {
    if (chars <= 0 || charsPerSecond <= 0f) return 0L
    return (chars * 1000.0 / charsPerSecond).toLong()
}

internal data class ReadAloudMediaSeekPosition(
    val paragraphIndex: Int,
    val offset: Int,
    val chapterPosition: Int,
)

/** 时间轴只对应正文；换行间隙落到下一段，章末落到最后一个字符，避免提交空发言。 */
internal fun resolveReadAloudMediaSeek(
    positionMs: Long,
    charsPerSecond: Float,
    chapterLength: Int,
    content: List<String>,
    chapterPositions: List<Int?>,
): ReadAloudMediaSeekPosition? {
    if (chapterLength <= 0 || !charsPerSecond.isFinite() || charsPerSecond <= 0f) return null
    val position = (positionMs.coerceAtLeast(0) * charsPerSecond.toDouble() / 1000.0)
        .coerceAtMost((chapterLength - 1).toDouble()).toInt()
    var lastBodyIndex = -1
    for (index in content.indices) {
        val start = chapterPositions.getOrNull(index) ?: continue
        if (content[index].isEmpty()) continue
        lastBodyIndex = index
        if (start + content[index].length > position) break
    }
    if (lastBodyIndex < 0) return null
    val text = content[lastBodyIndex]
    val start = chapterPositions[lastBodyIndex] ?: return null
    var offset = (position - start).coerceIn(0, text.lastIndex)
    // 媒体毫秒值可以落在 UTF-16 代理项中间，保留完整字符供引擎合成。
    if (offset > 0 && text[offset].isLowSurrogate() && text[offset - 1].isHighSurrogate()) {
        offset--
    }
    return ReadAloudMediaSeekPosition(lastBodyIndex, offset, start + offset)
}

/**
 * 计算推送给系统媒体播放器的进度位置。
 * 播放中保持单调不后退: 字符估算值领先时跟随估算值, 落后时按墙钟推进,
 * 避免每秒重复推送同一估算值导致进度条来回跳变;
 * 暂停时冻结在系统插值的显示位置, 恢复时从冻结位置继续, 不跳变。
 */
internal fun nextMediaSessionPositionMs(
    state: Int,
    lastState: Int,
    estimate: Long,
    lastPosition: Long,
    nowElapsedRealtime: Long,
    lastUpdateElapsedRealtime: Long,
): Long {
    val playing = PlaybackStateCompat.STATE_PLAYING
    val paused = PlaybackStateCompat.STATE_PAUSED
    return when {
        state == paused && lastState == playing ->
            if (lastPosition < 0) estimate
            else lastPosition + (nowElapsedRealtime - lastUpdateElapsedRealtime)

        state == paused -> if (lastPosition < 0) estimate else lastPosition

        state == playing && lastState == paused ->
            if (lastPosition < 0) estimate else lastPosition

        state == playing ->
            if (lastPosition < 0) estimate
            else maxOf(estimate, lastPosition + (nowElapsedRealtime - lastUpdateElapsedRealtime))

        else -> estimate
    }
}

/** Sentinel for "finish current chapter" timer not being armed. */
internal const val NO_FINISH_CHAPTER = -1

internal enum class ChapterCompletionAction {
    /** 定时到点 / 章节配额读完 —— 停在当前章末。 */
    STOP,

    /** 没有停读意图 —— 继续下一章。 */
    ADVANCE,

    /** 章节已经并发推进 —— 什么都不做。 */
    SKIP,
}

internal data class ChapterCompletionDecision(
    val action: ChapterCompletionAction,
    val clearTimer: Boolean,
    /** 非 null 时需要写回的新剩余章数（已扣掉刚读完的这一章）。 */
    val remainingChapters: Int? = null,
)

/**
 * Decides what a natural chapter boundary should do against the timer state. Pure and
 * thread-free so it can be unit tested.
 *
 * 两个来源：
 * - `finishChapterAtIndex`：锚定的章节读完了（分钟定时到点时装的臂标）；
 * - `chapterQuota`：章节定时的剩余章数，每读完一章扣一，扣到 0 时停。
 *
 * SKIP 只保留给"章已推进且臂标不属于已读完章节"的双重触发竞态（臂标消费后为
 * NO_FINISH，自然落入该分支）。臂标锚定的章节自然读完时必须 STOP：
 * 脱离浏览（durChapterIndex 领先于朗读章节）不算章节已推进。
 */
internal fun decideChapterCompletion(
    durChapterIndex: Int,
    finishedChapterIndex: Int,
    finishChapterAtIndex: Int,
    chapterQuota: Int?,
): ChapterCompletionDecision {
    if (durChapterIndex != finishedChapterIndex &&
        finishChapterAtIndex != finishedChapterIndex
    ) {
        // The chapter already advanced concurrently (race) — leave any foreign arm alone.
        return ChapterCompletionDecision(
            action = ChapterCompletionAction.SKIP,
            clearTimer = false,
        )
    }
    val remaining = chapterQuota?.let { PlaybackTimer.consumeChapter(it) }
    return when {
        remaining == 0 -> ChapterCompletionDecision(
            action = ChapterCompletionAction.STOP,
            clearTimer = true,
            remainingChapters = remaining,
        )

        finishChapterAtIndex == NO_FINISH_CHAPTER -> ChapterCompletionDecision(
            action = ChapterCompletionAction.ADVANCE,
            clearTimer = false,
            remainingChapters = remaining,
        )

        finishChapterAtIndex != finishedChapterIndex -> ChapterCompletionDecision(
            action = ChapterCompletionAction.ADVANCE,
            clearTimer = true,
            remainingChapters = remaining,
        )

        else -> ChapterCompletionDecision(
            action = ChapterCompletionAction.STOP,
            clearTimer = true,
            remainingChapters = remaining,
        )
    }
}

internal inline fun findReadAloudPageIndex(
    currentPageIndex: Int,
    chapterPosition: Int,
    pageCount: Int,
    pageStart: (Int) -> Int,
): Int {
    var targetPageIndex = currentPageIndex
    while (
        targetPageIndex + 1 < pageCount &&
        chapterPosition > pageStart(targetPageIndex + 1)
    ) {
        targetPageIndex++
    }
    return targetPageIndex
}
