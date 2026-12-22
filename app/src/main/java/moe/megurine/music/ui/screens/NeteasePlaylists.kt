package moe.megurine.music.ui.screens

import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.megurine.music.music.Playlist
import moe.megurine.music.music.api.StreamApi
import moe.megurine.music.music.service.netease.CloudList
import moe.megurine.music.music.service.netease.NeteaseError
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val cloudRevision = MutableStateFlow(0)

internal fun CloudList.toCard() = Playlist("ncm:list:$id", name, emptyList(), createdAt = 0, cover = cover)

internal data class CloudPage(
    val lists: List<CloudList> = emptyList(),
    val uid: Long? = null,
    val loading: Boolean = true,
    val error: Boolean = false,
    val hasMore: Boolean = false,
)

@Composable
internal fun rememberCloudPage(pages: Int = 1): CloudPage {
    val revision by cloudRevision.collectAsStateWithLifecycle()
    var result by remember(revision) { mutableStateOf(CloudPage()) }
    LaunchedEffect(revision, pages) {
        val service = StreamApi.netease
        try {
            val uid = result.uid ?: service.playlistOwner()
            if (uid == null) {
                result = CloudPage(loading = false)
                return@LaunchedEffect
            }
            val page = result.lists.size / 30
            if (page >= pages) return@LaunchedEffect
            result = result.copy(loading = true, uid = uid)
            val next = service.catalog.playlists(uid, page)
            result = CloudPage((result.lists + next).distinctBy { it.id }, uid, loading = false,
                hasMore = next.size == 30 && next.any { row -> result.lists.none { it.id == row.id } })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            result = result.copy(loading = false, error = true)
        }
    }
    return result
}

@Composable
internal fun CloudSubscribe(id: Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saved by remember(id) { mutableStateOf<Boolean?>(null) }
    var working by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        try {
            val service = StreamApi.netease
            val uid = service.playlistOwner() ?: return@LaunchedEffect
            val data = service.catalog.detail(id)
            if (data.owner != uid) saved = data.subscribed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saved = null
        }
    }
    val subscribed = saved ?: return
    fun toggleSubscription() {
        if (!working) {
            working = true
            scope.launch {
                try {
                    StreamApi.netease.catalog.subscribe(id, !subscribed)
                    saved = !subscribed
                    cloudRevision.update { it + 1 }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, (e as? NeteaseError)?.reason ?: "未能确认收藏状态", Toast.LENGTH_SHORT).show()
                } finally {
                    working = false
                }
            }
        }
    }
    IconButton(
        onClick = ::toggleSubscription,
        minHeight = 35.dp,
        minWidth = 35.dp,
        backgroundColor = MiuixTheme.colorScheme.secondaryContainer,
    ) {
        FavoriteHeartIcon(
            liked = subscribed,
            contentDescription = if (subscribed) "取消网易云歌单收藏" else "收藏歌单到网易云",
            iconSize = 20.dp,
            unselectedTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
