package top.yg.monetplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.data.ShelfStore
import top.yg.monetplayer.data.UserStore
import top.yg.monetplayer.model.Track
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * 歌单/收藏/最近共用的详情屏。歌单可编辑（添加、移出、重排、改名、删除），
 * 收藏和最近只读可播放（收藏也允许移除收藏）。三种模式共用一套视觉。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistDetailScreen(
    collectionKey: String,
    title: String,
    tracks: List<Track>,
    currentId: Long?,
    editable: Boolean,
    onBack: () -> Unit,
    onPlay: (Int) -> Unit,
    onAddTracks: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    removeLabel: String = "从歌单移除",
    onRemoveTracks: ((List<Long>) -> Unit)? = null,
    onReorder: ((List<Long>) -> Unit)? = null,
    favoriteIds: List<Long> = emptyList(),
    onToggleFavorite: (Long) -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val ms = LocalM3Motion.current
    var items by remember(collectionKey) { mutableStateOf(tracks) }
    LaunchedEffect(tracks) { items = tracks }
    var selecting by remember(collectionKey) { mutableStateOf(false) }
    val picked = remember(collectionKey) { mutableStateMapOf<Long, Track>() }
    var menuOpen by remember { mutableStateOf(false) }
    // 歌单默认用封面卡片浏览；列表视图保留，专门用来拖动排序 / 批量管理。
    var cardView by remember(collectionKey) { mutableStateOf(true) }
    val favoriteSet = remember(favoriteIds) { favoriteIds.toSet() }

    BackHandler(enabled = selecting) {
        selecting = false
        picked.clear()
    }

    val listState = rememberLazyListState()
    val scrolled = rememberListScrolled(listState)
    val reorderState = rememberReorderableLazyListState(
        lazyListState = listState,
        scrollThresholdPadding = WindowInsets.systemBars.asPaddingValues(),
    ) { from, to ->
        if (items.size > 1 && from.index != to.index) {
            val next = items.toMutableList()
            val moved = next.removeAt(from.index)
            next.add(to.index.coerceIn(0, next.size), moved)
            items = next
        }
    }
    // 拖拽之外给 TalkBack / 单指操作留一条等价路径：上移、下移。
    val moveAccessible: (Int, Int) -> Unit = { from, to ->
        if (from in items.indices && to in items.indices && from != to) {
            val next = items.toMutableList()
            val moved = next.removeAt(from)
            next.add(to, moved)
            items = next
            onReorder?.invoke(next.map { it.id })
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
                contentDescription = "返回",
                size = 40.dp,
                icon = { color -> BackIcon(color) },
            )
            Spacer(Modifier.width(Space.x2))
            Column(
                Modifier
                    .weight(1f)
                    .semantics { heading() }
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${items.size} 首 · ${durationLabel(items.sumOf { it.durationMs })}",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (!selecting) {
                Md3eIconButton(
                    onClick = { cardView = !cardView },
                    contentDescription = if (cardView) "切换为列表" else "切换为卡片",
                    size = 40.dp,
                    icon = { color ->
                        if (cardView) ViewListIcon(color, size = 22.dp)
                        else GridViewIcon(color, size = 22.dp)
                    },
                )
            }
            if (editable && (onRename != null || onDelete != null)) {
                Box {
                    Md3eIconButton(
                        onClick = { menuOpen = true },
                        contentDescription = "歌单管理",
                        size = 40.dp,
                        icon = { color -> MoreIcon(color) },
                    )
                    val itemCount = (if (onRename != null) 1 else 0) +
                        (if (onDelete != null) 1 else 0)
                    DropdownMenuPopup(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShape(0, 1),
                        ) {
                            if (onRename != null) {
                                DropdownMenuItem(
                                    text = { Text("重命名", color = cs.onSurface) },
                                    shape = MenuDefaults.itemShape(0, itemCount).shape,
                                    leadingIcon = {
                                        EditIcon(cs.onSurfaceVariant, size = 22.dp)
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onRename()
                                    },
                                )
                            }
                            if (onDelete != null) {
                                DropdownMenuItem(
                                    text = { Text("删除歌单", color = cs.error) },
                                    shape = MenuDefaults.itemShape(
                                        if (onRename != null) 1 else 0,
                                        itemCount,
                                    ).shape,
                                    leadingIcon = {
                                        DeleteIcon(cs.error, size = 22.dp)
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDelete()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selecting) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Page.horizontal, vertical = Space.x2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                Text(
                    "已选 ${picked.size} 首",
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (onRemoveTracks != null) {
                    Md3eButton(
                        text = removeLabel,
                        onClick = {
                            if (picked.isNotEmpty()) {
                                onRemoveTracks(picked.keys.toList())
                                picked.clear()
                                selecting = false
                            }
                        },
                        enabled = picked.isNotEmpty(),
                        variant = Md3eVariant.FILLED,
                        size = Md3eSize.XS,
                    )
                }
                Md3eButton(
                    text = "取消",
                    onClick = {
                        selecting = false
                        picked.clear()
                    },
                    variant = Md3eVariant.TEXT,
                    size = Md3eSize.XS,
                )
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Page.horizontal, vertical = Space.x2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                Md3eButton(
                    text = "播放全部",
                    onClick = { if (items.isNotEmpty()) onPlay(0) },
                    enabled = items.isNotEmpty(),
                    variant = Md3eVariant.TONAL,
                    size = Md3eSize.XS,
                )
                if (editable && onAddTracks != null) {
                    Md3eButton(
                        text = "添加歌曲",
                        onClick = onAddTracks,
                        variant = Md3eVariant.TEXT,
                        size = Md3eSize.XS,
                        icon = { color, size -> PlaylistAddIcon(color, size) },
                    )
                }
                Spacer(Modifier.weight(1f))
                if (onRemoveTracks != null) {
                    Md3eButton(
                        text = "多选",
                        onClick = { selecting = true },
                        variant = Md3eVariant.TEXT,
                        size = Md3eSize.XS,
                    )
                }
            }
        }

        if (items.isEmpty()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = Page.horizontal),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MonetPlaceholder(
                    seed = title.hashCode(),
                    fillColor = cs.surfaceContainerHigh,
                    lineColor = cs.outlineVariant,
                    modifier = Modifier.size(108.dp),
                )
                Spacer(Modifier.height(Space.x4))
                Text(
                    if (editable) "歌单为空" else "暂无歌曲",
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
                if (editable && onAddTracks != null) {
                    Spacer(Modifier.height(Space.x4))
                    Md3eButton(
                        text = "添加歌曲",
                        onClick = onAddTracks,
                        variant = Md3eVariant.FILLED,
                        size = Md3eSize.S,
                        icon = { color, size -> PlusIcon(color, size) },
                    )
                }
            }
        } else {
            val bottomPadding = maxOf(Space.x8 * 3, LocalHomeBottomPadding.current + Space.x4)
            if (cardView) {
                SongCardGrid(
                    items = items,
                    currentId = currentId,
                    favoriteSet = favoriteSet,
                    selecting = selecting,
                    picked = picked,
                    onToggleFavorite = onToggleFavorite,
                    onTogglePick = { track ->
                        if (picked.containsKey(track.id)) picked.remove(track.id)
                        else picked[track.id] = track
                    },
                    onPlay = onPlay,
                    onLongPress = { track ->
                        if (!selecting) {
                            selecting = true
                            picked.clear()
                            picked[track.id] = track
                        }
                    },
                    contentPadding = PaddingValues(
                        start = Page.horizontal,
                        end = Page.horizontal,
                        top = Space.x2,
                        bottom = bottomPadding,
                    ),
                )
            } else {
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEdgeBlur(top = scrolled, bottom = true),
                contentPadding = PaddingValues(
                    start = Page.horizontal,
                    end = Page.horizontal,
                    top = Space.x2,
                    bottom = bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(CardTokens.gap),
            ) {
                itemsIndexed(
                    items = items,
                    key = { _, track -> track.id },
                    contentType = { _, _ -> "playlist-row" },
                ) { index, track ->
                    ReorderableItem(reorderState, key = track.id) { _ ->
                        val handle = if (editable && !selecting && onReorder != null) {
                            Modifier.draggableHandle(
                                onDragStarted = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDragStopped = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onReorder?.invoke(items.map { it.id })
                                },
                            ).semantics {
                                contentDescription = "拖动排序"
                                customActions = buildList {
                                    if (index > 0) add(
                                        CustomAccessibilityAction("上移") {
                                            moveAccessible(index, index - 1)
                                            true
                                        }
                                    )
                                    if (index < items.lastIndex) add(
                                        CustomAccessibilityAction("下移") {
                                            moveAccessible(index, index + 1)
                                            true
                                        }
                                    )
                                }
                            }
                        } else null
                        TrackRow(
                            track = track,
                            playing = track.id == currentId,
                            favorite = track.id in favoriteSet,
                            onToggleFavorite = { onToggleFavorite(track.id) },
                            onClick = {
                                if (selecting) {
                                    if (picked.containsKey(track.id)) picked.remove(track.id)
                                    else picked[track.id] = track
                                } else {
                                    onPlay(index)
                                }
                            },
                            modifier = Modifier.animateItem(
                                fadeInSpec = ms.fastEffectsSpec(),
                                placementSpec = ms.defaultSpatialSpec(),
                                fadeOutSpec = ms.fastEffectsSpec(),
                            ),
                            selecting = selecting,
                            picked = picked.containsKey(track.id),
                            dragHandleModifier = handle,
                            onLongClick = {
                                if (!selecting) {
                                    selecting = true
                                    picked.clear()
                                    picked[track.id] = track
                                }
                            },
                        )
                    }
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
}

/**
 * 歌单歌曲的封面卡片网格。参考抖音收藏那种"一屏多张封面"的浏览方式，
 * 但卡片、圆角、按压反馈、选中态全部沿用本应用的 M3E 语言：
 * 方封面 + 底部渐变压字 + 细边框，不是把别人的界面抄过来。
 */
@Composable
internal fun SongCardGrid(
    items: List<Track>,
    currentId: Long?,
    favoriteSet: Set<Long>,
    selecting: Boolean,
    picked: Map<Long, Track>,
    onToggleFavorite: (Long) -> Unit,
    onTogglePick: (Track) -> Unit,
    onPlay: (Int) -> Unit,
    onLongPress: (Track) -> Unit,
    contentPadding: PaddingValues,
    showFavorite: Boolean = true,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 148.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(Space.x3),
        verticalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        gridItemsIndexed(
            items = items,
            key = { _, item -> item.id },
            contentType = { _, _ -> "song-card" },
        ) { index, track ->
            SongCard(
                track = track,
                playing = track.id == currentId,
                favorite = track.id in favoriteSet,
                selecting = selecting,
                picked = picked.containsKey(track.id),
                onClick = {
                    if (selecting) onTogglePick(track) else onPlay(index)
                },
                onLongClick = { onLongPress(track) },
                onToggleFavorite = { onToggleFavorite(track.id) },
                showFavorite = showFavorite,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongCard(
    track: Track,
    playing: Boolean,
    favorite: Boolean,
    selecting: Boolean,
    picked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    showFavorite: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val radius = LocalCardRadius.current
    val shape = remember(radius) { smoothShape(radius) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = ms.fastSpatialSpec(),
        label = "song-card-press",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(cs.surfaceContainerHigh)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick,
            )
    ) {
        CardCover(track = track, modifier = Modifier.fillMaxSize())
        // 底部渐变压暗，保证歌名 / 艺人在任何封面颜色上都读得清。
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to Color.Black.copy(alpha = 0.18f),
                        1f to Color.Black.copy(alpha = 0.82f),
                    )
                )
        )
        if (playing && !selecting) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(Space.x2)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.38f)),
                contentAlignment = Alignment.Center,
            ) {
                PlayingBars(Color.White, Modifier.size(14.dp))
            }
        }
        if (!selecting && showFavorite) {
            Md3eIconButton(
                onClick = onToggleFavorite,
                contentDescription = if (favorite) "取消收藏" else "收藏",
                variant = Md3eVariant.TEXT,
                size = 32.dp,
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Space.x1),
                icon = { color -> FavoriteIcon(favorite, color = color, size = 19.dp) },
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = Space.x3, vertical = Space.x2 + Space.x1),
        ) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selecting) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        if (picked) cs.primary.copy(alpha = 0.30f)
                        else Color.Black.copy(alpha = 0.16f)
                    )
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(Space.x2)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (picked) cs.primary else Color.White.copy(alpha = 0.92f))
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (picked) CheckIcon(color = cs.onPrimary, size = 16.dp)
            }
        }
    }
}

