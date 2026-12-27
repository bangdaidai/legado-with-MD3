package io.legado.app.ui.book.readaloud.cloudtts

import android.net.Uri
import androidx.compose.runtime.Stable
import io.legado.app.data.entities.HttpTTS
import io.legado.app.domain.model.readaloud.ReadAloudVoice
import io.legado.app.help.readaloud.ReadAloudVoiceTraits
import io.legado.app.help.readaloud.playback.FishAudioModelCatalog
import io.legado.app.help.readaloud.playback.FishAudioModelOption
import io.legado.app.ui.widget.components.importComponents.BaseImportUiState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList

/** 音色页分组筛选里「无目录分组」的取值；与 [io.legado.app.domain.model.readaloud.FishAudioVoiceCategory.key] 不冲突。 */
const val VOICE_CATEGORY_OTHER = "__other__"

@Stable
data class CloudTtsUiState(
    val loading: Boolean = true,
    val engines: ImmutableList<CloudTtsEngineItemUi> = persistentListOf(),
    val systemEngines: ImmutableList<TtsManagedEngineItemUi> = persistentListOf(),
    val httpEngines: ImmutableList<TtsManagedEngineItemUi> = persistentListOf(),
    val voices: ImmutableList<CloudTtsVoiceItemUi> = persistentListOf(),
    val discoveredVoices: ImmutableList<CloudTtsDiscoveredVoiceUi> = persistentListOf(),
    val availableEngines: ImmutableList<TtsEngineOptionUi> = persistentListOf(),
    /** Fish Audio 官方定价文档里的全部 TTS 模型档位，进入引擎编辑器时刷新。 */
    val fishAudioModels: ImmutableList<FishAudioModelOption> =
        FishAudioModelCatalog.fallbackModels.toImmutableList(),
    val engineEditor: CloudTtsEngineEditorUi? = null,
    val voiceEditor: TtsVoicePresetEditorUi? = null,
    val httpTtsEditor: HttpTTS? = null,
    val httpTtsImportState: BaseImportUiState<HttpTTS> = BaseImportUiState.Idle,
    val showVoiceEnginePicker: Boolean = false,
    val activeDialog: CloudTtsDialog? = null,
    val testing: Boolean = false,
    val discovering: Boolean = false,
    val savingEngine: Boolean = false,
    val savingVoice: Boolean = false,
    val remoteSearchQuery: String? = null,
    val selectedTab: CloudTtsTab = CloudTtsTab.Voices,
    /** 音色列表里正在试听的那条，用来给按钮加高亮 */
    val previewingVoiceId: String? = null,
    /** 添加音色预设弹窗里正在试听的那条候选音色 */
    val previewingCandidateVoiceId: String? = null,
    /** 音色列表的性别筛选，空串为不筛选；取值见 [io.legado.app.help.readaloud.ReadAloudVoiceTraits] */
    val voiceGenderFilter: String = "",
    /** 音色页的目录分组筛选，空串为不筛选；取值见 [io.legado.app.domain.model.readaloud.FishAudioVoiceCategory] 或 [VOICE_CATEGORY_OTHER] */
    val voiceCategoryFilter: String = "",
    /** null = 引擎列表；非 null = 只展示该引擎名下音色的详情。 */
    val selectedEngineKey: TtsEngineKey? = null,
    /** 试听文本（用户改过的或内置默认），试听悬浮窗打开时填它。 */
    val previewText: String = "",
    /**
     * 音色批量选择模式：开了之后行尾的试听/删除按钮换成勾选，
     * 列表上方出现「全选 / 删除(n) / 退出」。
     */
    val voiceBatchMode: Boolean = false,
    val selectedVoiceIds: ImmutableSet<String> = persistentSetOf(),
    /** 「添加到声音池」弹层：非空 = 打开，带着要加进去的音色 id。 */
    val poolPicker: VoicePoolPickerUi? = null,
    /** 当前引擎被用户排除的音色数；大于 0 时才给「恢复」入口。 */
    val excludedVoiceCount: Int = 0,
)

/** 把音色加进角色声音池的弹层内容：待加的音色 + 可选的池列表。 */
@Stable
data class VoicePoolPickerUi(
    val voiceIds: ImmutableList<String>,
    val voiceLabel: String,
    val pools: ImmutableList<VoicePoolOptionUi>,
)

