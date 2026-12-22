package top.yg.monetplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 播放页的流光背景。
 *
 * 两条取色的斜向光带缓慢扫过，叠上三个大半径、低透明度的径向光晕，
 * 靠缓慢漂移的相位产生"流动"，
 * 不启用整层实时高斯模糊：渐变本身的边缘已经足够柔，避免在手机上每帧
 * 做一次昂贵的 blur。歌曲播放或手指在歌词区域滑动时才会亮起，暂停后慢慢淡出。
 *
 * 速度刻意压得很低：一条光带完整扫过约 45 秒；相位每 40ms 更新一次（25fps），
 * 只在绘制阶段读取，所以不会驱动整页重组。
 */
@Composable
fun PlayerFlowAura(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val phase = remember { mutableFloatStateOf(0f) }
    val alpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 1400),
        label = "player-flow-alpha",
    )

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (isActive) {
            delay(40)
            phase.floatValue = (phase.floatValue + 0.0009f) % 1f
        }
    }

    Canvas(modifier) {
        val a = alpha
        if (a <= 0.001f) return@Canvas
        val p = phase.floatValue
        val tau = (2.0 * PI).toFloat()
        val w = size.width
        val h = size.height
        val strength = if (dark) 1f else 0.60f

        // 流动的斜向光带：主色和第三色交替，一条向右上扫，一条反向慢慢汇入。
        drawFlowingBand(
            colorA = cs.primary,
            colorB = cs.tertiary,
            progress = p,
            alpha = 0.14f * strength * a,
            angle = -16f,
        )
        drawFlowingBand(
            colorA = cs.secondary,
            colorB = cs.primary,
            progress = (p + 0.52f) % 1f,
            alpha = 0.10f * strength * a,
            angle = 14f,
        )
        drawSoftGlow(
            color = cs.primary,
            center = Offset(
                w * (0.16f + 0.14f * sin(tau * p)),
                h * (0.34f + 0.12f * cos(tau * p)),
            ),
            radius = w * 0.68f,
            alpha = 0.20f * strength * a,
        )
        drawSoftGlow(
            color = cs.tertiary,
            center = Offset(
                w * (0.84f - 0.14f * cos(tau * p)),
                h * (0.56f + 0.10f * sin(tau * p)),
            ),
            radius = w * 0.60f,
            alpha = 0.17f * strength * a,
        )
        drawSoftGlow(
            color = cs.secondary,
            center = Offset(
                w * (0.48f + 0.18f * sin(tau * p + 2.1f)),
                h * (0.84f - 0.06f * cos(tau * p)),
            ),
            radius = w * 0.72f,
            alpha = 0.14f * strength * a,
        )
    }
}

private fun DrawScope.drawFlowingBand(
    colorA: Color,
    colorB: Color,
    progress: Float,
    alpha: Float,
    angle: Float,
) {
    if (alpha <= 0f) return
    val w = size.width
    val h = size.height
    val bandWidth = w * 0.55f
    val x = -bandWidth + (w + bandWidth * 2f) * progress
    val bandHeight = hypot(w.toDouble(), h.toDouble()).toFloat() * 1.5f
    rotate(degrees = angle, pivot = Offset(w / 2f, h / 2f)) {
        drawRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.42f to colorA.copy(alpha = alpha),
                    0.58f to colorB.copy(alpha = alpha * 0.85f),
                    1f to Color.Transparent,
                ),
                startX = x,
                endX = x + bandWidth,
            ),
            topLeft = Offset(x, (h - bandHeight) / 2f),
            size = Size(bandWidth, bandHeight),
            blendMode = BlendMode.Screen,
        )
    }
}

private fun DrawScope.drawSoftGlow(
    color: Color,
    center: Offset,
    radius: Float,
    alpha: Float,
) {
    if (radius <= 0f || alpha <= 0f) return
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to color.copy(alpha = alpha),
                0.38f to color.copy(alpha = alpha * 0.52f),
                0.74f to color.copy(alpha = alpha * 0.14f),
                1f to Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
        blendMode = BlendMode.Screen,
    )
}
