package top.yg.monetplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yg.monetplayer.data.ShelfStore
import top.yg.monetplayer.model.Track
import top.yg.monetplayer.netease.NeteaseClient
import top.yg.monetplayer.netease.NeteasePlaylist
import top.yg.monetplayer.netease.NeteaseSession
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 一级页面：本地曲库。
 *
 * 整页是歌单封面网格；不属于任何歌单的歌自动归到「未分类」这个默认歌单里。
 * 点歌单进入详情页，歌曲的播放和增删都在这里完成。
 */
private const val DEFAULT_PLAYLIST_ID = "__default__"

private enum class PlaylistSource { ONLINE, LOCAL }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistsScreen(
    tracks: List<Track>,
    currentId: Long?,
    favoriteIds: List<Long> = emptyList(),
    onToggleFavorite: (Long) -> Unit = {},
    onSetFavorite: (List<Long>, Boolean) -> Unit = { _, _ -> },
    onPlayTracks: (List<Long>, Int) -> Unit = { _, _ -> },
    onPlayOnline: (List<Track>, Int) -> Unit = { _, _ -> },
    shelfVersion: Int = 0,
    onShelfChanged: () -> Unit = {},
    onRemoveFromLibrary: (List<Long>) -> Unit = {},
    onSearch: () -> Unit = {},
    tier: MotionTier = MotionTier.FULL,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val userPlaylists = remember(shelfVersion) { ShelfStore.playlists(context) }
    val tracksById = remember(tracks) { tracks.associateBy { it.id } }
    val defaultTracks = remember(userPlaylists, tracks) {
        val assigned = userPlaylists.flatMap { it.ids }.toSet()
        tracks.filter { it.id !in assigned }
    }
    val playlists = remember(userPlaylists, defaultTracks) {
        listOf(
            ShelfStore.Playlist(
                DEFAULT_PLAYLIST_ID,
                "未分类",
                defaultTracks.map { it.id },
            )
        ) + userPlaylists
    }
    var openedId by remember { mutableStateOf<String?>(null) }
    var addTracksTarget by remember { mutableStateOf<ShelfStore.Playlist?>(null) }
    var renameTarget by remember { mutableStateOf<ShelfStore.Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<ShelfStore.Playlist?>(null) }
    var creating by remember { mutableStateOf(false) }
    // 歌单页默认先看网易云歌单；本地歌单放在第二个分段里，不再需要往下翻。
    var source by remember { mutableStateOf(PlaylistSource.ONLINE) }
    val pagerState = rememberPagerState(
        initialPage = if (source == PlaylistSource.ONLINE) 0 else 1,
    ) { 2 }
    val pagerScope = rememberCoroutineScope()
    val profile by NeteaseSession.profile.collectAsState()
    var onlinePlaylists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var openedOnline by remember { mutableStateOf<NeteasePlaylist?>(null) }
    val opened = playlists.firstOrNull { it.id == openedId }
    val ms = LocalM3Motion.current
    val pagerFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapAnimationSpec = ms.pagerSpec(),
    )
    val shift = when (tier) {
        MotionTier.IMMERSIVE -> 12
        MotionTier.STANDARD -> 8
        MotionTier.FULL -> 6
    }
    val onlineGridState = rememberLazyGridState()
    val localGridState = rememberLazyGridState()
    val activeGridState = if (source == PlaylistSource.ONLINE) {
        onlineGridState
    } else {
        localGridState
    }
    val headerState = rememberGridHeaderState(activeGridState)
    val hideHeader by animateFloatAsState(
        targetValue = if (headerState.hidden) 1f else 0f,
        animationSpec = ms.defaultSpatialSpec(),
        label = "playlist-header-hide",
    )
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerHeight = 188.dp + statusTop
    val density = LocalDensity.current

    LaunchedEffect(profile?.userId) {
        onlinePlaylists = if (NeteaseSession.isLoggedIn()) {
            withContext(Dispatchers.IO) {
                runCatching { NeteaseClient.myPlaylists() }.getOrDefault(emptyList())
            }
        } else emptyList()
    }

    // 左右滑动与顶部分段互通：滑动停稳后更新当前来源，点分段时平滑翻到对应页。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                source = if (page == 0) PlaylistSource.ONLINE else PlaylistSource.LOCAL
            }
    }

    BackHandler(enabled = openedOnline != null || opened != null) {
        if (openedOnline != null) openedOnline = null else openedId = null
    }

    AnimatedContent(
        targetState = openedOnline,
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(ms.defaultSpatialSpec()) { it / shift } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { -it / shift } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            } else {
                (slideInHorizontally(ms.defaultSpatialSpec()) { -it / shift } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { it / shift } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            }
        },
        label = "playlist-online",
    ) { remote ->
        if (remote != null) {
            NeteasePlaylistDetailScreen(
                playlist = remote,
                currentId = currentId,
                onBack = { openedOnline = null },
                onPlay = onPlayOnline,
            )
        } else {
    AnimatedContent(
        targetState = openedId,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            // M3E 前进/返回：位移用 spatial，透明度用 effects。
            if (targetState != null) {
                (slideInHorizontally(ms.defaultSpatialSpec()) { it / shift } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { -it / shift } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            } else {
                (slideInHorizontally(ms.defaultSpatialSpec()) { -it / shift } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { it / shift } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            }
        },
        label = "playlist-detail",
    ) { id ->
        val open = playlists.firstOrNull { it.id == id }
        if (open != null) {
            val isDefault = open.id == DEFAULT_PLAYLIST_ID
            val ordered = open.ids.mapNotNull { tracksById[it] }
            PlaylistDetailScreen(
                collectionKey = "playlist:${open.id}",
                title = open.name,
                tracks = ordered,
                currentId = currentId,
                editable = !isDefault,
                onBack = { openedId = null },
                onPlay = { index ->
                    onPlayTracks(ordered.map { it.id }, index)
                },
                onAddTracks = if (isDefault) null else ({ addTracksTarget = open }),
                onRename = if (isDefault) null else ({ renameTarget = open }),
                onDelete = if (isDefault) null else ({ deleteTarget = open }),
                removeLabel = if (isDefault) "从曲库移除" else "从歌单移除",
                onRemoveTracks = if (isDefault) {
                    { ids: List<Long> ->
                        if (ids.isNotEmpty()) {
                            onRemoveFromLibrary(ids)
                            Toast.makeText(context, "已从曲库移除 ${ids.size} 首", Toast.LENGTH_SHORT)
                                .show()
                        }
                    }
                } else {
                    { ids: List<Long> ->
                        val removed = ShelfStore.removeFromPlaylist(context, open.id, ids)
                        if (removed > 0) {
                            onShelfChanged()
                            Toast.makeText(context, "已移除 $removed 首", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onReorder = if (isDefault) null else ({ ids: List<Long> ->
                    ShelfStore.reorderPlaylist(context, open.id, ids)
                    onShelfChanged()
                }),
                favoriteIds = favoriteIds,
                onToggleFavorite = onToggleFavorite,
                onSetFavorite = onSetFavorite,
                onShelfChanged = onShelfChanged,
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .nestedScroll(headerState.connection)
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    flingBehavior = pagerFlingBehavior,
                    key = { it },
                ) { page ->
                    val online = page == 0
                    PlaylistGrid(
                        playlists = playlists,
                        tracksById = tracksById,
                        onlinePlaylists = if (online) onlinePlaylists else emptyList(),
                        showLocal = !online,
                        loggedIn = NeteaseSession.isLoggedIn(),
                        onOpen = { openedId = it },
                        onOpenOnline = { openedOnline = it },
                        state = if (online) onlineGridState else localGridState,
                        topPadding = headerHeight + Space.x1,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // 悬浮头部：标题/新建、搜索与分段都收在这一块里，滚动时整体收起。
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val px = with(density) { headerHeight.toPx() }
                            translationY = -hideHeader * px
                            alpha = 1f - hideHeader
                        }
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = Page.horizontal,
                                end = Page.horizontal,
                                top = statusTop + Space.x2,
                                bottom = Space.x1,
                            ),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "歌单",
                                    style = MaterialTheme.typography.headlineSmallEmphasized,
                                    color = cs.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (source == PlaylistSource.ONLINE) {
                                        "${onlinePlaylists.size} 个网易云歌单"
                                    } else {
                                        "${tracks.size} 首本地歌曲 · ${playlists.size} 个歌单"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .floatingSurface(CircleShape, cs.surfaceContainerHigh, elevation = 4.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(),
                                        role = Role.Button,
                                        onClick = { creating = true },
                                    )
                                    .semantics { contentDescription = "新建歌单" },
                                contentAlignment = Alignment.Center,
                            ) {
                                PlusIcon(cs.onSurfaceVariant, size = 20.dp)
                            }
                        }
                        Spacer(Modifier.height(Space.x2))
                        Md3eSearchEntry(
                            text = "搜索歌曲、艺人或专辑",
                            onClick = onSearch,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Space.x1))
                        PrimaryTabRow(
                            selectedTabIndex = if (source == PlaylistSource.ONLINE) 0 else 1,
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = Color.Transparent,
                            divider = {},
                        ) {
                            Tab(
                                selected = source == PlaylistSource.ONLINE,
                                onClick = {
                                    source = PlaylistSource.ONLINE
                                    pagerScope.launch { pagerState.animateScrollToPage(0) }
                                },
                                text = { Text("网易云") },
                            )
                            Tab(
                                selected = source == PlaylistSource.LOCAL,
                                onClick = {
                                    source = PlaylistSource.LOCAL
                                    pagerScope.launch { pagerState.animateScrollToPage(1) }
                                },
                                text = { Text("本地") },
                            )
                        }
                    }
                }
            }
        }
    }
        }
    }

    val adding = addTracksTarget
    if (adding != null) {
        AddTracksDialog(
            available = tracks,
            existingIds = adding.ids.toSet(),
            onDismiss = { addTracksTarget = null },
            onAdd = { ids ->
                val added = ShelfStore.addToPlaylist(context, adding.id, ids)
                onShelfChanged()
                Toast.makeText(context, "已添加 $added 首", Toast.LENGTH_SHORT).show()
                addTracksTarget = null
            },
        )
    }
    val renaming = renameTarget
    if (renaming != null) {
        PlaylistNameDialog(
            title = "重命名歌单",
            initial = renaming.name,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                ShelfStore.renamePlaylist(context, renaming.id, name)
                onShelfChanged()
                renameTarget = null
            },
        )
    }
    val deleting = deleteTarget
    if (deleting != null) {
        DeletePlaylistDialog(
            name = deleting.name,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                ShelfStore.deletePlaylist(context, deleting.id)
                if (openedId == deleting.id) openedId = null
                onShelfChanged()
                deleteTarget = null
            },
        )
    }
    if (creating) {
        PlaylistNameDialog(
            title = "新建歌单",
            initial = "",
            onDismiss = { creating = false },
            onConfirm = { name ->
                ShelfStore.createPlaylist(context, name)
                onShelfChanged()
                creating = false
            },
        )
    }
}

