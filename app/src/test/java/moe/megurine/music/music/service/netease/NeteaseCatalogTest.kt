package moe.megurine.music.music.service.netease

import moe.megurine.music.music.store.decodeSongs
import moe.megurine.music.music.store.encodeSongs
import org.json.JSONObject
import moe.megurine.music.ui.screens.toCard
import org.junit.Assert.*
import org.junit.Test

class NeteaseCatalogTest {
    @Test fun discoveryKeepsSourceOrderAndRoutesBothCoverFormatsToNativeLists() {
        val items = discoveryItems(org.json.JSONArray("""[
            {"id":5000000000,"name":" 热歌榜 ","coverImgUrl":"http://example.com/chart"},
            {"id":"42","name":"推荐","picUrl":"https://example.com/list"},
            {"id":5000000000,"name":"重复"},
            {"id":0,"name":"无效"},
            {"id":3,"name":" "},
            null
        ]"""))
        assertEquals(listOf("ncm:list:5000000000", "ncm:list:42"), items.map { it.id })
        assertEquals(listOf("热歌榜", "推荐"), items.map { it.name })
        assertEquals(listOf("https://example.com/chart", "https://example.com/list"), items.map { it.cover })
        assertTrue(discoveryItems(null).isEmpty())
    }

    @Test fun creationAcceptsBothIdFormatsAndRejectsInvalidIds() {
        assertEquals(123L, createdPlaylistId(JSONObject("""{"id":123}""")))
        assertEquals(456L, createdPlaylistId(JSONObject("""{"id":0,"playlist":{"id":456}}""")))
        assertNull(createdPlaylistId(JSONObject("""{"id":-1}""")))
        assertNull(createdPlaylistId(JSONObject()))
    }

    @Test fun commentsPreferHotAndKeepPageOrder() {
        val data = JSONObject("""{"more":true,"hotComments":[{"commentId":1,"user":{"nickname":"A"},"content":"hot","likedCount":5}],"comments":[{"commentId":1,"content":"hot"},{"commentId":2,"content":"new"}]}""")
        val page = parseComments(data, true)
        assertEquals(listOf(1L, 2L), page.comments.map { it.commentId })
        assertTrue(page.comments.first().isHot)
        assertEquals("A", page.comments.first().userName)
        assertFalse(page.endReached)
        assertFalse(parseComments(data, false).comments.first().isHot)
        assertTrue(parseComments(JSONObject(), false).endReached)
    }

    @Test fun shareUsesPublicSongPage() {
        val song = nativeSong(JSONObject("""{"id":123,"name":"test"}"""))!!
        assertEquals("https://music.163.com/song?id=123", moe.megurine.music.music.api.ShareApi.link(song))
    }

    @Test fun playbackSettingsMapToAllNativeLevels() {
        assertEquals(listOf("standard", "higher", "exhigh", "lossless", "hires"),
            moe.megurine.music.music.AudioQuality.entries.map { it.neteaseQuality.key })
    }

    @Test fun cloudCardsKeepServiceIdentityAndCover() {
        val cloud = CloudList(42, "春天", 3, 7, true, "https://example.org/a", "小雨")
        val card = cloud.toCard()
        assertEquals("ncm:list:42", card.id)
        assertEquals(cloud.cover, card.cover)
        assertTrue(card.songs.isEmpty())
    }

    @Test fun serverTimeDeterminesActiveTier() {
        val data = JSONObject("""{"now":100,"redplus":{"expireTime":101},"associator":{"expireTime":300}}""")
        assertEquals(Membership("黑胶 SVIP", 101, true), membership(data, 999))
    }

    @Test fun lapsedVipDoesNotMaskActivePackage() {
        val data = JSONObject("""{"now":100,"associator":{"expireTime":100},"musicPackage":{"expireTime":101}}""")
        assertEquals(Membership("音乐包", 101, true), membership(data))
    }

    @Test fun expiredAndUnknownAreDistinct() {
        assertEquals(Membership("黑胶 VIP", 50, false), membership(JSONObject("""{"associator":{"expireTime":50}}"""), 100))
        assertEquals("会员状态未知", membership(JSONObject()).label)
    }

    @Test fun cloudTrackSurvivesLocalFavoritesRoundTrip() {
        val body = JSONObject("""{"id":4294967297,"name":"湖","dt":12345,"ar":[{"name":"甲"},{"name":"乙"}],"al":{"name":"水","picUrl":"http://example.org/a"}}""")
        val song = nativeSong(body)!!
        val restored = decodeSongs(encodeSongs(listOf(song))).single()
        assertTrue(restored.isNeteaseNative)
        assertTrue(restored.isOnline)
        assertFalse(restored.isMusicFree)
        assertEquals("ncm:4294967297", restored.id)
        assertEquals("甲 / 乙", restored.artistText)
        assertEquals("https://example.org/a", restored.cover)
        assertEquals(12345L, restored.durationMs)
    }

    @Test fun olderCatalogShapeIsSupported() {
        val song = nativeSong(JSONObject("""{"id":1,"duration":8000,"artists":[{"name":"甲"}],"album":{"name":"海"}}"""))!!
        assertEquals("海", song.album)
        assertEquals("甲", song.artistText)
        assertEquals(8000L, song.durationMs)
        assertNull(nativeSong(JSONObject("""{"id":0}""")))
    }

    @Test fun rejectsUnavailableOrUnsafeStreams() {
        assertNull(parseStream(JSONObject("""{"code":404,"url":"https://example.org/no"}""")))
        assertNull(parseStream(JSONObject("""{"code":200,"url":null}""")))
        assertNull(parseStream(JSONObject("""{"url":"file:///tmp/x"}""")))
    }

    @Test(expected = NeteaseError::class)
    fun neverTreatsATrialAsAFullTrack() {
        parseStream(JSONObject("""{"url":"https://example.org/a","freeTrialInfo":{"start":0,"end":45}}"""))
    }

    @Test fun detectsServerDowngradeAndLosslessContainer() {
        val body = JSONObject("""{"url":"http://example.org/t","type":"mp3","level":"exhigh","freeTrialInfo":null}""")
        assertEquals("exhigh", parseStream(body)!!.actualQuality)
        assertEquals("https://example.org/t", parseStream(body)!!.url)
        body.put("level", "hires")
        assertEquals("MP3", parseStream(body)!!.actualQuality)
        body.put("type", "flac")
        assertEquals("hires", parseStream(body)!!.actualQuality)
    }
}
