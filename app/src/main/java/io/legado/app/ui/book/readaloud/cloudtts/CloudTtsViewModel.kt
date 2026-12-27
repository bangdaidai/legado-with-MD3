package io.legado.app.ui.book.readaloud.cloudtts

import android.app.Application
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.R
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.AppPattern
import io.legado.app.data.appDb
import io.legado.app.data.entities.HttpTTS
import io.legado.app.data.entities.VoiceLabel
import io.legado.app.data.repository.HttpTtsRepository
import io.legado.app.data.repository.UploadRepository
import io.legado.app.domain.gateway.CloudTtsEngineGateway
import io.legado.app.domain.gateway.HttpTtsEngineGateway
import io.legado.app.domain.gateway.ReadAloudSettingsGateway
import io.legado.app.domain.gateway.ReadAloudVoiceGateway
import io.legado.app.domain.model.readaloud.BookVoiceBinding
import io.legado.app.domain.model.readaloud.CloudTtsEngine
import io.legado.app.domain.model.readaloud.CloudTtsProviderType
import io.legado.app.domain.model.readaloud.CloudTtsSynthesisRequest
import io.legado.app.domain.model.readaloud.CloudTtsVoiceCatalogType
import io.legado.app.domain.model.readaloud.CloudTtsVoiceConfig
import io.legado.app.domain.model.readaloud.CloudTtsVoiceDescriptor
import io.legado.app.domain.model.readaloud.HttpTtsVoice
import io.legado.app.domain.model.readaloud.HttpTtsCatalogDraft
import io.legado.app.domain.model.readaloud.ReadAloudEngineSelection
import io.legado.app.domain.model.readaloud.ReadAloudVoice
import io.legado.app.domain.model.readaloud.SpeechIdentity
import io.legado.app.domain.model.readaloud.SystemTtsVoiceConfig
import io.legado.app.domain.model.readaloud.TtsEngineDescriptor
import io.legado.app.help.readaloud.speech.HttpTtsCatalogParser
import io.legado.app.domain.model.readaloud.profile
import io.legado.app.domain.usecase.SyncReadAloudVoicesUseCase
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.http.decompressed
import io.legado.app.help.http.newCallResponseBody
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.text
import io.legado.app.help.readaloud.HttpTtsVoiceCatalog
import io.legado.app.help.readaloud.ReadAloudVoiceTraits
import io.legado.app.help.readaloud.VoiceTraits
import io.legado.app.help.readaloud.cast.VoiceLabelStore
import io.legado.app.help.readaloud.cast.VoicePoolStore
import io.legado.app.help.readaloud.playback.BreezeCloudTtsOptions
import io.legado.app.help.readaloud.playback.BreezeCustomVoiceEntry
import io.legado.app.help.readaloud.playback.CloudTtsAudioSynthesizer
import io.legado.app.help.readaloud.playback.FishAudioModelCatalog
import io.legado.app.help.readaloud.playback.FishAudioVoiceCatalog
import io.legado.app.help.readaloud.script.TtsScriptMetadata
import io.legado.app.help.readaloud.playback.HttpTtsAudioSynthesizer
import io.legado.app.help.readaloud.playback.HttpTtsFileSynthesizer
import io.legado.app.help.readaloud.playback.SystemTtsFileSynthesizer
import io.legado.app.help.readaloud.playback.SystemTtsVoiceCatalog
import io.legado.app.help.readaloud.playback.VoicePreviewSynthesizer
import io.legado.app.lib.dialogs.SelectItem
import io.legado.app.model.ReadAloud
import io.legado.app.model.ReadAloudSessionStore
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.readaloud.player.restartReadAloudPipeline
import io.legado.app.ui.widget.components.importComponents.BaseImportUiState
import io.legado.app.ui.widget.components.importComponents.ImportItemWrapper
import io.legado.app.ui.widget.components.importComponents.ImportStatus
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonObject
import io.legado.app.utils.isAbsUrl
import io.legado.app.utils.isDataUrl
import io.legado.app.utils.isJsonArray
import io.legado.app.utils.isJsonObject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.uuid.Uuid

