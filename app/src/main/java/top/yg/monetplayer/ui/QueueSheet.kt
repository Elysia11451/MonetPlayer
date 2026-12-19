package top.yg.monetplayer.ui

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.model.Track
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * 播放队列。
 *
 * 队列本来就在内存里（[PlaybackUi.queue]），之前只是没有入口——能听不能看。
 * 这里补的是"现在放的是第几首、后面还有什么"。
 *
 * 动效按 §5.5：当前项选中状态是**颜色过渡**（效果），队列增删导致的重新排列走
 * `Modifier.animateItem` 的位置弹簧（空间）。点一项是跳过去，不是重排整个列表。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    queue: List<Track>,
    currentIndex: Int,
    onPick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val m = LocalM3Motion.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var items by remember { mutableStateOf(queue) }
    LaunchedEffect(queue) { items = queue }
    val reorderState = rememberReorderableLazyListState(
        lazyListState = listState,
        scrollThresholdPadding = WindowInsets.systemBars.asPaddingValues(),
    ) { from, to ->
        if (from.index != to.index) {
            val next = items.toMutableList()
            val moved = next.removeAt(from.index)
            next.add(to.index.coerceIn(0, next.size), moved)
            items = next
            onMove(from.index, to.index)
        }
    }
    val moveAccessible: (Int, Int) -> Unit = { from, to ->
        if (from in items.indices && to in items.indices && from != to) {
            val next = items.toMutableList()
            val moved = next.removeAt(from)
            next.add(to, moved)
            items = next
            onMove(from, to)
        }
    }

    // 打开时把当前项滚进来：后面还有几十首的时候，别让人自己找
    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0) {
            // 初始定位不做动画：避免使用 Compose 默认弹簧，打开后的实际操作仍走 M3 token
            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = Page.horizontal)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = Space.x3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "播放队列",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = cs.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Text(
                    "${(currentIndex + 1).coerceAtLeast(1)} / ${queue.size}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.heightIn(max = 420.dp),
                contentPadding = PaddingValues(bottom = Space.x8),
            ) {
                itemsIndexed(
                    items,
                    key = { _, t -> t.id },
                    contentType = { _, _ -> "queue-row" },
                ) { i, track ->
                    val playing = i == currentIndex
                    ReorderableItem(reorderState, key = track.id) { _ ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            // §5.5：队列变化时，位置用弹簧重排（不是瞬移）
                            .animateItem(
                                fadeInSpec = m.fastEffectsSpec(),
                                placementSpec = m.defaultSpatialSpec(),
                                fadeOutSpec = m.fastEffectsSpec(),
                            )
                            .padding(vertical = 2.dp)
                            .clip(smoothShape(LocalCardRadius.current))
                            .background(
                                if (playing) cs.secondaryContainer else Color.Transparent
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                            ) { onPick(i) }
                            .height(RowTokens.height)
                            .padding(horizontal = Space.x2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TrackCover(track = track, size = 40.dp)
                        Spacer(Modifier.width(Space.x3))
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title,
                                style = if (playing) MaterialTheme.typography.bodyLargeEmphasized
                                else MaterialTheme.typography.bodyLarge,
                                color = if (playing) cs.onSecondaryContainer else cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                track.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (playing) cs.onSecondaryContainer else cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (playing) {
                            PlayingBars(
                                color = cs.onSecondaryContainer,
                                modifier = Modifier.padding(end = Space.x1),
                            )
                        } else {
                            Text(
                                "${i + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(end = Space.x2),
                            )
                        }
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .draggableHandle(
                                    onDragStarted = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragStopped = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                )
                                .semantics {
                                    contentDescription = "拖动排序"
                                    customActions = buildList {
                                        if (i > 0) add(
                                            CustomAccessibilityAction("上移") {
                                                moveAccessible(i, i - 1)
                                                true
                                            }
                                        )
                                        if (i < items.lastIndex) add(
                                            CustomAccessibilityAction("下移") {
                                                moveAccessible(i, i + 1)
                                                true
                                            }
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            DragHandleIcon(cs.onSurfaceVariant, size = 18.dp)
                        }
                        if (!playing) {
                            Md3eIconButton(
                                onClick = { onRemove(i) },
                                contentDescription = "移出队列",
                                size = 32.dp,
                                icon = { color -> ClearIcon(color) },
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}
