package io.legado.app.domain.model.settings

import io.legado.app.domain.model.ChapterMatchMode
import io.legado.app.domain.model.ChangeSourceSortMode
import io.legado.app.domain.usecase.ChangeSourceMigrationOptions

data class ChangeSourceSettings(
    val searchScope: String = "",
    /** 封面换源的书源范围，独立于 [searchScope]；两个面板互不联动。 */
    val coverSearchScope: String = "",
    val checkAuthor: Boolean = false,
    val suppressPopup: Boolean = false,
    val loadInfo: Boolean = false,
    val loadToc: Boolean = false,
    val loadWordCount: Boolean = false,
    val filterLowWordCount: Boolean = false,
    val wordCountThreshold: Int = DEFAULT_WORD_COUNT_THRESHOLD,
    val keepOfficialMeta: Boolean = true,
    /** 换源时把当前章节对齐到目标目录所使用的规则。 */
    val chapterMatchMode: ChapterMatchMode = ChapterMatchMode.PROGRESS,
    /** 换源结果列表的展示排序方式，不触发重新搜索。 */
    val sortMode: ChangeSourceSortMode = ChangeSourceSortMode.DEFAULT,
    val migrateChapters: Boolean = true,
    val migrateReadingProgress: Boolean = true,
    val migrateGroup: Boolean = true,
    val migrateCover: Boolean = true,
    val migrateCategory: Boolean = true,
    val migrateRemark: Boolean = true,
    val migrateAuthor: Boolean = true,
    val migrateReadConfig: Boolean = true,
    val deleteDownloadedChapters: Boolean = false,
) {
    fun migrationOptions() = ChangeSourceMigrationOptions(
        migrateChapters = migrateChapters,
        migrateReadingProgress = migrateReadingProgress,
        migrateGroup = migrateGroup,
        migrateCover = migrateCover,
        migrateCategory = migrateCategory,
        migrateRemark = migrateRemark,
        migrateAuthor = migrateAuthor,
        migrateReadConfig = migrateReadConfig,
        deleteDownloadedChapters = deleteDownloadedChapters,
        keepOfficialMeta = keepOfficialMeta,
    )
}

const val DEFAULT_WORD_COUNT_THRESHOLD = 3000
val WordCountThresholdSuggestions = listOf("1000", "2000", "3000", "5000", "10000")
