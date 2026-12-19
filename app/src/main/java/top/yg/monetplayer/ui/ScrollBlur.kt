package top.yg.monetplayer.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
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
