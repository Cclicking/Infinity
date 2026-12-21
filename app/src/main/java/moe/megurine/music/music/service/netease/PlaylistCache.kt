package moe.megurine.music.music.service.netease

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Only playlist metadata is stored, never audio URLs or credentials. */
internal class PlaylistCache<T>(
    private val directory: File,
    private val capacity: Int,
    private val maxBytes: Long,
    private val encode: (T) -> String,
    private val decode: (String) -> T,
) {
    private val locks = Array(8) { Mutex() }
    private var version = 0L

    @Synchronized fun clear() {
        version++
        directory.listFiles()?.forEach { it.delete() }
    }

    @Synchronized fun remove(key: String) {
        version++
        File(directory, "${key.replace(':', '_')}.json").delete()
    }

    private fun read(file: File): T? {
        if (!file.isFile || file.length() !in 1..maxBytes) return null
        return try {
            val value = decode(file.readText())
            file.setLastModified(System.currentTimeMillis())
            value
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    private fun write(file: File, value: T) {
        val temp = File(directory, "pending.tmp")
        try {
            val bytes = encode(value).encodeToByteArray()
            if (bytes.size > maxBytes) {
                file.delete()
                return
            }
            directory.mkdirs()
            temp.writeBytes(bytes)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            val files = directory.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
            var total = files.sumOf { it.length() }
            var count = files.size
            for (old in files) {
                if (count <= capacity && total <= maxBytes) break
                if (old == file) continue
                val size = old.length()
                if (old.delete()) {
                    total -= size
                    count--
                }
            }
        } catch (_: Exception) {
            // Cache writes are optional on low-storage devices.
        } finally {
            temp.delete()
        }
    }

    suspend fun get(key: String, refresh: Boolean = false, load: suspend () -> T): T = withContext(Dispatchers.IO) {
        require(key.matches(Regex("[a-z0-9:-]+")))
        val file = File(directory, "${key.replace(':', '_')}.json")
        locks[key.hashCode() and 7].withLock {
            val generation = synchronized(this@PlaylistCache) {
                if (!refresh) read(file)?.let { return@withLock it }
                version
            }
            val value = load()
            synchronized(this@PlaylistCache) {
                if (version == generation) write(file, value)
            }
            value
        }
    }
}
