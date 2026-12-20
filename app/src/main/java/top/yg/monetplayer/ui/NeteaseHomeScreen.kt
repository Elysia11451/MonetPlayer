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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.ripple
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
        state.loadedKey = uidKey
        state.loadedRefresh = state.refresh
        state.loading = false
        if (state.songs.isEmpty() && state.recs.isEmpty()) {
            state.error = "推荐加载失败，请检查网络后重试"
        }
    }

    // 推荐回来的第一时间预热歌单封面和前排歌曲封面，滚到那里直接命中缓存
    LaunchedEffect(state.recs, state.songs) {
        val urls = state.recs.map { it.coverUrl }
        if (urls.isEmpty() && state.songs.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            RemoteImages.prefetch(context, urls)
            coroutineScope {
                // 20 首一起在后台预热（TrackCovers 内部限 4 路并发），
                // 滚动时命中内存缓存，不再一边滑一边解码封面。
                state.songs.map { t ->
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
            val headerState = rememberListHeaderState(state.gridState)
            val hideHeader by animateFloatAsState(
                targetValue = if (headerState.hidden) 1f else 0f,
                animationSpec = ms.defaultSpatialSpec(),
                label = "home-header-hide",
            )
            val headerHeight = 72.dp
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val headerTotal = headerHeight + statusTop
            val density = LocalDensity.current
            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .nestedScroll(headerState.connection)
            ) {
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
                            // M3E 下拉刷新：在推荐内容上直接下拉，顶部出现官方刷新指示器；
                            // 顶栏的刷新按钮保留，两种方式都能刷新。
                            PullToRefreshBox(
                                isRefreshing = state.loading &&
                                    (state.songs.isNotEmpty() || state.recs.isNotEmpty()),
                                onRefresh = refresh,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                            LazyColumn(
                                state = state.gridState,
                                modifier = Modifier
                                    .fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = Page.horizontal,
                                    end = Page.horizontal,
                                    top = headerTotal + Space.x2,
                                    bottom = maxOf(
                                        Space.x8 * 3,
                                        LocalHomeBottomPadding.current + Space.x4,
                                    ),
                                ),
                                verticalArrangement = Arrangement.spacedBy(Space.x1),
                            ) {
                                if (state.songs.isNotEmpty()) {
                                    item(key = "daily-head", contentType = "daily-head") {
                                        DailyHero(
                                            count = state.songs.size,
                                            onPlay = { onPlay(state.songs, 0) },
                                            tier = tier,
                                        )
                                    }
                                    lazyItemsIndexed(
                                        items = state.songs,
                                        key = { _, t -> "song-${t.id}" },
                                        contentType = { _, _ -> "song" },
                                    ) { index, track ->
                                        HomeSongRow(
                                            track = track,
                                            playing = track.id == currentId,
                                            onClick = { onPlay(state.songs, index) },
                                        )
                                    }
                                }

                                if (state.recs.isNotEmpty()) {
                                    item(key = "rec-head", contentType = "section") {
                                        Spacer(Modifier.height(Space.x3))
                                        HomeSectionHeader(
                                            title = "推荐歌单",
                                            subtitle = "按你的口味挑选",
                                            expressive = tier != MotionTier.IMMERSIVE,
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
                // 悬浮顶栏：列表从它下面滑过，滚动时整条顶栏向下收起、页面占满全屏。
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val px = with(density) { headerTotal.toPx() }
                            translationY = -hideHeader * px
                            alpha = 1f - hideHeader
                        }
                        .padding(top = statusTop)
                ) {
                    HomeSearchHeader(
                        loading = state.loading,
                        rotation = rotation.value,
                        onSearch = onSearch,
                        onRefresh = refresh,
                        tier = tier,
                    )
                }
            }
        }
    }
}

/**
 * 首页悬浮顶栏。标准/灵动档用 M3E 原来的 56dp 胶囊搜索 + Filled 刷新键，
 * 沉浸档才用更安静的搜索入口；两种都悬浮在列表上方，滚动时收起。
 */
@Composable
private fun HomeSearchHeader(
    loading: Boolean,
    rotation: Float,
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
    tier: MotionTier = MotionTier.FULL,
) {
    val cs = MaterialTheme.colorScheme
    val expressive = tier != MotionTier.IMMERSIVE
    val searchRadius = LocalCardRadius.current
    val searchShape = remember(searchRadius) { smoothShape(searchRadius) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                start = Page.horizontal,
                end = Page.horizontal,
                top = Space.x2,
                bottom = Space.x2,
            ),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (expressive) {
            Row(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    // 它自己带着一圈阴影浮在列表上（没有通栏底板），
                    // 滑动时随顶栏一起收起。
                    .floatingSurface(searchShape, cs.surfaceContainerHigh, elevation = 6.dp)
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
            // 刷新键是一颗独立悬浮的实色圆键，和搜索胶囊之间留出空隙，
            // 不再和它共享一块底板。
            Box(
                Modifier
                    .size(56.dp)
                    .floatingSurface(CircleShape, cs.surfaceContainerHigh, elevation = 6.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        enabled = !loading,
                        role = Role.Button,
                        onClick = onRefresh,
                    )
                    .semantics { contentDescription = "刷新推荐" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.graphicsLayer {
                        rotationZ = rotation
                        alpha = if (loading) 0.38f else 1f
                    }
                ) {
                    RefreshIcon(cs.onSurfaceVariant, size = 22.dp)
                }
            }
        } else {
            Md3eSearchEntry(
                text = "搜索歌曲、歌手或歌单",
                onClick = onSearch,
                modifier = Modifier.weight(1f),
            )
            Md3eIconButton(
                onClick = onRefresh,
                contentDescription = "刷新推荐",
                size = 48.dp,
                enabled = !loading,
                icon = { c ->
                    Box(Modifier.graphicsLayer { rotationZ = rotation }) {
                        RefreshIcon(c, size = 22.dp)
                    }
                }
            )
        }
    }
}

/**
 * 每日推荐：只留标题、数量和一颗播放按钮，不再套大卡片。
 * 歌曲列表紧接在下面，听歌才是这一页的主体。
 */
@Composable
private fun DailyHero(
    count: Int,
    onPlay: () -> Unit,
    tier: MotionTier = MotionTier.FULL,
) {
    val cs = MaterialTheme.colorScheme
    if (tier != MotionTier.IMMERSIVE) {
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
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.x4, bottom = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "每日推荐",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = cs.onSurface,
            )
            Spacer(Modifier.height(2.dp))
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
            size = 48.dp,
            icon = { c -> PlayIcon(color = c, size = 22.dp) },
        )
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    subtitle: String? = null,
    expressive: Boolean = true,
) {
    if (!expressive) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x5, bottom = Space.x2),
        )
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.x5, bottom = Space.x2),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 首页歌曲行：平铺在页面底上，封面和文字就是视觉焦点。
 * 没有卡片底、没有彩色时长胶囊；正在播放时只把标题换成主色并显示小音柱。
 */