class CloudTtsViewModel(
    private val application: Application,
    private val engineGateway: CloudTtsEngineGateway,
    private val httpTtsEngineGateway: HttpTtsEngineGateway,
    private val voiceGateway: ReadAloudVoiceGateway,
    private val readAloudSettingsGateway: ReadAloudSettingsGateway,
    private val readAloudSessionStore: ReadAloudSessionStore,
    private val uploadRepository: UploadRepository,
    private val httpTtsRepository: HttpTtsRepository,
    private val syncReadAloudVoicesUseCase: SyncReadAloudVoicesUseCase,
    private val previewSynthesizer: VoicePreviewSynthesizer,
) : ViewModel() {

    /** 最近一次解析出的源 → 源自带目录，按源 id 索引，保存导入时取用。 */
    private var httpTtsImportCatalogs: Map<Long, HttpTtsCatalogDraft> = emptyMap()
    private val _uiState = MutableStateFlow(CloudTtsUiState())
    val uiState = _uiState.asStateFlow()
    private val _effects = MutableSharedFlow<CloudTtsEffect>(extraBufferCapacity = 16)
    val effects = _effects.asSharedFlow()
    private val synthesizer = CloudTtsAudioSynthesizer(engineGateway)
    private val httpSynthesizer = HttpTtsAudioSynthesizer(httpTtsRepository)
    private val systemCatalog = SystemTtsVoiceCatalog(application)
    private val systemSynthesizer = SystemTtsFileSynthesizer(application)
    private var engines = emptyList<CloudTtsEngine>()
    private var voices = emptyList<ReadAloudVoice>()
    private var savedVoices = emptyList<ReadAloudVoice>()

    /**
     * voiceId → 用户的分类标注。整表缓存在这里，列表每行取一次；
     * 音色行变化（增删改）都会重发流，标注跟着同一次 [pruneAndPublish] 刷，不需要单独通知。
     */
    private var labels = emptyMap<String, VoiceLabel>()

    /** voiceId → 所在声音池名字列表，卡片第二行的池标签。 */
    private var voicePoolNames = emptyMap<String, List<String>>()
    /** 已补同步过内置离线目录的引擎，避免每次引擎流变化都重跑 638 条入库。 */
    private val syncedCatalogEngineIds = mutableSetOf<String>()
    private var systemEngines = emptyList<TtsEngineDescriptor>()
    private var httpEngines = emptyList<TtsEngineDescriptor>()
    private var bookUrl: String? = null
    private var bookEngineValue: String? = null
    private var savingEngineInFlight = false
    private var savingVoiceInFlight = false
    private var catalogJob: Job? = null
    private var catalogGeneration = 0L

    init {
        viewModelScope.launch {
            httpTtsRepository.pruneOrphanedVoices()
            combine(
                engineGateway.observeAll(),
                httpTtsEngineGateway.observeAll(),
                voiceGateway.observeVoices(),
            ) { allEngines, allHttpEngines, allVoices ->
                Triple(allEngines, allHttpEngines, allVoices.filter { voice ->
                    voice.engineType in setOf(
                        ReadAloudVoice.ENGINE_CLOUD,
                        ReadAloudVoice.ENGINE_SYSTEM,
                        ReadAloudVoice.ENGINE_HTTP,
                    )
                })
            }.collect { (allEngines, allHttpEngines, allSavedVoices) ->
                engines = allEngines
                httpEngines = allHttpEngines
                savedVoices = allSavedVoices
                pruneAndPublish()
                // 老引擎/升级用户：把内置离线目录音色补进音色表，不必再手动全选添加
                val unsynced = allEngines.filter {
                    it.provider == CloudTtsProviderType.FishAudio && it.id !in syncedCatalogEngineIds
                }
                if (unsynced.isNotEmpty()) {
                    unsynced.forEach { syncedCatalogEngineIds += it.id }
                    viewModelScope.launch(Dispatchers.IO) {
                        val changed = unsynced.sumOf { syncCustomEngineVoices(it).syncedCount }
                        // 音色入库后再归池：init 里的 autoAssign 可能在同步完成前就跑完了
                        val autoJoined = VoicePoolStore.autoAssignByTags()
                        if (changed > 0 || autoJoined > 0) viewModelScope.launch { pruneAndPublish() }
                    }
                }
            }
        }
        viewModelScope.launch {
            // 系统引擎列表要等 TextToSpeech 初始化完才有，它到货前不判系统音色的孤儿
            systemEngines = systemCatalog.getEngines()
            _uiState.update {
                it.copy(
                    availableEngines = engineOptions(),
                    systemEngines = systemEngineItems(),
                )
            }
            pruneAndPublish()
        }
        viewModelScope.launch {
            // 存量目录音色按标签自动入池（幂等：只归尚无池归属的，覆盖已导入引擎），
            // 归到池后重发列表让卡片带上池标签
            if (VoicePoolStore.autoAssignByTags() > 0) {
                pruneAndPublish()
            }
        }
    }

    private suspend fun refreshVoicePoolNames() {
        voicePoolNames = VoicePoolStore.poolNamesOfVoices()
    }

    /**
     * 先删掉「引擎已经没了、音色却还挂在列表里」的孤儿，再把这一屏发出去。
     *
     * 卸载一个 TTS 软件后引擎那一侧自然消失了，它的音色行却会一直留着：目录同步
     * （[io.legado.app.domain.usecase.SyncReadAloudVoicesUseCase]）对消失的系统引擎音色
     * 只标 `available = false`、从不删行，手动「发现音色」加进来的那些更没人管。
     * 这里按引擎表反查：所属引擎在表里查不到的音色就是孤儿，整行删掉。
     * 系统引擎列表为空时不判系统音色——初始化失败不等于所有引擎都被卸载了。
     */
    private suspend fun pruneAndPublish() {
        refreshVoicePoolNames()
        val systemEngineIds = systemEngines.flatMapTo(mutableSetOf()) {
            listOf(it.id, it.sourceId)
        }
        val cloudEngineIds = engines.mapTo(mutableSetOf()) { it.id }
        val orphaned = savedVoices.filter { voice ->
            voice.engineId.isNotBlank() && when (voice.engineType) {
                // HTTP 孤儿由数据层按真实源表清理，不使用 combine 的过渡快照删行。
                ReadAloudVoice.ENGINE_HTTP -> false

                ReadAloudVoice.ENGINE_CLOUD -> voice.engineId !in cloudEngineIds
                ReadAloudVoice.ENGINE_SYSTEM ->
                    systemEngineIds.isNotEmpty() && voice.engineId !in systemEngineIds

                else -> false
            }
        }
        if (orphaned.isNotEmpty()) {
            orphaned.forEach { voiceGateway.deleteVoice(it) }
            val dropped = orphaned.toSet()
            savedVoices = savedVoices.filterNot { it in dropped }
        }
        voices = savedVoices
        labels = VoiceLabelStore.all()
        // 列表本身已经滤掉排除项，恢复入口只统计当前引擎，避免在详情里操作别的引擎。
        val excludedVoices = voiceGateway.getVoices().filter { it.excluded }
        _uiState.update { state ->
            val selectedEngineKey = state.selectedEngineKey?.takeIf(::engineExists)
            val visibleVoices = voiceItems(state.voiceGenderFilter, selectedEngineKey)
            val excludedCount = selectedEngineKey?.let { key ->
                excludedVoices.count { belongsToEngine(it, key) }
            } ?: 0
            state.copy(
                // 勾选语义按「可加入声音池」定义：任何音色都能入池，不再局限于用户音色。
                selectedVoiceIds = state.selectedVoiceIds.intersect(
                    visibleVoices.mapTo(mutableSetOf()) { it.id }
                ).toPersistentSet(),
                selectedEngineKey = selectedEngineKey,
                voiceGenderFilter = state.voiceGenderFilter.takeIf { selectedEngineKey != null }.orEmpty(),
                voiceCategoryFilter = state.voiceCategoryFilter.takeIf { selectedEngineKey != null }.orEmpty(),
                voiceBatchMode = state.voiceBatchMode && selectedEngineKey != null,
                loading = false,
                excludedVoiceCount = excludedCount,
                previewText = previewText(defaultPreviewText()),
                engines = engines.map { engine ->
                    CloudTtsEngineItemUi(
                        engine.id,
                        engine.name,
                        engine.provider.profile.displayName,
                        isDefaultEngine(ReadAloudVoice.ENGINE_CLOUD, engine.id),
                        voiceCount(ReadAloudVoice.ENGINE_CLOUD, engine.id),
                    )
                }.toImmutableList(),
                systemEngines = systemEngineItems(),
                httpEngines = httpEngines.map { engine ->
                    TtsManagedEngineItemUi(
                        engineType = ReadAloudVoice.ENGINE_HTTP,
                        engineId = engine.sourceId,
                        title = engine.displayName,
                        summary = engine.providerName,
                        selected = isDefaultEngine(ReadAloudVoice.ENGINE_HTTP, engine.sourceId),
                        loginUrl = engine.loginUrl,
                        hasScript = engine.hasScript,
                        voiceCount = voiceCount(ReadAloudVoice.ENGINE_HTTP, engine.sourceId),
                    )
                }.toImmutableList(),
                voices = visibleVoices,
                availableEngines = engineOptions(),
            )
        }
    }

    fun onIntent(intent: CloudTtsIntent) {
        when (intent) {
            is CloudTtsIntent.SelectTab -> _uiState.update { it.copy(selectedTab = intent.tab) }
            is CloudTtsIntent.SetBookContext -> setBookContext(intent.bookUrl)
            is CloudTtsIntent.OpenEngine -> openEngine(intent.engineType, intent.engineId)
            CloudTtsIntent.CloseEngine -> closeEngine()
            CloudTtsIntent.AddEngine -> {
                val provider = CloudTtsProviderType.Mimo
                _uiState.update { it.copy(
                    engineEditor = CloudTtsEngineEditorUi(
                        name = provider.profile.displayName,
                        provider = provider.storageValue,
                        model = provider.profile.defaultModel,
                    ),
                    savingEngine = false,
                ) }
            }
            CloudTtsIntent.AddVoice -> _uiState.update { it.copy(showVoiceEnginePicker = true) }
            is CloudTtsIntent.AddVoiceForEngine -> {
                _uiState.update { it.copy(showVoiceEnginePicker = false) }
                addVoice(intent.engineType, intent.engineId)
            }
            is CloudTtsIntent.EditEngine -> editEngine(intent.id)
            is CloudTtsIntent.DeleteEngine -> deleteEngine(intent.id)
            is CloudTtsIntent.SetDefaultEngine -> setDefaultEngine(intent.engineType, intent.engineId)
            CloudTtsIntent.ApplyDefaultEngineGlobally -> applyPendingDefaultEngine(forBook = false)
            CloudTtsIntent.ApplyDefaultEngineForBook -> applyPendingDefaultEngine(forBook = true)
            is CloudTtsIntent.EditHttpTts -> editHttpTts(intent.engineId)
            is CloudTtsIntent.SaveHttpTts -> saveHttpTts(intent.value)
            is CloudTtsIntent.DeleteHttpTts -> deleteHttpTts(intent.engineId)
            is CloudTtsIntent.OpenHttpTtsLogin -> intent.engineId.toLongOrNull()?.let {
                _effects.tryEmit(CloudTtsEffect.OpenHttpTtsLogin(it))
            }
            CloudTtsIntent.DismissHttpTtsEditor -> _uiState.update { it.copy(httpTtsEditor = null) }
            is CloudTtsIntent.ImportHttpTtsSource -> importHttpTtsSource(intent.text)
            CloudTtsIntent.ImportHttpTtsFile -> _effects.tryEmit(CloudTtsEffect.OpenHttpTtsImportPicker)
            is CloudTtsIntent.ImportHttpTtsFileSelected -> importHttpTtsFile(intent.uri)
            CloudTtsIntent.CancelHttpTtsImport -> _uiState.update { it.copy(httpTtsImportState = BaseImportUiState.Idle) }
            is CloudTtsIntent.ToggleHttpTtsImportSelection -> toggleHttpTtsImportSelection(intent.index)
            is CloudTtsIntent.ToggleHttpTtsImportAll -> toggleHttpTtsImportAll(intent.selected)
            is CloudTtsIntent.UpdateHttpTtsImportItem -> updateHttpTtsImportItem(intent.index, intent.value)
            CloudTtsIntent.SaveImportedHttpTts -> saveImportedHttpTts()
            CloudTtsIntent.ExportHttpTtsFile -> _effects.tryEmit(CloudTtsEffect.OpenHttpTtsExportPicker)
            is CloudTtsIntent.ExportHttpTtsFileSelected -> exportHttpTtsFile(intent.uri)
            CloudTtsIntent.ExportHttpTtsUrl -> exportHttpTtsUrl()
            CloudTtsIntent.ClearTtsCache -> {
                io.legado.app.utils.TTSCacheUtils.clearTtsCache()
                toast(application.getString(R.string.clear_cache_success))
            }
            is CloudTtsIntent.RequestDeleteVoice -> requestDeleteVoice(intent.id)
            is CloudTtsIntent.RequestExcludeVoice -> excludeVoice(intent.id)
            CloudTtsIntent.ConfirmDeleteVoice -> confirmDeleteVoice()
            CloudTtsIntent.ToggleVoiceBatchMode -> _uiState.update {
                it.copy(voiceBatchMode = !it.voiceBatchMode, selectedVoiceIds = persistentSetOf())
            }
            is CloudTtsIntent.ToggleVoiceSelection -> _uiState.update { state ->
                val picked = state.selectedVoiceIds.toMutableSet()
                val visibleIds = voiceItems(
                    state.voiceGenderFilter, state.selectedEngineKey, state.voiceCategoryFilter,
                ).mapTo(mutableSetOf()) { it.id }
                if (intent.id !in visibleIds) return@update state
                if (!picked.remove(intent.id)) picked += intent.id
                state.copy(selectedVoiceIds = picked.toPersistentSet())
            }

            CloudTtsIntent.ToggleSelectAllVoices -> _uiState.update { state ->
                val candidates = voiceItems(
                    state.voiceGenderFilter, state.selectedEngineKey, state.voiceCategoryFilter,
                ).mapTo(mutableSetOf()) { it.id }
                val picked =
                    if (state.selectedVoiceIds.containsAll(candidates)) emptySet() else candidates
                state.copy(selectedVoiceIds = picked.toPersistentSet())
            }

            // 删除只对「可移走」的音色生效：目录自动音色能勾选入池，但不能被删。
            CloudTtsIntent.RequestDeleteSelectedVoices -> {
                val ids = _uiState.value.selectedVoiceIds.filter { id ->
                    voices.any { it.id == id && isRemovable(it) }
                }
                if (ids.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            activeDialog = CloudTtsDialog.DeleteVoices(
                                ids.toImmutableList(),
                                ids.size,
                            )
                        )
                    }
                }
            }
            CloudTtsIntent.ConfirmDeleteSelectedVoices -> deleteVoices(
                (_uiState.value.activeDialog as? CloudTtsDialog.DeleteVoices)?.ids.orEmpty()
            )
            CloudTtsIntent.RestoreExcludedVoices -> restoreExcludedVoices()
            is CloudTtsIntent.RequestAddToPool -> openPoolPicker(intent.ids)
            CloudTtsIntent.DismissPoolPicker -> _uiState.update { it.copy(poolPicker = null) }
            is CloudTtsIntent.ConfirmAddToPool -> addVoicesToPool(intent.poolId)
            is CloudTtsIntent.EditVoice -> editVoice(intent.id)
            is CloudTtsIntent.PreviewSavedVoice -> previewSavedVoice(intent.id)
            is CloudTtsIntent.RequestRenameVoice -> requestRenameVoice(intent.id)
            is CloudTtsIntent.ToggleDefaultNarratorVoice -> toggleDefaultNarratorVoice(intent.id)
            is CloudTtsIntent.SetVoiceGenderFilter -> _uiState.update { state ->
                val gender = intent.gender.takeUnless { value -> value == state.voiceGenderFilter }
                    .orEmpty()
                state.copy(
                    voiceGenderFilter = gender,
                    selectedVoiceIds = persistentSetOf(),
                    voices = voiceItems(gender, state.selectedEngineKey),
                )
            }
            is CloudTtsIntent.SetVoiceCategoryFilter -> _uiState.update { state ->
                val category = intent.categoryKey.takeUnless { value -> value == state.voiceCategoryFilter }
                    .orEmpty()
                state.copy(
                    voiceCategoryFilter = category,
                    selectedVoiceIds = persistentSetOf(),
                )
            }
            is CloudTtsIntent.ConfirmRenameVoice -> confirmRenameVoice(intent.name)
            is CloudTtsIntent.UpdateEngineEditor -> _uiState.update { it.copy(engineEditor = intent.editor) }
            is CloudTtsIntent.UpdateVoiceEditor -> _uiState.update { it.copy(voiceEditor = intent.editor) }
            CloudTtsIntent.DismissEngineEditor -> _uiState.update { it.copy(engineEditor = null) }
            CloudTtsIntent.DismissVoiceEditor -> {
                invalidateCatalogRequest()
                _uiState.update { it.copy(voiceEditor = null, discoveredVoices = persistentListOf(), remoteSearchQuery = null) }
            }
            CloudTtsIntent.DismissVoiceEnginePicker -> _uiState.update { it.copy(showVoiceEnginePicker = false) }
            is CloudTtsIntent.SelectEngine -> selectEngine(intent.engineType, intent.engineId)
            CloudTtsIntent.DiscoverVoices -> discoverVoices()
            CloudTtsIntent.RefreshFishAudioModels -> refreshFishAudioModels()
            is CloudTtsIntent.SearchVoices -> searchVoices(intent.query)
            is CloudTtsIntent.SelectVoice -> selectVoice(intent.id)
            is CloudTtsIntent.ToggleDiscoveredVoiceSelection -> toggleDiscoveredVoiceSelection(intent.id)
            CloudTtsIntent.ToggleSelectAllDiscoveredVoices -> toggleSelectAllDiscoveredVoices()
            CloudTtsIntent.TestEngine -> testEngine()
            CloudTtsIntent.Preview -> preview()
            is CloudTtsIntent.PreviewCandidateVoice -> previewCandidate(intent.voiceId)
            is CloudTtsIntent.PreviewVoice -> previewVoice(intent.id, intent.text)
            is CloudTtsIntent.SavePreviewText -> savePreviewText(intent.text)
            CloudTtsIntent.Save -> if (_uiState.value.engineEditor != null) saveEngine() else saveVoice()
            CloudTtsIntent.DismissError -> _uiState.update { it.copy(activeDialog = null) }
            CloudTtsIntent.CopyError -> copyError()
            is CloudTtsIntent.ReportError -> showError(intent.message)
        }
    }

    private fun openEngine(engineType: String, engineId: String) {
        val key = TtsEngineKey(engineType, engineId)
        if (!engineExists(key)) return
        _uiState.update { state ->
            state.copy(
                selectedEngineKey = key,
                voiceGenderFilter = "",
                voiceCategoryFilter = "",
                voiceBatchMode = false,
                selectedVoiceIds = persistentSetOf(),
                excludedVoiceCount = voices.count { voice ->
                    voice.excluded && belongsToEngine(voice, key)
                },
                voices = voiceItems("", key),
            )
        }
    }

    private fun closeEngine() {
        _uiState.update { state ->
            state.copy(
                selectedEngineKey = null,
                voiceGenderFilter = "",
                voiceCategoryFilter = "",
                voiceBatchMode = false,
                selectedVoiceIds = persistentSetOf(),
                excludedVoiceCount = 0,
                voices = persistentListOf(),
            )
        }
    }

    private fun editEngine(id: String) {
        val engine = engines.firstOrNull { it.id == id } ?: return
        _uiState.update { it.copy(
            engineEditor = CloudTtsEngineEditorUi(
                editingEngineId = engine.id,
                name = engine.name,
                provider = engine.provider.storageValue,
                baseUrl = engine.baseUrl,
                apiKey = engine.apiKey,
                secretKey = engine.secretKey,
                region = engine.region,
                appId = engine.appId,
                model = engine.model,
                optionsJson = engine.optionsJson,
                customVoicesText = if (engine.provider in CUSTOM_VOICE_SYNC_PROVIDERS) {
                    BreezeCloudTtsOptions.formatCustomVoicesText(engine.optionsJson)
                } else {
                    ""
                },
            ),
        ) }
    }

    private fun addVoice(engineType: String = "", engineId: String = "") {
        invalidateCatalogRequest()
        if (_uiState.value.availableEngines.isEmpty()) {
            return toast(application.getString(R.string.cloud_tts_no_available_engine))
        }
        val engine = _uiState.value.availableEngines.firstOrNull {
            it.engineType == engineType && it.engineId == engineId
        }
        val provider = engine?.let { cloudProviderOf(it.engineType, it.engineId) }
        _uiState.update { state -> state.copy(
            voiceEditor = TtsVoicePresetEditorUi(
                engineType = engine?.engineType.orEmpty(),
                engineId = engine?.engineId.orEmpty(),
                engineName = engine?.title.orEmpty(),
                speed = if (engine?.engineType == ReadAloudVoice.ENGINE_SYSTEM) "" else "1.0",
                pitch = if (engine?.engineType == ReadAloudVoice.ENGINE_SYSTEM) "" else "1.0",
                format = engine?.let { defaultFormat(it.engineType, it.engineId) }.orEmpty(),
                formatOptions = engine?.let { formatOptions(it.engineType, it.engineId) }
                    ?: persistentListOf(),
                supportsInstructions = supportsNaturalLanguageInstructions(provider),
                supportsMultiVoiceInput = supportsCustomVoiceParsing(provider),
            ),
            discoveredVoices = persistentListOf(),
            remoteSearchQuery = null,
        ) }
        if (engine != null) discoverVoices()
    }

    private fun editVoice(id: String) = viewModelScope.launch {
        invalidateCatalogRequest()
        // 目录同步的音色也允许点开：只开放「分类标注 + 声音池」，预设参数保持只读
        val voice = voices.firstOrNull { it.id == id } ?: return@launch
        val engine = engineOptionOf(voice.engineType, voice.engineId)
            ?: return@launch toast(application.getString(R.string.cloud_tts_voice_engine_unavailable))
        val editor = withContext(Dispatchers.IO) { voiceEditorOf(voice, engine.title) }
        _uiState.update { state -> state.copy(
            voiceEditor = editor,
            discoveredVoices = persistentListOf(),
            remoteSearchQuery = null,
        ) }
        discoverVoices()
    }
    /** 音色行 → 编辑器模型。行内试听和编辑弹窗要的是同一套参数，不另算一份。 */
    private suspend fun voiceEditorOf(
        voice: ReadAloudVoice,
        engineTitle: String,
    ): TtsVoicePresetEditorUi {
        val label = VoiceLabelStore.get(voice.id)
        val cloudConfig = if (voice.engineType == ReadAloudVoice.ENGINE_CLOUD) {
            runCatching {
                GSON.fromJson(voice.traitsJson, CloudTtsVoiceConfig::class.java)
            }.getOrNull()
        } else null
        val systemConfig = if (voice.engineType == ReadAloudVoice.ENGINE_SYSTEM) {
            runCatching {
                GSON.fromJson(voice.traitsJson, SystemTtsVoiceConfig::class.java)
            }.getOrNull()
        } else null
        val provider = cloudProviderOf(voice.engineType, voice.engineId)
        return TtsVoicePresetEditorUi(
            editingVoiceId = voice.id,
            engineType = voice.engineType,
            engineId = voice.engineId,
            engineName = engineTitle,
            voiceId = voice.speakerId.ifBlank {
                if (voice.engineType == ReadAloudVoice.ENGINE_HTTP) DEFAULT_ENGINE_VOICE_ID else ""
            },
            voiceName = voice.displayName,
            gender = cloudConfig?.gender?.takeIf(String::isNotBlank)
                ?: ReadAloudVoiceTraits.of(voice).gender,
            notes = cloudConfig?.notes.orEmpty(),
            locale = cloudConfig?.locale.orEmpty(),
            style = cloudConfig?.style.orEmpty(),
            role = cloudConfig?.role.orEmpty(),
            instructions = cloudConfig?.instructions.orEmpty(),
            automaticEmotion = cloudConfig?.automaticEmotion != false,
            characterPersonality = cloudConfig?.characterPersonality != false,
            thoughtPerformance = cloudConfig?.thoughtPerformance != false,
            speed = when {
                cloudConfig != null -> cloudConfig.speed.toString()
                systemConfig?.speechRate != null -> systemConfig.speechRate.toString()
                else -> ""
            },
            pitch = when {
                cloudConfig != null -> cloudConfig.pitch.toString()
                systemConfig?.pitch != null -> systemConfig.pitch.toString()
                else -> ""
            },
            volume = cloudConfig?.volume?.toString() ?: "1.0",
            format = cloudConfig?.format ?: defaultFormat(voice.engineType, voice.engineId),
            formatOptions = formatOptions(voice.engineType, voice.engineId),
            labelTags = VoiceLabelStore.tagsOf(label).joinToString("，"),
            readonlyPreset = voice.managedBy != ReadAloudVoice.MANAGED_BY_USER,
            memberPools = memberPoolsFor(voice.id),
            supportsInstructions = supportsNaturalLanguageInstructions(provider),
            supportsMultiVoiceInput = supportsCustomVoiceParsing(provider),
        )
    }

    /** 全部声音池 × 该音色的成员关系 → 编辑对话框里的勾选列表。 */
    private suspend fun memberPoolsFor(voiceId: String): kotlinx.collections.immutable.ImmutableList<VoicePoolCheckUi> {
        // voicePoolMap 的值是**池名**集合（不是池 id），比对必须按名字；
        // 之前拿 pool.id(UUID) 去 in 池名集合恒为 false，编辑器永远显示「未加入」
        val memberPoolNames = VoicePoolStore.voicePoolMap()[voiceId].orEmpty()
        return VoicePoolStore.listPools().map { pool ->
            VoicePoolCheckUi(poolId = pool.id, name = pool.name, checked = pool.name in memberPoolNames)
        }.toPersistentList()
    }

    private fun selectEngine(engineType: String, engineId: String) {
        invalidateCatalogRequest()
        if (_uiState.value.voiceEditor?.editingVoiceId != null) {
            return toast(application.getString(R.string.cloud_tts_cannot_change_engine))
        }
        val engine = _uiState.value.availableEngines.firstOrNull {
            it.engineType == engineType && it.engineId == engineId
        } ?: return
        val provider = cloudProviderOf(engine.engineType, engine.engineId)
        _uiState.update { state -> state.copy(
            voiceEditor = state.voiceEditor?.copy(
                engineType = engine.engineType,
                engineId = engine.engineId,
                engineName = engine.title,
                voiceId = "",
                voiceName = "",
                selectedVoiceIds = persistentSetOf(),
                locale = "",
                style = "",
                role = "",
                instructions = "",
                speed = if (engine.engineType == ReadAloudVoice.ENGINE_SYSTEM) "" else "1.0",
                pitch = if (engine.engineType == ReadAloudVoice.ENGINE_SYSTEM) "" else "1.0",
                format = defaultFormat(engine.engineType, engine.engineId),
                formatOptions = formatOptions(engine.engineType, engine.engineId),
                supportsInstructions = supportsNaturalLanguageInstructions(provider),
                supportsMultiVoiceInput = supportsCustomVoiceParsing(provider),
            ),
            discoveredVoices = persistentListOf(),
            remoteSearchQuery = null,
        ) }
        discoverVoices()
    }

    private fun invalidateCatalogRequest() {
        catalogGeneration++
        catalogJob?.cancel()
        catalogJob = null
    }

    private fun isCurrentCatalogRequest(
        editor: TtsVoicePresetEditorUi,
        generation: Long,
    ): Boolean = catalogGeneration == generation && _uiState.value.voiceEditor?.let {
        it.engineType == editor.engineType && it.engineId == editor.engineId
    } == true

    private fun refreshFishAudioModels() = viewModelScope.launch(Dispatchers.IO) {
        val models = runCatching(FishAudioModelCatalog::fetch)
            .getOrDefault(FishAudioModelCatalog.fallbackModels)
        _uiState.update { it.copy(fishAudioModels = models.toImmutableList()) }
    }

    private fun discoverVoices() {
        val editor = _uiState.value.voiceEditor ?: return
        invalidateCatalogRequest()
        val generation = catalogGeneration
        val sessionEditor = editor
        catalogJob = viewModelScope.launch {
            _uiState.update {
                if (isCurrentCatalogRequest(sessionEditor, generation)) {
                    it.copy(discovering = true, remoteSearchQuery = null)
                } else it
            }
            try {
                val catalog = if (sessionEditor.engineType == ReadAloudVoice.ENGINE_SYSTEM) {
                    val enginePackage = sessionEditor.engineId.removePrefix("${ReadAloudVoice.ENGINE_SYSTEM}:")
                    systemCatalog.getVoices(enginePackage).map { voice ->
                        CloudTtsDiscoveredVoiceUi(
                            id = voice.id,
                            label = listOf(voice.displayName, voice.locale)
                                .filter(String::isNotBlank).joinToString(" · "),
                            locale = voice.locale,
                            styles = persistentListOf(),
                            roles = persistentListOf(),
                        )
                    }
                } else if (sessionEditor.engineType == ReadAloudVoice.ENGINE_CLOUD) {
                    val engine = engines.firstOrNull { it.id == sessionEditor.engineId }
                        ?: error(application.getString(R.string.cloud_tts_engine_missing))
                    synthesizer.fetchVoices(engine).map(::toDiscoveredVoiceUi)
                } else {
                    // 脚本/jsLib 定义了 voices() 的引擎，音色由目录同步进音色表；
                    // 展示字段从 traitsJson 还原（裸名/语言/性别/标签），不依赖 displayName
                    voices.filter {
                        it.engineType == ReadAloudVoice.ENGINE_HTTP &&
                            it.engineId == sessionEditor.engineId &&
                            it.speakerId.isNotBlank()
                    }.map { voice ->
                        val traits = HttpTtsVoiceCatalog.fromVoice(voice)
                        CloudTtsDiscoveredVoiceUi(
                            id = voice.speakerId,
                            label = listOfNotNull(
                                traits?.name?.takeIf(String::isNotBlank) ?: voice.displayName,
                                traits?.language?.takeIf(String::isNotBlank),
                                traits?.gender?.takeIf(String::isNotBlank),
                            ).joinToString(" · "),
                            locale = traits?.language.orEmpty(),
                            styles = persistentListOf(),
                            roles = persistentListOf(),
                            tags = (traits?.tags ?: emptyList()).toImmutableList(),
                        )
                    }.ifEmpty {
                        listOf(CloudTtsDiscoveredVoiceUi(
                            id = DEFAULT_ENGINE_VOICE_ID,
                            label = application.getString(R.string.cloud_tts_engine_default_voice),
                            locale = "",
                            styles = persistentListOf(),
                            roles = persistentListOf(),
                        ))
                    }
                }
                if (!isCurrentCatalogRequest(sessionEditor, generation)) return@launch
                val uniqueCatalog = catalog.distinctBy { it.id }
                _uiState.update { state ->
                    val defaultVoice = uniqueCatalog.singleOrNull()
                        ?.takeIf { sessionEditor.engineType == ReadAloudVoice.ENGINE_HTTP }
                    state.copy(
                        discoveredVoices = uniqueCatalog.toImmutableList(),
                        remoteSearchQuery = null,
                        voiceEditor = if (defaultVoice == null) state.voiceEditor else {
                            state.voiceEditor?.copy(
                                voiceId = defaultVoice.id,
                                voiceName = sessionEditor.engineName,
                            )
                        },
                    )
                }
                toast(application.getString(R.string.cloud_tts_voice_count, uniqueCatalog.size))
            } catch (error: Throwable) {
                if (error is CancellationException) return@launch
                if (isCurrentCatalogRequest(sessionEditor, generation)) showError(formatError(error))
            } finally {
                if (isCurrentCatalogRequest(sessionEditor, generation)) {
                    _uiState.update { it.copy(discovering = false) }
                }
            }
        }
    }

    private fun selectVoice(id: String) {
        if (_uiState.value.voiceEditor?.editingVoiceId != null) {
            return toast(application.getString(R.string.cloud_tts_cannot_change_native_voice))
        }
        val voice = _uiState.value.discoveredVoices.firstOrNull { it.id == id } ?: return
        _uiState.update { state -> state.copy(voiceEditor = state.voiceEditor?.copy(
            voiceId = voice.id,
            voiceName = voice.label.substringBefore(" · "),
            selectedVoiceIds = persistentSetOf(),
            locale = voice.locale,
            style = "",
            role = "",
        )) }
    }

    private fun toggleDiscoveredVoiceSelection(id: String) {
        val currentEditor = _uiState.value.voiceEditor ?: return
        if (currentEditor.editingVoiceId != null) return
        val voice = _uiState.value.discoveredVoices.firstOrNull { it.id == id } ?: return
        val picked = currentEditor.selectedVoiceIds.toMutableSet()
        val added = picked.add(id)
        if (!added) picked.remove(id)
        val primaryId = when {
            added -> id
            currentEditor.voiceId == id -> picked.lastOrNull().orEmpty()
            else -> currentEditor.voiceId
        }
        val primaryVoice = _uiState.value.discoveredVoices.firstOrNull { it.id == primaryId }
        _uiState.update { state ->
            state.copy(
                voiceEditor = state.voiceEditor?.copy(
                    voiceId = primaryId,
                    voiceName = primaryVoice?.label?.substringBefore(" · ").orEmpty(),
                    selectedVoiceIds = picked.toPersistentSet(),
                    locale = primaryVoice?.locale.orEmpty(),
                    style = "",
                    role = "",
                ),
            )
        }
    }

    private fun toggleSelectAllDiscoveredVoices() {
        val currentEditor = _uiState.value.voiceEditor ?: return
        if (currentEditor.editingVoiceId != null) return
        val candidates = _uiState.value.discoveredVoices.map { it.id }
        if (candidates.isEmpty()) return
        val allSelected = currentEditor.selectedVoiceIds.containsAll(candidates)
        val picked = if (allSelected) emptySet() else candidates.toSet()
        val primaryId = picked.firstOrNull().orEmpty()
        val primaryVoice = _uiState.value.discoveredVoices.firstOrNull { it.id == primaryId }
        _uiState.update { state ->
            state.copy(
                voiceEditor = state.voiceEditor?.copy(
                    voiceId = primaryId,
                    voiceName = primaryVoice?.label?.substringBefore(" · ").orEmpty(),
                    selectedVoiceIds = picked.toPersistentSet(),
                    locale = primaryVoice?.locale.orEmpty(),
                    style = "",
                    role = "",
                ),
            )
        }
    }

    private fun saveVoice() {
        synchronized(this) {
            if (savingVoiceInFlight) return
            savingVoiceInFlight = true
            _uiState.update { it.copy(savingVoice = true) }
        }
        viewModelScope.launch {
            try {
                val editor = _uiState.value.voiceEditor ?: return@launch
                // 目录同步的音色：不重建音色行；改名则轻量更新并置 MANAGED_BY_USER_NAMED，
                // 引擎目录后续同步时保留用户起的名字
                if (editor.readonlyPreset) {
                    val current = voices.firstOrNull { it.id == editor.editingVoiceId }
                        ?: return@launch
                    val newName = editor.voiceName.trim()
                    if (newName.isNotBlank() && newName != current.displayName) {
                        voiceGateway.upsertVoice(
                            current.copy(
                                displayName = newName,
                                managedBy = ReadAloudVoice.MANAGED_BY_USER_NAMED,
                            )
                        )
                    }
                    persistVoiceAnnotations(current.id, editor)
                    VoicePoolStore.autoAssignByTags()
                    refreshVoicePoolNames()
                    _uiState.update {
                        it.copy(
                            voices = voiceItems(it.voiceGenderFilter, it.selectedEngineKey),
                            voiceEditor = null,
                            discoveredVoices = persistentListOf(),
                            remoteSearchQuery = null,
                        )
                    }
                    toast(application.getString(R.string.cloud_tts_voice_saved))
                    return@launch
                }
                val buildResult = buildVoices() ?: return@launch
                if (buildResult.voicesToSave.isEmpty() && buildResult.skippedExistingCount > 0) {
                    toast(
                        application.getString(
                            R.string.cloud_tts_voices_all_existing_skipped,
                            buildResult.skippedExistingCount,
                        )
                    )
                    return@launch
                }
                buildResult.voicesToSave.forEach { voice -> voiceGateway.upsertVoice(voice) }
                val singleVoice = buildResult.voicesToSave.singleOrNull()
                if (singleVoice != null) {
                    editor.editingVoiceId
                        ?.takeIf { it != singleVoice.id }
                        ?.let { oldId -> voices.firstOrNull { it.id == oldId } }
                        ?.let { oldVoice -> voiceGateway.deleteVoice(oldVoice) }
                }
                val annotatedVoiceId = singleVoice?.id ?: editor.editingVoiceId
                if (annotatedVoiceId != null) persistVoiceAnnotations(annotatedVoiceId, editor)
                VoicePoolStore.autoAssignByTags()
                refreshVoicePoolNames()
                _uiState.update {
                    it.copy(
                        voices = voiceItems(it.voiceGenderFilter, it.selectedEngineKey),
                        voiceEditor = null,
                        discoveredVoices = persistentListOf(),
                        remoteSearchQuery = null,
                    )
                }
                when {
                    buildResult.skippedExistingCount > 0 -> toast(
                        application.getString(
                            R.string.cloud_tts_voices_saved_with_skipped,
                            buildResult.voicesToSave.size,
                            buildResult.skippedExistingCount,
                        )
                    )
                    buildResult.voicesToSave.size > 1 -> toast(
                        application.getString(R.string.cloud_tts_voices_saved_count, buildResult.voicesToSave.size)
                    )
                    else -> toast(application.getString(R.string.cloud_tts_voice_saved))
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                showError(formatError(error))
            } finally {
                synchronized(this@CloudTtsViewModel) { savingVoiceInFlight = false }
                _uiState.update { it.copy(savingVoice = false) }
            }
        }
    }

    /**
     * 自定义标签与声音池跟着这一次「保存预设」一起提交。
     *
     * 性别/年龄段不再有编辑入口：读回旧标注原样带回（老数据继续生效），本次只更新 tags。
     */
    private suspend fun persistVoiceAnnotations(voiceId: String, editor: TtsVoicePresetEditorUi) {
        val existing = VoiceLabelStore.get(voiceId)
        if (!VoiceLabelStore.save(
                voiceId,
                existing?.gender.orEmpty(),
                existing?.ageBand.orEmpty(),
                VoiceLabelStore.parseTags(editor.labelTags),
            )
        ) {
            AppLog.putDebug("音色标注取值非法，本次未写入")
        }
        syncVoicePoolMembership(voiceId, editor.memberPools)
    }

    private fun searchVoices(query: String) {
        val editor = _uiState.value.voiceEditor ?: return
        if (editor.engineType != ReadAloudVoice.ENGINE_CLOUD) return
        val engine = engines.firstOrNull { it.id == editor.engineId }
            ?: return toast(application.getString(R.string.cloud_tts_engine_missing))
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) return
        invalidateCatalogRequest()
        val generation = catalogGeneration
        val sessionEditor = editor
        catalogJob = viewModelScope.launch {
            _uiState.update {
                if (isCurrentCatalogRequest(sessionEditor, generation)) it.copy(discovering = true)
                else it
            }
            try {
                val results = synthesizer.searchVoices(engine, trimmedQuery)
                    .map(::toDiscoveredVoiceUi)
                if (!isCurrentCatalogRequest(sessionEditor, generation)) return@launch
                _uiState.update { state ->
                    val keptSelected = state.discoveredVoices.filter {
                        it.id in (state.voiceEditor?.selectedVoiceIds ?: persistentSetOf())
                    }
                    val merged = (results + keptSelected).distinctBy { it.id }.toImmutableList()
                    state.copy(discoveredVoices = merged, remoteSearchQuery = trimmedQuery)
                }
                toast(application.getString(R.string.cloud_tts_voice_count, results.size))
            } catch (error: Throwable) {
                if (error is CancellationException) return@launch
                if (isCurrentCatalogRequest(sessionEditor, generation)) showError(formatError(error))
            } finally {
                if (isCurrentCatalogRequest(sessionEditor, generation)) {
                    _uiState.update { it.copy(discovering = false) }
                }
            }
        }
    }

    private fun saveEngine() {
        synchronized(this) {
            if (savingEngineInFlight) return
            savingEngineInFlight = true
            _uiState.update { it.copy(savingEngine = true) }
        }
        viewModelScope.launch {
            try {
                val engine = buildEngine() ?: return@launch
                engineGateway.upsert(engine)
                val syncResult = syncCustomEngineVoices(engine)
                clearDefaultEngineIfMatched(syncResult.deletedVoices)
                _uiState.update { it.copy(engineEditor = null) }
                if (syncResult.syncedCount > 0) {
                    toast(application.getString(R.string.cloud_tts_engine_saved_with_voices, syncResult.syncedCount))
                } else {
                    toast(application.getString(R.string.cloud_tts_engine_saved))
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                showError(formatError(error))
            } finally {
                synchronized(this@CloudTtsViewModel) { savingEngineInFlight = false }
                _uiState.update { it.copy(savingEngine = false) }
            }
        }
    }

    private suspend fun syncCustomEngineVoices(engine: CloudTtsEngine): CustomEngineVoiceSyncResult {
        if (engine.provider !in CUSTOM_VOICE_SYNC_PROVIDERS) {
            return CustomEngineVoiceSyncResult(0, emptyList())
        }
        val customEntries = BreezeCloudTtsOptions.parseCustomVoices(engine.optionsJson)
        val resolved = if (customEntries.isEmpty()) {
            emptyList()
        } else {
            runCatching {
                synthesizer.resolveCustomVoices(engine, customEntries)
            }.getOrElse {
                customEntries.map { entry ->
                    CloudTtsVoiceDescriptor(
                        id = entry.id,
                        displayName = entry.name.ifBlank { entry.id },
                    )
                }
            }
        }
        // Fish Audio 内置离线目录直接入库为该引擎的默认音色，用户无需再手动逐个添加；
        // 目录不触发网络请求，只有显式 customEntries 才走 resolveCustomVoices。
        val catalog = if (engine.provider == CloudTtsProviderType.FishAudio) {
            FishAudioVoiceCatalog.descriptors()
        } else {
            emptyList()
        }
        return reconcileCustomEngineVoices(
            engine = engine,
            customEntries = customEntries,
            resolved = (catalog + resolved).distinctBy {
                BreezeCloudTtsOptions.normalizeVoiceIdToken(it.id)
            },
            voiceGateway = voiceGateway,
        )
    }

    /** 把编辑对话框里的池勾选同步成真实成员关系：新勾的进池，取消勾的出池。 */
    private suspend fun syncVoicePoolMembership(voiceId: String, pools: List<VoicePoolCheckUi>) {
        pools.forEach { pool ->
            if (pool.checked) {
                VoicePoolStore.addMembers(pool.poolId, setOf(voiceId))
            } else {
                VoicePoolStore.removeMembers(pool.poolId, setOf(voiceId))
            }
        }
    }

    private fun testEngine() = viewModelScope.launch {
        val engine = buildEngine() ?: return@launch
        _uiState.update { it.copy(testing = true) }
        runCatching {
            val voice = synthesizer.fetchVoices(engine).firstOrNull()
                ?: error(application.getString(R.string.cloud_tts_no_test_voice))
            val file = File(application.cacheDir, "cloud_tts_preview/${engine.id.hashCode()}.audio")
            val request = CloudTtsSynthesisRequest(
                text = application.getString(R.string.cloud_tts_connection_test_text),
                voiceId = voice.id,
            )
            check(synthesizer.synthesize(engine, request, file)) {
                application.getString(R.string.cloud_tts_no_audio)
            }
        }.onSuccess { toast(application.getString(R.string.cloud_tts_connection_success)) }
            .onFailure { if (it is CancellationException) throw it else showError(formatError(it)) }
        _uiState.update { it.copy(testing = false) }
    }

    private fun previewCandidate(voiceId: String) = viewModelScope.launch {
        val editor = _uiState.value.voiceEditor ?: return@launch
        if (voiceId.isBlank()) {
            return@launch toast(application.getString(R.string.cloud_tts_select_voice_first))
        }
        _uiState.update { it.copy(testing = true, previewingCandidateVoiceId = voiceId) }
        // buildRequest 校验失败会 return@launch，用 finally 兜住否则按钮一直停在「生成中」
        try {
        runCatching {
            val file = File(
                application.cacheDir,
                "cloud_tts_preview/${editor.engineId.hashCode()}_${voiceId.hashCode()}.audio",
            )
            if (editor.engineType == ReadAloudVoice.ENGINE_SYSTEM) {
                check(systemSynthesizer.synthesize(
                    engine = editor.engineId,
                    voiceName = voiceId,
                    text = application.getString(R.string.system_tts_preview_text),
                    output = file,
                    speechRate = editor.speed.toFloatOrNull() ?: 1f,
                )) { application.getString(R.string.system_tts_preview_failed) }
            } else if (editor.engineType == ReadAloudVoice.ENGINE_HTTP) {
                val httpTts = editor.engineId.toLongOrNull()?.let { httpTtsRepository.findById(it) }
                    ?: error(application.getString(R.string.cloud_tts_engine_missing))
                // 试听固定用正常语速：编辑器里的 speed 是云端引擎的倍率语义，和脚本的 speakSpeed 不通用
                val previewVoice = if (voiceId == DEFAULT_ENGINE_VOICE_ID) {
                    null // 脚本没有 voices()，交给脚本自己的默认音色
                } else {
                    withContext(Dispatchers.IO) {
                        HttpTtsVoiceCatalog.getVoices(httpTts)
                            .firstOrNull { it.id == voiceId }
                    } ?: HttpTtsVoice(id = voiceId, name = voiceId)
                }
                check(HttpTtsFileSynthesizer.synthesize(
                    httpTts = httpTts,
                    text = application.getString(R.string.system_tts_preview_text),
                    output = file,
                    speechRate = HTTP_PREVIEW_SPEECH_RATE,
                    voice = previewVoice,
                )) { application.getString(R.string.cloud_tts_no_audio) }
            } else {
                val engine = engines.firstOrNull { it.id == editor.engineId }
                    ?: error(application.getString(R.string.cloud_tts_engine_missing))
                val request = buildRequest(editor, voiceId) ?: return@launch
                check(synthesizer.synthesize(engine, request, file)) {
                    application.getString(R.string.cloud_tts_no_audio)
                }
            }
            file
        }.onSuccess { _effects.tryEmit(CloudTtsEffect.PlayPreview(it.absolutePath)) }
            .onFailure { showError(formatError(it)) }
        } finally {
            _uiState.update { it.copy(testing = false, previewingCandidateVoiceId = null) }
        }
    }

    /**
     * 试听音色表里已保存的一条音色。
     *
     * 合成走 [VoicePreviewSynthesizer]，和真正朗读同一条路径，听到的就是朗读时的效果；
     * 播放交给界面的 MediaPlayer。
     */
    private fun previewSavedVoice(id: String) {
        if (_uiState.value.previewingVoiceId != null) return
        val voice = voices.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(previewingVoiceId = id) }
            runCatching {
                val file = File(application.cacheDir, "voice_preview/${id.hashCode()}.audio")
                check(
                    previewSynthesizer.synthesize(
                        voice = voice,
                        text = application.getString(R.string.voice_preview_text),
                        output = file,
                    )
                ) { application.getString(R.string.voice_preview_failed) }
                file
            }.onSuccess { _effects.tryEmit(CloudTtsEffect.PlayPreview(it.absolutePath)) }
                .onFailure { showError(formatError(it)) }
            _uiState.update { it.copy(previewingVoiceId = null) }
        }
    }

    private fun requestRenameVoice(id: String) {
        val voice = voices.firstOrNull { it.id == id } ?: return
        _uiState.update {
            it.copy(activeDialog = CloudTtsDialog.RenameVoice(voice.id, voice.displayName))
        }
    }

    /**
     * 自动同步来的音色也能改名。
     *
     * 改过名的条目标成 [ReadAloudVoice.MANAGED_BY_USER_NAMED]，
     * 引擎目录下次刷新时只更新其它字段，不会把名字覆盖回去。
     */
    private fun confirmRenameVoice(name: String) = viewModelScope.launch {
        val dialog = _uiState.value.activeDialog as? CloudTtsDialog.RenameVoice ?: return@launch
        val newName = name.trim()
        val voice = voices.firstOrNull { it.id == dialog.id }
        if (voice == null || newName.isBlank() || newName == voice.displayName) {
            return@launch _uiState.update { it.copy(activeDialog = null) }
        }
        val managedBy = if (voice.managedBy == ReadAloudVoice.MANAGED_BY_USER) {
            voice.managedBy
        } else {
            ReadAloudVoice.MANAGED_BY_USER_NAMED
        }
        voiceGateway.upsertVoice(
            voice.copy(
                displayName = newName,
                managedBy = managedBy,
                revision = voice.revision + 1,
                updatedAt = System.currentTimeMillis(),
            )
        )
        _uiState.update { it.copy(activeDialog = null) }
        toast(application.getString(R.string.cloud_tts_voice_saved))
    }

    private fun preview() {
        val editor = _uiState.value.voiceEditor ?: return
        previewWith(editor)
    }

    /** 列表行上的试听按钮：拿这一行音色自己的参数合成一句，不碰编辑弹窗。 */
    private fun previewVoice(id: String, text: String? = null) = viewModelScope.launch {
        val voice = voices.firstOrNull { it.id == id } ?: return@launch
        val engine = engineOptionOf(voice.engineType, voice.engineId)
            ?: return@launch toast(application.getString(R.string.cloud_tts_voice_engine_unavailable))
        // 取参数这一份要读音色标注（[voiceEditorOf] 是挂起函数、要碰库），所以行内试听也得起协程；
        // 参数取好之后仍走 [previewWith]，与弹窗试听共用同一套合成，不另写一份。
        val editor = withContext(Dispatchers.IO) { voiceEditorOf(voice, engine.title) }
        previewWith(editor, text)
    }

    private fun previewWith(editor: TtsVoicePresetEditorUi, textOverride: String? = null) =
        viewModelScope.launch {
        if (editor.voiceId.isBlank()) {
            return@launch toast(application.getString(R.string.cloud_tts_select_voice_first))
        }
        _uiState.update { it.copy(testing = true) }
        val draft = textOverride?.takeIf { it.isNotBlank() }
        try {
            runCatching {
                val file = File(application.cacheDir, "cloud_tts_preview/${editor.engineId.hashCode()}.audio")
                if (editor.engineType == ReadAloudVoice.ENGINE_SYSTEM) {
                    check(systemSynthesizer.synthesize(
                        engine = editor.engineId.removePrefix("${ReadAloudVoice.ENGINE_SYSTEM}:"),
                        voiceName = editor.voiceId,
                        text = draft ?: previewText(
                            application.getString(R.string.system_tts_preview_text)
                        ),
                        output = file,
                        speechRate = editor.speed.toFloatOrNull() ?: 1f,
                    )) { application.getString(R.string.system_tts_preview_failed) }
                } else if (editor.engineType == ReadAloudVoice.ENGINE_HTTP) {
                    val original = voices.firstOrNull { it.id == editor.editingVoiceId }
                    val tone = editor.voiceId.takeUnless { it == DEFAULT_ENGINE_VOICE_ID }.orEmpty()
                    val voice = original?.copy(speakerId = tone, displayName = editor.voiceName) ?: ReadAloudVoice(
                        id = "http-preview:${editor.engineId}:${editor.voiceId}",
                        engineType = ReadAloudVoice.ENGINE_HTTP,
                        engineId = editor.engineId,
                        speakerId = tone,
                        displayName = editor.voiceName,
                    )
                    check(httpSynthesizer.synthesize(voice, draft ?: previewText(defaultPreviewText()), file)) {
                        application.getString(R.string.cloud_tts_no_audio)
                    }
                } else {
                    val engine = engines.firstOrNull { it.id == editor.engineId }
                        ?: error(application.getString(R.string.cloud_tts_engine_missing))
                    val targetVoiceId = resolvePreviewVoiceId(
                        rawVoiceId = editor.voiceId,
                        selectedVoiceIds = editor.selectedVoiceIds,
                        provider = engine.provider,
                    )
                    val request = buildRequest(
                        editor,
                        targetVoiceId,
                        draft ?: previewText(defaultPreviewText()),
                    ) ?: return@launch
                    check(synthesizer.synthesize(engine, request, file)) {
                        application.getString(R.string.cloud_tts_no_audio)
                    }
                }
                file
            }.onSuccess { _effects.tryEmit(CloudTtsEffect.PlayPreview(it.absolutePath)) }
                .onFailure { if (it is CancellationException) throw it else showError(formatError(it)) }
        } finally {
            _uiState.update { it.copy(testing = false) }
        }
    }

    /** 试听文本：用户自定义过就用他的，没改过沿用各引擎原本的内置默认，不动官方行为。 */
    private fun previewText(default: String): String =
        readAloudSettingsGateway.currentSettings.voicePreviewText
            ?.takeIf { it.isNotBlank() }
            ?: default

    private fun savePreviewText(text: String) = viewModelScope.launch {
        val value = text.trim()
        readAloudSettingsGateway.update { it.copy(voicePreviewText = value.ifBlank { null }) }
        _uiState.update {
            it.copy(previewText = previewText(defaultPreviewText()))
        }
        toast(application.getString(R.string.cloud_tts_preview_text_saved))
    }

    private fun defaultPreviewText() =
        application.getString(R.string.cloud_tts_voice_preview_text)

    private fun buildEngine(): CloudTtsEngine? {
        val editor = _uiState.value.engineEditor ?: return null
        val provider = CloudTtsProviderType.entries.firstOrNull {
            it.storageValue == editor.provider
        } ?: return null.also { toast(application.getString(R.string.cloud_tts_select_provider)) }
        if (editor.name.isBlank()) return null.also { toast(application.getString(R.string.cloud_tts_engine_name_required)) }
        if (editor.apiKey.isBlank()) return null.also { toast(application.getString(R.string.cloud_tts_api_key_required)) }
        if (provider == CloudTtsProviderType.AwsPolly && editor.secretKey.isBlank()) {
            return null.also { toast(application.getString(R.string.cloud_tts_aws_secret_required)) }
        }
        if (provider in setOf(CloudTtsProviderType.AzureSpeech, CloudTtsProviderType.AwsPolly) &&
            editor.region.isBlank() && editor.baseUrl.isBlank()
        ) return null.also { toast(application.getString(R.string.cloud_tts_region_or_url_required)) }
        if (provider == CloudTtsProviderType.Volcengine && editor.appId.isBlank()) {
            return null.also { toast(application.getString(R.string.cloud_tts_volc_app_id_required)) }
        }
        val old = editor.editingEngineId?.let { id -> engines.firstOrNull { it.id == id } }
        val now = System.currentTimeMillis()
        val resolvedOptionsJson = if (provider in CUSTOM_VOICE_SYNC_PROVIDERS) {
            BreezeCloudTtsOptions.updateCustomVoices(
                optionsJson = editor.optionsJson.trim().ifBlank { "{}" },
                customVoicesText = editor.customVoicesText,
            )
        } else {
            editor.optionsJson.trim().ifBlank { "{}" }
        }
        return CloudTtsEngine(
            id = old?.id ?: Uuid.random().toString(),
            name = editor.name.trim(),
            provider = provider,
            baseUrl = editor.baseUrl.trim(),
            apiKey = editor.apiKey.trim(),
            secretKey = editor.secretKey.trim(),
            region = editor.region.trim(),
            appId = editor.appId.trim(),
            model = editor.model.trim(),
            optionsJson = resolvedOptionsJson,
            createdAt = old?.createdAt ?: now,
            updatedAt = now,
        )
    }

    private fun buildVoices(): VoiceBuildResult? {
        val editor = _uiState.value.voiceEditor ?: return null
        val provider = cloudProviderOf(editor.engineType, editor.engineId)
        val existingVoiceIds = voices.mapTo(mutableSetOf()) { it.id }
        if (editor.editingVoiceId == null && editor.engineType == ReadAloudVoice.ENGINE_CLOUD) {
            val selectedIds = editor.selectedVoiceIds
                .map { normalizeVoiceIdForProvider(it, provider) }
                .filter(String::isNotBlank)
                .distinct()
            if (selectedIds.size > 1) {
                val (newIds, skippedCount) = filterNewVoiceIds(
                    candidateIds = selectedIds,
                    existingVoiceIds = existingVoiceIds,
                    engineType = editor.engineType,
                    engineId = editor.engineId,
                )
                if (newIds.isEmpty()) return VoiceBuildResult(emptyList(), skippedExistingCount = skippedCount)
                val baseRequest = buildRequest(editor, newIds.first()) ?: return null
                val now = System.currentTimeMillis()
                val built = newIds.map { selectedId ->
                    buildBatchCloudVoice(
                        editor = editor,
                        provider = provider,
                        speakerId = selectedId,
                        explicitName = "",
                        baseRequest = baseRequest,
                        now = now,
                    )
                }
                return VoiceBuildResult(built, skippedExistingCount = skippedCount)
            }
            if (supportsCustomVoiceParsing(provider)) {
                val manualEntries = BreezeCloudTtsOptions.parseVoiceEntriesText(editor.voiceId)
                if (manualEntries.size > 1 || (manualEntries.size == 1 && manualEntries.single().name.isNotBlank())) {
                    val normalizedEntries = manualEntries
                        .map { it.copy(id = normalizeVoiceIdForProvider(it.id, provider)) }
                        .filter { it.id.isNotBlank() }
                        .distinctBy { it.id }
                    val (newIdList, skippedCount) = filterNewVoiceIds(
                        candidateIds = normalizedEntries.map { it.id },
                        existingVoiceIds = existingVoiceIds,
                        engineType = editor.engineType,
                        engineId = editor.engineId,
                    )
                    val newIdSet = newIdList.toSet()
                    val newEntries = normalizedEntries.filter { it.id in newIdSet }
                    if (newEntries.isEmpty()) return VoiceBuildResult(emptyList(), skippedExistingCount = skippedCount)
                    val baseRequest = buildRequest(editor, newEntries.first().id) ?: return null
                    val now = System.currentTimeMillis()
                    val built = newEntries.map { entry ->
                        buildBatchCloudVoice(
                            editor = editor,
                            provider = provider,
                            speakerId = entry.id,
                            explicitName = entry.name,
                            baseRequest = baseRequest,
                            now = now,
                        )
                    }
                    return VoiceBuildResult(built, skippedExistingCount = skippedCount)
                }
            }
        }
        return buildVoice()?.let { VoiceBuildResult(listOf(it)) }
    }

    private fun buildBatchCloudVoice(
        editor: TtsVoicePresetEditorUi,
        provider: CloudTtsProviderType?,
        speakerId: String,
        explicitName: String,
        baseRequest: CloudTtsSynthesisRequest,
        now: Long,
    ): ReadAloudVoice {
        val discovered = _uiState.value.discoveredVoices.firstOrNull {
            normalizeVoiceIdForProvider(it.id, provider) == speakerId
        }
        val id = SpeechIdentity.voiceId(editor.engineType, editor.engineId, speakerId)
        val displayName = explicitName.ifBlank {
            discovered?.label?.substringBefore(" · ").orEmpty().ifBlank { speakerId }
        }
        return ReadAloudVoice(
            id = id,
            engineType = editor.engineType,
            engineId = editor.engineId,
            speakerId = speakerId,
            displayName = displayName,
            traitsJson = GSON.toJson(CloudTtsVoiceConfig(
                locale = discovered?.locale ?: baseRequest.locale,
                instructions = baseRequest.instructions,
                automaticEmotion = editor.automaticEmotion,
                characterPersonality = editor.characterPersonality,
                thoughtPerformance = editor.thoughtPerformance,
                speed = baseRequest.speed,
                pitch = baseRequest.pitch,
                volume = baseRequest.volume,
                format = baseRequest.format,
                categoryKey = discovered?.categoryKey.orEmpty(),
            )),
            emotionCatalogJson = GSON.toJson(discovered?.styles.orEmpty()),
            createdAt = now,
            revision = 1L,
            updatedAt = now,
        )
    }

    private fun buildVoice(): ReadAloudVoice? {
        val editor = _uiState.value.voiceEditor ?: return null
        if (editor.voiceId.isBlank()) return null.also {
            toast(application.getString(R.string.cloud_tts_select_voice_first))
        }
        val provider = cloudProviderOf(editor.engineType, editor.engineId)
        val rawSpeakerId = editor.voiceId.takeUnless { it == DEFAULT_ENGINE_VOICE_ID }.orEmpty()
        val speakerId = normalizeVoiceIdForProvider(rawSpeakerId, provider)
        val request = if (editor.engineType == ReadAloudVoice.ENGINE_CLOUD) {
            buildRequest(editor, speakerId) ?: return null
        } else null
        val systemConfig = if (editor.engineType == ReadAloudVoice.ENGINE_SYSTEM) {
            val speechRate = editor.speed.takeIf(String::isNotBlank)?.toFloatOrNull()
            val pitch = editor.pitch.takeIf(String::isNotBlank)?.toFloatOrNull()
            if (editor.speed.isNotBlank() && speechRate == null ||
                editor.pitch.isNotBlank() && pitch == null
            ) return null.also { toast(application.getString(R.string.cloud_tts_system_params_numeric)) }
            if (speechRate != null && (!speechRate.isFinite() || speechRate !in 0.1f..4f) ||
                pitch != null && (!pitch.isFinite() || pitch !in 0.1f..4f)
            ) return null.also { toast(application.getString(R.string.cloud_tts_system_params_range)) }
            SystemTtsVoiceConfig(speechRate = speechRate, pitch = pitch)
        } else null
        val now = System.currentTimeMillis()
        val id = SpeechIdentity.voiceId(editor.engineType, editor.engineId, speakerId)
        val old = editor.editingVoiceId?.let { editingId -> voices.firstOrNull { it.id == editingId } }
            ?: voices.firstOrNull { it.id == id }
        val discovered = _uiState.value.discoveredVoices.firstOrNull {
            normalizeVoiceIdForProvider(it.id, provider) == speakerId
        }
        val categoryKey = discovered?.categoryKey?.takeIf(String::isNotBlank)
            ?: old?.let(::categoryKeyOf).orEmpty()
        return ReadAloudVoice(
            id = id,
            engineType = editor.engineType,
            engineId = editor.engineId,
            speakerId = speakerId.trim(),
            displayName = editor.voiceName.trim().ifBlank { engineName(editor.engineType, editor.engineId) },
            traitsJson = request?.let { value -> GSON.toJson(CloudTtsVoiceConfig(
                // 存档性别维持引擎声明/推测值；用户侧不再单独标注（对齐 NG：目录自带）
                gender = editor.gender,
                notes = editor.notes,
                locale = value.locale,
                style = value.style,
                role = value.role,
                instructions = value.instructions,
                automaticEmotion = editor.automaticEmotion,
                characterPersonality = editor.characterPersonality,
                thoughtPerformance = editor.thoughtPerformance,
                speed = value.speed,
                pitch = value.pitch,
                volume = value.volume,
                format = value.format,
                categoryKey = categoryKey,
            )) } ?: systemConfig?.let(GSON::toJson) ?: "{}",
            emotionCatalogJson = GSON.toJson(discovered?.styles.orEmpty()),
            managedBy = old?.managedBy ?: ReadAloudVoice.MANAGED_BY_USER,
            enabled = old?.enabled ?: true,
            available = old?.available ?: true,
            excluded = old?.excluded ?: false,
            createdAt = old?.createdAt ?: now,
            revision = (old?.revision ?: 0L) + 1L,
            updatedAt = now,
        )
    }

    private fun buildRequest(
        editor: TtsVoicePresetEditorUi,
        voiceId: String,
        text: String = previewText(defaultPreviewText()),
    ): CloudTtsSynthesisRequest? {
        val speed = editor.speed.toFloatOrNull()
        val pitch = editor.pitch.toFloatOrNull()
        val volume = editor.volume.toFloatOrNull()
        if (speed == null || pitch == null || volume == null) {
            toast(application.getString(R.string.cloud_tts_numeric_voice_parameters))
            return null
        }
        val provider = cloudProviderOf(editor.engineType, editor.engineId)
        return CloudTtsSynthesisRequest(
            text = text,
            voiceId = normalizeVoiceIdForProvider(voiceId, provider),
            locale = editor.locale,
            style = editor.style,
            role = editor.role,
            instructions = editor.instructions,
            speed = speed,
            pitch = pitch,
            volume = volume,
            format = editor.format.ifBlank { "mp3" },
        )
    }

    private fun engineOptionOf(engineType: String, engineId: String): TtsEngineOptionUi? =
        _uiState.value.availableEngines.firstOrNull { option ->
            option.engineType == engineType && when (engineType) {
                ReadAloudVoice.ENGINE_SYSTEM -> option.engineId == engineId ||
                    option.engineId == engineId.removePrefix("${ReadAloudVoice.ENGINE_SYSTEM}:")

                else -> option.engineId == engineId
            }
        }

    private fun cloudProviderOf(engineType: String, engineId: String): CloudTtsProviderType? =
        if (engineType == ReadAloudVoice.ENGINE_CLOUD) {
            engines.firstOrNull { it.id == engineId }?.provider
        } else {
            null
        }

    private fun engineOptions(): kotlinx.collections.immutable.ImmutableList<TtsEngineOptionUi> =
        buildList {
            addAll(systemEngines.map { engine ->
                TtsEngineOptionUi(
                    engineType = ReadAloudVoice.ENGINE_SYSTEM,
                    engineId = engine.sourceId,
                    title = engine.displayName,
                    summary = application.getString(R.string.cloud_tts_system_engine_summary, engine.providerName),
                    catalogHint = application.getString(R.string.cloud_tts_system_catalog_hint),
                )
            })
            addAll(engines.map { engine ->
                TtsEngineOptionUi(
                    engineType = ReadAloudVoice.ENGINE_CLOUD,
                    engineId = engine.id,
                    title = engine.name,
                    summary = application.getString(R.string.cloud_tts_cloud_engine_summary, engine.provider.profile.displayName),
                    catalogHint = when (engine.provider.profile.voiceCatalogType) {
                        CloudTtsVoiceCatalogType.BuiltIn -> application.getString(R.string.cloud_tts_builtin_catalog)
                        CloudTtsVoiceCatalogType.Remote -> application.getString(R.string.cloud_tts_remote_catalog)
                        CloudTtsVoiceCatalogType.Partial -> application.getString(R.string.cloud_tts_partial_catalog)
                    },
                    remoteCatalog = engine.provider.profile.voiceCatalogType ==
                        CloudTtsVoiceCatalogType.Remote,
                )
            })
            addAll(httpEngines.map { engine ->
                TtsEngineOptionUi(
                    engineType = ReadAloudVoice.ENGINE_HTTP,
                    engineId = engine.sourceId,
                    title = engine.displayName,
                    summary = application.getString(R.string.cloud_tts_http_engine_summary),
                    catalogHint = application.getString(R.string.cloud_tts_http_catalog_hint),
                )
            })
        }.toImmutableList()

    /**
     * 音色行：可用状态 + 性别与风格标签。
     *
     * 引擎名和「自动同步」每行都一样, 是重复信息, 不再写进描述。
     * 标签来自 [ReadAloudVoiceTraits]（http 引擎脚本 `voices()` 声明的 gender/style/tags、
     * 云端音色的 style/role），音色表本身没有这些列。
     */
    private fun voiceItems(
        genderFilter: String,
        engineKey: TtsEngineKey?,
        categoryFilter: String = "",
    ): ImmutableList<CloudTtsVoiceItemUi> {
        if (engineKey == null) return persistentListOf()
        return voices.mapNotNull { voice ->
            if (!belongsToEngine(voice, engineKey)) return@mapNotNull null
            val traits = traitsOf(voice)
            if (genderFilter.isNotEmpty() && traits.gender != genderFilter) return@mapNotNull null
            val categoryKey = categoryKeyOf(voice)
            if (categoryFilter.isNotEmpty()) {
                val matched = if (categoryFilter == VOICE_CATEGORY_OTHER) {
                    categoryKey.isEmpty()
                } else {
                    categoryKey == categoryFilter
                }
                if (!matched) return@mapNotNull null
            }
            val defaultNarrator = voice.id ==
                readAloudSettingsGateway.currentSettings.defaultNarratorVoiceId &&
                voice.id.isNotBlank()
            // 用户标注里与第一行（性别/风格）重复的词不再进第二行，避免同一信息出现两遍
            val firstRow = setOfNotNull(
                genderLabel(traits.gender),
                traits.style.takeIf(String::isNotBlank),
            ).map { it.lowercase() }.toSet()
            val secondary = buildList {
                if (!voice.available) add(application.getString(R.string.cloud_tts_unavailable_suffix))
                addAll(voicePoolNames[voice.id].orEmpty())
                addAll(traits.tags)
            }.map(String::trim).filter { it.isNotEmpty() && it.lowercase() !in firstRow }.distinct()
            CloudTtsVoiceItemUi(
                id = voice.id,
                title = voice.displayName,
                summary = "",
                deletable = voice.managedBy == ReadAloudVoice.MANAGED_BY_USER,
                editable = true,
                engineType = voice.engineType,
                engineId = voice.engineId,
                isDefaultNarrator = defaultNarrator,
                gender = traits.gender,
                genderLabel = genderLabel(traits.gender).orEmpty(),
                languageLabel = traits.language.takeIf(String::isNotBlank).orEmpty(),
                styleLabel = traits.style.takeIf(String::isNotBlank).orEmpty(),
                secondaryTags = secondary.take(6),
                poolNames = voicePoolNames[voice.id].orEmpty(),
                categoryKey = categoryKey,
                engineName = engineName(voice.engineType, voice.engineId),
            )
        }.toImmutableList()
    }

    /** 目录展示分组键：优先读落库的 traitsJson，旧数据对 Fish Audio 引擎反查离线目录。 */
    private fun categoryKeyOf(voice: ReadAloudVoice): String {
        if (voice.engineType != ReadAloudVoice.ENGINE_CLOUD) return ""
        val stored = runCatching {
            GSON.fromJsonObject<CloudTtsVoiceConfig>(voice.traitsJson).getOrNull()?.categoryKey
        }.getOrNull().orEmpty()
        if (stored.isNotBlank()) return stored
        val isFish = engines.any {
            it.id == voice.engineId && it.provider == CloudTtsProviderType.FishAudio
        }
        return if (isFish) {
            FishAudioVoiceCatalog.descriptor(voice.speakerId)?.categoryKey.orEmpty()
        } else {
            ""
        }
    }

    private fun belongsToEngine(voice: ReadAloudVoice, key: TtsEngineKey): Boolean {
        if (voice.engineType != key.engineType) return false
        return when (key.engineType) {
            ReadAloudVoice.ENGINE_SYSTEM -> key.engineId.isNotBlank() &&
                (voice.engineId == key.engineId ||
                    voice.engineId == SystemTtsVoiceCatalog.engineId(key.engineId))

            else -> voice.engineId == key.engineId
        }
    }

    private fun voiceCount(engineType: String, engineId: String): Int {
        val key = TtsEngineKey(engineType, engineId)
        return voices.count { belongsToEngine(it, key) }
    }

    private fun engineExists(key: TtsEngineKey): Boolean = when (key.engineType) {
        ReadAloudVoice.ENGINE_CLOUD -> engines.any { it.id == key.engineId }
        ReadAloudVoice.ENGINE_HTTP -> httpEngines.any { it.sourceId == key.engineId }
        ReadAloudVoice.ENGINE_SYSTEM -> key.engineId.isBlank() ||
            systemEngines.any { it.sourceId == key.engineId || it.id == key.engineId }

        else -> false
    }

    /**
     * 长按音色行：设为/取消全局默认旁白音色。
     *
     * 解析槽在多角色朗读计划里（本书配音没绑旁白时兜底），不影响未开多角色的经典朗读；
     * 禁用的音色解析不到，长按直接拒绝并说明原因，避免设完听感没变化成哑谜。
     *
     * 正在播的这一章也要换：朗读计划是章准备时一次性建好放进播放队列的，只改偏好不会重建，
     * 观感就是「设了默认旁白、耳朵里还是原来那个人，重开朗读才对」。与配音页改绑定共用同一条重启。
     */
    private fun toggleDefaultNarratorVoice(id: String) = viewModelScope.launch {
        val voice = voices.firstOrNull { it.id == id } ?: return@launch
        if (!voice.enabled) {
            toast(application.getString(R.string.cloud_tts_default_narrator_disabled))
            return@launch
        }
        val cleared = readAloudSettingsGateway.currentSettings.defaultNarratorVoiceId == id
        readAloudSettingsGateway.update {
            it.copy(defaultNarratorVoiceId = if (cleared) "" else id)
        }
        _uiState.update { state ->
            state.copy(voices = voiceItems(state.voiceGenderFilter, state.selectedEngineKey))
        }
        toast(
            application.getString(
                if (cleared) R.string.cloud_tts_default_narrator_cleared
                else R.string.cloud_tts_default_narrator_set
            )
        )
        // 返回上一页会销毁本 ViewModel：重启必须跑完，否则只 stop 不 play，声音直接丢
        withContext(NonCancellable) { restartChapterForDefaultNarrator() }
    }

    /**
     * 默认旁白改完后让当前正在播的这一章按新配置重建计划。
     *
     * 不重启的情形都是「重启了声音也不会变」：多角色朗读关着时旁白根本不进计划；
     * 本书配音页自己绑了旁白时全局默认压不过它（这一条会 toast 说明）；听书的书不是阅读页
     * 当前这本时重启会把朗读拽到另一本书上，只能等下一章自然生效。
     */
    private suspend fun restartChapterForDefaultNarrator() {
        if (!readAloudSettingsGateway.currentSettings.useMultiSpeaker) return
        // 会话书优先；尚未建会话时按阅读页当前这本（与 ReadAloud 里解析引擎同一取法）
        val bookUrl = (ReadAloud.bookSession.book ?: ReadBook.book)?.bookUrl ?: return
        // 重启按「阅读页当前这本书」重放（restartReadAloudPipeline 的请求取自阅读页）。
        // 听的不是阅读页这本时重启会把朗读拽到另一本书上，代价远大于晚一章生效。
        if (ReadBook.book?.bookUrl != bookUrl) {
            AppLog.putDebug("默认旁白已改：听书的书不是阅读页当前这本，等下一章自然生效")
            return
        }
        val boundVoiceId = runCatching {
            voiceGateway.getBinding(
                bookUrl,
                BookVoiceBinding.SUBJECT_NARRATOR,
                BookVoiceBinding.SUBJECT_NARRATOR,
            )
        }.getOrNull()?.voiceId.orEmpty()
        if (boundVoiceId.isNotBlank()) {
            // 不说清楚的话，下一次还是「设了默认旁白却没变」——这本书的旁白在配音页单独指定过
            AppLog.put(
                "默认旁白已改：这本书的旁白在配音页单独绑过（$boundVoiceId），" +
                    "按优先级压过全局默认，当前章不重启",
                toast = true,
            )
            return
        }
        restartReadAloudPipeline(readAloudSessionStore, application)
    }

    /** 性别本地化 + 最多 3 条脚本声明的描述标签，再多两行也放不下 */
    private fun traitLabels(traits: VoiceTraits): List<String> =
        listOfNotNull(genderLabel(traits.gender)) + traits.descriptors.take(3)

    /**
     * 这一条音色在本页呈现的分类：**用户标注逐栏优先**，没标的才用引擎声明 / 名字推测。
     *
     * 性别筛选（页顶那排 chips）也走这一份，否则用户把一条名字里看不出性别的音色标成「女」，
     * 按「女性」筛选却把它筛没了——标了等于没标。年龄段音色行本来没有，仍只在选音那条链上用。
     */
    private fun traitsOf(voice: ReadAloudVoice): VoiceTraits {
        val declared = ReadAloudVoiceTraits.of(voice)
        val label = labels[voice.id] ?: return declared
        return declared.copy(
            gender = label.gender.ifBlank { declared.gender },
            tags = (VoiceLabelStore.tagsOf(label) + declared.tags).distinct(),
        )
    }

    private fun toDiscoveredVoiceUi(voice: CloudTtsVoiceDescriptor): CloudTtsDiscoveredVoiceUi =
        CloudTtsDiscoveredVoiceUi(
            id = voice.id,
            label = listOf(voice.displayName, voice.locale, genderLabel(voice.gender) ?: voice.gender)
                .filter(String::isNotBlank).joinToString(" · "),
            locale = voice.locale,
            styles = voice.styles.toImmutableList(),
            roles = voice.roles.toImmutableList(),
            categoryKey = voice.categoryKey,
            gender = voice.gender,
            sampleText = voice.sampleText,
        )

    private fun genderLabel(gender: String): String? = when (gender) {
        ReadAloudVoiceTraits.GENDER_MALE -> application.getString(R.string.voice_gender_male)
        ReadAloudVoiceTraits.GENDER_FEMALE -> application.getString(R.string.voice_gender_female)
        else -> null
    }

    private fun engineName(engineType: String, engineId: String): String = when (engineType) {
        // 系统音色的 engineId 有两种写法：目录同步存裸包名，「发现音色」存 system:包名
        ReadAloudVoice.ENGINE_SYSTEM -> systemEngines.firstOrNull {
            it.sourceId == engineId || it.id == engineId
        }?.displayName ?: engineId
        ReadAloudVoice.ENGINE_CLOUD -> engines.firstOrNull { it.id == engineId }?.name ?: engineId
        ReadAloudVoice.ENGINE_HTTP -> httpEngines.firstOrNull {
            it.sourceId == engineId
        }?.displayName ?: engineId
        else -> engineId
    }

    private fun defaultFormat(engineType: String, engineId: String): String =
        if (engineType == ReadAloudVoice.ENGINE_CLOUD) {
            engines.firstOrNull { it.id == engineId }
                ?.provider?.profile?.audioFormats?.firstOrNull().orEmpty().ifBlank { "mp3" }
        } else {
            ""
        }

    private fun formatOptions(
        engineType: String,
        engineId: String,
    ): kotlinx.collections.immutable.ImmutableList<String> =
        if (engineType == ReadAloudVoice.ENGINE_CLOUD) {
            engines.firstOrNull { it.id == engineId }
                ?.provider?.profile?.audioFormats.orEmpty().toImmutableList()
        } else {
            persistentListOf()
        }

    private fun systemEngineItems() = buildList {
        add(
            TtsManagedEngineItemUi(
                engineType = ReadAloudVoice.ENGINE_SYSTEM,
                engineId = "",
                title = application.getString(R.string.system_tts),
                selected = isDefaultEngine(ReadAloudVoice.ENGINE_SYSTEM, ""),
                voiceCount = 0,
            )
        )
        addAll(systemEngines.map { engine ->
            TtsManagedEngineItemUi(
                engineType = ReadAloudVoice.ENGINE_SYSTEM,
                engineId = engine.sourceId,
                title = engine.displayName,
                summary = engine.providerName,
                selected = isDefaultEngine(ReadAloudVoice.ENGINE_SYSTEM, engine.sourceId),
                voiceCount = voiceCount(ReadAloudVoice.ENGINE_SYSTEM, engine.sourceId),
            )
        })
    }.toImmutableList()

    private fun isDefaultEngine(engineType: String, engineId: String): Boolean {
        val value = bookEngineValue ?: readAloudSettingsGateway.currentSettings.ttsEngine
        return when (engineType) {
            ReadAloudVoice.ENGINE_HTTP -> value == engineId
            ReadAloudVoice.ENGINE_CLOUD -> GSON.fromJsonObject<ReadAloudEngineSelection>(value)
                .getOrNull()?.let { it.engineType == engineType && it.engineId == engineId } == true

            ReadAloudVoice.ENGINE_SYSTEM -> if (engineId.isBlank()) {
                value.isNullOrBlank()
            } else {
                GSON.fromJsonObject<SelectItem<String>>(value).getOrNull()?.value == engineId
            }

            else -> false
        }
    }

    private fun refreshEngineSelection() {
        _uiState.update { state ->
            state.copy(
                engines = engines.map { engine ->
                    CloudTtsEngineItemUi(
                        engine.id,
                        engine.name,
                        engine.provider.profile.displayName,
                        isDefaultEngine(ReadAloudVoice.ENGINE_CLOUD, engine.id),
                        voiceCount(ReadAloudVoice.ENGINE_CLOUD, engine.id),
                    )
                }.toImmutableList(),
                systemEngines = systemEngineItems(),
                httpEngines = httpEngines.map { engine ->
                    TtsManagedEngineItemUi(
                        engineType = ReadAloudVoice.ENGINE_HTTP,
                        engineId = engine.sourceId,
                        title = engine.displayName,
                        summary = engine.providerName,
                        selected = isDefaultEngine(ReadAloudVoice.ENGINE_HTTP, engine.sourceId),
                        loginUrl = engine.loginUrl,
                        hasScript = engine.hasScript,
                        voiceCount = voiceCount(ReadAloudVoice.ENGINE_HTTP, engine.sourceId),
                    )
                }.toImmutableList(),
            )
        }
    }

    private fun setDefaultEngine(engineType: String, engineId: String) = viewModelScope.launch {
        val (value, title) = when (engineType) {
            ReadAloudVoice.ENGINE_SYSTEM -> if (engineId.isBlank()) {
                null to application.getString(R.string.system_tts)
            } else {
                val name =
                    systemEngines.firstOrNull { it.sourceId == engineId }?.displayName ?: engineId
                GSON.toJson(SelectItem(name, engineId)) to name
            }

            ReadAloudVoice.ENGINE_HTTP -> engineId to
                    (httpEngines.firstOrNull { it.sourceId == engineId }?.displayName ?: engineId)

            ReadAloudVoice.ENGINE_CLOUD -> {
                val voice = voices.firstOrNull {
                    it.engineType == engineType && it.engineId == engineId && it.enabled && it.available
                }
                    ?: return@launch toast(application.getString(R.string.cloud_tts_default_requires_voice))
                val name = engines.firstOrNull { it.id == engineId }?.name ?: engineId
                GSON.toJson(
                    ReadAloudEngineSelection(
                        engineType = engineType,
                        engineId = engineId,
                        speakerId = voice.speakerId,
                        displayName = name,
                    )
                ) to name
            }

            else -> return@launch
        }
        if (bookUrl != null) {
            _uiState.update {
                it.copy(
                    activeDialog = CloudTtsDialog.DefaultEngineScope(
                        value,
                        title
                    )
                )
            }
        } else {
            applyDefaultEngine(value, forBook = false)
        }
    }

    private fun setBookContext(value: String?) = viewModelScope.launch {
        bookUrl = value
        bookEngineValue = withContext(Dispatchers.IO) {
            value?.let(appDb.bookDao::getBook)?.getTtsEngine()
        }
        refreshEngineSelection()
    }

    private fun applyPendingDefaultEngine(forBook: Boolean) = viewModelScope.launch {
        val dialog =
            _uiState.value.activeDialog as? CloudTtsDialog.DefaultEngineScope ?: return@launch
        applyDefaultEngine(dialog.value, forBook)
    }

    private suspend fun applyDefaultEngine(value: String?, forBook: Boolean) {
        if (forBook && bookUrl != null) {
            ReadBook.book?.takeIf { it.bookUrl == bookUrl }?.setTtsEngine(value)
            withContext(Dispatchers.IO) {
                appDb.bookDao.getBook(bookUrl!!)?.let { book ->
                    book.setTtsEngine(value)
                    appDb.bookDao.update(book)
                }
            }
            bookEngineValue = value
        } else {
            ReadBook.book?.takeIf { it.bookUrl == bookUrl }?.setTtsEngine(null)
            bookUrl?.let { url ->
                withContext(Dispatchers.IO) {
                    appDb.bookDao.getBook(url)?.let { book ->
                        book.setTtsEngine(null)
                        appDb.bookDao.update(book)
                    }
                }
            }
            readAloudSettingsGateway.update { it.copy(ttsEngine = value) }
            bookEngineValue = null
        }
        ReadAloud.upReadAloudClass()
        _uiState.update { it.copy(activeDialog = null) }
        refreshEngineSelection()
        toast(application.getString(R.string.read_aloud_default_engine_updated))
    }

    private fun editHttpTts(engineId: String?) = viewModelScope.launch {
        val value = withContext(Dispatchers.IO) {
            engineId?.toLongOrNull()?.let { httpTtsRepository.findById(it) } ?: HttpTTS()
        }
        _uiState.update { it.copy(httpTtsEditor = value) }
    }

    private fun saveHttpTts(value: HttpTTS) = viewModelScope.launch {
        httpTtsRepository.insert(value)
        refreshHttpVoiceCatalog()
        _uiState.update { it.copy(httpTtsEditor = null) }
        toast(application.getString(R.string.success))
    }

    /**
     * 引擎增删改后立刻把 http 音色同步进音色表。
     *
     * 不做这一步的话，音色表要等下次进阅读页（`ReadBookViewModel` 构造或打开朗读弹层）才刷新，
     * 表现就是刚导入的引擎只有一个音色，退出去再进来才变多。
     */
    private suspend fun refreshHttpVoiceCatalog() {
        val entries = withContext(Dispatchers.IO) {
            HttpTtsVoiceCatalog.catalogEntries(httpTtsRepository.getAllSync())
        }
        syncReadAloudVoicesUseCase(
            entries = entries,
            managedSources = ReadAloudVoice.CATALOG_MANAGED,
            removeMissingEngineTypes = setOf(ReadAloudVoice.ENGINE_HTTP),
            // 这里只同步 http，系统音色不在本次条目里，别被判成失效
            managedScope = { it.engineType == ReadAloudVoice.ENGINE_HTTP },
        )
        // 目录落库后按标签自动入池（「少女-清亮情绪」→「少女音」池），
        // 只归尚无池归属的音色，不覆盖手工整理
        val autoJoined = VoicePoolStore.autoAssignByTags()
        if (autoJoined > 0) {
            refreshVoicePoolNames()
            _uiState.update { state ->
                state.copy(
                    voices = voiceItems(state.voiceGenderFilter, state.selectedEngineKey),
                )
            }
        }
    }

    private fun deleteHttpTts(engineId: String) = viewModelScope.launch {
        val id = engineId.toLongOrNull() ?: return@launch
        httpTtsRepository.deleteById(id)
        refreshHttpVoiceCatalog()
        if (_uiState.value.selectedEngineKey == TtsEngineKey(ReadAloudVoice.ENGINE_HTTP, engineId)) {
            closeEngine()
        }
        if (isDefaultEngine(ReadAloudVoice.ENGINE_HTTP, engineId)) {
            readAloudSettingsGateway.update { it.copy(ttsEngine = null) }
            ReadAloud.upReadAloudClass()
        }
    }

    private fun importHttpTtsFile(uri: Uri) = viewModelScope.launch {
        val text = withContext(Dispatchers.IO) {
            application.contentResolver.openInputStream(uri)?.bufferedReader()
                ?.use { it.readText() }
        }
        if (!text.isNullOrBlank()) importHttpTtsSource(text)
    }

    private fun importHttpTtsSource(text: String) = viewModelScope.launch {
        _uiState.update { it.copy(httpTtsImportState = BaseImportUiState.Loading) }
        runCatching {
            val source = text.trim()
            val entries = withContext(Dispatchers.IO) { parseHttpTtsSource(source) }
            httpTtsImportCatalogs = entries.associate { it.source.id to it.catalog }
            val list = entries.map { it.source }
            val items = withContext(Dispatchers.IO) {
                list.map { value ->
                    val old = httpTtsRepository.findById(value.id)
                    val status = when {
                        old == null -> ImportStatus.New
                        value.lastUpdateTime > old.lastUpdateTime -> ImportStatus.Update
                        else -> ImportStatus.Existing
                    }
                    ImportItemWrapper(
                        data = value,
                        oldData = old,
                        isSelected = status != ImportStatus.Existing,
                        status = status,
                    )
                }
            }
            if (items.isEmpty()) throw NoStackTraceException(application.getString(R.string.wrong_format))
            BaseImportUiState.Success(source, items)
        }.onSuccess { result -> _uiState.update { it.copy(httpTtsImportState = result) } }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        httpTtsImportState = BaseImportUiState.Error(
                            error.localizedMessage ?: application.getString(R.string.wrong_format)
                        )
                    )
                }
            }
    }

    /** 解析出来的源 + 它自带的目录。目录只在导入这一次流程里用，不写回源行。 */
    private data class HttpTtsImportEntry(
        val source: HttpTTS,
        val catalog: HttpTtsCatalogDraft,
    )

    private suspend fun parseHttpTtsSource(text: String): List<HttpTtsImportEntry> = when {
        text.isHttpTtsImportUri() -> Uri.parse(text).getQueryParameter("src")
            ?.let { parseHttpTtsSource(it) }
            ?: throw NoStackTraceException(application.getString(R.string.wrong_format))

        text.isJsonObject() -> listOf(
            HttpTtsImportEntry(
                source = HttpTTS.fromJson(text).getOrThrow(),
                catalog = HttpTtsCatalogParser.parse(text),
            )
        )

        text.isJsonArray() -> {
            val sources = HttpTTS.fromJsonArray(text).getOrThrow()
            val drafts = HttpTtsCatalogParser.parseList(text)
            sources.mapIndexed { index, source ->
                HttpTtsImportEntry(
                    source = source,
                    catalog = drafts.getOrElse(index) { HttpTtsCatalogDraft() },
                )
            }
        }

        text.isDataUrl() -> {
            val data = AppPattern.dataUriRegex.find(text)?.groupValues?.getOrNull(1)
                ?: throw NoStackTraceException(application.getString(R.string.wrong_format))
            parseHttpTtsSource(Base64.decode(data, Base64.DEFAULT).toString(Charsets.UTF_8))
        }

        text.isAbsUrl() -> parseHttpTtsSource(okHttpClient.newCallResponseBody {
            if (text.endsWith("#requestWithoutUA")) {
                url(text.substringBeforeLast("#requestWithoutUA")); header(AppConst.UA_NAME, "null")
            } else url(text)
        }.decompressed().text())

        text.isJsTtsScriptCandidate() -> listOf(
            HttpTtsImportEntry(
                source = parseJsTtsScript(text),
                catalog = HttpTtsCatalogDraft(),
            )
        )

        else -> throw NoStackTraceException(application.getString(R.string.wrong_format))
    }

    /** 非 JSON 开头、也非 URL/data URI 的文本，按 JS 朗读引擎脚本处理。 */
    private fun String.isJsTtsScriptCandidate(): Boolean {
        val head = trimStart('\uFEFF').trimStart()
        return head.isNotEmpty() && !head.startsWith("{") && !head.startsWith("[")
    }

    private fun parseJsTtsScript(text: String): HttpTTS {
        val script = text.trimStart('\uFEFF').trim()
        val meta = TtsScriptMetadata.parse(script)
        if (meta.name.isBlank()) {
            throw NoStackTraceException("朗读引擎脚本缺少 @name 元信息")
        }
        return HttpTTS(
            name = meta.name,
            contentType = meta.audioType.takeIf { it.isNotBlank() },
            script = script,
            lastUpdateTime = System.currentTimeMillis(),
        )
    }

    private fun toggleHttpTtsImportSelection(index: Int) {
        val state =
            _uiState.value.httpTtsImportState as? BaseImportUiState.Success<HttpTTS> ?: return
        if (index !in state.items.indices) return
        val items = state.items.toMutableList()
        items[index] = items[index].copy(isSelected = !items[index].isSelected)
        _uiState.update { it.copy(httpTtsImportState = state.copy(items = items)) }
    }

    private fun toggleHttpTtsImportAll(selected: Boolean) {
        val state =
            _uiState.value.httpTtsImportState as? BaseImportUiState.Success<HttpTTS> ?: return
        _uiState.update {
            it.copy(
                httpTtsImportState = state.copy(
                items = state.items.map { item -> item.copy(isSelected = selected) }
            ))
        }
    }

    private fun updateHttpTtsImportItem(index: Int, value: HttpTTS) {
        val state =
            _uiState.value.httpTtsImportState as? BaseImportUiState.Success<HttpTTS> ?: return
        if (index !in state.items.indices) return
        val items = state.items.toMutableList()
        items[index] = items[index].copy(data = value)
        _uiState.update {
            it.copy(
                httpTtsImportState = state.copy(
                    items = items,
                    version = state.version + 1
                )
            )
        }
    }

    private fun saveImportedHttpTts() = viewModelScope.launch {
        val state = _uiState.value.httpTtsImportState as? BaseImportUiState.Success<HttpTTS>
            ?: return@launch
        val selected = state.items.filter { it.isSelected }.map { it.data }
        if (selected.isEmpty()) return@launch
        httpTtsRepository.importWithCatalogs(selected.map { source ->
            source to (httpTtsImportCatalogs[source.id] ?: HttpTtsCatalogDraft())
        })
        refreshHttpVoiceCatalog()
        _uiState.update { it.copy(httpTtsImportState = BaseImportUiState.Idle) }
        toast(application.getString(R.string.success))
    }

    private fun exportHttpTtsFile(uri: Uri) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            val json = httpTtsRepository.exportJson()
            application.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
        }
        toast(application.getString(R.string.export_success))
    }

    private fun exportHttpTtsUrl() = viewModelScope.launch {
        val url = withContext(Dispatchers.IO) {
            uploadRepository.upload(
                "httpTTS.json",
                httpTtsRepository.exportJson(),
                "application/json"
            )
        }
        _effects.tryEmit(CloudTtsEffect.CopyText(url, application.getString(R.string.copy_url)))
    }

    private fun deleteEngine(id: String) = viewModelScope.launch {
        voices.filter { it.engineId == id }.forEach { voiceGateway.deleteVoice(it) }
        engines.firstOrNull { it.id == id }?.let { engineGateway.delete(it) }
        if (_uiState.value.selectedEngineKey == TtsEngineKey(ReadAloudVoice.ENGINE_CLOUD, id)) {
            closeEngine()
        }
        if (isDefaultEngine(ReadAloudVoice.ENGINE_CLOUD, id)) {
            readAloudSettingsGateway.update { it.copy(ttsEngine = null) }
            ReadAloud.upReadAloudClass()
        }
    }

    /** 目录同步音色「不再显示」：置 excluded（列表可恢复），目录行本身保留。 */
    private fun excludeVoice(id: String) = viewModelScope.launch {
        val voice = voices.firstOrNull { it.id == id } ?: return@launch
        voiceGateway.upsertVoice(
            voice.copy(excluded = true, updatedAt = System.currentTimeMillis())
        )
        _uiState.update { it.copy(voiceEditor = null) }
        toast(application.getString(R.string.voice_preset_excluded))
    }

    private fun requestDeleteVoice(id: String) {
        val voice = voices.firstOrNull { it.id == id && isRemovable(it) } ?: return
        _uiState.update {
            it.copy(
                activeDialog = CloudTtsDialog.DeleteVoice(
                    voice.id,
                    voice.displayName
                )
            )
        }
    }

    private fun confirmDeleteVoice() = viewModelScope.launch {
        val id = (_uiState.value.activeDialog as? CloudTtsDialog.DeleteVoice)?.id
            ?: return@launch
        deleteVoices(listOf(id))
    }

    /** 移走音色（单个与批量同一条路）：正被当作默认引擎的要一并清掉设置。 */
    private fun deleteVoices(ids: List<String>) = viewModelScope.launch {
        val doomed = voices.filter { it.id in ids && isRemovable(it) }
        val now = System.currentTimeMillis()
        // 源自带目录的音色不能真删行：删了下次导入同一个源它就又回来了。
        // 标记成「用户排除」，行留着，同步时这个标记会被保留。
        val (deleted, excluded) = doomed.partition {
            it.managedBy == ReadAloudVoice.MANAGED_BY_USER
        }
        deleted.forEach { voiceGateway.deleteVoice(it) }
        excluded.forEach { voiceGateway.upsertVoice(it.copy(excluded = true, updatedAt = now)) }
        clearDefaultEngineIfMatched(doomed)
        _uiState.update {
            it.copy(
                activeDialog = null,
                voiceBatchMode = false,
                selectedVoiceIds = persistentSetOf(),
            )
        }
    }

    private suspend fun clearDefaultEngineIfMatched(removedVoices: List<ReadAloudVoice>) {
        if (removedVoices.isEmpty()) return
        val selection = GSON.fromJsonObject<ReadAloudEngineSelection>(
            readAloudSettingsGateway.currentSettings.ttsEngine
        ).getOrNull() ?: return
        if (removedVoices.any { voice ->
                selection.engineType == voice.engineType &&
                    selection.engineId == voice.engineId &&
                    selection.speakerId == voice.speakerId
            }
        ) {
            readAloudSettingsGateway.update { it.copy(ttsEngine = null) }
            ReadAloud.upReadAloudClass()
            refreshEngineSelection()
        }
    }

    /** 把当前引擎排除掉的音色放回来。行一直留着，所以能原样恢复。 */
    private fun restoreExcludedVoices() = viewModelScope.launch {
        val engineKey = _uiState.value.selectedEngineKey ?: return@launch
        val restored = withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val excluded = voiceGateway.getVoices().filter {
                it.excluded && belongsToEngine(it, engineKey)
            }
            excluded.forEach { voiceGateway.upsertVoice(it.copy(excluded = false, updatedAt = now)) }
            excluded.size
        }
        toast(
            if (restored == 0) {
                application.getString(R.string.cloud_tts_no_excluded_voices)
            } else {
                application.getString(R.string.cloud_tts_restored_voices, restored)
            }
        )
    }

    /**
     * 打开「添加到声音池」弹层。池列表要现读：本页不认识声音池那套缓存，
     * 顺带 ensureSeeded 一次，否则新设备上弹层里一个池都没有。
     */
    private fun openPoolPicker(ids: List<String>) = viewModelScope.launch {
        // 候选只取当前引擎可见音色：入池不限 managedBy，目录自动音色一样能进池。
        val candidates = _uiState.value.voices.mapTo(mutableSetOf()) { it.id }
        val picked = ids.ifEmpty { _uiState.value.selectedVoiceIds.toList() }.filter { it in candidates }
        if (picked.isEmpty()) return@launch
        val pools = withContext(Dispatchers.IO) {
            VoicePoolStore.ensureSeeded()
            VoicePoolStore.listPools().map {
                VoicePoolOptionUi(it.id, it.name, it.groupName, it.total)
            }
        }
        _uiState.update {
            it.copy(
                poolPicker = VoicePoolPickerUi(
                    voiceIds = picked.toImmutableList(),
                    voiceLabel = voices.firstOrNull { voice ->
                        voice.id == picked.singleOrNull()
                    }?.displayName.orEmpty(),
                    pools = pools.toImmutableList(),
                )
            )
        }
    }

    /** 把弹层里那批音色加进选中的池：已有的成员不动，只报真正新增的条数。 */
    private fun addVoicesToPool(poolId: String) = viewModelScope.launch {
        val picker = _uiState.value.poolPicker ?: return@launch
        val added = withContext(Dispatchers.IO) {
            VoicePoolStore.addMembers(poolId, picker.voiceIds.toSet())
        }
        _uiState.update {
            it.copy(
                poolPicker = null,
                voiceBatchMode = false,
                selectedVoiceIds = persistentSetOf(),
            )
        }
        toast(
            if (added == 0) {
                application.getString(R.string.cloud_tts_add_to_pool_none)
            } else {
                application.getString(
                    R.string.cloud_tts_added_to_pool,
                    added,
                    picker.pools.firstOrNull { it.id == poolId }?.name.orEmpty(),
                )
            }
        )
    }

    private fun toast(message: String) { _effects.tryEmit(CloudTtsEffect.ShowToast(message)) }

    private fun showError(message: String) {
        _uiState.update { it.copy(activeDialog = CloudTtsDialog.Error(message)) }
    }

    private fun copyError() {
        val message = (_uiState.value.activeDialog as? CloudTtsDialog.Error)?.message ?: return
        _effects.tryEmit(
            CloudTtsEffect.CopyText(
                message,
                application.getString(R.string.cloud_tts_error_copied),
            )
        )
    }
    private fun formatError(error: Throwable): String = buildString {
        append(application.getString(R.string.cloud_tts_request_failed))
        generateSequence(error) { it.cause }.mapNotNull { cause ->
            cause.localizedMessage?.takeIf(String::isNotBlank)?.let {
                "${cause::class.java.simpleName}: $it"
            }
        }.distinct().toList().takeIf { it.isNotEmpty() }?.let {
            append("\n\n").append(it.joinToString("\nCaused by: "))
        }
    }
}

