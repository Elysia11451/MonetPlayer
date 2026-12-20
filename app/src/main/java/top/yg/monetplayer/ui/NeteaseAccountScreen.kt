@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package top.yg.monetplayer.ui

import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yg.monetplayer.netease.NeteaseClient
import top.yg.monetplayer.netease.NeteaseProfile
import top.yg.monetplayer.netease.NeteaseSession

private const val LOGIN_URL = "https://music.163.com/m/login"
private const val LOGIN_UA =
    "Mozilla/5.0 (Linux; Android 10; MonetPlayer) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

/**
 * 设置 → 网易云账号。
 *
 * 未登录时进来就直接是官方网页登录页（专门的一整页，不嵌在任何已有页面里）；
 * 已登录时显示账号信息和退出入口。
 */
@Composable
fun NeteaseAccountScreen(onBack: () -> Unit) {
    val profile by NeteaseSession.profile.collectAsState()
    val ms = LocalM3Motion.current
    var web by remember { mutableStateOf(profile == null) }

    LaunchedEffect(profile) {
        if (profile != null) web = false
    }

    BackHandler { onBack() }

    AnimatedContent(
        targetState = web,
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(ms.defaultSpatialSpec()) { it / 8 } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { -it / 8 } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            } else {
                (slideInHorizontally(ms.defaultSpatialSpec()) { -it / 8 } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { it / 8 } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            }
        },
        label = "netease-account",
    ) { loggingIn ->
        if (loggingIn) {
            NeteaseLoginPage(
                onBack = onBack,
                onLoggedIn = { web = false },
            )
        } else {
            AccountDetailPage(
                profile = profile,
                onBack = onBack,
                onLogin = { web = true },
                onLogout = { NeteaseSession.logout() },
            )
        }
    }
}

@Composable
private fun AccountDetailPage(
    profile: NeteaseProfile?,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Page.horizontal),
    ) {
        Spacer(Modifier.height(Page.top + Space.x1))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Md3eIconButton(
                onClick = onBack,
                contentDescription = "返回设置",
                size = 48.dp,
                icon = { color -> BackIcon(color) },
            )
        }
        Spacer(Modifier.height(Space.x2))
        PageHeader(
            title = "网易云音乐",
            subtitle = when {
                profile == null -> "未登录"
                profile.vipType > 0 -> "VIP 会员"
                else -> "已登录"
            },
        )
        Spacer(Modifier.height(Space.x5))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(smoothShape(LocalCardRadius.current))
                .background(cs.surfaceContainerHigh)
                .padding(Space.x4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeteaseAvatar(url = profile?.avatarUrl, size = 64.dp)
            Spacer(Modifier.width(Space.x4))
            Column(Modifier.weight(1f)) {
                Text(
                    profile?.nickname ?: "未登录",
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (profile != null) "UID ${profile.userId}" else "登录后可以收藏歌单、听更多歌曲",
                    style = MaterialTheme.typography.bodyMedium
                        .copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(Space.x5))
        if (profile == null) {
            Md3eButton(
                text = "登录网易云音乐",
                onClick = onLogin,
                modifier = Modifier.fillMaxWidth(),
                variant = Md3eVariant.FILLED,
                size = Md3eSize.L,
            )
        } else {
            Md3eButton(
                text = "退出登录",
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth(),
                variant = Md3eVariant.TONAL,
                size = Md3eSize.L,
            )
            Spacer(Modifier.height(Space.x3))
            Md3eButton(
                text = "重新登录",
                onClick = onLogin,
                modifier = Modifier.fillMaxWidth(),
                variant = Md3eVariant.OUTLINED,
                size = Md3eSize.L,
            )
        }

        Spacer(Modifier.height(LocalHomeBottomPadding.current + Space.x4))
    }
}

/**
 * 专用登录页：M3E 顶栏 + 官方网页 WebView。
 * 网页内部怎么变是网易的事，页头、背景、返回和进度都还是莫奈自己的。
 */
@Composable
private fun NeteaseLoginPage(
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val checking = remember { mutableStateOf(false) }
    val attempted = remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun maybeCheck() {
        if (checking.value) return
        val raw = runCatching {
            CookieManager.getInstance().getCookie("https://music.163.com")
        }.getOrNull() ?: return
        if (!raw.contains("MUSIC_U=")) return
        if (raw == attempted.value) return
        attempted.value = raw
        checking.value = true
        error = null
        scope.launch {
            val profile = withContext(Dispatchers.IO) {
                runCatching { NeteaseClient.account(raw) }.getOrNull()
            }
            if (profile != null) {
                NeteaseSession.save(raw, profile)
                checking.value = false
                onLoggedIn()
            } else {
                checking.value = false
                delay(2500)
                attempted.value = ""
                error = "登录状态校验失败，请继续完成网页上的登录"
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            maybeCheck()
        }
    }

    BackHandler { onBack() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Page.horizontal, vertical = Space.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Md3eIconButton(
                onClick = onBack,
                contentDescription = "返回设置",
                size = 48.dp,
                icon = { color -> BackIcon(color) },
            )
            Spacer(Modifier.width(Space.x2))
            Text(
                "登录网易云音乐",
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (checking.value) {
                LinearWavyProgressIndicator(Modifier.width(56.dp))
            }
        }
        Text(
            "在网易云官方网页完成登录，状态只保存在这台手机",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Page.horizontal, vertical = Space.x1),
        )
        if (error != null) {
            Text(
                error!!,
                style = MaterialTheme.typography.bodySmall,
                color = cs.error,
                modifier = Modifier.padding(horizontal = Page.horizontal, vertical = Space.x2),
            )
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString = LOGIN_UA
                    settings.useWideViewPort = false
                    settings.loadWithOverviewMode = false
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            maybeCheck()
                        }
                    }
                    loadUrl(LOGIN_URL)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            onRelease = { view ->
                runCatching {
                    view.stopLoading()
                    view.destroy()
                }
            },
        )
    }
}

/** 圆形头像；没登录或加载失败时用账号图标占位。 */
@Composable
fun NeteaseAvatar(url: String?, size: Dp, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = url?.let { RemoteImages.peek(it) },
        url,
    ) {
        value = if (url.isNullOrBlank()) null else RemoteImages.load(context, url)
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(cs.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = "头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            PersonIcon(
                color = cs.onSecondaryContainer,
                size = size * 0.48f,
            )
        }
    }
}
