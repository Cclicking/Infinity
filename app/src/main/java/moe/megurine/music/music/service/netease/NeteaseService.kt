package moe.megurine.music.music.service.netease

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import moe.megurine.music.music.service.*
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

internal fun parseAccount(json: JSONObject): Session {
    if (json.optInt("code") == 301) return Session.Expired
    if (json.optInt("code") != 200) throw IOException()
    if (json.has("account") && json.isNull("account")) return Session.Expired
    val id = json.getJSONObject("account").getLong("id")
    if (id <= 0) throw IOException()
    val name = json.optJSONObject("profile")?.optString("nickname").orEmpty()
    val avatar = json.optJSONObject("profile")?.optString("avatarUrl").orEmpty().replaceFirst("http://", "https://")
    return Session.Active(MusicAccount(id, name.ifBlank { "网易云用户" }, avatar))
}

internal class NeteaseService(context: Context) : NativeMusicService {
    override val id = moe.megurine.music.music.NATIVE_NETEASE
    override val catalog = NeteaseCatalog(this)
    private val store = SessionStore(context)
    private val prefs = context.getSharedPreferences("netease_device", Context.MODE_PRIVATE)
    internal val cacheOwner: Long get() = prefs.getLong("owner", 0L)
    private val deviceId by lazy {
        prefs.getString("id", null) ?: UUID.randomUUID().toString().replace("-", "").also {
            prefs.edit().putString("id", it).apply()
        }
    }

    override suspend fun refresh() = withContext(Dispatchers.IO) {
        val generation = epoch.get()
        val state = store.read()?.let { account(it) } ?: Session.SignedOut
        synchronized(epoch) {
            if (generation == epoch.get()) {
                val uid = (state as? Session.Active)?.account?.id ?: 0L
                if (uid != prefs.getLong("owner", 0L)) changeOwner(uid)
            }
        }
        state
    }

    private fun changeOwner(uid: Long) {
        epoch.incrementAndGet()
        NeteaseCatalog.clearDisk()
        prefs.edit().putLong("owner", uid).apply()
    }

    suspend fun playlistOwner(): Long? = withContext(Dispatchers.IO) {
        if (store.read() == null) return@withContext null
        prefs.getLong("owner", 0L).takeIf { it > 0 } ?: (refresh() as? Session.Active)?.account?.id
    }

    override suspend fun signOut() = withContext(Dispatchers.IO) {
        synchronized(epoch) {
            store.clear()
            changeOwner(0)
        }
    }

    override fun login(): Flow<LoginEvent> = flow {
        val protocol = QrLoginProtocol
        val key = qrRequest(protocol.UNIKEY_PATH, protocol.unikeyFields()) { body, _ ->
            if (body.optInt("code") != 200) throw IOException()
            body.getString("unikey").also { require(it.isNotBlank()) }
        }
        emit(LoginEvent.Scan(protocol.qrContent(key)))
        var scanned = false
        repeat(90) {
            delay(2000)
            val (code, cookie) = qrRequest(protocol.CLIENT_LOGIN_PATH, protocol.clientLoginFields(key)) { body, headers ->
                body.getInt("code") to protocol.sessionCookie(headers)
            }
            when (code) {
                800 -> return@flow emit(LoginEvent.Expired)
                801 -> Unit
                802 -> if (!scanned) {
                    scanned = true
                    emit(LoginEvent.Confirm)
                }
                803 -> {
                    if (cookie == null) throw IOException()
                    val active = account(cookie) as? Session.Active ?: throw IOException()
                    currentCoroutineContext().ensureActive()
                    synchronized(epoch) {
                        store.save(cookie)
                        changeOwner(active.account.id)
                    }
                    return@flow emit(LoginEvent.Success(active.account))
                }
                else -> throw IOException()
            }
        }
        emit(LoginEvent.Expired)
    }.flowOn(Dispatchers.IO)