@Stable
data class VoicePoolOptionUi(
    val id: String,
    val name: String,
    val groupName: String,
    val memberCount: Int,
)

@Stable
data class TtsEngineKey(
    val engineType: String,
    val engineId: String,
)

enum class CloudTtsTab { Voices, Engines }

@Stable
data class CloudTtsEngineItemUi(
    val id: String,
    val title: String,
    val summary: String,
    val selected: Boolean = false,
    val voiceCount: Int = 0,
) {
    val key: TtsEngineKey
        get() = TtsEngineKey(ReadAloudVoice.ENGINE_CLOUD, id)
}

@Stable
data class TtsManagedEngineItemUi(
    val engineType: String,
    val engineId: String,
    val title: String,
    val summary: String = "",
    val selected: Boolean = false,
    val loginUrl: String = "",
    val hasScript: Boolean = false,
    val voiceCount: Int = 0,
) {
    val key: TtsEngineKey
        get() = TtsEngineKey(engineType, engineId)
}

@Stable data class CloudTtsVoiceItemUi(
    val id: String,
    val title: String,
    val summary: String,
    val deletable: Boolean,
    val editable: Boolean,
    val engineType: String,
    val engineId: String,
    val isDefaultNarrator: Boolean = false,
    /** 筛选用的性别，取值见 [io.legado.app.help.readaloud.ReadAloudVoiceTraits] */
    val gender: String = "",
    /** 第一行的小标记：性别 / 语言 / 风格（图标化短块，不再重复进第二行） */
    val genderLabel: String = "",
    val languageLabel: String = "",
    val styleLabel: String = "",
    /** 第二行横滑标签：引擎名 / 所在声音池 / 用户标注等；已滤掉与第一行重复的项 */
    val secondaryTags: List<String> = emptyList(),
    /** 所属声音池名（直接复用 voicePoolNames），卡片第二行展示 */
    val poolNames: List<String> = emptyList(),
    /** 引擎目录分组键，音色页按目录分节与首行分组小标签用；空表示非目录音色 */
    val categoryKey: String = "",
    val engineName: String = "",
)

/** 编辑音色预设对话框里的声音池勾选行 */
@Stable data class VoicePoolCheckUi(
    val poolId: String,
    val name: String,
    val checked: Boolean,
)
@Stable data class TtsEngineOptionUi(
    val engineType: String,
    val engineId: String,
    val title: String,
    val summary: String,
    val catalogHint: String,
    val remoteCatalog: Boolean = false,
)
@Stable data class CloudTtsDiscoveredVoiceUi(
    val id: String,
    val label: String,
    val locale: String,
    val styles: ImmutableList<String>,
    val roles: ImmutableList<String>,
    val tags: ImmutableList<String> = persistentListOf(),
    /** 离线目录的声龄+性别分组键；空表示非目录音色。 */
    val categoryKey: String = "",
    val gender: String = "",
    val sampleText: String = "",
)

@Stable
data class CloudTtsEngineEditorUi(
    val editingEngineId: String? = null,
    val name: String = "",
    val provider: String = "mimo",
    val baseUrl: String = "",
    val apiKey: String = "",
    val secretKey: String = "",
    val region: String = "",
    val appId: String = "",
    val model: String = "",
    val optionsJson: String = "{}",
    val customVoicesText: String = "",
)

