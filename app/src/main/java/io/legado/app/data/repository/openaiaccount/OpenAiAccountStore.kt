package io.legado.app.data.repository.openaiaccount

import android.content.Context
import com.google.gson.annotations.SerializedName
import io.legado.app.data.repository.aiaccount.EncryptedAccountFile
import io.legado.app.domain.model.OpenAiAccount
import io.legado.app.utils.GSON
import java.util.UUID

/** 设备本地加密账号库；仅选中的 clientId 与设置一起保存，不落盘令牌。 */
internal class OpenAiAccountStore(
    context: Context,
    fileName: String,
    keyAlias: String,
) {
    private val file = EncryptedAccountFile(context, fileName, keyAlias)

    private data class DiskState(
        @SerializedName("host_id") val hostId: String,
        @SerializedName("accounts") val accounts: List<OpenAiAccount> = emptyList(),
    )

    private var cached: DiskState? = null

    @Synchronized
    fun accounts(): List<OpenAiAccount> = snapshot().accounts

    @Synchronized
    fun hostId(): String {
        val value = snapshot()
        if (!file.exists()) write(value)
        return value.hostId
    }

    @Synchronized
    fun save(account: OpenAiAccount) {
        val value = snapshot()
        val updated = value.accounts.toMutableList()
        val index = updated.indexOfFirst { it.clientId == account.clientId }
        if (index < 0) updated.add(account) else updated[index] = account
        write(value.copy(accounts = updated))
    }

    private fun snapshot(): DiskState = cached ?: run {
        val loaded = runCatching {
            file.read()?.let { GSON.fromJson(it, DiskState::class.java) }
        }.getOrNull()
        (loaded ?: DiskState("urn:uuid:${UUID.randomUUID()}")).also { cached = it }
    }

    private fun write(value: DiskState) {
        file.write(GSON.toJson(value))
        cached = value
    }
}
