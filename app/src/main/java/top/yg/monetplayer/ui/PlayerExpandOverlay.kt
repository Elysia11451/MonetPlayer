package top.yg.monetplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 手指驱动的迷你条 → 播放页展开层。
 *
 * 这不是"过阈值以后换页"：它让一个剪裁窗口跟着手指从迷你条的矩形长成整屏。
 * 窗口内，迷你条内容先保留，播放页内容用 effects 曲线渐显；窗口的顶边、左右边和
 * 圆角都随进度连续变化（位置 / 尺寸 / 圆角属于 M3 的 spatial 类）。
 *
 * 我的设计决定（M3 未规定 mini player 的手势模板）：
 * - 进度直接由手指位移 / 迷你条顶边到屏幕顶边的距离得到；手指移动多少，边界长多少。
 * - 松手未拉满就回落；拉满才进入播放页。这样不会出现"拖到某个地方突然换页"。
 */
@Composable
fun PlayerExpandOverlay(
    progress: () -> Float,
    miniScheme: ColorScheme,
    expandRangePx: Float,
    onExpandStart: () -> Unit,
    onExpandDrag: (Float) -> Unit,
    onExpandEnd: (Float) -> Unit,
    player: @Composable () -> Unit,
    mini: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val miniTop = maxHeight - MiniPlayerMetrics.navBarHeight - navBottom -
            MiniPlayerMetrics.bottomGap - MiniPlayerMetrics.height
        val miniBottom = miniTop + MiniPlayerMetrics.height
        val miniLeft = Page.horizontal
        val miniRight = maxWidth - Page.horizontal
        val miniWidth = miniRight - miniLeft
        val miniHeight = MiniPlayerMetrics.height
        val cornerPx = with(density) { MiniPlayerMetrics.shape.toPx() }
        val miniLeftPx = with(density) { miniLeft.toPx() }
        val miniTopPx = with(density) { miniTop.toPx() }
        val miniRightPx = with(density) { miniRight.toPx() }
        val miniBottomPx = with(density) { miniBottom.toPx() }
        val surfaceColor = miniScheme.surfaceContainerHigh

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress().coerceIn(0f, 1f)
                    clip = true
                    // 窗口从迷你条的矩形，连续长到整屏。圆角同步从 28dp 收到 0。
                    shape = ExpandWindowShape(
                        p = p,
                        miniLeft = miniLeftPx,
                        miniTop = miniTopPx,
                        miniRight = miniRightPx,
                        miniBottom = miniBottomPx,
                        miniRadius = cornerPx,
                    )
                }
        ) {
            // 窗口的底色就是迷你条的颜色：播放页在它上面渐显，
            // 所以中途看到的是"这一条被拉长"，而不是挖了一块背景。
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(surfaceColor) }
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 透明度属于 effects，不能过冲；这里直接跟手指走，不再套弹簧。
                        val p = progress().coerceIn(0f, 1f)
                        val reveal = smootherStep(0.08f, 0.88f, p)
                        alpha = reveal
                        // 内容随着窗口长大轻轻放大到原尺寸，而不是硬切出来。
                        val s = 0.965f + 0.035f * reveal
                        scaleX = s
                        scaleY = s
                    }
            ) { player() }

            Box(
                Modifier
                    .offset {
                        IntOffset(miniLeftPx.roundToInt(), miniTopPx.roundToInt())
                    }
                    .size(miniWidth, miniHeight)
                    .graphicsLayer {
                        val p = progress().coerceIn(0f, 1f)
                        alpha = 1f - smootherStep(0.02f, 0.32f, p)
                        val s = 1f - 0.03f * smootherStep(0f, 0.4f, p)
                        scaleX = s
                        scaleY = s
                    }
            ) { mini() }

            // 展开窗口一出现，后续手指从页面任何位置继续拉都能接住；
            // 它盖在播放页预组合内容之上，所以未到阈值松手后的回弹阶段不会点到底下的控件，
            // 也不会再出现“迷你条被透明/半透明内容挡住、下一次拖不动”的情况。
            Box(
                Modifier
                    .matchParentSize()
                    .expandDragGesture(
                        range = expandRangePx.coerceAtLeast(1f),
                        progress = progress,
                        requireUp = false,
                        onStart = onExpandStart,
                        onDrag = onExpandDrag,
                        onEnd = onExpandEnd,
                    )
            )
        }
    }
}

/**
 * 一个把整块画布裁成"从迷你条长到整屏"的圆角矩形的 Shape。
 *
 * 播放页仍然按整屏排版，被这个窗口层层揭开；不是把整页做非等比缩放，
 * 那样文字和封面会被压扁。边界由手指决定，页面内容保持原生比例。
 */
private class ExpandWindowShape(
    private val p: Float,
    private val miniLeft: Float,
    private val miniTop: Float,
    private val miniRight: Float,
    private val miniBottom: Float,
    private val miniRadius: Float,
) : Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val left = lerp(miniLeft, 0f, p)
        val top = lerp(miniTop, 0f, p)
        val right = lerp(miniRight, size.width, p)
        val bottom = lerp(miniBottom, size.height, p)
        // 圆角先保持一会儿，最后一段才收成直角，过渡更像一块被拉开的布。
        val radius = lerp(miniRadius, 0f, smoothStep(0f, 0.78f, p))
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                radiusX = radius,
                radiusY = radius,
            )
        )
    }
}

private fun lerp(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private fun smoothStep(start: Float, stop: Float, value: Float): Float {
    val t = ((value - start) / (stop - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 五次缓动：起止比 smoothStep 更慢，中段过渡更柔，不给笔直的感觉。 */
private fun smootherStep(start: Float, stop: Float, value: Float): Float {
    val t = ((value - start) / (stop - start)).coerceIn(0f, 1f)
    return t * t * t * (t * (t * 6f - 15f) + 10f)
}