@Composable
private fun PlaylistGrid(
    playlists: List<ShelfStore.Playlist>,
    tracksById: Map<Long, Track>,
    onOpen: (String) -> Unit,
    onlinePlaylists: List<NeteasePlaylist> = emptyList(),
    onOpenOnline: (NeteasePlaylist) -> Unit = {},
    showLocal: Boolean = true,
    loggedIn: Boolean = false,
    state: LazyGridState,
    topPadding: Dp,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            state = state,
            modifier = modifier
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = Page.horizontal,
                end = Page.horizontal,
                top = topPadding,
                bottom = maxOf(Space.x8 * 3, LocalHomeBottomPadding.current + Space.x4),
            ),
            horizontalArrangement = Arrangement.spacedBy(Space.x3),
            verticalArrangement = Arrangement.spacedBy(Space.x4),
        ) {
            if (onlinePlaylists.isNotEmpty()) {
                item(
                    key = "netease-head",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "section",
                ) {
                    GridSectionTitle("我的网易云歌单")
                }
                items(
                    onlinePlaylists,
                    key = { "netease-${it.id}" },
                    contentType = { "netease-card" },
                ) { playlist ->
                    NeteasePlaylistCard(
                        playlist = playlist,
                        onClick = { onOpenOnline(playlist) },
                        modifier = Modifier.animateItem(),
                    )
                }
            } else if (!showLocal) {
                item(
                    key = "netease-empty",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    Text(
                        if (loggedIn) "暂未获取到网易云歌单" else "在设置里登录网易云账号后显示歌单",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = Space.x8),
                    )
                }
            }
            if (showLocal) {
                item(
                    key = "local-head",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "section",
                ) {
                    GridSectionTitle("本地歌单")
                }
                items(
                    playlists,
                    key = { it.id },
                    contentType = { "local-card" },
                ) { playlist ->
                    val covers = playlist.ids.take(4).mapNotNull { tracksById[it] }
                    PlaylistCard(
                        name = playlist.name,
                        count = playlist.ids.count { it in tracksById },
                        covers = covers,
                        onClick = { onOpen(playlist.id) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
}

@Composable
private fun GridSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Space.x2, bottom = Space.x1),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun PlaylistCard(
    name: String,
    count: Int,
    covers: List<Track>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val tier = LocalMotionTier.current
    val radius = LocalCardRadius.current
    val shape = remember(radius) { smoothShape(radius) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = when {
            !pressed || tier == MotionTier.IMMERSIVE -> 1f
            tier == MotionTier.FULL -> 0.955f
            else -> 0.975f
        },
        animationSpec = ms.fastSpatialSpec(),
        label = "local-playlist-press",
    )
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onClick,
            )
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(cs.surfaceContainerHighest)
        ) {
            PlaylistCover(covers = covers)
        }
        Spacer(Modifier.height(Space.x2))
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "$count 首",
            style = MaterialTheme.typography.bodySmall
                .copy(fontFeatureSettings = "tnum"),
            color = cs.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistList(
    playlists: List<ShelfStore.Playlist>,
    tracksById: Map<Long, Track>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            start = Page.horizontal,
            end = Page.horizontal,
            top = Space.x2,
            bottom = maxOf(Space.x8 * 3, LocalHomeBottomPadding.current + Space.x4),
        ),
        verticalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        items(playlists, key = { it.id }) { playlist ->
            val covers = playlist.ids.take(4).mapNotNull { tracksById[it] }
            val count = playlist.ids.count { it in tracksById }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .clip(smoothShape(LocalCardRadius.current))
                    .background(cs.surfaceContainerHigh)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        onClick = { onOpen(playlist.id) },
                        onLongClick = { onOpen(playlist.id) },
                    )
                    .padding(Space.x2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(smoothShape(Corner.m))
                        .background(cs.surfaceContainerHighest)
                ) {
                    PlaylistCover(covers = covers)
                }
                Spacer(Modifier.width(Space.x3))
                Column(Modifier.weight(1f)) {
                    Text(
                        playlist.name,
                        style = MaterialTheme.typography.bodyLargeEmphasized,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "$count 首",
                        style = MaterialTheme.typography.bodySmall
                            .copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 歌单拼贴封面：1 首铺满、2 首左右、3 首上二下一、4 首 2×2。
 * 拼贴是设计决定；图片不叠文字，名称在封面下面。
 */
@Composable
private fun PlaylistCover(covers: List<Track>) {
    val cs = MaterialTheme.colorScheme
    if (covers.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            QueueIcon(cs.onSurfaceVariant, size = 32.dp)
        }
        return
    }
    when (covers.size) {
        1 -> PlaylistCoverImage(covers[0], Modifier.fillMaxSize())
        2 -> Row(Modifier.fillMaxSize()) {
            PlaylistCoverImage(covers[0], Modifier.weight(1f).fillMaxHeight())
            PlaylistCoverImage(covers[1], Modifier.weight(1f).fillMaxHeight())
        }
        3 -> Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                PlaylistCoverImage(covers[0], Modifier.weight(1f).fillMaxHeight())
                PlaylistCoverImage(covers[1], Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                PlaylistCoverImage(covers[2], Modifier.fillMaxSize())
            }
        }
        else -> Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                PlaylistCoverImage(covers[0], Modifier.weight(1f).fillMaxHeight())
                PlaylistCoverImage(covers[1], Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                PlaylistCoverImage(covers[2], Modifier.weight(1f).fillMaxHeight())
                PlaylistCoverImage(covers[3], Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun PlaylistCoverImage(track: Track, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = TrackCovers.peek(track.id),
        track.id,
    ) {
        value = TrackCovers.peek(track.id)
        if (value == null) value = TrackCovers.load(context, track)
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
