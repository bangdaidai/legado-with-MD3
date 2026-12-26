package io.legado.app.data.entities.rule

import android.os.Parcelable
import com.google.gson.JsonDeserializer
import io.legado.app.utils.INITIAL_GSON
import kotlinx.parcelize.Parcelize

/**
 * 正文处理规则
 */
@Parcelize
data class ContentRule(
    var content: String? = null,
    var subContent: String? = null, //副文规则，拼接在正文后面或者获取歌词等
    var title: String? = null, //有些网站只能在正文中获取标题
    var nextContentUrl: String? = null,
    var webJs: String? = null,
    var sourceRegex: String? = null,
    var replaceRegex: String? = null, //替换规则
    var imageStyle: String? = null,   //默认大小居中,FULL最大宽度
    var imageDecode: String? = null, //图片bytes二次解密js, 返回解密后的bytes
    var payAction: String? = null,    //购买操作,js或者包含{{js}}的url
    /**  监听到事件后执行的回调js代码  **/
    var callBackJs: String? = null,
    var themeAware: Boolean = false,
) : Parcelable {

    /**
     * 起点助手等书源用 JSON.stringify(source.ruleContent) 的结果做指纹校验，
     * 而 Rhino 对 Java 对象取的是 toString()。themeAware 是同步上游时新增的字段，
     * 若出现在 toString 里会让指纹与书源脚本期望的格式不一致，导致"书源验证失败"。
     * 因此手写 toString 保持不含该字段的旧格式，字段本身与主题感知缓存不受影响。
     */
    override fun toString(): String =
        "ContentRule(content=$content, subContent=$subContent, title=$title, " +
            "nextContentUrl=$nextContentUrl, webJs=$webJs, sourceRegex=$sourceRegex, " +
            "replaceRegex=$replaceRegex, imageStyle=$imageStyle, imageDecode=$imageDecode, " +
            "payAction=$payAction, callBackJs=$callBackJs)"

    companion object {

        val jsonDeserializer = JsonDeserializer<ContentRule?> { json, _, _ ->
            when {
                json.isJsonObject -> INITIAL_GSON.fromJson(json, ContentRule::class.java)
                json.isJsonPrimitive -> INITIAL_GSON.fromJson(
                    json.asString,
                    ContentRule::class.java
                )
                else -> null
            }
        }

    }


}
