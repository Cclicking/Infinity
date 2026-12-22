package moe.megurine.music.music.service.netease

import moe.megurine.music.music.AudioQuality
import moe.megurine.music.music.api.StreamApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import moe.megurine.music.music.NATIVE_NETEASE
import moe.megurine.music.music.Song
import moe.megurine.music.music.service.MusicCatalog
import moe.megurine.music.music.service.NativeStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

internal class NeteaseError(val reason: String) : IOException(reason)
internal data class CloudList(val id: Long, val name: String, val count: Int, val owner: Long, val subscribed: Boolean, val cover: String, val creator: String)
internal data class Membership(val label: String, val expires: Long = 0, val active: Boolean = false)
internal enum class NeteaseQuality(val key: String, val label: String) {
    Standard("standard", "标准"), Higher("higher", "较高"), High("exhigh", "极高"),
    Lossless("lossless", "无损"), HiRes("hires", "Hi-Res")
}

internal val AudioQuality.neteaseQuality: NeteaseQuality
    get() = when (this) {
        AudioQuality.STANDARD -> NeteaseQuality.Standard
        AudioQuality.HIGH -> NeteaseQuality.Higher
        AudioQuality.HIGHER -> NeteaseQuality.High
        AudioQuality.LOSSLESS -> NeteaseQuality.Lossless
        AudioQuality.HI_RES -> NeteaseQuality.HiRes
    }

internal fun membership(data: JSONObject, localTime: Long = System.currentTimeMillis()): Membership {
    val now = data.optLong("now", localTime)
    val entries = listOf("redplus" to "黑胶 SVIP", "associator" to "黑胶 VIP", "musicPackage" to "音乐包")
    val tiers = entries.map { (field, name) ->
        val expiry = data.optJSONObject(field)?.optLong("expireTime") ?: 0
        Membership(name, expiry, expiry > now)
    }
    return tiers.firstOrNull { it.active } ?: tiers.filter { it.expires > 0 }.maxByOrNull { it.expires }
        ?: Membership(if (entries.any { data.has(it.first) }) "普通用户" else "会员状态未知")
}

internal fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }
internal fun parseLyrics(body: JSONObject): moe.megurine.music.music.lyrics.LyricResult? {
    fun line(key: String) = body.optJSONObject(key)?.optString("lyric").orEmpty()
    val original = line("lrc").ifBlank { line("yrc") }
    if (original.isBlank()) return null
    return moe.megurine.music.music.lyrics.LyricResult(original, line("tlyric"), line("romalrc"))
}

internal fun recommendationSongs(body: JSONObject): List<Song> {
    val rows = body.optJSONObject("data")?.optJSONArray("dailySongs") ?: body.optJSONArray("recommend")
        ?: body.optJSONArray("data") ?: return emptyList()
    return rows.objects().mapNotNull { nativeSong(it.optJSONObject("song") ?: it) }.distinctBy { it.id }
}

internal fun nativeSong(json: JSONObject): Song? {
    val id = json.optLong("id").takeIf { it > 0 }?.toString() ?: return null
    val album = json.optJSONObject("al") ?: json.optJSONObject("album") ?: JSONObject()
    val artists = (json.optJSONArray("ar") ?: json.optJSONArray("artists"))?.objects().orEmpty()
    return Song(
        id = "ncm:$id", source = NATIVE_NETEASE, name = json.optString("name"),
        artists = artists.map { it.optString("name") }, artistIds = artists.map { it.optString("id") },
        album = album.optString("name"), albumId = album.optString("id"), picId = album.optString("picId"),
        cover = album.optString("picUrl").replaceFirst("http://", "https://"),
        lyricId = id, durationMs = json.optLong("dt", json.optLong("duration")),
    )
}

internal fun parseStream(item: JSONObject): NativeStream? {
    if (item.optInt("code", 200) != 200 || item.isNull("url")) return null
    val url = item.optString("url").replaceFirst("http://", "https://")
    if (!url.startsWith("https://")) return null
    // Never pass a trial URL to the normal queue or offline cache.
    if (!item.isNull("freeTrialInfo")) throw NeteaseError("该歌曲仅支持试听，未播放完整音源")
    val expires = item.optLong("expi").takeIf { it in 1..86400 }?.let { System.currentTimeMillis() + it * 1000 }
    val level = item.optString("level", "")
    val type = item.optString("type").lowercase()
    val actual = if (level in listOf("lossless", "hires") && type !in listOf("flac", "alac")) {
        type.uppercase().ifBlank { "未知音质" }
    } else level.ifBlank { "未知音质" }
    return NativeStream(url, actual, expires)
}