private fun String.isHttpTtsImportUri(): Boolean {
    val uri = runCatching { Uri.parse(this) }.getOrNull() ?: return false
    return uri.scheme in setOf("legado", "yuedu") &&
            uri.host == "import" && uri.path.equals("/httpTTS", ignoreCase = true)
}

private const val DEFAULT_ENGINE_VOICE_ID = "__engine_default__"
private val CUSTOM_VOICE_SYNC_PROVIDERS = setOf(
    CloudTtsProviderType.BreezeTts,
    CloudTtsProviderType.FishAudio,
)

/** HttpTTS 脚本里 speakSpeed 的正常语速基准值 */
private const val HTTP_PREVIEW_SPEECH_RATE = 10

internal data class VoiceBuildResult(
    val voicesToSave: List<ReadAloudVoice>,
    val skippedExistingCount: Int = 0,
)

internal data class CustomEngineVoiceSyncResult(
    val syncedCount: Int,
    val deletedVoices: List<ReadAloudVoice>,
)

internal fun supportsCustomVoiceParsing(provider: CloudTtsProviderType?): Boolean =
    provider in CUSTOM_VOICE_SYNC_PROVIDERS

internal fun supportsNaturalLanguageInstructions(provider: CloudTtsProviderType?): Boolean =
    provider != CloudTtsProviderType.FishAudio

