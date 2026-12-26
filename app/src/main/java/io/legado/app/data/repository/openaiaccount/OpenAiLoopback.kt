package io.legado.app.data.repository.openaiaccount

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.legado.app.domain.model.CHATGPT_PLAN_SCOPE
import io.legado.app.domain.model.OpenAiAccountException
import io.legado.app.domain.model.OpenAiAccountFailureKind
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal const val CHATGPT_ISSUER = "https://auth.openai.com"
internal const val CHATGPT_API = "https://api.openai.com/v1"
internal const val CODEX_API = "https://chatgpt.com/backend-api/codex"
internal const val CHATGPT_DYNAMIC_CLIENT = "dynamic_agent_client"
internal const val CODEX_CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"

private const val CALLBACK_PATH = "/auth/callback"

internal data class OpenAiAuthorization(val state: String, val nonce: String, val verifier: String) {
    fun challenge(): String = MessageDigest.getInstance("SHA-256")
        .digest(verifier.toByteArray(Charsets.US_ASCII))
        .toByteString().base64Url().trimEnd('=')

    fun chatGptUrl(hostId: String, redirect: String, clientId: String?, email: String?, planConsent: Boolean): HttpUrl =
        "$CHATGPT_ISSUER/api/accounts/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", clientId ?: CHATGPT_DYNAMIC_CLIENT)
            .apply {
                if (clientId == null) addQueryParameter("agent_name_hint", "Legado")
                else if (!email.isNullOrBlank()) addQueryParameter("login_hint", email)
                if (planConsent) addQueryParameter("prompt", "consent")
            }
            .addQueryParameter("ext_agent_host_id", hostId)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", redirect)
            .addQueryParameter("scope", "openid profile email offline_access resource.invoke $CHATGPT_PLAN_SCOPE")
            .addQueryParameter("resource", CHATGPT_API)
            .addQueryParameter("state", state)
            .addQueryParameter("nonce", nonce)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", challenge())
            .build()

    fun codexUrl(redirect: String, email: String?): HttpUrl =
        "$CHATGPT_ISSUER/oauth/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("response_type", "code")
            .addQueryParameter("client_id", CODEX_CLIENT_ID)
            .addQueryParameter("redirect_uri", redirect)
            .addQueryParameter("scope", "openid profile email offline_access")
            .addQueryParameter("code_challenge", challenge())
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("id_token_add_organizations", "true")
            .addQueryParameter("codex_cli_simplified_flow", "true")
            .addQueryParameter("state", state)
            .addQueryParameter("originator", "legado")
            .apply { email?.takeIf { it.isNotBlank() }?.let { addQueryParameter("login_hint", it) } }
            .build()

    companion object {
        private val random = SecureRandom()
        fun create() = OpenAiAuthorization(randomValue(), randomValue(), randomValue())
        private fun randomValue() = ByteArray(32).also(random::nextBytes).toByteString().base64Url().trimEnd('=')
    }
}

internal sealed interface OpenAiCallback {
    data class Code(val value: String, val clientId: String?) : OpenAiCallback
    data class Rejected(val denied: Boolean) : OpenAiCallback
}

internal fun readOpenAiCallback(url: HttpUrl, state: String): OpenAiCallback? {
    if (url.encodedPath != CALLBACK_PATH || url.fragment != null) return null
    if (url.queryParameterValues("state").singleOrNull() != state) return null
    if (listOf("code", "client_id", "error").any { url.queryParameterValues(it).size > 1 }) return null
    if ("error" in url.queryParameterNames) {
        return OpenAiCallback.Rejected(url.queryParameter("error") == "access_denied")
    }
    val code = url.queryParameter("code")?.takeIf(String::isNotBlank) ?: return null
    return OpenAiCallback.Code(code, url.queryParameter("client_id"))
}