@Stable
data class TtsVoicePresetEditorUi(
    val editingVoiceId: String? = null,
    val engineType: String = "",
    val engineId: String = "",
    val engineName: String = "",
    val voiceId: String = "",
    val voiceName: String = "",
    val gender: String = ReadAloudVoiceTraits.GENDER_UNKNOWN,
    val notes: String = "",
    val selectedVoiceIds: ImmutableSet<String> = persistentSetOf(),
    val locale: String = "",
    val style: String = "",
    val role: String = "",
    val instructions: String = "",
    val automaticEmotion: Boolean = true,
    val characterPersonality: Boolean = true,
    val thoughtPerformance: Boolean = true,
    val speed: String = "1.0",
    val pitch: String = "1.0",
    val volume: String = "1.0",
    val format: String = "mp3",
    val formatOptions: ImmutableList<String> = persistentListOf(),
    /**
     * 自定义标签（`voice_labels.tagsJson`），逗号分隔自由文本；入库前按
     * [io.legado.app.help.readaloud.cast.VoiceLabelStore.parseTags] 拆。
     * 性别/语言/风格不再手动标注——自动取引擎目录声明 + 池分类 + 名字推测（对齐 NG）。
     */
    val labelTags: String = "",
    /**
     * true = 目录同步的音色（managedBy 不是 user）：预设参数不可改，
     * 只开放「标签备注」与「声音池」，保存走轻量路径（不重建音色行）。
     */
    val readonlyPreset: Boolean = false,
    /** 该音色在哪些声音池里（编辑对话框内选择，保存时同步成员关系） */
    val memberPools: ImmutableList<VoicePoolCheckUi> = persistentListOf(),
    val supportsInstructions: Boolean = true,
    val supportsMultiVoiceInput: Boolean = false,
)

sealed interface CloudTtsIntent {
    data class SelectTab(val tab: CloudTtsTab) : CloudTtsIntent
    data class SetBookContext(val bookUrl: String?) : CloudTtsIntent
    data class OpenEngine(val engineType: String, val engineId: String) : CloudTtsIntent
    data object CloseEngine : CloudTtsIntent
    data object AddEngine : CloudTtsIntent
    data object AddVoice : CloudTtsIntent
    data class AddVoiceForEngine(val engineType: String, val engineId: String) : CloudTtsIntent
    data class EditEngine(val id: String) : CloudTtsIntent
    data class DeleteEngine(val id: String) : CloudTtsIntent
    data class SetDefaultEngine(val engineType: String, val engineId: String) : CloudTtsIntent
    data object ApplyDefaultEngineGlobally : CloudTtsIntent
    data object ApplyDefaultEngineForBook : CloudTtsIntent
    data class EditHttpTts(val engineId: String? = null) : CloudTtsIntent
    data class SaveHttpTts(val value: HttpTTS) : CloudTtsIntent
    data class DeleteHttpTts(val engineId: String) : CloudTtsIntent
    data class OpenHttpTtsLogin(val engineId: String) : CloudTtsIntent
    data object DismissHttpTtsEditor : CloudTtsIntent
    data class ImportHttpTtsSource(val text: String) : CloudTtsIntent
    data object ImportHttpTtsFile : CloudTtsIntent
    data class ImportHttpTtsFileSelected(val uri: Uri) : CloudTtsIntent
    data object CancelHttpTtsImport : CloudTtsIntent
    data class ToggleHttpTtsImportSelection(val index: Int) : CloudTtsIntent
    data class ToggleHttpTtsImportAll(val selected: Boolean) : CloudTtsIntent
    data class UpdateHttpTtsImportItem(val index: Int, val value: HttpTTS) : CloudTtsIntent
    data object SaveImportedHttpTts : CloudTtsIntent
    data object ExportHttpTtsFile : CloudTtsIntent
    data class ExportHttpTtsFileSelected(val uri: Uri) : CloudTtsIntent
    data object ExportHttpTtsUrl : CloudTtsIntent
    data object ClearTtsCache : CloudTtsIntent
    data class RequestDeleteVoice(val id: String) : CloudTtsIntent
    /** 目录同步音色的「不再显示」：置 excluded，可从列表「恢复已排除音色」找回 */
    data class RequestExcludeVoice(val id: String) : CloudTtsIntent
    data object ConfirmDeleteVoice : CloudTtsIntent
    /** 进入/退出音色批量选择模式（退出会清空已勾选的）。 */
    data object ToggleVoiceBatchMode : CloudTtsIntent
    data class ToggleVoiceSelection(val id: String) : CloudTtsIntent
    /** 全选/取消全选当前列表里可删的音色。 */
    data object ToggleSelectAllVoices : CloudTtsIntent
    data object RequestDeleteSelectedVoices : CloudTtsIntent
    data object ConfirmDeleteSelectedVoices : CloudTtsIntent
    /** 把当前引擎排除掉的音色放回来（源自带目录的那些）。 */
    data object RestoreExcludedVoices : CloudTtsIntent
    /** 打开「添加到声音池」弹层；[ids] 为空时按批量勾选的那一批处理。 */
    data class RequestAddToPool(val ids: List<String>) : CloudTtsIntent
    data object DismissPoolPicker : CloudTtsIntent
    data class ConfirmAddToPool(val poolId: String) : CloudTtsIntent
    data class EditVoice(val id: String) : CloudTtsIntent
    /** 试听音色表里已保存的一条音色 */
    data class PreviewSavedVoice(val id: String) : CloudTtsIntent
    data class RequestRenameVoice(val id: String) : CloudTtsIntent
    /**
     * 长按音色行：把该音色设为/取消全局默认旁白音色。
     *
     * 只在多角色朗读计划里本书没绑旁白时兜底生效，与「默认引擎」（未开多角色时使用）互不相干；
     * 再长按一次当前默认即取消，回到跟随引擎默认。
     */
    data class ToggleDefaultNarratorVoice(val id: String) : CloudTtsIntent
    /** 切换音色列表的性别筛选，传空串为取消筛选 */
    data class SetVoiceGenderFilter(val gender: String) : CloudTtsIntent
    /** 切换音色页的目录分组筛选，传空串为取消筛选 */
    data class SetVoiceCategoryFilter(val categoryKey: String) : CloudTtsIntent
    data class ConfirmRenameVoice(val name: String) : CloudTtsIntent
    data class UpdateEngineEditor(val editor: CloudTtsEngineEditorUi) : CloudTtsIntent
    data class UpdateVoiceEditor(val editor: TtsVoicePresetEditorUi) : CloudTtsIntent
    data object DismissEngineEditor : CloudTtsIntent
    data object DismissVoiceEditor : CloudTtsIntent
    data object DismissVoiceEnginePicker : CloudTtsIntent
    data class SelectEngine(val engineType: String, val engineId: String) : CloudTtsIntent
    data object DiscoverVoices : CloudTtsIntent
    data object RefreshFishAudioModels : CloudTtsIntent
    data class SearchVoices(val query: String) : CloudTtsIntent
    data class SelectVoice(val id: String) : CloudTtsIntent
    data class ToggleDiscoveredVoiceSelection(val id: String) : CloudTtsIntent
    /** 全选/取消全选当前目录音色，用于一键批量保存预设。 */
    data object ToggleSelectAllDiscoveredVoices : CloudTtsIntent
    data object TestEngine : CloudTtsIntent
    data object Preview : CloudTtsIntent

