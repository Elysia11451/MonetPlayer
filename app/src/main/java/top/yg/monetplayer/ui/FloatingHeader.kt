package top.yg.monetplayer.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 悬浮头部在滚动时的显示/隐藏状态。
 *
 * 只在向下滚过一小段距离时隐藏，向上滚立即恢复；回到顶部必定显示。
 * 用 NestedScrollConnection 读取用户拖动，不依赖每一帧重组。
 */
class HeaderScrollState(
    val hidden: Boolean,
    val connection: NestedScrollConnection,
)

@Composable
fun rememberListHeaderState(state: LazyListState): HeaderScrollState {
    var hidden by remember(state) { mutableStateOf(false) }
    val acc = remember(state) { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 18.dp.toPx() }
    val connection = remember(state, threshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val dy = available.y
                    if (dy < 0f) {
                        acc.floatValue = (acc.floatValue + dy).coerceAtMost(0f)
                        if (acc.floatValue <= -threshold && !hidden) {
                            hidden = true
                            acc.floatValue = 0f
                        }
                    } else if (dy > 0f) {
                        acc.floatValue = (acc.floatValue + dy).coerceAtLeast(0f)
                        if (acc.floatValue >= threshold && hidden) {
                            hidden = false
                            acc.floatValue = 0f
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.canScrollBackward }.collect { canBack ->
            if (!canBack && hidden) hidden = false
        }
    }
    return HeaderScrollState(hidden, connection)
}

@Composable
fun rememberGridHeaderState(state: LazyGridState): HeaderScrollState {
    var hidden by remember(state) { mutableStateOf(false) }
    val acc = remember(state) { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 18.dp.toPx() }
    val connection = remember(state, threshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val dy = available.y
                    if (dy < 0f) {
                        acc.floatValue = (acc.floatValue + dy).coerceAtMost(0f)
                        if (acc.floatValue <= -threshold && !hidden) {
                            hidden = true
                            acc.floatValue = 0f
                        }
                    } else if (dy > 0f) {
                        acc.floatValue = (acc.floatValue + dy).coerceAtLeast(0f)
                        if (acc.floatValue >= threshold && hidden) {
                            hidden = false
                            acc.floatValue = 0f
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.canScrollBackward }.collect { canBack ->
            if (!canBack && hidden) hidden = false
        }
    }
    return HeaderScrollState(hidden, connection)
}