/** 浏览器授权结果只投递到本进程 127.0.0.1 回环监听。 */
internal class OpenAiLoopback(
    port: Int = 0,
    redirectHost: String = "127.0.0.1",
) : Closeable {
    private val server = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 500 }
    private val origin = "http://127.0.0.1:${server.localPort}"
    val redirectUri = "http://$redirectHost:${server.localPort}$CALLBACK_PATH"

    suspend fun await(state: String): OpenAiCallback =
        withTimeoutOrNull(TimeUnit.MINUTES.toMillis(5)) {
            var callback: OpenAiCallback? = null
            while (callback == null) {
                currentCoroutineContext().ensureActive()
                val connection = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                connection.use { callback = it.handle(state) }
            }
            callback
        } ?: throw OpenAiAccountException("OpenAI 登录超时", OpenAiAccountFailureKind.RETRYABLE)

    private fun Socket.handle(state: String): OpenAiCallback? {
        val firstLine = try {
            requestLine()
        } catch (_: IOException) {
            return null
        }
        val target = firstLine?.split(' ', limit = 3)?.takeIf { it.size == 3 && it[0] == "GET" }?.get(1)
        val callback = target?.takeIf { it.startsWith("$CALLBACK_PATH?") }
            ?.let { runCatching { (origin + it).toHttpUrl() }.getOrNull() }
            ?.let { readOpenAiCallback(it, state) }
        val message = when (callback) {
            is OpenAiCallback.Code -> "登录已完成，可以返回应用"
            is OpenAiCallback.Rejected -> "授权被拒绝"
            null -> "回调无效"
        }
        val content = message.toByteArray(Charsets.UTF_8)
        val status = if (callback == null) "400 Bad Request" else "200 OK"
        val headers = "HTTP/1.1 $status\r\nContent-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${content.size}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
            "X-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n"
        try {
            getOutputStream().apply {
                write(headers.toByteArray(Charsets.US_ASCII))
                write(content)
                flush()
            }
        } catch (_: IOException) {
            // 浏览器可能在收到有效回调后关闭标签页。
        }
        return callback
    }

    private fun Socket.requestLine(): String? {
        soTimeout = 1000
        val input = BufferedInputStream(getInputStream())
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        val line = ByteArrayOutputStream()
        var firstLine = true
        var lineLength = 0
        repeat(16384) {
            if (System.nanoTime() - deadline >= 0) return null
            when (val next = input.read()) {
                -1 -> return null
                '\n'.code -> {
                    if (!firstLine && lineLength == 0) return line.toString("US-ASCII")
                    firstLine = false
                    lineLength = 0
                }
                '\r'.code -> Unit
                else -> {
                    lineLength++
                    if (firstLine) line.write(next)
                }
            }
        }
        return null
    }

    override fun close() = server.close()
}

internal data class OpenAiIdentity(val subject: String, val email: String?)

/** 校验 id_token 的 JWKS RSA 签名、签发者、受众、有效期与 nonce。 */
internal fun verifyOpenAiIdentity(
    token: String,
    keys: JsonObject,
    clientId: String,
    nonce: String?,
    nowSeconds: Long = System.currentTimeMillis() / 1000L,
): OpenAiIdentity = try {
    val parts = token.split('.', limit = 4)
    require(parts.size == 3 && token.length <= 32768)
    val header = decodeJwtObject(parts[0])
    val kid = requireNotNull(header.stringOrNull("kid"))
    require(header.stringOrNull("alg") == "RS256" && !header.has("crit"))
    val key = keys.arrayOrNull("keys")?.filterIsInstance<JsonObject>()?.single {
        it.stringOrNull("kid") == kid && it.stringOrNull("kty") == "RSA" &&
            it.stringOrNull("use") in listOf(null, "sig") && it.stringOrNull("alg") in listOf(null, "RS256")
    } ?: error("JWKS key not found")
    val modulus = BigInteger(1, requireNotNull(key.stringOrNull("n")?.decodeBase64()).toByteArray())
    val exponent = BigInteger(1, requireNotNull(key.stringOrNull("e")?.decodeBase64()).toByteArray())
    require(modulus.bitLength() in 2048..8192)
    val publicKey = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent))
    val signature = Signature.getInstance("SHA256withRSA").apply {
        initVerify(publicKey)
        update("${parts[0]}.${parts[1]}".toByteArray(Charsets.US_ASCII))
    }
    require(signature.verify(requireNotNull(parts[2].decodeBase64()).toByteArray()))
    val claims = decodeJwtObject(parts[1])
    val audience = claims.get("aud")
    val audiences = when {
        audience?.isJsonArray == true -> audience.asJsonArray.map { it.asString }
        audience?.isJsonPrimitive == true && audience.asJsonPrimitive.isString -> listOf(audience.asString)
        else -> emptyList()
    }
    val authorizedParty = claims.stringOrNull("azp")
    require(claims.stringOrNull("iss") == CHATGPT_ISSUER && clientId in audiences)
    require(if (audiences.size > 1 || authorizedParty != null) authorizedParty == clientId else true)
    require(claims.get("exp").asLong > nowSeconds)
    require(claims.get("nbf")?.asLong?.let { it <= nowSeconds + 30 } != false)
    require(nonce == null || claims.stringOrNull("nonce") == nonce)
    val subject = requireNotNull(claims.stringOrNull("sub")?.takeIf(String::isNotBlank))
    val email = claims.stringOrNull("email")?.trim()?.take(254)?.takeIf(String::isNotBlank)
    OpenAiIdentity(subject, email)
} catch (_: Exception) {
    throw OpenAiAccountException("OpenAI 身份校验失败", OpenAiAccountFailureKind.PERMANENT)
}

internal fun decodeJwtObject(part: String): JsonObject =
    JsonParser.parseString(requireNotNull(part.decodeBase64()).utf8()).asJsonObject

internal fun JsonObject.stringOrNull(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim()?.takeIf(String::isNotEmpty)

internal fun JsonObject.arrayOrNull(key: String) =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

internal fun JsonObject.objectOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

internal fun JsonObject.positiveInt(key: String): Int? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()?.takeIf { it > 0 }
