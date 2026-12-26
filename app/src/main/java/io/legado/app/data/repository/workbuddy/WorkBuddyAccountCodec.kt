package io.legado.app.data.repository.workbuddy

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import io.legado.app.domain.model.WorkBuddyAccount

/** 磁盘格式与领域账号解耦，令牌字段只在此文件和加密存储中出现。 */
internal data class WorkBuddyAccountEntity(
    @SerializedName("id") val id: String,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("uid") val uid: String? = null,
    @SerializedName("enterprise_id") val enterpriseId: String? = null,
    @SerializedName("domain") val domain: String? = null,
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("expires_at") val expiresAt: Long? = null,
    @SerializedName("reauthorization_required") val reauthorizationRequired: Boolean = false,
) {
    fun toDomain(): WorkBuddyAccount = WorkBuddyAccount(
        id = id,
        nickname = nickname,
        uid = uid,
        enterpriseId = enterpriseId,
        domain = domain,
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAt = expiresAt,
        reauthorizationRequired = reauthorizationRequired,
    )

    companion object {
        fun fromDomain(account: WorkBuddyAccount): WorkBuddyAccountEntity = WorkBuddyAccountEntity(
            id = account.id,
            nickname = account.nickname,
            uid = account.uid,
            enterpriseId = account.enterpriseId,
            domain = account.domain,
            accessToken = account.accessToken,
            refreshToken = account.refreshToken,
            expiresAt = account.expiresAt,
            reauthorizationRequired = account.reauthorizationRequired,
        )
    }
}

/** 兼容原有单账号密文，后续统一写入列表格式；账号 ID 与任务授权保持不变。 */
internal fun decodeWorkBuddyAccounts(json: String?, gson: Gson): List<WorkBuddyAccount> {
    if (json == null) return emptyList()
    val root = JsonParser.parseString(json)
    val entries = when {
        root.isJsonNull -> emptyList()
        root.isJsonArray -> root.asJsonArray.map { gson.fromJson(it, WorkBuddyAccountEntity::class.java) }
        root.isJsonObject -> listOf(gson.fromJson(root, WorkBuddyAccountEntity::class.java))
        else -> error("Invalid WorkBuddy account store")
    }
    require(entries.all { it != null && it.id.isNotBlank() &&
        it.accessToken.isNotBlank() && it.refreshToken.isNotBlank() })
    require(entries.map { it.id }.distinct().size == entries.size)
    return entries.map { it.toDomain() }
}

internal fun encodeWorkBuddyAccounts(accounts: List<WorkBuddyAccount>, gson: Gson): String =
    gson.toJson(accounts.map(WorkBuddyAccountEntity::fromDomain))

/** 服务端稳定身份（UID + 企业范围）相同才更新原记录，不依据昵称合并。 */
internal fun mergeWorkBuddyAccount(
    accounts: List<WorkBuddyAccount>,
    incoming: WorkBuddyAccount,
    expectedAccountId: String? = null,
): Pair<List<WorkBuddyAccount>, WorkBuddyAccount>? {
    val sameIdentity = accounts.firstOrNull {
        !incoming.uid.isNullOrBlank() && incoming.uid == it.uid && incoming.enterpriseId == it.enterpriseId
    }
    if (expectedAccountId != null && sameIdentity?.id != expectedAccountId) return null
    val updated = if (sameIdentity == null) incoming else incoming.copy(id = sameIdentity.id)
    val registered = if (sameIdentity == null) accounts + updated else accounts.map {
        if (it.id == updated.id) updated else it
    }
    return registered to updated
}

/** 账号标签脱敏；同名标签追加序号，避免定时任务里出现重复称呼。 */
internal fun workBuddyAccountLabels(accounts: List<WorkBuddyAccount>, fallback: String): Map<String, String> {
    val labels = accounts.map { account ->
        val name = account.nickname?.takeIf { it.isNotBlank() } ?: fallback
        when {
            name.matches(Regex("""\+?\d{7,}""")) -> name.take(3) + "****" + name.takeLast(4)
            '@' in name -> name.take(2) + "***@" + name.substringAfterLast('@')
            else -> name
        }
    }
    val counts = labels.groupingBy { it }.eachCount()
    val seen = mutableMapOf<String, Int>()
    return accounts.mapIndexed { index, account ->
        val label = labels[index]
        val ordinal = (seen[label] ?: 0) + 1
        seen[label] = ordinal
        account.id to if (counts.getValue(label) > 1) "$label ($ordinal)" else label
    }.toMap()
}
