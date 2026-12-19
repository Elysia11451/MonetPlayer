package top.yg.monetplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.rectangle
import top.yg.monetplayer.data.LibrarySort
import top.yg.monetplayer.data.ShelfStore
import top.yg.monetplayer.model.Track
import android.widget.Toast

private val LibraryTitleTop = Space.x3
private val LibraryTitleHeight = 64.dp
private val LibraryHeaderContent =
    LibraryTitleTop + LibraryTitleHeight + 48.dp + Space.x3
private val LibraryHeaderFade = Space.x6
private val LibraryListTop = LibraryHeaderContent + LibraryHeaderFade + Space.x1

/**
 * 曲库页。
 *
 * 这一页只负责歌曲：搜索、排序、重新扫描、长按多选。
 * 歌单、收藏入口都不再放在这里——歌单在第二个一级页面，收藏是每行时长旁边的红心。
 *
 * 固定顶栏下面用渐隐遮罩 + 列表边缘渐进模糊形成"吸进去"的滚动边界；
 * 曲线是 Compose 1.13 的 BlurRadiusSpec，不是给每张卡片单独加 RenderEffect。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class,
)
@Composable
fun LibraryScreen(
    tracks: List<Track>,
    currentId: Long?,
    scanning: Boolean,
    onPlay: (Int, Rect?) -> Unit,
    onImport: () -> Unit,
    onRescan: () -> Unit,
    onDelete: (List<Track>) -> Unit,
    onSearch: () -> Unit = {},
    onAddToQueue: (List<Track>) -> Unit = {},
    favoriteIds: List<Long> = emptyList(),
    onToggleFavorite: (Long) -> Unit = {},
    onShelfChanged: () -> Unit = {},
    librarySort: LibrarySort = LibrarySort.TITLE,
    onSort: (LibrarySort) -> Unit = {},
    tier: MotionTier = MotionTier.STANDARD,
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    avScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val ms = LocalM3Motion.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val scrolling by remember {
        derivedStateOf { listState.isScrollInProgress || gridState.isScrollInProgress }
    }

    var selecting by remember { mutableStateOf(false) }
    val picked = remember { mutableStateMapOf<Long, Track>() }
    var addToPlaylistOpen by remember { mutableStateOf(false) }
    var createPlaylistOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var openingId by remember { mutableStateOf<Long?>(null) }
    val allSelected = tracks.isNotEmpty() && picked.size == tracks.size
    val toggleAll = {
        if (allSelected) picked.clear() else tracks.forEach { picked[it.id] = it }
    }
    val finishSelection = {
        selecting = false
        picked.clear()
    }

    BackHandler(enabled = selecting) { finishSelection() }

    Box(modifier.fillMaxSize()) {
        // 滚动内容先画，顶栏盖在它上面：歌曲滚进顶栏区域时会被渐进模糊 + 渐隐。
        when {
            scanning && tracks.isEmpty() -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = LibraryHeaderContent),
                contentAlignment = Alignment.Center,
            ) { ScanningState() }

            tracks.isEmpty() -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = LibraryHeaderContent),
                contentAlignment = Alignment.Center,
            ) { EmptyState(scanning = scanning, onScan = onRescan) }

            tier == MotionTier.FULL -> AlbumGrid(
                tracks = tracks,
                currentId = currentId,
                onPlay = onPlay,
                onLongSelect = { t ->
                    openingId = null
                    picked.clear()
                    picked[t.id] = t
                    selecting = true
                },
                selecting = selecting,
                picked = picked.keys,
                onToggleSelect = { t ->
                    if (picked.containsKey(t.id)) picked.remove(t.id) else picked[t.id] = t
                },
                favoriteIds = favoriteIds,
                onToggleFavorite = onToggleFavorite,
                contentTop = LibraryListTop,
                state = gridState,
                sharedScope = sharedScope,
                avScope = avScope,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEdgeBlur(),
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEdgeBlur(),
                contentPadding = PaddingValues(
                    start = Page.horizontal,
                    end = Page.horizontal,
                    top = LibraryListTop,
                    bottom = maxOf(Space.x8 * 3, LocalHomeBottomPadding.current + Space.x4),
                ),
                verticalArrangement = Arrangement.spacedBy(CardTokens.gap),
            ) {
                items(tracks, key = { it.id }, contentType = { "track-row" }) { t ->
                    TrackRow(
                        track = t,
                        playing = t.id == currentId,
                        selecting = selecting,
                        picked = picked.containsKey(t.id),
                        sharedScope = if (openingId == t.id) sharedScope else null,
                        avScope = if (openingId == t.id) avScope else null,
                        favorite = t.id in favoriteIds,
                        onToggleFavorite = { onToggleFavorite(t.id) },
                        onClick = { rect ->
                            if (selecting) {
                                if (picked.containsKey(t.id)) picked.remove(t.id) else picked[t.id] = t
                            } else {
                                openingId = t.id
                                onPlay(tracks.indexOf(t), rect)
                            }
                        },
                        onLongClick = {
                            if (!selecting) {
                                selecting = true
                                picked[t.id] = t
                            }
                        },
                    )
                }
            }
        }

        // 顶栏固定在页面顶部，像设置页的大标题；手指一滑就收起，停手后原位出现。
        val headerVisible = selecting || !scrolling
        AnimatedVisibility(
            visible = headerVisible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(ms.fastEffectsSpec()) +
                slideInVertically(ms.defaultSpatialSpec()) { -it / 4 },
            exit = fadeOut(ms.fastEffectsSpec()) +
                slideOutVertically(ms.fastSpatialSpec()) { -it / 4 },
        ) {
            LibraryHeaderGlass {
                if (selecting) {
                    SelectionBar(
                        count = picked.size,
                        allSelected = allSelected,
                        height = LibraryTitleHeight,
                        onClose = finishSelection,
                        onToggleAll = toggleAll,
                        onAddToPlaylist = { if (picked.isNotEmpty()) addToPlaylistOpen = true },
                        onCreatePlaylist = { if (picked.isNotEmpty()) createPlaylistOpen = true },
                        onAddToQueue = {
                            if (picked.isNotEmpty()) {
                                onAddToQueue(picked.values.toList())
                                Toast.makeText(context, "已加入队列（${picked.size} 首）", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDelete = {
                            val victims = picked.values.toList()
                            finishSelection()
                            if (victims.isNotEmpty()) onDelete(victims)
                        },
                    )
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = LibraryTitleTop)
                                .height(LibraryTitleHeight)
                                .padding(horizontal = Page.horizontal),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "曲库",
                                style = MaterialTheme.typography.headlineLargeEmphasized,
                                color = cs.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Box {
                                Md3eIconButton(
                                    onClick = { sortMenuOpen = true },
                                    contentDescription = "排序方式：${librarySort.label}",
                                    size = 40.dp,
                                    icon = { c -> SortIcon(color = c, size = 24.dp) },
                                )
                                DropdownMenuPopup(
                                    expanded = sortMenuOpen,
                                    onDismissRequest = { sortMenuOpen = false },
                                ) {
                                    DropdownMenuGroup(
                                        shapes = MenuDefaults.groupShape(0, 1),
                                    ) {
                                        LibrarySort.entries.forEachIndexed { index, sort ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        sort.label,
                                                        style = if (sort == librarySort) {
                                                            MaterialTheme.typography.bodyLargeEmphasized
                                                        } else MaterialTheme.typography.bodyLarge,
                                                        color = if (sort == librarySort) cs.primary else cs.onSurface,
                                                    )
                                                },
                                                shape = MenuDefaults.itemShape(
                                                    index,
                                                    LibrarySort.entries.size,
                                                ).shape,
                                                onClick = {
                                                    sortMenuOpen = false
                                                    onSort(sort)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            Md3eIconButton(
                                onClick = onRescan,
                                contentDescription = "重新扫描",
                                enabled = !scanning,
                                size = 40.dp,
                                icon = { c -> RefreshIcon(color = c, size = 24.dp) },
                                modifier = Modifier.padding(start = Space.x1),
                            )
                        }
                        SearchPill(onClick = onSearch)
                        Spacer(Modifier.height(Space.x3))
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !selecting && !scrolling,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = Page.horizontal,
                    bottom = LocalHomeBottomPadding.current + Space.x4,
                ),
            enter = fadeIn(ms.defaultEffectsSpec()) +
                scaleIn(ms.defaultSpatialSpec(), initialScale = 0.86f),
            exit = fadeOut(ms.fastEffectsSpec()) +
                scaleOut(ms.fastSpatialSpec(), targetScale = 0.9f),
        ) {
            MediumFloatingActionButton(
                onClick = onImport,
                shape = remember { PolygonShape(MaterialShapes.Cookie4Sided) },
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
            ) { PlusIcon(color = cs.onPrimary, size = 24.dp) }
        }
    }

    if (addToPlaylistOpen) {
        val playlists = remember(addToPlaylistOpen) { ShelfStore.playlists(context) }
        AddToPlaylistDialog(
            count = picked.size,
            playlists = playlists,
            onDismiss = { addToPlaylistOpen = false },
            onPick = { id ->
                val name = playlists.firstOrNull { it.id == id }?.name ?: ""
                val added = ShelfStore.addToPlaylist(context, id, picked.keys.toList())
                onShelfChanged()
                Toast.makeText(
                    context,
                    if (added > 0) "已加入「$name」$added 首" else "歌曲已在「$name」中",
                    Toast.LENGTH_SHORT,
                ).show()
                addToPlaylistOpen = false
                finishSelection()
            },
        )
    }
    if (createPlaylistOpen) {
        PlaylistNameDialog(
            title = "新建歌单",
            onDismiss = { createPlaylistOpen = false },
            onConfirm = { name ->
                val created = ShelfStore.createPlaylist(context, name)
                if (created != null) {
                    val added = ShelfStore.addToPlaylist(context, created.id, picked.keys.toList())
                    onShelfChanged()
                    Toast.makeText(
                        context,
                        "已创建「$name」并加入 $added 首",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                createPlaylistOpen = false
                finishSelection()
            },
        )
    }
}

/**
 * 顶栏的固定玻璃底：不是一整块实色，约 80% 的页面底色让下面的渐进模糊透出来，
 * 最后 24dp 完全渐隐到列表里。
 */
