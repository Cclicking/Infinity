package moe.megurine.music.music.service.netease

import moe.megurine.music.music.service.MusicAccount
import moe.megurine.music.music.service.Session
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class NeteaseAccountTest {
    @Test fun accountIdIsNotTruncated() {
        val body = JSONObject("""{"code":200,"account":{"id":4294967297},"profile":{"nickname":"小雨"}}""")
        assertEquals(Session.Active(MusicAccount(4294967297, "小雨")), parseAccount(body))
    }

    @Test fun missingProfileDoesNotInvalidateAccount() {
        assertEquals(Session.Active(MusicAccount(42, "网易云用户")),
            parseAccount(JSONObject("""{"code":200,"account":{"id":42},"profile":null}""")))
    }

    @Test fun explicitExpiryDoesNotDependOnHttpStatus() {
        assertEquals(Session.Expired, parseAccount(JSONObject("""{"code":200,"account":null}""")))
        assertEquals(Session.Expired, parseAccount(JSONObject("""{"code":301}""")))
    }

    @Test(expected = IOException::class)
    fun serverErrorsAreNotLogout() {
        parseAccount(JSONObject("""{"code":503}"""))
    }

    @Test fun loginRequiresSessionAndUsesLatestNonEmptyValue() {
        assertNull(QrLoginProtocol.sessionCookie(listOf("MUSIC_U=; Path=/", "__csrf=example")))
        assertEquals("MUSIC_U=test==", QrLoginProtocol.sessionCookie(
            listOf("MUSIC_U=old", "MUSIC_U=test==; HttpOnly", "MUSIC_U=; Max-Age=0")))
    }

    @Test fun qrCarriesOnlyTheChallenge() {
        assertEquals("https://music.163.com/login?codekey=abc", QrLoginProtocol.qrContent("abc"))
        assertEquals(3, QrLoginProtocol.clientLoginFields("abc")["type"])
        assertEquals("abc", QrLoginProtocol.clientLoginFields("abc")["key"])
    }
}
