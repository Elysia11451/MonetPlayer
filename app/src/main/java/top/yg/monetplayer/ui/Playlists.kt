package top.yg.monetplayer.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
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
    onSetFavorite: ((List<Long>, Boolean) -> Unit)? = null,
    onShelfChanged: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val ms = LocalM3Motion.current
    var items by remember(collectionKey) { mutableStateOf(tracks) }
    LaunchedEffect(tracks) { items = tracks }
    var selecting by remember(collectionKey) { mutableStateOf(false) }
    val picked = remember(collectionKey) { mutableStateMapOf<Long, Track>() }
    var menuOpen by remember { mutableStateOf(false) }
    var addToPlaylistOpen by remember(collectionKey) { mutableStateOf(false) }
    val favoriteSet = remember(favoriteIds) { favoriteIds.toSet() }

    BackHandler(enabled = selecting) {
        selecting = false
        picked.clear()
    }

    val listState = rememberLazyListState()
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
                if (onSetFavorite != null) {
                    val selectedIds = picked.keys.toList()
                    val allFavorite = selectedIds.isNotEmpty() &&
                        selectedIds.all { it in favoriteSet }
                    Md3eIconButton(
                        onClick = {
                            if (selectedIds.isNotEmpty()) {
                                onSetFavorite(selectedIds, !allFavorite)
                                Toast.makeText(
                                    context,
                                    if (allFavorite) {
                                        "已取消收藏 ${selectedIds.size} 首"
                                    } else {
                                        "已收藏 ${selectedIds.size} 首"
                                    },
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        contentDescription = if (allFavorite) "取消收藏" else "收藏",
                        size = 40.dp,
                        contentColor = if (allFavorite) cs.primary else cs.onSurfaceVariant,
                        icon = { c ->
                            FavoriteIcon(
                                filled = allFavorite,
                                color = c,
                                size = 22.dp,
                            )
                        },
                    )
                    Md3eIconButton(
                        onClick = { if (picked.isNotEmpty()) addToPlaylistOpen = true },
                        contentDescription = "添加到歌单",
                        size = 40.dp,
                        icon = { c -> PlaylistAddIcon(c, size = 22.dp) },
                    )
                }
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
                if (onRemoveTracks != null || onSetFavorite != null) {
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
            Box(Modifier.fillMaxSize()) {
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
            }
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
                picked.clear()
                selecting = false
            },
        )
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