internal fun createdPlaylistId(body: JSONObject): Long? =
    body.optLong("id").takeIf { it > 0 }
        ?: body.optJSONObject("playlist")?.optLong("id")?.takeIf { it > 0 }

internal fun parseComments(body: JSONObject, first: Boolean): moe.megurine.music.music.CommentPage {
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
    fun rows(key: String) = body.optJSONArray(key)?.objects().orEmpty().mapNotNull { row ->
        val text = row.optString("content").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val time = row.optLong("time")
        moe.megurine.music.music.SongComment(
            row.optJSONObject("user")?.optString("nickname").orEmpty(), text, time,
            if (time > 0) date.format(java.util.Date(time)) else "",
            row.optInt("likedCount"), row.optLong("commentId"), key == "hotComments",
            row.optJSONObject("ipLocation")?.optString("location").orEmpty(),
        )
    }
    val recent = rows("comments")
    val all = if (first) rows("hotComments") + recent else recent
    return moe.megurine.music.music.CommentPage(all.distinctBy { it.commentId.takeIf { id -> id > 0 } ?: it },
        endReached = recent.isEmpty() || !body.optBoolean("more"))
}

internal fun discoveryItems(rows: JSONArray?): List<StreamApi.RankingItem> =
    rows?.objects().orEmpty().mapNotNull { row ->
        val id = row.optLong("id").takeIf { it > 0 } ?: return@mapNotNull null
        val name = row.optString("name").trim().ifBlank { return@mapNotNull null }
        val cover = row.optString("coverImgUrl").ifBlank { row.optString("picUrl") }
        StreamApi.RankingItem("ncm:list:$id", name, cover.replaceFirst("http://", "https://"))
    }.distinctBy { it.id }