    /** 在添加音色预设弹窗里直接试听某条候选音色，不必先选中它 */
    data class PreviewCandidateVoice(val voiceId: String) : CloudTtsIntent
    /**
     * 列表行上的试听按钮：不打开编辑弹窗，直接按该音色合成一句。
     * [text] 非空 = 用这句（试听悬浮窗里正在编辑的草稿），否则用已保存的默认文本。
     */
    data class PreviewVoice(val id: String, val text: String? = null) : CloudTtsIntent
    /** 保存默认试听文本（试听悬浮窗的「确定」）。 */
    data class SavePreviewText(val text: String) : CloudTtsIntent
    data object Save : CloudTtsIntent
    data object DismissError : CloudTtsIntent
    data object CopyError : CloudTtsIntent
    data class ReportError(val message: String) : CloudTtsIntent
}

sealed interface CloudTtsEffect {
    data class ShowToast(val message: String) : CloudTtsEffect
    data class PlayPreview(val path: String) : CloudTtsEffect
    data class CopyText(val text: String, val message: String) : CloudTtsEffect
    data object OpenHttpTtsImportPicker : CloudTtsEffect
    data object OpenHttpTtsExportPicker : CloudTtsEffect
    data class OpenHttpTtsLogin(val engineId: Long) : CloudTtsEffect
}

sealed interface CloudTtsDialog {
    data class Error(val message: String) : CloudTtsDialog
    data class DeleteVoice(val id: String, val title: String) : CloudTtsDialog
    data class RenameVoice(val id: String, val currentName: String) : CloudTtsDialog
    /** 批量删除确认：[count] 只用于文案，真正删的是 [ids]。 */
    data class DeleteVoices(val ids: ImmutableList<String>, val count: Int) : CloudTtsDialog
    data class DefaultEngineScope(val value: String?, val title: String) : CloudTtsDialog
}
