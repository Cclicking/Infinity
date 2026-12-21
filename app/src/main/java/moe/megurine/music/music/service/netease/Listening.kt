package moe.megurine.music.music.service.netease

import org.json.JSONArray
import org.json.JSONObject

internal class Listening(private val send: (Long, Long?, Long) -> Unit) {
    private var track: Long? = null
    private var since: Long? = null
    private var elapsed = 0L
    private var account = 0L

    fun update(id: Long?, playing: Boolean, now: Long, epoch: Long, transition: Boolean = false) {
        since?.let { elapsed += (now - it).coerceAtLeast(0) }
        since = null
        if (transition || track != id || account != epoch) {
            track?.let { if (elapsed >= 1000 && account == epoch) send(it, elapsed / 1000, account) }
            track = null
            elapsed = 0
        }
        if (playing && id != null) {
            if (track == null) {
                track = id
                account = epoch
                send(id, null, epoch)
            }
            since = now
        }
    }
}

internal fun listeningLog(id: Long, seconds: Long?): String {
    val fields = JSONObject().put("id", id).put("type", "song").put("mainsite", "1")
        .put("mainsiteWeb", "1").put("content", "id=")
    if (seconds != null) fields.put("time", seconds).put("end", "playend")
        .put("source", "list").put("sourceId", "").put("download", 0)
    return JSONArray().put(JSONObject().put("action", if (seconds == null) "startplay" else "play")
        .put("json", fields)).toString()
}