internal class NeteaseCatalog(private val service: NeteaseService) : MusicCatalog {
    suspend fun recommendations(loggedIn: Boolean): List<StreamApi.RankingItem> {
        if (loggedIn) {
            val personal = try {
                discoveryItems(service.web("v1/discovery/recommend/resource", emptyMap()).optJSONArray("recommend"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (personal.isNotEmpty()) return personal
        }
        val body = service.web("personalized/playlist", mapOf("limit" to 60, "total" to true, "n" to 1000))
        return discoveryItems(body.optJSONArray("result"))
    }

    suspend fun charts() = discoveryItems(service.web("toplist", emptyMap()).optJSONArray("list"))

    suspend fun comments(song: Song, page: Int): moe.megurine.music.music.CommentPage {
        val id = song.lyricId.toLong()
        return parseComments(service.web("v1/resource/comments/R_SO_4_$id",
            mapOf("rid" to "R_SO_4_$id", "offset" to (page - 1) * 20, "limit" to 20, "total" to (page == 1))), page == 1)
    }

    suspend fun downloadUrl(song: Song, quality: AudioQuality): String {
        val id = song.lyricId.toLong()
        val body = service.api("song/enhance/download/url/v1", mapOf("id" to id.toString(),
            "level" to quality.neteaseQuality.key, "encodeType" to "flac"), media = true)
        val data = body.optJSONObject("data") ?: body.optJSONArray("data")?.optJSONObject(0)
        if (data == null || data.optLong("id", id) != id)
            throw NeteaseError("当前账号无法下载该音质")
        return parseStream(data)?.url ?: throw NeteaseError("当前账号无下载权限或该音质不可用")
    }

    suspend fun trackIdsForPlaylist(songs: List<Song>): List<Long> = songs.map { song ->
        val entry = if (song.isNeteaseNative) song else StreamApi.entrySong(song)
        StreamApi.matchInPlugin(NATIVE_NETEASE, entry)?.lyricId?.toLongOrNull()
            ?: throw NeteaseError("网易云未匹配到「${song.name}」，未添加")
    }.distinct()

    suspend fun createPlaylist(name: String, owner: Long): CloudList {
        require(name.isNotBlank())
        if (service.playlistOwner() != owner) throw NeteaseError("账号已切换，请重试")
        val body = service.api("playlist/create", mapOf("name" to name.trim(), "privacy" to "10",
            "type" to "NORMAL", "subType" to "NORMAL"))
        refreshLists()
        val id = createdPlaylistId(body) ?: throw NeteaseError("未能确认创建结果，请先刷新网易云歌单")
        return CloudList(id, name.trim(), 0, owner, false, "", "")
    }

    suspend fun addTracks(list: CloudList, ids: List<Long>) {
        if (service.playlistOwner() != list.owner || ids.isEmpty()) throw NeteaseError("请检查歌单所属账号")
        val body = service.api("playlist/manipulate/tracks", mapOf("op" to "add", "pid" to list.id.toString(),
            "trackIds" to JSONArray(ids.distinct()).toString(), "imme" to "true"))
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            tracksCache.remove("list:${list.id}")
            pages.clear()
        }
        if ((body.optJSONObject("data")?.optInt("code", 200) ?: 200) != 200)
            throw NeteaseError("添加失败，请检查歌曲是否已在歌单中")
        val saved = tracks(list.id, true).map { it.lyricId }.toSet()
        if (!ids.all { it.toString() in saved }) throw NeteaseError("未能确认全部歌曲已加入，请刷新歌单")
    }

    suspend fun vip(uid: Long) = membership(service.web("music-vip-membership/client/vip/info",
        mapOf("userId" to uid)).getJSONObject("data"))

    private suspend fun find(query: String, page: Int, type: Int) = service.web("cloudsearch/pc",
        mapOf("s" to query.trim(), "type" to type, "limit" to 30, "offset" to page * 30))
        .getJSONObject("result")

    override suspend fun search(query: String, page: Int): List<Song> =
        find(query, page, 1).optJSONArray("songs")?.objects().orEmpty().mapNotNull(::nativeSong)

    suspend fun artists(query: String) = find(query, 0, 100).optJSONArray("artists")?.objects().orEmpty().map {
        StreamApi.SearchArtist(it.getLong("id").toString(), it.getString("name"), it.optString("picUrl"), it.optInt("musicSize"))
    }

    private fun albumRow(item: JSONObject) = StreamApi.SearchAlbum(
        item.getLong("id").toString(), item.getString("name"), item.optJSONObject("artist")?.optString("name").orEmpty(),
        item.optString("picUrl"), item.optInt("size"),
    )

    suspend fun albums(query: String) = find(query, 0, 10).optJSONArray("albums")?.objects().orEmpty().map(::albumRow)

    suspend fun album(rawId: String, name: String, artist: String): StreamApi.AlbumInfo {
        val id = rawId.takeIf { (it.toLongOrNull() ?: 0) > 0 }
            ?: albums("$name $artist").firstOrNull { it.name == name && (artist.isBlank() || it.artist == artist) }?.id
            ?: throw NeteaseError("未找到对应专辑")
        val body = service.web("v1/album/${id.toLong()}", emptyMap())
        val data = body.getJSONObject("album")
        val album = albumRow(data)
        return StreamApi.AlbumInfo(id, album.name, album.cover, album.artist, year(data),
            body.getJSONArray("songs").objects().mapNotNull(::nativeSong), data.optString("description"))
    }

    private fun year(item: JSONObject) = item.optLong("publishTime").takeIf { it > 0 }?.let {
        java.text.SimpleDateFormat("yyyy", java.util.Locale.CHINA).format(java.util.Date(it))
    }.orEmpty()

    suspend fun artist(rawId: String, name: String): StreamApi.ArtistInfo {
        val id = rawId.takeIf { (it.toLongOrNull() ?: 0) > 0 }
            ?: artists(name).firstOrNull { it.name == name }?.id ?: throw NeteaseError("未找到对应歌手")
        val body = try {
            service.web("v1/artist/${id.toLong()}", emptyMap())
        } catch (_: java.io.IOException) {
            service.api("v1/artist/detail", mapOf("id" to id)).getJSONObject("data")
        }
        val item = body.getJSONObject("artist")
        return StreamApi.ArtistInfo(id, item.getString("name"), item.optString("picUrl", item.optString("cover")), item.optString("briefDesc"),
            item.optInt("musicSize"), item.optInt("albumSize"),
            body.optJSONArray("hotSongs")?.objects().orEmpty().mapNotNull(::nativeSong))
    }

    suspend fun artistAlbums(id: String, page: Int): Pair<List<StreamApi.ArtistAlbum>, Boolean> {
        val body = service.web("artist/albums/${id.toLong()}", mapOf("limit" to 30, "offset" to (page - 1).coerceAtLeast(0) * 30))
        return body.getJSONArray("hotAlbums").objects().map {
            val album = albumRow(it)
            StreamApi.ArtistAlbum(album.id, album.name, album.cover, year(it), album.size, album.artist)
        } to body.optBoolean("more")
    }

    private fun lists(array: JSONArray?) = array?.objects().orEmpty().mapNotNull {
        val id = it.optLong("id").takeIf { v -> v > 0 } ?: return@mapNotNull null
        CloudList(id, it.optString("name"), it.optInt("trackCount"),
            it.optLong("userId", it.optJSONObject("creator")?.optLong("userId") ?: 0), it.optBoolean("subscribed"),
            it.optString("coverImgUrl").replaceFirst("http://", "https://"),
            it.optJSONObject("creator")?.optString("nickname").orEmpty())
    }

    suspend fun searchLists(query: String, page: Int) = lists(find(query, page, 1000).optJSONArray("playlists"))

    suspend fun playlists(uid: Long, page: Int) = pages.get("$uid:$page") { lists(service.api("user/playlist",
        mapOf("uid" to "$uid", "limit" to "30", "offset" to (page * 30).toString(),
            "includeVideo" to "false")).getJSONArray("playlist")) }

    suspend fun refreshLists() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { pages.clear() }

    suspend fun tracks(id: Long, refresh: Boolean = false): List<Song> = detail(id, refresh).songs

    data class Detail(val songs: List<Song>, val owner: Long = 0, val subscribed: Boolean = false)

    suspend fun detail(id: Long, refresh: Boolean = false): Detail = tracksCache.get("list:$id", refresh) { fetchTracks(id) }

    private suspend fun fetchTracks(id: Long): Detail {
        val list = service.api("v6/playlist/detail", mapOf("id" to "$id", "n" to "1000", "s" to "0"))
            .getJSONObject("playlist")
        val songs = list.optJSONArray("tracks")?.objects().orEmpty().mapNotNull(::nativeSong)
        val ids = list.optJSONArray("trackIds")?.objects().orEmpty().map { it.getLong("id") }
        fun result(rows: List<Song>) = Detail(rows, list.optLong("userId"), list.optBoolean("subscribed"))
        if (ids.isEmpty()) return result(songs)
        val byId = songs.associateBy { it.lyricId.toLong() }.toMutableMap()
        for (batch in ids.filterNot(byId::containsKey).chunked(300)) {
            val items = JSONArray()
            batch.forEach { items.put(JSONObject().put("id", it)) }
            service.api("v3/song/detail", mapOf("c" to items.toString(), "ids" to JSONArray(batch).toString()))
                .getJSONArray("songs").objects().mapNotNull(::nativeSong).forEach { byId[it.lyricId.toLong()] = it }
        }
        return result(ids.mapNotNull(byId::get))
    }

    suspend fun subscribe(id: Long, enable: Boolean) {
        service.api(if (enable) "playlist/subscribe" else "playlist/unsubscribe", mapOf("id" to "$id"))
        refreshLists()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { tracksCache.remove("list:$id") }
        val updated = service.api("v6/playlist/detail", mapOf("id" to "$id", "n" to "1", "s" to "0"))
            .getJSONObject("playlist")
        if (!updated.has("subscribed") || updated.optBoolean("subscribed") != enable) {
            throw NeteaseError("网易云尚未确认歌单收藏状态，请稍后刷新")
        }
    }

    suspend fun liked(uid: Long): Set<Long> {
        val mine = service.api("user/playlist", mapOf("uid" to "$uid", "limit" to "200", "offset" to "0"))
            .getJSONArray("playlist").objects()
        val list = mine.firstOrNull { it.optInt("specialType") == 5 && it.optLong("userId") == uid }
            ?: throw NeteaseError("未找到当前账号的「我喜欢的音乐」歌单")
        val ids = service.api("v6/playlist/detail", mapOf("id" to list.getLong("id").toString(), "n" to "1000", "s" to "0"))
            .getJSONObject("playlist").getJSONArray("trackIds")
        return ids.objects().map { it.getLong("id") }.toSet()
    }

    suspend fun like(uid: Long, id: Long, enable: Boolean): Set<Long> {
        service.web("radio/like", mapOf("trackId" to id, "like" to enable, "time" to 0, "alg" to "itembased"))
        val result = liked(uid)
        if ((id in result) != enable) throw NeteaseError("网易云尚未确认收藏状态，请稍后刷新")
        return result
    }

    override suspend fun resolve(song: Song, quality: String): NativeStream? {
        require(song.isNeteaseNative)
        return stream(song.id, NeteaseQuality.entries.first { it.key == quality })
    }

    suspend fun stream(id: String, requested: NeteaseQuality): NativeStream {
        require(id.startsWith("ncm:"))
        val number = id.removePrefix("ncm:").toLong()
        val epoch = generation.get()
        actual.update { it - id }
        var trial: NeteaseError? = null
        for (level in NeteaseQuality.entries.take(requested.ordinal + 1).asReversed()) {
            val body = service.api("song/enhance/player/url/v1", mapOf("ids" to "[$number]",
                "level" to level.key, "encodeType" to "flac"), media = true)
            if (generation.get() != epoch) throw NeteaseError("账号已切换，请重新播放")
            val item = body.getJSONArray("data").optJSONObject(0) ?: break
            if (item.optLong("id", number) != number) throw NeteaseError("歌曲信息不匹配")
            val result = try {
                parseStream(item)
            } catch (e: NeteaseError) {
                trial = e
                null
            } ?: continue
            val label = NeteaseQuality.entries.find { it.key == result.actualQuality }?.label ?: result.actualQuality
            actual.update { it.toList().takeLast(15).toMap() + (id to label) }
            return result
        }
        throw trial ?: NeteaseError("当前账号无完整播放权限或歌曲不可用")
    }

    override suspend fun lyrics(song: Song): moe.megurine.music.music.lyrics.LyricResult? {
        require(song.isNeteaseNative)
        val json = service.web("song/lyric", mapOf("id" to song.lyricId.toLong(), "lv" to -1, "tv" to -1, "rv" to -1))
        return parseLyrics(json)
    }

    private suspend fun requireLogin() {
        if (service.refresh() !is moe.megurine.music.music.service.Session.Active)
            throw NeteaseError("请先在在线音源中登录网易云账号")
    }

    suspend fun daily(refresh: Boolean = false): List<Song> = tracksCache.get("daily:${java.time.LocalDate.now()}", refresh) { Detail(fetchDaily()) }.songs

    private suspend fun fetchDaily(): List<Song> {
        requireLogin()
        return recommendationSongs(service.api("v2/discovery/recommend/songs", emptyMap()))
    }

    suspend fun fm(): List<Song> {
        requireLogin()
        return recommendationSongs(service.api("v1/radio/get", emptyMap()))
    }

    suspend fun recent(): List<Song> {
        requireLogin()
        val data = service.web("play-record/song/list", mapOf("limit" to 100)).getJSONObject("data")
        return data.getJSONArray("list").objects().mapNotNull { it.optJSONObject("data")?.let(::nativeSong) }
    }

    companion object {
        private val root by lazy { moe.megurine.music.MegurineApp.instance.cacheDir }
        private val tracksCache by lazy {
            PlaylistCache<Detail>(root.resolve("netease-tracks"), 8, 16L * 1024 * 1024,
                { JSONObject().put("owner", it.owner).put("subscribed", it.subscribed)
                    .put("songs", moe.megurine.music.music.store.encodeSongs(it.songs)).toString() },
                { raw ->
                    val obj = JSONObject(raw)
                    val data = moe.megurine.music.music.store.decodeSongsChecked(obj.getString("songs"))
                    require(!data.failed)
                    Detail(data.items, obj.getLong("owner"), obj.getBoolean("subscribed"))
                })
        }
        private val pages by lazy {
            PlaylistCache<List<CloudList>>(root.resolve("netease-lists"), 8, 1024L * 1024,
                { rows -> JSONArray().apply {
                    rows.forEach { row -> put(JSONObject().put("id", row.id).put("name", row.name)
                        .put("count", row.count).put("owner", row.owner).put("subscribed", row.subscribed)
                        .put("cover", row.cover).put("creator", row.creator)) }
                }.toString() },
                { raw -> JSONArray(raw).objects().map {
                    CloudList(it.getLong("id"), it.getString("name"), it.getInt("count"), it.getLong("owner"),
                        it.getBoolean("subscribed"), it.getString("cover"), it.getString("creator"))
                } })
        }
        fun clearDisk() {
            tracksCache.clear()
            pages.clear()
        }
        private val generation = java.util.concurrent.atomic.AtomicLong()
        val actual = MutableStateFlow<Map<String, String>>(emptyMap())
        fun reset() {
            generation.incrementAndGet()
            actual.value = emptyMap()
        }
    }
}
