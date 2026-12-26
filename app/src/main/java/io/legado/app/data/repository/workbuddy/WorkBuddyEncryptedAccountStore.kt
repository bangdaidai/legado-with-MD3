package io.legado.app.data.repository.workbuddy

import android.content.Context
import io.legado.app.data.repository.aiaccount.EncryptedAccountFile
import io.legado.app.domain.model.WorkBuddyAccount
import io.legado.app.utils.GSON

/** 仅保存在设备本地的加密存储；不随备份迁移登录态。 */
internal interface WorkBuddyAccountStorage {
    fun read(): List<WorkBuddyAccount>
    fun write(accounts: List<WorkBuddyAccount>)
}

internal class EncryptedWorkBuddyAccountStorage(
    context: Context,
    fileName: String = "workbuddy-accounts.v1.enc",
    keyAlias: String = "legado.workbuddy.account.v1",
) : WorkBuddyAccountStorage {

    private val file = EncryptedAccountFile(context, fileName, keyAlias)
    private var loaded = false
    private var loadFailed = false
    private var cached = emptyList<WorkBuddyAccount>()

    @Synchronized
    override fun read(): List<WorkBuddyAccount> {
        if (!loaded) {
            try {
                val payload = file.read()
                cached = if (payload == null) emptyList() else decodeWorkBuddyAccounts(payload, GSON)
            } catch (_: Exception) {
                loadFailed = true
            }
            loaded = true
        }
        return cached
    }

    @Synchronized
    override fun write(accounts: List<WorkBuddyAccount>) {
        read()
        if (loadFailed) error("WorkBuddy 账号存储读取失败，拒绝覆盖")
        file.write(encodeWorkBuddyAccounts(accounts, GSON))
        cached = accounts.toList()
    }
}