@Composable
private fun LibraryHeaderGlass(content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to cs.surfaceContainerLowest.copy(alpha = 0.82f),
                    0.70f to cs.surfaceContainerLowest.copy(alpha = 0.70f),
                    1f to cs.surfaceContainerLowest.copy(alpha = 0f),
                )
            )
            .padding(bottom = LibraryHeaderFade)
    ) { content() }
}

/** 搜索入口：一颗胶囊，不是输入框。 */
@Composable
private fun SearchPill(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = Page.horizontal)
            .fillMaxWidth()
            .height(48.dp)
            .clip(capsuleShape())
            .background(cs.surfaceContainerHigh)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
            )
            .padding(horizontal = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchIcon(cs.onSurfaceVariant, Modifier.size(20.dp))
        Spacer(Modifier.width(Space.x3))
        Text(
            "搜索歌曲、艺人或专辑",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
        )
    }
}

/** 多选时顶到标题位置的工具条。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    height: Dp,
    onClose: () -> Unit,
    onToggleAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onAddToQueue: () -> Unit,
    onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = Page.horizontal)) {
        Row(
            Modifier.fillMaxWidth().height(height),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x2),
        ) {
            Md3eIconButton(
                onClick = onClose,
                contentDescription = "退出多选",
                size = 40.dp,
                icon = { c -> BackIcon(c) },
            )
            Text(
                "已选 $count 首",
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
            )
            Md3eButton(
                text = if (allSelected) "取消全选" else "全选",
                onClick = onToggleAll,
                size = Md3eSize.XS,
                variant = Md3eVariant.TEXT,
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = Space.x2),
            horizontalArrangement = Arrangement.spacedBy(Space.x2, Alignment.End),
        ) {
            Md3eButton(
                text = "新建歌单",
                onClick = onCreatePlaylist,
                enabled = count > 0,
                size = Md3eSize.XS,
                variant = Md3eVariant.TONAL,
            )
            Md3eButton(
                text = "添加到歌单",
                onClick = onAddToPlaylist,
                enabled = count > 0,
                size = Md3eSize.XS,
                variant = Md3eVariant.TEXT,
            )
            Md3eButton(
                text = "添加到队列",
                onClick = onAddToQueue,
                enabled = count > 0,
                size = Md3eSize.XS,
                variant = Md3eVariant.TEXT,
            )
            Md3eButton(
                text = "从曲库移除",
                onClick = onDelete,
                enabled = count > 0,
                size = Md3eSize.XS,
                variant = Md3eVariant.FILLED,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    playing: Boolean,
    onClick: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
    selecting: Boolean = false,
    picked: Boolean = false,
    dragHandleModifier: Modifier? = null,
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    avScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    favorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onLongClick: () -> Unit = {},
    /** 灵动/标准档给行加一点浮起；沉静档传 false，保持平面。 */
    elevation: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val tier = LocalMotionTier.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val container = when {
        picked -> cs.primaryContainer
        playing -> cs.secondaryContainer
        else -> when (tier) {
            MotionTier.FULL -> cs.surfaceContainerHigh
            MotionTier.STANDARD -> cs.surfaceContainer
            MotionTier.IMMERSIVE -> cs.surfaceContainerLow
        }
    }
    val titleColor = when {
        picked -> cs.onPrimaryContainer
        playing -> cs.onSecondaryContainer
        else -> cs.onSurface
    }
    val subColor = when {
        picked -> cs.onPrimaryContainer
        playing -> cs.onSecondaryContainer
        else -> cs.onSurfaceVariant
    }
    val pillContainer = if (!picked && !playing) cs.tertiaryContainer else cs.surfaceContainerHighest
    val pillContent = if (!picked && !playing) cs.onTertiaryContainer else cs.onSurface
    val baseRadius = LocalCardRadius.current
    val corner by animateDpAsState(
        targetValue = if (pressed) Corner.l else baseRadius,
        animationSpec = if (pressed) ms.fastSpatialSpec() else ms.defaultSpatialSpec(),
        label = "track-row-corner",
    )
    val shape = remember(corner) { smoothShape(corner) }
    val bg by animateColorAsState(container, ms.fastEffectsSpec(), label = "track-row-bg")
    val pressScale by animateFloatAsState(
        targetValue = when {
            !pressed || tier == MotionTier.IMMERSIVE -> 1f
            tier == MotionTier.FULL -> 0.975f
            else -> 0.988f
        },
        animationSpec = ms.fastSpatialSpec(),
        label = "track-row-scale",
    )

    val coverModifier = if (sharedScope != null && avScope != null) {
        with(sharedScope) {
            Modifier.sharedBounds(
                rememberSharedContentState("cover-${track.id}"),
                animatedVisibilityScope = avScope,
                boundsTransform = rememberM3BoundsTransform(),
                resizeMode = androidx.compose.animation.SharedTransitionScope.ResizeMode
                    .scaleToBounds(ContentScale.Crop, Alignment.Center),
            )
        }
    } else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(bg)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = { onClick(null) },
                onLongClick = onLongClick,
            )
            .padding(horizontal = Space.x3, vertical = Space.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackCover(track = track, size = RowTokens.thumb, modifier = coverModifier)
        Spacer(Modifier.width(Space.x3))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = if (playing || picked) MaterialTheme.typography.bodyLargeEmphasized
                else MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = titleColor,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                track.artist,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = subColor,
            )
        }
        if (!selecting) {
            if (onToggleFavorite != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = onToggleFavorite,
                        )
                        .semantics {
                            contentDescription = if (favorite) {
                                "取消收藏 ${track.title}"
                            } else {
                                "收藏 ${track.title}"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    FavoriteIcon(
                        filled = favorite,
                        color = if (favorite) cs.error else subColor,
                        size = 20.dp,
                    )
                }
            }
            Box(
                Modifier
                    .height(32.dp)
                    .clip(capsuleShape())
                    .background(pillContainer)
                    .padding(horizontal = Space.x3),
                contentAlignment = Alignment.Center,
            ) {
                if (playing) {
                    PlayingBars(color = pillContent)
                } else {
                    Text(
                        mmss(track.durationMs),
                        style = MaterialTheme.typography.labelMedium
                            .copy(fontFeatureSettings = "tnum"),
                        color = pillContent,
                    )
                }
            }
        } else {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (picked) cs.primary else Color.Transparent)
                    .then(
                        if (picked) Modifier
                        else Modifier.border(2.dp, cs.outline, CircleShape)
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (picked) CheckIcon(color = cs.onPrimary, size = 15.dp)
            }
        }
        if (!selecting && dragHandleModifier != null) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .then(dragHandleModifier),
                contentAlignment = Alignment.Center,
            ) {
                DragHandleIcon(cs.onSurfaceVariant, size = 20.dp)
            }
        }
    }
}

