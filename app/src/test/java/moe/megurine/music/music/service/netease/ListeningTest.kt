package moe.megurine.music.music.service.netease

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ListeningTest {
    @Test fun pauseAndSeekDoNotCountAsListening() {
        val events = mutableListOf<Pair<Long, Long?>>()
        val meter = Listening { id, time, _ -> events.add(id to time) }
        meter.update(8, false, 0, 1)
        meter.update(8, true, 100, 1)
        meter.update(8, false, 3100, 1)
        meter.update(8, true, 103100, 1)
        meter.update(8, true, 104100, 1)
        meter.update(null, false, 105600, 1)
        assertEquals(listOf(8L to null, 8L to 5L), events)
    }

    @Test fun repeatStartsANewSessionAndLogoutDropsPendingTime() {
        val events = mutableListOf<Long?>()
        val meter = Listening { _, time, _ -> events.add(time) }
        meter.update(1, true, 0, 0)
        meter.update(1, true, 3000, 0, true)
        meter.update(null, false, 8000, 1)
        assertEquals(listOf(null, 3L, null), events)
    }

    @Test fun lyricTracksStaySeparate() {
        val lyrics = parseLyrics(JSONObject("""{"lrc":{"lyric":"原文"},"tlyric":{"lyric":"译文"},"romalrc":{"lyric":"roman"}}"""))!!
        assertEquals("原文", lyrics.lyric)
        assertEquals("译文", lyrics.translation)
        assertEquals("roman", lyrics.roman)
        assertNull(parseLyrics(JSONObject()))
    }

    @Test fun fmAndDailySupportDifferentShapes() {
        val fm = recommendationSongs(JSONObject("""{"data":[{"song":{"id":7}},{"id":7},{"id":9}]}"""))
        val daily = recommendationSongs(JSONObject("""{"data":{"dailySongs":[{"id":7},{"id":9}]}}"""))
        assertEquals(listOf("ncm:7","ncm:9"), fm.map { it.id })
        assertEquals(fm, daily)
    }
}
