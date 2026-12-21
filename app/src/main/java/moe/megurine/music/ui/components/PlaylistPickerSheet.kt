package moe.megurine.music.ui.components
import moe.megurine.music.ui.actions.LocalAppActions
import android.content.ClipData
import android.content.ClipboardManager
import moe.megurine.music.ui.screens.toCard
import moe.megurine.music.ui.screens.cloudRevision
import moe.megurine.music.ui.screens.rememberCloudPage
import moe.megurine.music.music.service.netease.NeteaseError
import android.content.Context
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.megurine.music.R
import moe.megurine.music.music.Playlist
import moe.megurine.music.music.Song
import moe.megurine.music.music.api.MetadataEditBridge
import moe.megurine.music.music.playback.MiPlayAudioManager
import moe.megurine.music.music.plugin.MusicFreePlatforms
import moe.megurine.music.music.plugin.MusicFreePluginStore
import moe.megurine.music.music.store.CoverLoader
import moe.megurine.music.music.store.CoverSize
import moe.megurine.music.music.store.LocalIsWideScreen
import moe.megurine.music.music.store.NetCover
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.glassSurfaceMaterial
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import moe.megurine.music.ui.screens.LibraryEmptyState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Album2
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Item
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.NewWindow
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.OverseasMusic
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.ReplyAll
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.SoundWave
import top.yukonga.miuix.kmp.icon.symbol.StereoSpeaker
import top.yukonga.miuix.kmp.icon.symbol.Stopwatch
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical


@Composable
internal fun PlaylistTabs(
    cloud: Boolean,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    modifier: Modifier,
    onSelect: (Boolean) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val advanced = moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled.current
    val background = backdrop ?: top.yukonga.miuix.kmp.blur.rememberLayerBackdrop(backgroundColor = scheme.surfaceContainer)
    top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow(
        tabs = listOf("网易云歌单", "本地歌单"),
        selectedIndex = if (cloud) 0 else 1,
        onSelect = { onSelect(it == 0) },
        backdrop = background,
        surfaceAlpha = if (advanced && backdrop != null) 1f else 0f,
        trackColor = scheme.onSurface.copy(alpha = 0.06f),
        modifier = modifier,
    )
}

@Composable
fun PlaylistPickerSheet(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onPick: (List<Song>, Playlist) -> Unit,
    onCreateNew: (List<Song>, Boolean) -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
) {
    val appActions = LocalAppActions.current
    var lastSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    if (songs.isNotEmpty()) lastSongs = songs
    val list by appActions.library.playlists.collectAsStateWithLifecycle()
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pages by remember(lastSongs) { mutableStateOf(1) }
    var adding by remember { mutableStateOf(false) }
    val cloud = if (lastSongs.isNotEmpty()) rememberCloudPage(pages) else null
    val owned = cloud?.lists.orEmpty().filter { it.owner == cloud?.uid }.associateBy { "ncm:list:${it.id}" }
    val online = owned.values.map { it.toCard() }

    var selected by remember(lastSongs.isNotEmpty()) { mutableStateOf<Boolean?>(null) }
    val showCloud = selected ?: (cloud?.uid != null || cloud?.loading == true || cloud?.error == true)
    val cloudScroll = rememberScrollState()
    val localScroll = rememberScrollState()
    PickerSheet(
        backdrop = backdrop,
        scrollState = if (showCloud) cloudScroll else localScroll,
        headerBottomContent = {
            PlaylistTabs(showCloud, backdrop, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                selected = it
            }
        },
        visible = songs.isNotEmpty(),
        title = "加入歌单",
        onDismissFinished = { if (songs.isEmpty()) lastSongs = emptyList() },
        onDismiss = onDismiss,
        contentPadding = PaddingValues(vertical = 8.dp),
        endAction = {
            TopBarGlassAction(
                imageVector = MiuixIcons.Symbol.Add.toTopBarVector(),
                description = "新建歌单",
                onClick = {
                    onCreateNew(lastSongs, showCloud)
                    onDismiss()
                },
            )
        },
    ) {
        val target = lastSongs
        AnimatedContent(
            targetState = showCloud,
            transitionSpec = {
                val direction = if (targetState) -1 else 1
                (androidx.compose.animation.slideInHorizontally(tween(260)) { direction * it / 5 } + fadeIn(tween(220)))
                    .togetherWith(androidx.compose.animation.slideOutHorizontally(tween(220)) { -direction * it / 5 } + fadeOut(tween(160)))
            },
            label = "playlistSource",
        ) { isCloud ->
            Column(Modifier.fillMaxWidth()) {
                val rows = if (isCloud) online else list
                if (rows.isEmpty() && (!isCloud || (cloud?.loading != true && cloud?.error != true && cloud?.hasMore != true))) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        LibraryEmptyState(
                            icon = MiuixIcons.Symbol.Item.toImageVector(),
                            text = when {
                                !isCloud -> "暂无本地歌单"
                                cloud?.uid == null -> "请先登录网易云账号"
                                else -> "暂无可编辑的网易云歌单"
                            },
                        )
                    }
                }
                rows.forEach { playlist ->
                    val remote = if (isCloud) owned[playlist.id] else null
                    val cover = remember(playlist.cover, playlist.songs) {
                        playlist.cover.ifBlank {
                            playlist.songs.firstOrNull()?.let {
                                appActions.stream.coverUrl(it, CoverSize.SMALL.request)
                            }.orEmpty()
                        }.ifBlank { null }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = !adding,
                            ) {
                                if (remote == null) {
                                    onPick(target, playlist)
                                    onDismiss()
                                } else {
                                    adding = true
                                    onDismiss()
                                    Toast.makeText(context, "正在加入网易云歌单…", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        val message = try {
                                            val api = moe.megurine.music.music.api.StreamApi
                                            val ids = api.netease.catalog.trackIdsForPlaylist(target)
                                            api.netease.catalog.addTracks(remote, ids)
                                            "已加入网易云歌单「${remote.name}」"
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: NeteaseError) {
                                            e.reason
                                        } catch (_: Exception) {
                                            "添加失败，请检查网络或登录状态"
                                        } finally {
                                            adding = false
                                            cloudRevision.value++
                                        }
                                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (cover != null) {
                            NetCover(
                                url = cover,
                                modifier = Modifier.size(44.dp),
                                corner = 6.dp,
                                maxSize = CoverSize.SMALL.decode,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(scheme.surfaceContainerHighest),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = playlist.name,
                                color = scheme.onSurface,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${remote?.count ?: playlist.songs.size} 首歌曲",
                                color = scheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (isCloud) when {
                    cloud?.loading == true -> Text("正在加载网易云歌单…", modifier = Modifier.padding(16.dp))
                    cloud?.error == true -> top.yukonga.miuix.kmp.basic.TextButton(
                        text = "重新加载网易云歌单", onClick = { pages = 1; cloudRevision.value++ })
                    cloud?.hasMore == true -> top.yukonga.miuix.kmp.basic.TextButton(
                        text = "更多网易云歌单", onClick = { pages++ })
                    else -> Unit
                }
            }
        }
    }
}