/** 正在播的三根小柱子。静止的，不做逐帧动画——它只是状态，不是装饰。 */
@Composable
private fun PlayingBars(color: Color) {
    Canvas(Modifier.size(width = 18.dp, height = 14.dp)) {
        val barW = size.width / 5f
        val heights = floatArrayOf(0.55f, 1f, 0.7f)
        heights.forEachIndexed { i, h ->
            val bh = size.height * h
            drawRoundRect(
                color = color,
                topLeft = Offset(barW * (i * 2), size.height - bh),
                size = Size(barW, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScanningState() {
    val cs = MaterialTheme.colorScheme
    val polygons = remember {
        listOf(
            RoundedPolygon.circle(numVertices = 8, radius = 0.9f),
            RoundedPolygon.rectangle(
                width = 1f,
                height = 1f,
                rounding = CornerRounding(0.32f),
            ),
            RoundedPolygon.circle(numVertices = 4, radius = 0.7f),
        )
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LoadingIndicator(modifier = Modifier.size(64.dp), color = cs.primary, polygons = polygons)
    }
}

@Composable
private fun EmptyState(scanning: Boolean, onScan: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MonetPlaceholder(
            seed = 7,
            fillColor = cs.surfaceContainerHigh,
            lineColor = cs.outlineVariant,
            modifier = Modifier.size(120.dp),
        )
        Spacer(Modifier.height(18.dp))
        Text("暂无歌曲", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(
            "导入或扫描本地音乐",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.x5))
        Md3eButton(
            text = if (scanning) "扫描中…" else "扫描本地音乐",
            onClick = onScan,
            enabled = !scanning,
            variant = Md3eVariant.FILLED,
            size = Md3eSize.M,
        )
    }
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
