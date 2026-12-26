package io.legado.app.ui.book.readaloud.player

import androidx.compose.runtime.Stable

/**
 * 朗读设置里可在界面直接修改的选项。
 *
 * 听书播放界面与阅读界面各自有独立的设置宿主（前者用全局朗读设置，后者用阅读器状态），
 * 但设置内容完全一样。这里把「改哪一项」收敛成一份枚举，让两个宿主共用同一份
 * `ReadAloudConfigContent`，避免两套几乎相同的表单各自漂移。
 */
enum class ReadAloudConfigOption {
    DefaultInterface,
    ShowCapsule,
    CapsuleAutoCollapse,
    IgnoreAudioFocus,
    PauseOnPhoneCall,
    WakeLock,
    KeepOnExit,
    MediaButtonPerNext,
    AndroidMediaControl,
    SystemMediaCompat,
    StreamAudio,
    LoudnessBalance,
    SpeechAnalysisMode,
    SpeechAnalysisReasoningLevel,
    /** 归因口径：AI 拿不准时硬给一个人还是留空走默认音。 */
    SpeechAttributionStrictness,
    UseMultiSpeaker,
    MultiRoleCast,
    BgmAssign,
    ReadChapterTitle,
    ContentSplit,
    PreDownloadNum,
    /** 在线朗读引擎的音频预取章数（系统 TTS 不适用）。 */
    AudioPreDownloadNum,
    /** 顺带往后分析几章：只跑说话人分析，不合成音频。 */
    SpeechAheadAnalysisChapters,
    PreSynthesisConcurrency,
    ParagraphInterval,
    AudioCacheCleanTime,
    /** 把朗读胶囊位置复位（偏移清零）。 */
    ResetCapsulePosition,
}

/** 朗读设置界面需要的只读快照。 */
@Stable
data class ReadAloudSettingsUiState(
    val defaultReadAloudInterface: String = "classic",
    val showReadAloudCapsule: Boolean = true,
    val capsuleAutoCollapse: Boolean = true,
    val readAloudIgnoreAudioFocus: Boolean = false,
    val readAloudPauseOnPhoneCall: Boolean = false,
    val readAloudWakeLock: Boolean = false,
    val readAloudKeepOnExit: Boolean = false,
    val readAloudMediaButtonPerNext: Boolean = false,
    val readAloudAndroidMediaControl: Boolean = false,
    val readAloudSystemMediaCompat: Boolean = true,
    val readAloudStreamAudio: Boolean = false,
    val readAloudLoudnessBalance: Boolean = false,
    val speechAnalysisMode: String = "rule",
    val speechAnalysisReasoningLevel: String = "",
    /** 归因口径，见 `SpeechAttributionStrictness.storageValue`；空串按默认档（必答）显示。 */
    val speechAttributionStrictness: String = "",
    val useMultiSpeaker: Boolean = true,
    val multiRoleCast: Boolean = false,
    val bgmAssign: Boolean = false,
    /** 每章开头是否朗读章节标题；与正文标题是否显示无关。 */
    val readChapterTitle: Boolean = true,
    val readAloudContentSplitMode: String = "default",
    val readAloudContentSplitSymbols: Set<String> = emptySet(),
    val preDownloadNum: Int = 10,
    /** 在线朗读引擎的音频预取章数；系统 TTS 不读这一项。 */
    val audioPreDownloadNum: Int = 3,
    /** 顺带往后分析几章：只跑说话人分析，不合成音频；0 = 不额外分析。 */
    val speechAheadAnalysisChapters: Int = 0,
    val preSynthesisConcurrency: Int = 3,
    val readAloudParagraphInterval: Int = 0,
    val audioCacheCleanTime: Int = 10,
)
