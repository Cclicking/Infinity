package moe.megurine.music.music.service

import kotlinx.coroutines.flow.Flow
import moe.megurine.music.music.Song
import moe.megurine.music.music.lyrics.LyricResult

internal data class MusicAccount(val id: Long, val nickname: String, val avatar: String = "")

internal sealed interface Session {
    data object SignedOut : Session
    data object Expired : Session
    data class Active(val account: MusicAccount) : Session
}

internal sealed interface LoginEvent {
    class Scan(val content: String) : LoginEvent
    data object Confirm : LoginEvent
    data object Expired : LoginEvent
    data class Success(val account: MusicAccount) : LoginEvent
}

/** Native services own their credentials. Neither UI nor plugins receive a session token. */
internal interface NativeMusicService {
    val id: String
    val catalog: MusicCatalog? get() = null
    suspend fun refresh(): Session
    fun login(): Flow<LoginEvent>
    suspend fun signOut()
}

// Only services that implement catalog operations can participate in playback.
internal interface MusicCatalog {
    suspend fun search(query: String, page: Int): List<Song>
    suspend fun resolve(song: Song, quality: String): NativeStream?
    suspend fun lyrics(song: Song): LyricResult?
}

internal data class NativeStream(
    val url: String,
    val actualQuality: String,
    val expiresAtMillis: Long?,
    val previewMillis: LongRange? = null,
)
