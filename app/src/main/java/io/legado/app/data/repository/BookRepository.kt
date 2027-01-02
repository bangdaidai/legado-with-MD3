package io.legado.app.data.repository

import io.legado.app.data.AppDatabase
import androidx.room.withTransaction
import io.legado.app.data.appDb
import io.legado.app.data.dao.BookChapterDao
import io.legado.app.data.dao.BookDao
import io.legado.app.data.dao.GroupBookCount
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.ShelfBookSummary
import io.legado.app.help.book.BookHelp
import io.legado.app.ui.main.bookshelf.BookShelfItem
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal const val SHELF_INVALIDATE_DEBOUNCE_MS = 200L

/**
 * 首个信号立即放行（首查不延迟），后续信号合并到 [debounceMillis] 窗口内。
 * 配合失效信号流（invalidationTrackerFlow）实现「查询前防抖」：debounce 在
 * 查询执行之前，批量写入期间不再产生中间查询结果与分配。
 */
@OptIn(FlowPreview::class)
internal fun <T> Flow<T>.debounceSkippingFirst(debounceMillis: Long): Flow<T> = flow {
    var first = true
    emitAll(
        this@debounceSkippingFirst.debounce {
            if (first) {
                first = false
                0L
            } else {
                debounceMillis
            }
        }
    )
}

