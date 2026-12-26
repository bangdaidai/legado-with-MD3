package io.legado.app.domain.gateway

import io.legado.app.data.entities.BookCharacterEvent
import io.legado.app.data.entities.BookCharacterProfile
import io.legado.app.data.entities.BookCharacterRelation
import io.legado.app.data.entities.BookKnowledgeEntry
import io.legado.app.data.entities.BookOutlineNode

interface BookKnowledgeGateway {
    /** 供 AI 工具上下文等场景按 bookUrl 取书名，避免模型为了确认书名去全书架搜索。 */
    suspend fun getBookName(bookUrl: String): String?

    suspend fun searchCharacterProfiles(
        bookUrl: String,
        query: String,
        limit: Int = 8,
    ): List<BookCharacterProfile>

    suspend fun getCharacterProfiles(
        bookUrl: String,
        limit: Int = 30,
        includeDrafts: Boolean = false,
    ): List<BookCharacterProfile>

    suspend fun getCharacterProfile(
        bookUrl: String,
        idOrName: String,
    ): BookCharacterProfile?

    /** 本书已标记的主角档案，供「跟随主角高亮」展开正则。 */
    suspend fun getProtagonists(bookUrl: String): List<BookCharacterProfile>

    /** 按角色分类取人物，不要求是主角；高亮规则指定角色筛选时用。 */
    suspend fun getCharactersByRole(bookUrl: String, role: String): List<BookCharacterProfile>

    suspend fun getCharacterEvents(
        bookUrl: String,
        characterId: String?,
        maxChapterIndex: Int?,
        limit: Int = 20,
    ): List<BookCharacterEvent>

    suspend fun getCharacterRelations(
        bookUrl: String,
        characterId: String,
        limit: Int = 20,
    ): List<BookCharacterRelation>

    suspend fun getBookCharacterRelations(
        bookUrl: String,
        limit: Int = 120,
    ): List<BookCharacterRelation>

    suspend fun searchKnowledgeEntries(
        bookUrl: String,
        query: String,
        type: String?,
        chapterIndex: Int?,
        limit: Int = 12,
    ): List<BookKnowledgeEntry>

    suspend fun getOutlineNodes(
        bookUrl: String,
        chapterIndex: Int?,
        nodeType: String?,
        limit: Int = 20,
    ): List<BookOutlineNode>

    suspend fun upsertCharacterProfile(profile: BookCharacterProfile)

    /**
     * 把 [name] 标记为本书主角：已有角色直接翻标记（已删除的复活），没有则新建。
     * 供阅读页长按「设为主角」使用，避免 UI 层直连角色表。
     */
    suspend fun markCharacterAsProtagonist(bookUrl: String, name: String)

    suspend fun upsertCharacterEvent(event: BookCharacterEvent)
    suspend fun upsertCharacterRelation(relation: BookCharacterRelation)
    suspend fun upsertKnowledgeEntry(entry: BookKnowledgeEntry)
    suspend fun upsertOutlineNode(node: BookOutlineNode)
    suspend fun deleteCharacterProfile(
        bookUrl: String,
        characterId: String,
        deleteRelations: Boolean,
        deleteEvents: Boolean,
    )

    suspend fun deleteCharacterRelation(relationId: String)
    suspend fun deleteKnowledgeEntry(entryId: String)

    /**
     * 换源迁移：将旧 bookUrl 的角色、事件、关系并到新 bookUrl。
     * 新 bookUrl 已有同名角色时以旧数据为准，目标侧的重复行让位（实现见
     * [io.legado.app.data.dao.BookKnowledgeDao.mergeToNewBookUrl]）。
     */
    suspend fun migrateToNewBookUrl(oldBookUrl: String, newBookUrl: String)
}