@Composable
private fun CardCover(track: Track, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = TrackCovers.peek(track.id),
        track.id,
    ) {
        value = TrackCovers.peek(track.id)
        if (value == null) value = TrackCovers.load(context, track)
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun PlaylistNameDialog(
    title: String,
    initial: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("歌单名称") },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun DeletePlaylistDialog(
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除歌单") },
        text = { Text("删除「$name」只会移除歌单，不会删除本地歌曲。") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("删除") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 多选歌曲后选择已有歌单。新建歌单是多选工具条上的独立动作。 */
@Composable
fun AddToPlaylistDialog(
    count: Int,
    playlists: List<ShelfStore.Playlist>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加 $count 首到歌单") },
        text = {
            if (playlists.isEmpty()) {
                Text(
                    "暂无歌单，请先在曲库中新建歌单。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            } else {
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(playlists, key = { it.id }) { p ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onPick(p.id) }
                                .padding(horizontal = Space.x2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    p.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${p.ids.size} 首",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 从曲库里挑还没在这个歌单里的歌。 */
@Composable
fun AddTracksDialog(
    available: List<Track>,
    existingIds: Set<Long>,
    onDismiss: () -> Unit,
    onAdd: (List<Long>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val candidates = remember(available, existingIds, query) {
        val q = query.trim()
        available.filter { it.id !in existingIds && (
            q.isEmpty() ||
                it.title.contains(q, true) ||
                it.artist.contains(q, true) ||
                it.album.contains(q, true)
            ) }
    }
    val selected = remember { mutableStateMapOf<Long, Track>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加歌曲") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("搜索歌曲、艺人或专辑") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Space.x2))
                if (candidates.isEmpty()) {
                    Text(
                        "没有匹配的歌曲",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = Space.x4),
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(candidates, key = { it.id }) { track ->
                            TrackRow(
                                track = track,
                                playing = false,
                                onClick = {
                                    if (selected.containsKey(track.id)) selected.remove(track.id)
                                    else selected[track.id] = track
                                },
                                selecting = true,
                                picked = selected.containsKey(track.id),
                                onLongClick = {
                                    if (selected.containsKey(track.id)) selected.remove(track.id)
                                    else selected[track.id] = track
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(selected.keys.toList()) },
                enabled = selected.isNotEmpty(),
            ) { Text("添加（${selected.size}）") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun durationLabel(ms: Long): String {
    val totalMin = (ms / 60000L).coerceAtLeast(0L)
    val hours = totalMin / 60
    val minutes = totalMin % 60
    return if (hours > 0) "${hours} 小时 ${minutes} 分" else "${minutes} 分钟"
}
