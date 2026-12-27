# 引擎音色、音色页与声音池的关系（一页说明）

> 记录四层职责边界与数据流向。与 [`readaloud-cast-consolidation.md`](readaloud-cast-consolidation.md) 的关系：那份讲角色朗读的数据权威与施工顺序，本页只讲「引擎音色目录 → 音色预设 → 音色页 / 声音池」这条链路。

**一句话结论**：目录分组管「展示分类」（音色页与添加弹窗共用同一套 16 类），声音池管「角色配音候选域」，两者互不替代；目录元信息随音色入库，展示时直接分组，不再靠声音池兼职分节。

## 一、四层职责

```text
① 引擎（CloudTtsEngine / HttpTts / 系统 TTS）
     │ 提供朗读能力，1 : N
     ▼
② 引擎音色目录（FishAudioVoiceCatalog 638 条 / 系统 SDK / HTTP 脚本）
     │ 仅用于「添加音色预设」弹窗浏览筛选，以及 Fish Audio 默认目录自动入库
     │ 按 categoryKey 分 16 类
     ▼
③ 音色预设（read_aloud_voices，traitsJson 存性别/语言/风格/参数 + categoryKey）
     │ 由「朗读引擎与音色」页展示、朗读直接使用、作为声音池成员
     │ autoAssignByTags() 优先按目录 categoryKey 映射，落入 ④
     ▼
④ 声音池（voice_pools + voice_pool_members + voice_pool_groups）
       13 个默认池种子化 + 用户自建/分配，供角色配音「性别 × 年龄段 → 音色」选音
```

另有 `voice_labels` 用户标注层，读取优先级为：**用户标注 > 池分类 > 引擎声明 > 名字启发**。

| 层 | 载体 | 谁写入 | 谁消费 |
|---|---|---|---|
| ① 引擎 | `CloudTtsEngine` / `HttpTts` / 系统 TTS | 用户配置 | 提供朗读能力，与音色 1:N |
| ② 引擎音色目录 | `FishAudioVoiceCatalog`（638 条）、系统/HTTP 目录 | 离线 JSON、SDK、脚本 | 添加弹窗浏览；Fish Audio 默认目录自动同步进③ |
| ③ 音色预设 | `read_aloud_voices`（`traitsJson` 存性别/语言/风格/参数/`categoryKey`） | 目录自动同步、弹窗手动添加、HTTP/系统同步 | 「朗读引擎与音色」页、朗读、声音池成员 |
| ④ 声音池 | `voice_pools` + `voice_pool_members` + `voice_pool_groups` | 13 个默认池种子化 + 自动归池 + 用户自建/分配 | 角色配音按「性别 × 年龄段」选音；卡片第二行显示池名 |

## 二、三个页面各自看哪一层

- **添加音色预设弹窗**：看②。按 `categoryKey` 分 16 类（男童/女童/少年男声/少女女声/青年男女声/中年男女声/老年男女声/男旁白/女旁白/其他男女声/系统/未指明性别）做浏览筛选；右上角全选图标可一次勾选②的全部，确认后批量写入③。用于补充目录之外的独特/远程搜索音色。
- **朗读引擎与音色页**：看③。按引擎列出音色，页内直接复用目录 16 类分节展示（顺序同弹窗），顶部一排分组 chips 可筛选（含「未分组」兜底），卡片第一行带分组小标签；卡片第二行仍显示所属声音池与用户标注。
- **声音池页**：看④。分组树（可嵌套）+ 池（13 默认池）+ 展开池后的成员（来自③）。`autoAssignByTags()` 对尚无池归属的③优先按目录 `categoryKey` 映射到默认池，其余音色按 `traits.tags` 推断；语义是「一音色一组」。

## 三、目录元信息如何落库

1. `CloudTtsVoiceConfig` 增加 `@SerializedName("categoryKey")`，与性别/语言/风格一起写进 `read_aloud_voices.traitsJson`；仅用于展示分组，不参与自动选声。
2. Fish Audio 引擎保存或首次进入时，`syncCustomEngineVoices()` 把 `FishAudioVoiceCatalog.descriptors()` 与引擎自定义音色合并后交给 `reconcileCustomEngineVoices()`：
   - 默认 638 条目录音色自动入库为引擎名下音色（`MANAGED_BY_CLOUD_CUSTOM_VOICES`），用户不必手动全选添加；
   - 新建行写入 `categoryKey`/`gender`/`locale`/`style`/`role`；已有旧行只补空缺键（`traitsWithCatalogMeta`），不覆盖用户改过的参数；
   - 目录不触发网络请求，只有用户自定义条目才走 `resolveCustomVoices()`。
3. `buildVoice()` / `buildBatchCloudVoice()` 手动添加时同样把所选音色的 `categoryKey` 写进 `traitsJson`。
4. 读取时 `categoryKeyOf(voice)` 优先读落库值，旧数据对 Fish Audio 引擎反查离线目录兜底。

## 四、重复与断层的收敛

1. **两套分类不再互相兼职**：16 类目录分组只负责展示分类（弹窗与音色页共用），声音池只负责角色配音候选域与卡片第二行池标签。
2. **断层已补齐**：`categoryKey` 随音色落库，音色页可直接分节；无需新增第三套分组表。
3. **自动化边界**：Fish Audio 内置目录自动显示在引擎底下；用户仍可通过「添加音色」补远程搜索/独特音色，这部分以用户音色入库，不会被目录同步回收。
4. **口径说明**：`autoAssignByTags()` 目前仍只读 `ReadAloudVoiceTraits.of()`（引擎声明）与目录反查，未读 `VoiceLabelStore` 的用户标注；自动归池结果与用户标注优先级定义尚有差异，留待后续统一。

## 五、NG 项目对照

| 维度 | NG 项目 | 当前仓库 |
|---|---|---|
| 声音池 | **已移除**（`migration_127_128` 删除相关表） | 保留 13 默认池 + 分组树 + 成员表，作为角色配音候选域 |
| 音色落库 | `ttsVoices` 存 `tagsJson` + `extraJson`，目录元信息完整保留 | `read_aloud_voices.traitsJson` 存 `CloudTtsVoiceConfig`，现补 `categoryKey` 等分组元信息 |
| 分组展示 | `voiceSections()` 按 16 类分节，`TtsVoiceGroupedList` 供音色管理页与选音抽屉共用 | `voiceRowsByCategory()` 按同一 16 类分节，音色页顶部 chips 筛选 + 卡片首行分组标签 |
| 默认音色来源 | 打开引擎后拉取/缓存目录，直接列在引擎下 | Fish Audio 离线目录自动入库并显示在引擎下；弹窗用于补充独特音色 |
| 分组职责 | 注释写明「分组不修改引擎目录，也不参与自动选声」 | 同一原则：分组只影响展示，不修改引擎目录与自动选声 |

## 六、边界与遗留

- 先前已被旧规则归错池的音色不会自动纠正；需手动调整池归属或清空归属后重新触发自动归池。
- 音色页的分组 chips 与顶栏性别筛选并存，两者可叠加过滤；批量「全选」限制在当前性别 + 分组筛选结果内。
- 系统 TTS / HTTP TTS 音色没有目录 `categoryKey`，统一落在「未分组」节。