internal fun normalizeVoiceIdForProvider(
    rawVoiceId: String,
    provider: CloudTtsProviderType?,
): String = if (supportsCustomVoiceParsing(provider)) {
    BreezeCloudTtsOptions.normalizeVoiceIdToken(rawVoiceId)
} else {
    rawVoiceId.trim()
}

internal fun resolvePreviewVoiceId(
    rawVoiceId: String,
    selectedVoiceIds: Set<String>,
    provider: CloudTtsProviderType?,
): String = if (supportsCustomVoiceParsing(provider)) {
    BreezeCloudTtsOptions.parseVoiceEntriesText(rawVoiceId)
        .firstOrNull()?.id
        ?: selectedVoiceIds.firstOrNull()?.let(BreezeCloudTtsOptions::normalizeVoiceIdToken)
        ?: BreezeCloudTtsOptions.normalizeVoiceIdToken(rawVoiceId)
} else {
    rawVoiceId.trim().ifBlank { selectedVoiceIds.firstOrNull().orEmpty().trim() }
}

internal fun filterNewVoiceIds(
    candidateIds: List<String>,
    existingVoiceIds: Set<String>,
    engineType: String,
    engineId: String,
): Pair<List<String>, Int> {
    val newIds = candidateIds.filter { candidateId ->
        SpeechIdentity.voiceId(engineType, engineId, candidateId) !in existingVoiceIds
    }
    return newIds to (candidateIds.size - newIds.size)
}