class BookRepository(
    private val bookDao: BookDao,
    private val bookChapterDao: BookChapterDao,
    private val appDb: AppDatabase,
) {

    private companion object {
        const val SQLITE_MAX_BIND_PARAMETERS = 900
    }

    fun flowBook(bookUrl: String): Flow<Book?> {
        return bookDao.flowGetBook(bookUrl)
    }

    fun flowChapters(bookUrl: String): Flow<List<BookChapter>> {
        return bookChapterDao.getChapterListFlow(bookUrl)
    }

    fun getAllBooks(): Flow<List<Book>> {
        return bookDao.flowAll()
    }

    suspend fun getBookCoverByNameAndAuthor(bookName: String, bookAuthor: String): String? {
        return withContext(Dispatchers.IO) {
            // 优先从书架获取封面
            val bookCover = bookDao.getBookMeta(bookName, bookAuthor)?.getDisplayCover()
            if (!bookCover.isNullOrEmpty()) return@withContext bookCover
            // 书架无封面时，从阅读记录获取封面（影视等不在书架的记录）
            appDb.readRecordDao.getReadRecordByNameAndAuthor(bookName, bookAuthor)?.coverUrl
                ?.takeIf { it.isNotBlank() }
        }
    }

    /**
     * 阅读记录中 bookAuthor 为空的兜底: 按书名从 books 表查当前作者名.
     */
    suspend fun getBookAuthorByName(bookName: String): String? {
        return withContext(Dispatchers.IO) {
            bookDao.getBookMeta(bookName, "")?.author?.takeIf { it.isNotBlank() }
        }
    }

    suspend fun getChapterTitle(bookName: String, bookAuthor: String, chapterIndex: Int): String? {
        return withContext(Dispatchers.IO) {
            val book = bookDao.getBookMeta(bookName, bookAuthor)
            val bookUrl = book?.bookUrl
            if (bookUrl.isNullOrEmpty()) return@withContext null

            bookChapterDao.getChapterTitleByUrlAndIndex(bookUrl, chapterIndex)
        }
    }

    suspend fun getBook(bookUrl: String): Book? {
        return withContext(Dispatchers.IO) {
            bookDao.getBook(bookUrl)
        }
    }

    /** 元数据保存与阅读进度写入可能并发，保留同一副本在事务内读到的进度。 */
    suspend fun savePreservingReadingProgress(book: Book) = withContext(Dispatchers.IO) {
        appDb.runInTransaction {
            bookDao.getBook(book.bookUrl)?.let { saved ->
                book.durChapterIndex = saved.durChapterIndex
                book.durChapterPos = saved.durChapterPos
                book.durChapterTitle = saved.durChapterTitle
                book.durChapterTime = saved.durChapterTime
            }
            book.save()
        }
    }

    suspend fun getBook(name: String, author: String): Book? {
        return withContext(Dispatchers.IO) {
            bookDao.getBook(name, author)
        }
    }

    /**
     * 批量取书，用于把跨分组选中的 bookUrl 解析成实体。
     * 分批是因为 `IN (:bookUrls)` 会展开成绑定参数，单次上限由 SQLite 决定（默认 999）。
     */
    suspend fun getBooksByUrls(bookUrls: Set<String>): List<Book> = withContext(Dispatchers.IO) {
        if (bookUrls.isEmpty()) return@withContext emptyList()
        if (bookUrls.size <= SQLITE_MAX_BIND_PARAMETERS) {
            return@withContext bookDao.getBooksByUrls(bookUrls)
        }
        bookUrls.chunked(SQLITE_MAX_BIND_PARAMETERS).flatMap { chunk ->
            bookDao.getBooksByUrls(chunk.toSet())
        }
    }

    suspend fun getShelfBookSummaries(): List<ShelfBookSummary> {
        return withContext(Dispatchers.IO) {
            bookDao.getShelfBookSummaries()
        }
    }

    /**
     * 同名同作者的在架书籍，不区分形态。
     *
     * 供书架导入这类「备份里只有书名/作者、形态要等精确搜索才知道」的入口使用；
     * 新书形态已知时（加入书架、换源）用下面的三参重载，让文本/音频/图片/视频各算各的。
     */
    suspend fun getShelfBookConflict(name: String, author: String): Book? {
        return withContext(Dispatchers.IO) {
            bookDao.getShelfBookConflict(name, author)
        }
    }

    /** 同名同作者且形态相同的在架书籍；formMask 见 [io.legado.app.help.book.formTypeMask] */
    suspend fun getShelfBookConflict(name: String, author: String, formMask: Int): Book? {
        return withContext(Dispatchers.IO) {
            bookDao.getShelfBookConflict(name, author, formMask)
        }
    }

    fun flowBookShelfByGroup(groupId: Long): Flow<List<BookShelfItem>> {
        return bookDao.flowBookShelfByGroup(groupId)
    }

    fun flowSystemGroupCounts(): Flow<List<GroupBookCount>> {
        return bookDao.flowSystemGroupCounts()
    }

    fun flowAllBookShelfCount(): Flow<Int> {
        return bookDao.flowAllBookShelfCount()
    }

    fun flowUserGroupBookCount(groupId: Long): Flow<Int> {
        return bookDao.flowUserGroupBookCount(groupId)
    }

    fun flowGroupPreview(groupId: Long): Flow<List<BookShelfItem>> {
        return bookDao.flowGroupPreview(groupId)
    }

    suspend fun getChapter(bookUrl: String, index: Int): BookChapter? {
        return withContext(Dispatchers.IO) {
            bookChapterDao.getChapter(bookUrl, index)
        }
    }

    suspend fun getChapterCount(bookUrl: String): Int {
        return withContext(Dispatchers.IO) {
            bookChapterDao.getChapterCount(bookUrl)
        }
    }

    suspend fun getVolumeCount(bookUrl: String): Int {
        return withContext(Dispatchers.IO) {
            bookChapterDao.getVolumeCount(bookUrl)
        }
    }

    suspend fun getChapters(bookUrl: String): List<BookChapter> {
        return withContext(Dispatchers.IO) {
            bookChapterDao.getChapterList(bookUrl)
        }
    }

    suspend fun getChapters(bookUrl: String, start: Int, end: Int): List<BookChapter> {
        return withContext(Dispatchers.IO) {
            bookChapterDao.getChapterList(bookUrl, start, end)
        }
    }

    suspend fun update(vararg book: Book) {
        withContext(Dispatchers.IO) {
            bookDao.update(*book)
        }
    }

    /** 只改本书的记录开关，保留阅读器并发保存的进度和其他字段。 */
    suspend fun setReadRecordDisabled(bookUrl: String, disabled: Boolean): Book? =
        withContext(Dispatchers.IO) {
            appDb.withTransaction {
                bookDao.setReadRecordDisabled(bookUrl, disabled)
                bookDao.getBook(bookUrl)
            }
        }

    suspend fun getMinOrder(): Int {
        return withContext(Dispatchers.IO) {
            bookDao.minOrder
        }
    }

    suspend fun insert(book: Book) {
        withContext(Dispatchers.IO) {
            bookDao.insert(book)
        }
    }

    suspend fun insertChapters(vararg chapters: BookChapter) {
        withContext(Dispatchers.IO) {
            bookChapterDao.insert(*chapters)
        }
    }

    suspend fun getHasUpdateBooks(): List<Book> {
        return withContext(Dispatchers.IO) {
            bookDao.hasUpdateBooks
        }
    }

    suspend fun getAll(): List<Book> {
        return withContext(Dispatchers.IO) {
            bookDao.getAll()
        }
    }

    suspend fun getLastReadBook(): Book? {
        return withContext(Dispatchers.IO) {
            bookDao.lastReadBook
        }
    }

    suspend fun replace(oldBook: Book, newBook: Book) {
        withContext(Dispatchers.IO) {
            bookDao.replace(oldBook, newBook)
        }
    }

    /** 换源时书籍与目录一起提交，写入失败时旧书及其级联删除的目录一起回滚。 */
    suspend fun replaceWithChapters(oldBook: Book, newBook: Book, chapters: List<BookChapter>) {
        appDb.withTransaction {
            require(chapters.isNotEmpty() && chapters.all { it.bookUrl == newBook.bookUrl })
            bookDao.replace(oldBook, newBook)
            bookChapterDao.insert(*chapters.toTypedArray())
            // 目录按地址和序号去重，发生覆盖时不可用不完整的目录替换原书。
            check(bookChapterDao.getChapterCount(newBook.bookUrl) == chapters.size)
        }
        withContext(Dispatchers.IO) {
            if (oldBook.bookUrl != newBook.bookUrl || oldBook.origin != newBook.origin) {
                BookHelp.clearChapterSources(oldBook)
            }
            BookHelp.pruneChapterSources(newBook, chapters)
        }
    }

    suspend fun delete(vararg book: Book) {
        withContext(Dispatchers.IO) {
            bookDao.delete(*book)
        }
    }

    suspend fun deleteChaptersByBook(bookUrl: String) {
        withContext(Dispatchers.IO) {
            bookChapterDao.delByBook(bookUrl)
        }
    }

    suspend fun replaceChaptersAndUpdateBook(
        book: Book,
        chapters: List<BookChapter>,
        oldBookUrl: String = book.bookUrl,
    ) {
        withContext(Dispatchers.IO) {
            appDb.runInTransaction {
                // 目录重建会整表重插，先把已统计好的章节字数按 url 保留下来，
                // 否则每次重载目录都会把 EPUB/MOBI 的章节字数清空。
                val oldWordCounts = bookChapterDao.getChapterWordCounts(oldBookUrl)
                    .associate { it.url to it.wordCount }
                if (oldBookUrl != book.bookUrl) {
                    bookChapterDao.delByBook(oldBookUrl)
                }
                bookChapterDao.delByBook(book.bookUrl)
                chapters.forEach { ch ->
                    if (ch.wordCount.isNullOrEmpty()) {
                        oldWordCounts[ch.url]?.let { ch.wordCount = it }
                    }
                }
                bookChapterDao.insert(*chapters.toTypedArray())
                bookDao.update(book)
            }
            BookHelp.pruneChapterSources(book, chapters)
        }
    }


    suspend fun upVideoPlayProgress(
        bookUrl: String,
        index: Int,
        position: Int,
        chapterTitle: String?,
        time: Long,
    ) {
        withContext(Dispatchers.IO) {
            bookDao.upVideoPlayProgress(bookUrl, index, position, chapterTitle, time)
        }
    }

}
