package top.yg.monetplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yg.monetplayer.model.Track
import top.yg.monetplayer.netease.NeteaseClient
import top.yg.monetplayer.netease.NeteasePlaylist
import top.yg.monetplayer.netease.NeteaseSession

/**
 * 首页推荐的状态。放在 HomeView 里 remember：
 * 打开播放页时首页分支会离开组合，这份数据不能跟着丢，否则回来就重新请求、闪加载。
 */
class NeteaseHomeState {
    var songs by mutableStateOf<List<Track>>(emptyList())
    var recs by mutableStateOf<List<NeteasePlaylist>>(emptyList())
    var loading by mutableStateOf(false)
    /** 已经为哪个账号拉过数据（0 = 未登录）；用于避免返回时重复请求。 */
    var loadedKey by mutableStateOf<Long?>(null)
    var error by mutableStateOf<String?>(null)
    var opened by mutableStateOf<NeteasePlaylist?>(null)
    var refresh by mutableIntStateOf(0)
    /** 上次已经加载到第几次刷新；refresh 只有多出这一格时才强制清缓存。 */
    var loadedRefresh by mutableIntStateOf(0)
    /** 错峰入场的进度（灵动/标准档用）。 */
    var revealed by mutableIntStateOf(0)
    /** 滚动位置也留在外面，回来时还停在原来的位置。 */
    val gridState = LazyListState(0, 0)
}

private const val SONG_LIMIT = 20
private const val PLAYLIST_LIMIT = 12

