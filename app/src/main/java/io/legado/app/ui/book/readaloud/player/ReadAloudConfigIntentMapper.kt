package io.legado.app.ui.book.readaloud.player

import io.legado.app.model.ReadBook
import io.legado.app.ui.book.readaloud.config.ReadAloudConfigIntent

internal enum class ReadAloudPlayerConfigHostAction {
    OpenTtsEnginesAndVoices,
    OpenTtsCache,
    OpenBookVoiceCasting,
    OpenVoicePool,
    OpenBgmPool,
    OpenCapsuleStyle,
    OpenSystemTtsSettings,
    OpenPreDownloadNumPicker,
    OpenPreSynthesisConcurrencyPicker,
    OpenParagraphIntervalPicker,
    OpenCacheCleanTimePicker,
}

/**
 * 把朗读设置页的 [ReadAloudConfigIntent] 翻译成全局设置写入或跳页 Effect。
 *
 * 设置页是 Navigation 3 整页，阅读页与听书播放浮层都进同一个设置界面，
 * 所以写入统一落到 [ReadAloudPlayerViewModel.onConfigIntent]，
 * 跳页经 Effect 交给路由层，由 MainNavGraph 执行导航。
 */
internal fun ReadAloudPlayerViewModel.applyReadAloudConfigIntent(intent: ReadAloudConfigIntent) {
    when (intent) {
        is ReadAloudConfigIntent.SetDefaultInterface ->
            onConfigIntent(ReadAloudConfigOption.DefaultInterface, value = intent.value)

        is ReadAloudConfigIntent.ShowCapsule ->
            onConfigIntent(ReadAloudConfigOption.ShowCapsule, selected = intent.value)

        is ReadAloudConfigIntent.CapsuleAutoCollapse ->
            onConfigIntent(ReadAloudConfigOption.CapsuleAutoCollapse, selected = intent.value)

        is ReadAloudConfigIntent.IgnoreAudioFocus ->
            onConfigIntent(ReadAloudConfigOption.IgnoreAudioFocus, selected = intent.value)

        is ReadAloudConfigIntent.PauseOnPhoneCall ->
            onConfigIntent(ReadAloudConfigOption.PauseOnPhoneCall, selected = intent.value)

        is ReadAloudConfigIntent.WakeLock ->
            onConfigIntent(ReadAloudConfigOption.WakeLock, selected = intent.value)

        is ReadAloudConfigIntent.KeepOnExit ->
            onConfigIntent(ReadAloudConfigOption.KeepOnExit, selected = intent.value)

        is ReadAloudConfigIntent.SetReadChapterTitle ->
            onConfigIntent(ReadAloudConfigOption.ReadChapterTitle, selected = intent.value)

        is ReadAloudConfigIntent.MediaButtonPerNext ->
            onConfigIntent(ReadAloudConfigOption.MediaButtonPerNext, selected = intent.value)

        is ReadAloudConfigIntent.AndroidMediaControl ->
            onConfigIntent(ReadAloudConfigOption.AndroidMediaControl, selected = intent.value)

        is ReadAloudConfigIntent.SystemMediaCompat ->
            onConfigIntent(ReadAloudConfigOption.SystemMediaCompat, selected = intent.value)

        is ReadAloudConfigIntent.StreamAudio ->
            onConfigIntent(ReadAloudConfigOption.StreamAudio, selected = intent.value)

        is ReadAloudConfigIntent.SetLoudnessBalance ->
            onConfigIntent(ReadAloudConfigOption.LoudnessBalance, selected = intent.value)

        is ReadAloudConfigIntent.SetSpeechAnalysisMode ->
            onConfigIntent(ReadAloudConfigOption.SpeechAnalysisMode, value = intent.value)

        is ReadAloudConfigIntent.SetSpeechAnalysisReasoningLevel ->
            onConfigIntent(ReadAloudConfigOption.SpeechAnalysisReasoningLevel, value = intent.value)

        is ReadAloudConfigIntent.SetSpeechAttributionStrictness ->
            onConfigIntent(ReadAloudConfigOption.SpeechAttributionStrictness, value = intent.value)

        is ReadAloudConfigIntent.SetSpeechAheadAnalysisChapters ->
            onConfigIntent(
                ReadAloudConfigOption.SpeechAheadAnalysisChapters,
                intValue = intent.value,
            )

        is ReadAloudConfigIntent.SetUseMultiSpeaker ->
            onConfigIntent(ReadAloudConfigOption.UseMultiSpeaker, selected = intent.value)

        is ReadAloudConfigIntent.SetMultiRoleCast ->
            onConfigIntent(ReadAloudConfigOption.MultiRoleCast, selected = intent.value)

        is ReadAloudConfigIntent.SetBgmAssign ->
            onConfigIntent(ReadAloudConfigOption.BgmAssign, selected = intent.value)

        is ReadAloudConfigIntent.SetContentSplitMode ->
            onConfigIntent(ReadAloudConfigOption.ContentSplit, value = intent.value)

        is ReadAloudConfigIntent.SetPreDownloadNum ->
            onConfigIntent(ReadAloudConfigOption.PreDownloadNum, intValue = intent.value)

        is ReadAloudConfigIntent.SetAudioPreDownloadNum ->
            onConfigIntent(ReadAloudConfigOption.AudioPreDownloadNum, intValue = intent.value)

        is ReadAloudConfigIntent.SetPreSynthesisConcurrency ->
            onConfigIntent(ReadAloudConfigOption.PreSynthesisConcurrency, intValue = intent.value)

        is ReadAloudConfigIntent.SetParagraphInterval ->
            onConfigIntent(ReadAloudConfigOption.ParagraphInterval, intValue = intent.value)

        is ReadAloudConfigIntent.SetAudioCacheCleanTime ->
            onConfigIntent(ReadAloudConfigOption.AudioCacheCleanTime, intValue = intent.value)

        ReadAloudConfigIntent.ResetCapsulePosition ->
            onConfigIntent(ReadAloudConfigOption.ResetCapsulePosition)

        // 跳独立整页：发 Effect，由路由层收集后交给 MainNavGraph 导航。
        ReadAloudConfigIntent.OpenEnginesAndVoices ->
            effect(
                ReadAloudPlayerEffect.OpenEnginesAndVoices(
                    managingBookUrl(uiState.value.bookUrl).ifBlank { null },
                ),
            )

        ReadAloudConfigIntent.OpenTtsCache ->
            effect(ReadAloudPlayerEffect.OpenTtsCache)

        ReadAloudConfigIntent.OpenBookVoiceCasting -> {
            val bookUrl = managingBookUrl(uiState.value.bookUrl)
            if (bookUrl.isNotBlank()) effect(ReadAloudPlayerEffect.OpenBookVoiceCasting(bookUrl))
        }

        ReadAloudConfigIntent.OpenSpeechStoryboard -> {
            val bookUrl = managingBookUrl(uiState.value.bookUrl)
            if (bookUrl.isNotBlank()) effect(ReadAloudPlayerEffect.OpenSpeechStoryboard(bookUrl))
        }

        ReadAloudConfigIntent.OpenSystemTtsSettings ->
            effect(ReadAloudPlayerEffect.OpenSystemTtsSettings)

        // 声音池 / 配乐池：这两页过去只有「设置 → 朗读设置 → 多角色朗读」hub 一条路，
        // 听书页和阅读页都绕不到，这里把入口放回音色页签
        ReadAloudConfigIntent.OpenVoicePool -> effect(ReadAloudPlayerEffect.OpenVoicePool)

        ReadAloudConfigIntent.OpenBgmPool -> effect(ReadAloudPlayerEffect.OpenBgmPool)

        ReadAloudConfigIntent.ClearTtsCache -> clearTtsCache()
    }
}

/**
 * 书级管理页（人物配音 / 分镜结果 / 云引擎）打开时认的书。
 *
 * 换书后旧朗读会话还挂着时，播放器快照里是上一本书，从听书页/设置整屏页进这些
 * 页面就会带着旧 bookUrl 打开旧书的内容。这些页面对着「正在读的书」：阅读书优先，
 * 快照兜底（只在听书页操作、没开阅读界面的场景）。
 */
private fun ReadAloudPlayerViewModel.managingBookUrl(snapshotBookUrl: String): String =
    ReadBook.book?.bookUrl?.takeIf(String::isNotBlank) ?: snapshotBookUrl
