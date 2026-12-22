package moe.megurine.music.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.megurine.music.music.service.*
import moe.megurine.music.music.service.netease.*
import moe.megurine.music.music.playback.PlaybackController
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.megurine.music.ui.actions.LocalAppActions
import top.yukonga.miuix.kmp.preference.SwitchPreference
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.store.NetCover
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class AccountAction { Idle, Refresh, Login, Logout }

@Composable
internal fun NeteaseSettingsScreen(onBack: () -> Unit, backdrop: LayerBackdrop) {
    val library = LocalAppActions.current.library
    val settings by library.settings.collectAsStateWithLifecycle()
    val app = LocalContext.current.applicationContext
    val service = remember(app) { NeteaseService(app) }
    var action by remember { mutableStateOf(AccountAction.Refresh) }
    var session by remember { mutableStateOf<Session?>(null) }
    var message by remember { mutableStateOf("") }
    var qr by remember { mutableStateOf<Bitmap?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }

    fun accountChanged() {
        PlaybackController.onNeteaseAccountChanged()
        cloudRevision.value++
    }

    LaunchedEffect(action) {
        val operation = action
        if (operation == AccountAction.Idle) return@LaunchedEffect
        qr = null
        confirmLogout = false
        try {
            when (operation) {
                AccountAction.Refresh -> {
                    message = "正在核对账号…"
                    session = service.refresh()
                    if (session == Session.Expired) accountChanged()
                    message = ""
                }
                AccountAction.Login -> {
                    message = "正在获取二维码…"
                    service.login().collect { event ->
                        when (event) {
                            is LoginEvent.Scan -> {
                                qr = withContext(Dispatchers.Default) { renderQr(event.content) }
                                message = "请用网易云音乐 App 扫码，确认登录的是本人账号"
                            }
                            LoginEvent.Confirm -> {
                                qr = null
                                message = "已扫码，请在网易云音乐中确认登录"
                            }
                            LoginEvent.Expired -> message = "二维码已过期，请重新扫码"
                            is LoginEvent.Success -> {
                                accountChanged()
                                session = Session.Active(event.account)
                                message = ""
                            }
                        }
                    }
                }
                AccountAction.Logout -> {
                    service.signOut()
                    accountChanged()
                    session = Session.SignedOut
                    message = ""
                }
                AccountAction.Idle -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = when (operation) {
                AccountAction.Login -> "登录未完成，请检查网络后重新扫码"
                AccountAction.Logout -> "清除本机会话失败，请重试"
                else -> "暂时无法核对账号，请稍后重试"
            }
        }
        qr = null
        action = AccountAction.Idle
    }

    val account = (session as? Session.Active)?.account
    var vip by remember { mutableStateOf<Membership?>(null) }

    LaunchedEffect(account, action) {
        if (action != AccountAction.Idle || account == null) return@LaunchedEffect
        vip = null
        vip = try {
            service.catalog.vip(account.id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Membership("会员状态暂不可用")
        }
    }
    DetailPage(
        title = "网易云服务",
        backdrop = backdrop,
        onBack = onBack,
        header = {},
    ) {
        item {
            Column(Modifier.padding(horizontal = 12.dp).padding(top = 16.dp)) {
                SettingsSection {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (action == AccountAction.Login) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                qr?.let { Image(it.asImageBitmap(), "网易云音乐登录二维码", Modifier.size(210.dp)) }
                                Text(message)
                                TextButton(text = "取消扫码", onClick = { action = AccountAction.Refresh })
                            }
                        } else if (confirmLogout) {
                            Text("退出当前网易云账号？", style = MiuixTheme.textStyles.subtitle)
                            Text("将清除本机登录信息，保留 Infinity 中的本地收藏。", fontSize = 14.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TextButton(text = "取消", onClick = { confirmLogout = false })
                                TextButton(text = "退出登录", onClick = { action = AccountAction.Logout })
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NetCover(
                                    url = account?.avatar?.takeIf { it.startsWith("https://") },
                                    modifier = Modifier.size(54.dp),
                                    corner = 27.dp,
                                    maxSize = 256,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(account?.nickname ?: when (session) {
                                        Session.Expired -> "登录已失效"
                                        Session.SignedOut -> "未登录"
                                        else -> "网易云音乐"
                                    }, style = MiuixTheme.textStyles.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (account != null) Text("UID  ${account.id}", fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                if (action == AccountAction.Idle) {
                                    if (session == Session.SignedOut) {
                                        TextButton(text = "扫码登录", onClick = { action = AccountAction.Login })
                                    } else {
                                        AccountIcon(false) { action = AccountAction.Login }
                                        AccountIcon(true) { confirmLogout = true }
                                    }
                                }
                            }
                            if (account != null) {
                                val member = vip
                                val date = member?.expires?.takeIf { it > 0 }?.let {
                                    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date(it))
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(MiuixTheme.colorScheme.onSurface.copy(alpha = .07f)))
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(member?.label ?: "正在查询会员状态…", modifier = Modifier.weight(1f),
                                        color = if (member?.active == true) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
                                    if (date != null) Text(if (member.active) "$date 到期" else "$date 已过期",
                                        fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                            }
                            if (message.isNotBlank()) Text(message, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
                SettingsSection(title = "数据来源") {
                    SwitchPreference(
                        title = "首页推荐歌单",
                        checked = settings.neteaseHomePlaylists,
                        onCheckedChange = library::setNeteaseHomePlaylists,
                    )
                    SwitchPreference(
                        title = "榜单",
                        checked = settings.neteaseCharts,
                        onCheckedChange = library::setNeteaseCharts,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountIcon(logout: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val opacity by animateFloatAsState(
        if (pressed) .32f else 1f,
        animationSpec = androidx.compose.animation.core.tween(if (pressed) 40 else 160),
        label = "accountIcon",
    )
    val color = MiuixTheme.colorScheme.onSurface
    val label = if (logout) "退出登录" else "切换账号"
    Canvas(Modifier.size(48.dp).semantics { contentDescription = label }
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
        .padding(12.dp).alpha(opacity)) {
        val unit = size.width / 24
        fun line(x: Int, y: Int, endX: Int, endY: Int) {
            drawLine(color, Offset(unit * x, unit * y), Offset(unit * endX, unit * endY), unit * 1.8f, StrokeCap.Round)
        }
        if (logout) {
            line(11, 3, 4, 3)
            line(4, 3, 4, 21)
            line(4, 21, 11, 21)
            line(10, 12, 21, 12)
            line(17, 8, 21, 12)
            line(17, 16, 21, 12)
        } else {
            line(4, 8, 20, 8)
            line(16, 4, 20, 8)
            line(20, 16, 4, 16)
            line(8, 20, 4, 16)
        }
    }
}

private fun renderQr(content: String): Bitmap {
    val size = 640
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) { if (matrix[it % size, it / size]) 0xff000000.toInt() else -1 }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