/**
 * 一级首页：网易云推荐。
 *
 * 结构：可折叠的大标题顶栏 → 搜索胶囊 → 每日推荐歌曲 → 推荐歌单。
 * “我的歌单”属于第二页「歌单」，首页只留发现内容。
 *
 * 三档动效不是只换弹簧：灵动档用大标题折叠 + 错峰入场 + 按压形变；
 * 标准档保留折叠但缩短节奏、不做按压 bounce；沉静档换成小顶栏、静态列表。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NeteaseHomeScreen(
    currentId: Long?,
    state: NeteaseHomeState,
    tier: MotionTier = MotionTier.FULL,
    onPlay: (List<Track>, Int) -> Unit,
    onSearch: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val context = LocalContext.current
    val profile by NeteaseSession.profile.collectAsState()
    val uidKey = profile?.userId ?: 0L

    LaunchedEffect(uidKey, state.refresh) {
        val force = state.refresh != state.loadedRefresh
        if (state.loadedKey == uidKey && !force) {
            state.loading = false
            return@LaunchedEffect
        }
        state.loading = true
        state.error = null
        val previousSongs = state.songs
        val (songs, recs) = withContext(Dispatchers.IO) {
            // 两个接口并行，首页等待时间砍半
            coroutineScope {
                val s = async {
                    runCatching { NeteaseClient.recommendationSongs(SONG_LIMIT, force) }
                        .getOrDefault(emptyList())
                }
                val r = async {
                    runCatching { NeteaseClient.recommendedPlaylists(PLAYLIST_LIMIT, force) }
                        .getOrDefault(emptyList())
                }
                s.await() to r.await()
            }
        }
        // 刷新失败时保留上一次的推荐：不能因为一次网络抖动就把整页刷成「暂时没有推荐」。
        state.songs = songs.ifEmpty { state.songs }
        state.recs = recs.ifEmpty { state.recs }
        // 同一天的每日推荐刷新前后可能完全一样；这时如果不把 revealed 补满，
        // 灵动档里所有歌曲行都会停在 alpha=0，看起来像被刷没了。
        if (state.songs == previousSongs) {
            state.revealed = state.songs.size
        } else {
            state.revealed = 0
        }
        state.loadedKey = uidKey
        state.loadedRefresh = state.refresh
        state.loading = false
        if (state.songs.isEmpty() && state.recs.isEmpty()) {
            state.error = "推荐加载失败，请检查网络后重试"
        }
    }

    // 错峰入场只在灵动档做；标准/沉浸档列表直接显示，避免滚动时还在跑逐项动画。
    LaunchedEffect(state.songs, state.loadedKey, tier) {
        if (state.songs.isEmpty()) return@LaunchedEffect
        if (tier != MotionTier.FULL) {
            state.revealed = state.songs.size
            return@LaunchedEffect
        }
        if (state.revealed >= state.songs.size) return@LaunchedEffect
        state.revealed = 0
        val step = if (tier == MotionTier.FULL) 34L else 16L
        for (i in state.songs.indices) {
            delay(step)
            state.revealed = i + 1
        }
    }

    // 推荐回来的第一时间预热歌单封面和前排歌曲封面，滚到那里直接命中缓存
    LaunchedEffect(state.recs, state.songs) {
        val urls = state.recs.map { it.coverUrl }
        if (urls.isEmpty() && state.songs.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            RemoteImages.prefetch(context, urls)
            coroutineScope {
                state.songs.take(8).map { t ->
                    async { runCatching { TrackCovers.load(context, t) } }
                }.awaitAll()
            }
        }
    }

    BackHandler(enabled = state.opened != null) { state.opened = null }

    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(0f) }
    val refresh: () -> Unit = {
        if (!state.loading) {
            RemoteImages.clearFailures()
            TrackCovers.clearFailures()
            state.refresh++
            if (tier != MotionTier.IMMERSIVE) {
                scope.launch {
                    // 一整圈用官方空间弹簧，转到位会有轻微回弹
                    rotation.animateTo(rotation.value + 360f, ms.defaultSpatialSpec())
                }
            }
        }
    }

    val scrolled = rememberListScrolled(state.gridState)
    val hazeState = rememberHazeState()
    // Haze 2.3.0（Apache-2.0）：顶栏真正把下方列表糊掉，而不是只叠一层半透明色。
    // 低版本 Android 自动退回半透明遮罩。
    val hazeStyle = remember(cs.surfaceContainerLowest) {
        HazeBlurStyle {
            blurRadius(18.dp)
            backgroundColor(cs.surfaceContainerLowest.copy(alpha = 0.55f))
        }
    }
    val actions: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxWidth()
                .hazeBlur(
                    input = HazeInput.Sources(hazeState),
                    style = hazeStyle,
                )
        ) {
            // 顶栏自己带一层会随滚动淡入的底：列表从下面经过时不再透出来。
            TopEdgeScrim(visible = scrolled, modifier = Modifier.matchParentSize())
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Page.horizontal, vertical = Space.x1),
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            // 保留 0.8.7 的「整条搜索框 + 刷新」布局，但去掉悬浮玻璃层：
            // 只用一个 surfaceContainerHigh 胶囊，和页面底干净地分层。
            Row(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(capsuleShape())
                    .background(cs.surfaceContainerHigh)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        onClick = onSearch,
                    )
                    .padding(horizontal = Space.x4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchIcon(cs.onSurfaceVariant, Modifier.size(22.dp))
                Spacer(Modifier.width(Space.x3))
                Text(
                    "搜索歌曲、歌手或歌单",
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Md3eIconButton(
                onClick = refresh,
                contentDescription = "刷新推荐",
                variant = if (tier == MotionTier.IMMERSIVE) Md3eVariant.TONAL
                else Md3eVariant.FILLED,
                size = 56.dp,
                enabled = !state.loading,
                icon = { c ->
                    Box(Modifier.graphicsLayer { rotationZ = rotation.value }) {
                        RefreshIcon(c, size = 22.dp)
                    }
                },
            )
            }
        }
    }

    AnimatedContent(
        targetState = state.opened,
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            if (tier == MotionTier.IMMERSIVE) {
                fadeIn(ms.defaultEffectsSpec()) togetherWith fadeOut(ms.fastEffectsSpec())
            } else if (targetState != null) {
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
        label = "netease-home",
    ) { pl ->
        if (pl != null) {
            NeteasePlaylistDetailScreen(
                playlist = pl,
                currentId = currentId,
                onBack = { state.opened = null },
                onPlay = onPlay,
                tier = tier,
            )
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    actions()
                },
            ) { inner ->
                val topPad = inner.calculateTopPadding() + Space.x2
                Box(Modifier.fillMaxSize()) {
                    when {
                        state.loading && state.songs.isEmpty() && state.recs.isEmpty() -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            LoadingIndicator(
                                modifier = Modifier
                                    .padding(top = Space.x10)
                                    .size(48.dp),
                            )
                        }

                        state.error != null && state.songs.isEmpty() && state.recs.isEmpty() -> Column(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = Page.horizontal),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(Space.x8))
                            Text(
                                state.error!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(Space.x4))
                            Md3eButton(
                                text = "重试",
                                onClick = refresh,
                                variant = Md3eVariant.TONAL,
                                size = Md3eSize.S,
                            )
                        }

                        state.songs.isEmpty() && state.recs.isEmpty() -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Text(
                                "暂时没有推荐",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(top = Space.x6),
                            )
                        }

                        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                            // 不使用 LazyVerticalGrid：首页歌曲占整行，网格布局反而多一层测量；
                            // 普通 LazyColumn + 每行歌单卡片更轻，长列表滚动更稳。
                            val recColumns = ((maxWidth - Page.horizontal * 2 + Space.x3) /
                                (156.dp + Space.x3)).toInt().coerceAtLeast(1)
                            LazyColumn(
                                state = state.gridState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .hazeSource(hazeState)
                                    .scrollEdgeBlur(top = scrolled, bottom = true),
                                contentPadding = PaddingValues(
                                    start = Page.horizontal,
                                    end = Page.horizontal,
                                    top = topPad,
                                    bottom = maxOf(
                                        Space.x8 * 3,
                                        LocalHomeBottomPadding.current + Space.x4,
                                    ),
                                ),
                                verticalArrangement = Arrangement.spacedBy(Space.x2),
                            ) {
                                if (state.songs.isNotEmpty()) {
                                    item(key = "daily-head", contentType = "daily-head") {
                                        DailyHero(
                                            count = state.songs.size,
                                            onPlay = { onPlay(state.songs, 0) },
                                        )
                                    }
                                    lazyItemsIndexed(
                                        items = state.songs,
                                        key = { _, t -> "song-${t.id}" },
                                        contentType = { _, _ -> "song" },
                                    ) { index, track ->
                                        val rowModifier = if (tier == MotionTier.FULL) {
                                            val p by animateFloatAsState(
                                                targetValue = if (index < state.revealed) 1f else 0f,
                                                animationSpec = ms.defaultSpatialSpec(),
                                                label = "song-reveal-$index",
                                            )
                                            val slidePx = with(LocalDensity.current) { 26.dp.toPx() }
                                            Modifier.graphicsLayer {
                                                alpha = p.coerceIn(0f, 1f)
                                                translationY = (1f - p) * slidePx
                                            }
                                        } else Modifier
                                        TrackRow(
                                            track = track,
                                            playing = track.id == currentId,
                                            onClick = { onPlay(state.songs, index) },
                                            elevation = tier != MotionTier.IMMERSIVE,
                                            modifier = rowModifier,
                                        )
                                    }
                                }

                                if (state.recs.isNotEmpty()) {
                                    item(key = "rec-head", contentType = "section") {
                                        Spacer(Modifier.height(Space.x3))
                                        HomeSectionHeader(
                                            title = "推荐歌单",
                                            subtitle = "按你的口味挑选",
                                        )
                                    }
                                    items(
                                        items = state.recs.chunked(recColumns),
                                        key = { row -> "rec-row-${row.first().id}" },
                                        contentType = { "rec-row" },
                                    ) { row ->
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(Space.x3),
                                        ) {
                                            row.forEach { playlist ->
                                                NeteasePlaylistCard(
                                                    playlist = playlist,
                                                    tier = tier,
                                                    onClick = { state.opened = playlist },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            repeat(recColumns - row.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 首页的强调时刻：把「每日推荐」从一行标题升级成一张容器卡片。
 * 一块 surfaceContainerHigh 承载标题，主操作只留右侧一颗 Filled Play；
 * 列表里的每一行于是退到次级，不需要再靠颜色抢注意力。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DailyHero(
    count: Int,
    onPlay: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.x3, bottom = Space.x2)
            .clip(smoothShape(Corner.xl))
            .background(cs.surfaceContainerHigh)
            .padding(Space.x5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Box(
                Modifier
                    .clip(capsuleShape())
                    .background(cs.primaryContainer)
                    .padding(horizontal = Space.x2, vertical = 2.dp),
            ) {
                Text(
                    "为你挑选",
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = cs.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(Space.x2))
            Text(
                "每日推荐",
                style = MaterialTheme.typography.headlineLargeEmphasized,
                color = cs.onSurface,
            )
            Spacer(Modifier.height(Space.x1))
            Text(
                "$count 首 · 按口味更新",
                style = MaterialTheme.typography.bodyMedium
                    .copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(Space.x4))
        Md3eIconButton(
            onClick = onPlay,
            contentDescription = "播放全部每日推荐",
            variant = Md3eVariant.FILLED,
            size = 64.dp,
            icon = { c -> PlayIcon(color = c, size = 28.dp) },
        )
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.x4, bottom = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = cs.onSurface,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        if (actionText != null && onAction != null) {
            Md3eButton(
                text = actionText,
                onClick = onAction,
                variant = Md3eVariant.TONAL,
                size = Md3eSize.XS,
                icon = { c, _ -> PlayIcon(c, size = 16.dp) },
            )
        }
    }
}

@Composable
fun NeteasePlaylistCard(
    playlist: NeteasePlaylist,
    onClick: () -> Unit,
    tier: MotionTier = MotionTier.FULL,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val radius = LocalCardRadius.current
    val shape = remember(radius) { smoothShape(radius) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            !pressed || tier == MotionTier.IMMERSIVE -> 1f
            tier == MotionTier.FULL -> 0.955f
            else -> 0.975f
        },
        animationSpec = ms.fastSpatialSpec(),
        label = "playlist-press",
    )
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(cs.surfaceContainerHighest),
        ) {
            RemoteImage(
                url = playlist.coverUrl,
                contentDescription = playlist.name,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(Space.x2)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        if (playlist.specialType == 5 || playlist.name.contains("我喜欢的音乐"))
                            cs.error else cs.primary
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (playlist.specialType == 5 || playlist.name.contains("我喜欢的音乐")) {
                    FavoriteIcon(true, color = cs.onError, size = 16.dp)
                } else {
                    PlayIcon(cs.onPrimary, size = 16.dp)
                }
            }
        }
        Spacer(Modifier.height(Space.x2))
        Text(
            playlist.name,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Space.x1),
        )
        Spacer(Modifier.height(2.dp))
        if (tier == MotionTier.IMMERSIVE) {
            Text(
                "${playlist.trackCount} 首",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Space.x1),
            )
        } else {
            Box(
                Modifier
                    .padding(horizontal = Space.x1)
                    .clip(CircleShape)
                    .background(cs.tertiaryContainer)
                    .padding(horizontal = Space.x2, vertical = 2.dp),
            ) {
                Text(
                    "${playlist.trackCount} 首",
                    style = MaterialTheme.typography.labelSmallEmphasized
                        .copy(fontFeatureSettings = "tnum"),
                    color = cs.onTertiaryContainer,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NeteasePlaylistDetailScreen(
    playlist: NeteasePlaylist,
    currentId: Long?,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    tier: MotionTier = MotionTier.FULL,
) {
    val cs = MaterialTheme.colorScheme
    var tracks by remember(playlist.id) { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember(playlist.id) { mutableStateOf(true) }
    var error by remember(playlist.id) { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val scrolled = rememberListScrolled(listState)

    LaunchedEffect(playlist.id, reload) {
        loading = tracks.isEmpty()
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching { NeteaseClient.playlistTracks(playlist.id, 100, force = reload > 0) }
        }
        result.onSuccess {
            tracks = it
            loading = false
        }.onFailure {
            loading = false
            error = "歌单加载失败，请重试"
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = Page.horizontal),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Md3eIconButton(
                onClick = onBack,
                contentDescription = "返回推荐",
                size = 40.dp,
                icon = { color -> BackIcon(color) },
            )
            Spacer(Modifier.width(Space.x2))
            Text(
                playlist.name,
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (tracks.isNotEmpty()) {
                Md3eIconButton(
                    onClick = { onPlay(tracks, 0) },
                    contentDescription = "播放全部",
                    variant = Md3eVariant.FILLED,
                    size = 40.dp,
                    icon = { color -> PlayIcon(color, size = 20.dp) },
                )
            }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LoadingIndicator(
                    modifier = Modifier
                        .padding(top = Space.x6)
                        .size(48.dp),
                )
            }

            error != null -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = Page.horizontal),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(Space.x8))
                Text(error!!, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(Space.x4))
                Md3eButton(
                    text = "重试",
                    onClick = { reload++ },
                    variant = Md3eVariant.TONAL,
                    size = Md3eSize.S,
                )
            }

            tracks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Text(
                    "歌单里没有可播放的歌曲",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.x6),
                )
            }

            else -> Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEdgeBlur(top = scrolled, bottom = true),
                    contentPadding = PaddingValues(
                        start = Page.horizontal,
                        end = Page.horizontal,
                        top = Space.x2,
                        bottom = maxOf(Space.x8 * 3, LocalHomeBottomPadding.current + Space.x4),
                    ),
                    verticalArrangement = Arrangement.spacedBy(CardTokens.gap),
                ) {
                    lazyItemsIndexed(
                        tracks,
                        key = { _, t -> t.id },
                        contentType = { _, _ -> "track-row" },
                    ) { index, track ->
                        TrackRow(
                            track = track,
                            playing = track.id == currentId,
                            onClick = { onPlay(tracks, index) },
                            elevation = tier != MotionTier.IMMERSIVE,
                        )
                    }
                }
                TopEdgeScrim(
                    visible = scrolled,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .height(Space.x6),
                )
            }
        }
    }
}
