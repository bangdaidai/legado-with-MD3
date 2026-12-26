package io.legado.app.data.repository.workbuddy

import io.legado.app.domain.model.WorkBuddyAccount
import io.legado.app.utils.GSON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkBuddyAccountCodecTest {

    private fun account(id: String, uid: String, nickname: String? = null, enterpriseId: String? = null) =
        WorkBuddyAccount(
            id = id,
            nickname = nickname,
            uid = uid,
            enterpriseId = enterpriseId,
            accessToken = "access-$id",
            refreshToken = "refresh-$id",
        )

    @Test
    fun decodesLegacySingleAccountAndListFormat() {
        val legacy = """{"id":"a","uid":"u1","access_token":"at","refresh_token":"rt"}"""
        assertEquals(listOf("a"), decodeWorkBuddyAccounts(legacy, GSON).map { it.id })
        val list = """[{"id":"a","uid":"u1","access_token":"at","refresh_token":"rt"},
            {"id":"b","uid":"u2","access_token":"at","refresh_token":"rt"}]"""
        assertEquals(listOf("a", "b"), decodeWorkBuddyAccounts(list, GSON).map { it.id })
        assertNull(decodeWorkBuddyAccounts(null, GSON).firstOrNull())
    }

    @Test
    fun mergesByServerIdentityNotNickname() {
        val existing = listOf(account("a", "u1", nickname = "Old"))
        val incoming = account("new", "u1", nickname = "New")
        val (accounts, updated) = mergeWorkBuddyAccount(existing, incoming)!!
        assertEquals(1, accounts.size)
        assertEquals("a", updated.id)
        assertEquals("New", accounts.single().nickname)
    }

    @Test
    fun expectedAccountMismatchIsRejected() {
        val existing = listOf(account("a", "u1"))
        assertNull(mergeWorkBuddyAccount(existing, account("new", "u2"), expectedAccountId = "a"))
    }

    @Test
    fun labelsMaskPhoneAndEmailAndDisambiguateDuplicates() {
        val accounts = listOf(
            account("1", "u1", nickname = "13812345678"),
            account("2", "u2", nickname = "13812345678"),
            account("3", "u3", nickname = "alice@example.com"),
        )
        val labels = workBuddyAccountLabels(accounts, "WorkBuddy")
        assertEquals("138****5678 (1)", labels["1"])
        assertEquals("138****5678 (2)", labels["2"])
        assertEquals("al***@example.com", labels["3"])
    }
}