internal suspend fun reconcileCustomEngineVoices(
    engine: CloudTtsEngine,
    customEntries: List<BreezeCustomVoiceEntry>,
    resolved: List<CloudTtsVoiceDescriptor>,
    voiceGateway: ReadAloudVoiceGateway,
    now: Long = System.currentTimeMillis(),
): CustomEngineVoiceSyncResult = voiceGateway.withTransaction {
    val existingVoices = voiceGateway.getVoices()
    val existingById = existingVoices.associateBy(ReadAloudVoice::id)
    val explicitNames = customEntries.associate { it.id to it.name }
    val defaultAudioFormat = engine.provider.profile.audioFormats.firstOrNull().orEmpty().ifBlank { "mp3" }
    val incomingIds = mutableSetOf<String>()
    // 只统计真正写入的条目；`resolved.size` 会把已存在且无变化的音色也算进去，
    // 保存引擎时就会出现「同步 N 个音色」但实际什么都没改的误报。
    var changedCount = 0

    resolved.forEach { descriptor ->
        val normalizedId = BreezeCloudTtsOptions.normalizeVoiceIdToken(descriptor.id)
        val id = SpeechIdentity.voiceId(ReadAloudVoice.ENGINE_CLOUD, engine.id, normalizedId)
        incomingIds += id
        val old = existingById[id]
        val explicitName = explicitNames[descriptor.id].orEmpty()
        if (old == null) {
            voiceGateway.upsertVoice(
                ReadAloudVoice(
                    id = id,
                    engineType = ReadAloudVoice.ENGINE_CLOUD,
                    engineId = engine.id,
                    speakerId = normalizedId,
                    displayName = descriptor.displayName.ifBlank { normalizedId },
                    traitsJson = GSON.toJson(
                        CloudTtsVoiceConfig(
                            gender = descriptor.gender,
                            locale = descriptor.locale,
                            style = descriptor.styles.firstOrNull().orEmpty(),
                            role = descriptor.roleHints,
                            format = defaultAudioFormat,
                            categoryKey = descriptor.categoryKey,
                        )
                    ),
                    emotionCatalogJson = GSON.toJson(descriptor.styles),
                    managedBy = ReadAloudVoice.MANAGED_BY_CLOUD_CUSTOM_VOICES,
                    excluded = false,
                    revision = 1L,
                    createdAt = now,
                    updatedAt = now,
                )
            )
            changedCount++
        } else {
            val updatedName = when {
                explicitName.isNotBlank() -> explicitName
                old.displayName == old.speakerId && descriptor.displayName.isNotBlank() -> descriptor.displayName
                else -> old.displayName
            }
            val nextTraits = traitsWithCatalogMeta(old.traitsJson, descriptor, defaultAudioFormat)
            if (updatedName != old.displayName || !old.available || nextTraits != old.traitsJson) {
                voiceGateway.upsertVoice(
                    old.copy(
                        displayName = updatedName,
                        traitsJson = nextTraits,
                        available = true,
                        revision = old.revision + 1L,
                        updatedAt = now,
                    )
                )
                changedCount++
            }
        }
    }

    val staleVoices = existingVoices.filter { voice ->
        voice.engineType == ReadAloudVoice.ENGINE_CLOUD &&
            voice.engineId == engine.id &&
            voice.managedBy == ReadAloudVoice.MANAGED_BY_CLOUD_CUSTOM_VOICES &&
            voice.id !in incomingIds
    }
    staleVoices.forEach { voiceGateway.deleteVoice(it) }
    CustomEngineVoiceSyncResult(
        syncedCount = changedCount,
        deletedVoices = staleVoices,
    )
}