    internal suspend fun api(path: String, fields: Map<String, Any>, media: Boolean = false): JSONObject =
        withContext(Dispatchers.IO) {
            val host = if (media) "interface3.music.163.com" else "interface.music.163.com"
            post("https://$host/eapi/$path", fields, store.read().orEmpty(), WEB_AGENT) { body, _ ->
                checkResponse(body)
            }
        }

    internal suspend fun web(path: String, fields: Map<String, Any>): JSONObject = withContext(Dispatchers.IO) {
        val cookie = store.read().orEmpty()
        val csrf = cookie.split("; ").firstOrNull { it.startsWith("__csrf=") }?.substringAfter('=').orEmpty()
        val payload = JSONObject(fields).put("csrf_token", csrf)
        val (params, key) = WeapiCrypto.encryptParams(payload.toString())
        val form = FormBody.Builder().add("params", params).add("encSecKey", key).build()
        val request = Request.Builder().url("https://music.163.com/weapi/$path")
            .header("Referer", "https://music.163.com/").header("User-Agent", WEB_AGENT)
            .header("Cookie", cookie).post(form).build()
        client.newCall(request).execute().use {
            if (!it.isSuccessful) throw IOException()
            checkResponse(JSONObject(it.body()!!.string()))
        }
    }

    private fun checkResponse(body: JSONObject): JSONObject {
        val code = body.optInt("code")
        if (code == 502 && body.optString("message").contains("存在")) throw NeteaseError("歌曲已在该歌单中")
        if (code != 200) throw NeteaseError(if (code == 301) "登录已失效，请重新扫码" else "网易云请求失败（$code）")
        return body
    }

    private fun account(cookie: String): Session =
        post("https://interface.music.163.com/eapi/w/nuser/account/get", emptyMap(), cookie, WEB_AGENT) { json, _ ->
            parseAccount(json)
        }

    private fun <T> qrRequest(path: String, fields: Map<String, Any>, parse: (JSONObject, List<String>) -> T): T {
        val header = QrLoginProtocol.pcHeader(deviceId, System.currentTimeMillis(), Random.nextInt(10000))
        return post("https://interfacepc.music.163.com/eapi/" + path.removePrefix("/api/"),
            QrLoginProtocol.envelope(fields, header), QrLoginProtocol.cookieHeader(header), PC_AGENT, parse)
    }

    private fun <T> post(
        url: String, fields: Map<String, Any>, cookie: String, agent: String,
        parse: (JSONObject, List<String>) -> T,
    ): T {
        val params = EapiCrypto.encryptParams(url, fields)
        val request = Request.Builder().url(url)
            .header("User-Agent", agent)
            .header("Referer", "https://music.163.com/")
            .header("Cookie", cookie)
            .post(FormBody.Builder().add("params", params).build()).build()
        return client.newCall(request).execute().use {
            if (!it.isSuccessful) throw IOException()
            parse(JSONObject(it.body()!!.string()), it.headers("Set-Cookie"))
        }
    }

    internal suspend fun report(id: Long, seconds: Long?, generation: Long) = withContext(Dispatchers.IO) {
        val cookie = store.read() ?: return@withContext
        if (epoch.get() != generation) return@withContext
        val header = linkedMapOf("os" to "android", "deviceId" to deviceId,
            "requestId" to "${System.currentTimeMillis()}_${Random.nextInt(1000, 10000)}")
        cookie.split("; ").forEach {
            val key = it.substringBefore('=')
            if (key in setOf("MUSIC_U", "__csrf", "MUSIC_A")) header[key] = it.substringAfter('=')
        }
        val fields = mapOf("logs" to listeningLog(id, seconds))
        post("https://clientlog.music.163.com/eapi/feedback/weblog",
            QrLoginProtocol.envelope(fields, header), cookie, "Infinity/Android") { body, _ ->
            checkResponse(body)
            Unit
        }
    }

    companion object {
        val epoch = java.util.concurrent.atomic.AtomicLong()
        val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(15, TimeUnit.SECONDS).build()
        const val WEB_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        const val PC_AGENT = "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/3.1.29.205117"
    }
}
