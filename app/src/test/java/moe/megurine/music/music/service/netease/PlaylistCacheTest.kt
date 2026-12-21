package moe.megurine.music.music.service.netease

import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*

class PlaylistCacheTest {
    @get:Rule val temp = TemporaryFolder()
    private fun cache(bytes: Long = 1024) = PlaylistCache<Int>(temp.root, 2, bytes, { it.toString() }, { it.toInt() })

    @Test fun survivesRecreationAndFailedRefresh() = runBlocking {
        cache().get("list:1") { 1 }
        val c = cache()
        assertEquals(1, c.get("list:1") { error("network") })
        assertTrue(runCatching { c.get("list:1", true) { error("offline") } }.isFailure)
        assertEquals(1, c.get("list:1") { 2 })
        c.get("list:1", true) { 3 }
        assertEquals(3, cache().get("list:1") { 4 })
        c.clear()
        assertEquals(4, cache().get("list:1") { 4 })
    }

    @Test fun evictsLeastRecentlyOpened() = runBlocking {
        val c = cache()
        c.get("a") { 1 }
        c.get("b") { 2 }
        temp.root.resolve("a.json").setLastModified(1000)
        temp.root.resolve("b.json").setLastModified(2000)
        c.get("a") { error("miss") }
        c.get("c") { 3 }
        assertFalse(temp.root.resolve("b.json").exists())
        assertEquals(1, c.get("a") { 4 })
    }

    @Test fun boundsBytesAndRecoversCorruption() = runBlocking {
        val c = cache(3)
        c.get("a") { 11 }
        c.get("b") { 22 }
        assertEquals(1, temp.root.listFiles()!!.size)
        temp.root.resolve("b.json").writeText("?")
        assertEquals(23, c.get("b") { 23 })
        c.get("b", true) { 1234 }
        assertFalse(temp.root.resolve("b.json").exists())
    }
}