@Composable
private fun HomeSongRow(
    track: Track,
    playing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    // 官方 M3E ListItem：自带按压反馈与形状变化，列表滚动时只更新可见项。
    ListItem(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        leadingContent = { TrackCover(track = track, size = 48.dp) },
        supportingContent = {
            Text(
                track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            if (playing) {
                PlayingBars(color = cs.primary)
            } else {
                Text(
                    durationLabel(track.durationMs),
                    style = MaterialTheme.typography.labelMedium
                        .copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                )
            }
        },
    ) {
        Text(
            track.title,
            style = if (playing) MaterialTheme.typography.bodyLargeEmphasized
            else MaterialTheme.typography.bodyLarge,
            color = if (playing) cs.primary else cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun durationLabel(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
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
            tier == MotionTier.FULL -> 0.97f
            else -> 0.985f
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
        }
        Spacer(Modifier.height(Space.x2))
        Text(
            playlist.name,
            style = if (tier == MotionTier.IMMERSIVE) {
                MaterialTheme.typography.titleSmall
            } else {
                MaterialTheme.typography.titleMediumEmphasized
            },
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        if (tier == MotionTier.IMMERSIVE) {
            Text(
                "${playlist.trackCount} 首",
                style = MaterialTheme.typography.bodySmall
                    .copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
            )
        } else {
            Box(
                Modifier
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

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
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
                    modifier = Modifier.fillMaxSize(),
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
            }
        }
    }
}
