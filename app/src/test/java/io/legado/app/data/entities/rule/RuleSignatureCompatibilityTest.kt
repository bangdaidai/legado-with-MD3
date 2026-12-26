package io.legado.app.data.entities.rule

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 起点助手等书源会把规则对象放进指纹对象里执行 `JSON.stringify`，
 * 而 Rhino 对 Java 对象取的是 `toString()`，所以这些字符串是对外兼容面。
 *
 * 同步上游新增字段时必须用手写 `toString()` 排除，否则书源自带的 md5 校验会失败，
 * 表现为「书源验证失败」。这里的断言用于锁定旧格式，防止再次被 data class 默认实现覆盖。
 */
class RuleSignatureCompatibilityTest {

    @Test
    fun `正文规则字符串不含上游新增的 themeAware`() {
        val rule = ContentRule(
            content = "content",
            subContent = "subContent",
            title = "title",
            nextContentUrl = "nextContentUrl",
            webJs = "webJs",
            sourceRegex = "sourceRegex",
            replaceRegex = "replaceRegex",
            imageStyle = "imageStyle",
            imageDecode = "imageDecode",
            payAction = "payAction",
            callBackJs = "callBackJs",
            themeAware = true,
        )

        assertEquals(
            "ContentRule(content=content, subContent=subContent, title=title, " +
                "nextContentUrl=nextContentUrl, webJs=webJs, sourceRegex=sourceRegex, " +
                "replaceRegex=replaceRegex, imageStyle=imageStyle, imageDecode=imageDecode, " +
                "payAction=payAction, callBackJs=callBackJs)",
            rule.toString(),
        )
    }

    @Test
    fun `发现规则字符串不含上游新增的 pageParam`() {
        val rule = ExploreRule(bookList = "bookList", pageParam = "pageNo")

        assertEquals(
            "ExploreRule(bookList=bookList, name=null, author=null, intro=null, kind=null, " +
                "lastChapter=null, updateTime=null, bookUrl=null, coverUrl=null, wordCount=null)",
            rule.toString(),
        )
    }

    @Test
    fun `详情规则字符串不含本仓库新增的 relatedBooks`() {
        val rule = BookInfoRule(name = "name", relatedBooks = "relatedBooks")

        assertEquals(
            "BookInfoRule(init=null, name=name, author=null, intro=null, kind=null, " +
                "lastChapter=null, updateTime=null, coverUrl=null, tocUrl=null, wordCount=null, " +
                "canReName=null, downloadUrls=null)",
            rule.toString(),
        )
    }
}
