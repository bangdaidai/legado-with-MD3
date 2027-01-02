package io.legado.app.data.repository.ai

import io.legado.app.help.http.NetworkLog
import io.legado.app.help.http.NetworkLogInterceptor
import io.legado.app.help.http.okHttpClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import io.legado.app.domain.model.AiGenerateRequest

/**
 * AI generation can legitimately spend several minutes before the next token arrives.
 * Do not time out reads or the whole call. The write timeout is also lifted: speech
 * analysis uploads a whole chapter as the request body, and the shared client's 15s
 * write timeout aborts slow uploads before the server ever starts thinking. Connect
 * keeps a generous cap instead of infinity so a dead host fails fast enough to fall
 * back; coroutine cancellation still cancels the underlying OkHttp call. A blocking body
 * read ignores coroutine cancellation, so ending a stream is done by closing the
 * response — see `readSseData` in AiSseUtils.kt.
 */
internal val aiOkHttpClient: OkHttpClient by lazy {
    okHttpClient.newBuilder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .apply {
            // AI 流式响应（SSE）不能走普通 NetworkLogInterceptor 的 peekBody，
            // 否则会一直等到流结束；换成边读边记录的 aiRequests 并打上生成追踪 tag。
            val interceptors = interceptors()
            val logIndex = interceptors.indexOfFirst { it === NetworkLogInterceptor }
            if (logIndex >= 0) {
                interceptors[logIndex] = NetworkLogInterceptor.aiRequests
            } else {
                interceptors.add(NetworkLogInterceptor.aiRequests)
            }
            interceptors.add(0) { chain ->
                val request = chain.request()
                val trace = request.tag(NetworkLog.GenerationTrace::class.java)
                val label = request.tag(NetworkLog.SourceLabel::class.java)
                val tagged = if (trace == null || label == null) {
                    request.newBuilder()
                        .apply {
                            if (trace == null) {
                                tag(NetworkLog.GenerationTrace::class.java, NetworkLog.GenerationTrace())
                            }
                            if (label == null) {
                                tag(NetworkLog.SourceLabel::class.java, NetworkLog.sourceLabel("AI"))
                            }
                        }
                        .build()
                } else request
                chain.proceed(tagged)
            }
        }
        .build()
}

internal fun AiGenerateRequest.httpClient(): OkHttpClient = timeoutMillis?.let { timeout ->
    require(timeout in 1000L..600_000L)
    aiOkHttpClient.newBuilder().callTimeout(timeout, TimeUnit.MILLISECONDS)
        .readTimeout(timeout, TimeUnit.MILLISECONDS).build()
} ?: aiOkHttpClient
