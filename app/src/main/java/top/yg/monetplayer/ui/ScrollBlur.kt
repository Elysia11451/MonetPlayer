package top.yg.monetplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 列表滚动边缘的渐进模糊。
 *
 * Compose 1.13 的 BlurRadiusSpec 只模糊这个 modifier 自己的内容，不采样后面的图层；
 * 所以把它挂在 LazyColumn / LazyVerticalGrid 上，内容滚进顶部/底部区域时自然变糊。
 * 这里只负责"糊"，颜色渐隐由页面遮罩完成，两者叠在一起就是内容被吸进边缘的效果。
 *
 * 设计决定（非 M3 token）：上下各 20dp 模糊半径，0→0.18 / 0.80→1 的过渡区间。
 * M3 没有定义滚动边缘模糊；M3E 的渐进模糊 API 属于 Compose 1.13 平台能力。
 */
fun Modifier.scrollEdgeBlur(
    top: Boolean = true,
    bottom: Boolean = true,
    radius: Dp = 20.dp,
    topEndFraction: Float = 0.10f,
    bottomStartFraction: Float = 0.90f,
): Modifier {
    if (!top && !bottom) return this
    val stops = buildList {
        if (top) {
            add(BlurStop(0f, radius))
            add(BlurStop(topEndFraction.coerceIn(0.001f, 0.99f), 0.dp))
        } else {
            add(BlurStop(0f, 0.dp))
        }
        if (bottom) {
            add(BlurStop(bottomStartFraction.coerceIn(0.001f, 0.999f), 0.dp))
            add(BlurStop(1f, radius))
        } else {
            add(BlurStop(1f, 0.dp))
        }
    }.sortedBy { it.fraction }
    return blur {
        blurRadiusSpec = BlurRadiusSpec.verticalGradient(stops)
        edgeTreatment = BlurredEdgeTreatment.Rectangle
    }
}

/** 列表是否已经离开顶部（只在这个布尔翻转时触发重组，不跟着每一像素跳动）。 */
@Composable
fun rememberListScrolled(state: LazyListState): Boolean {
    val scrolled by remember(state) {
        derivedStateOf {
            state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0
        }
    }
    return scrolled
}

/** 网格版：与 [rememberListScrolled] 相同，判断第一行是否滚出了顶部。 */
@Composable
fun rememberGridScrolled(state: LazyGridState): Boolean {
    val scrolled by remember(state) {
        derivedStateOf {
            state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0
        }
    }
    return scrolled
}

/**
 * 固定顶栏下方的渐隐阴影：列表开始滚动时淡入，停回顶部时淡出。
 * 不接收点击，真正的触控仍然落在列表上。尺寸由调用方决定
 * （matchParentSize 给顶栏做底，或固定高度给列表上缘做过渡）。
 */
@Composable
fun TopEdgeScrim(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = ms.fastEffectsSpec(),
        label = "top-edge-scrim",
    )
    Box(
        modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .background(
                Brush.verticalGradient(
                    0f to cs.surfaceContainerLowest.copy(alpha = 0.94f),
                    0.55f to cs.surfaceContainerLowest.copy(alpha = 0.58f),
                    1f to Color.Transparent,
                )
            )
    )
}