/** 旧行补齐目录元数据：只写空缺键，不覆盖既有值；没有可补项时原样返回。 */
internal fun traitsWithCatalogMeta(
    oldTraitsJson: String,
    descriptor: CloudTtsVoiceDescriptor,
    defaultFormat: String,
): String {
    val obj = runCatching {
        com.google.gson.JsonParser.parseString(oldTraitsJson)
    }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
        ?: com.google.gson.JsonObject()
    var changed = false
    fun putIfBlank(key: String, value: String) {
        if (value.isBlank()) return
        val existing = obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (existing.isBlank()) {
            obj.addProperty(key, value)
            changed = true
        }
    }
    putIfBlank("categoryKey", descriptor.categoryKey)
    putIfBlank("gender", descriptor.gender)
    putIfBlank("locale", descriptor.locale)
    putIfBlank("style", descriptor.styles.firstOrNull().orEmpty())
    putIfBlank("role", descriptor.roleHints)
    if (changed && obj.get("format") == null) obj.addProperty("format", defaultFormat)
    return if (changed) obj.toString() else oldTraitsJson
}

/**
 * 用户音色可删除，外部/自定义同步目录音色可排除；其他自动目录由同步维护。
 * 只用于删除判定——入池不限 managedBy。
 */
internal fun isRemovable(voice: ReadAloudVoice): Boolean =
    voice.managedBy == ReadAloudVoice.MANAGED_BY_USER ||
        voice.managedBy == ReadAloudVoice.MANAGED_BY_HTTP_SOURCE_CATALOG ||
        voice.managedBy == ReadAloudVoice.MANAGED_BY_CLOUD_CUSTOM_VOICES

internal fun isEditable(voice: ReadAloudVoice): Boolean =
    voice.managedBy == ReadAloudVoice.MANAGED_BY_USER ||
        voice.managedBy == ReadAloudVoice.MANAGED_BY_CLOUD_CUSTOM_VOICES

internal fun toggleAllRemovableVoices(voices: List<ReadAloudVoice>, selected: Set<String>): Set<String> {
    val candidates = voices.filter(::isRemovable).mapTo(mutableSetOf()) { it.id }
    return if (selected.containsAll(candidates)) emptySet() else candidates
}
