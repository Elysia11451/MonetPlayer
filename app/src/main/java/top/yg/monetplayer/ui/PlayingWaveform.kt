package top.yg.monetplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * 播放时的律动线条：一排圆头竖条，高度按两条不同频率的正弦叠加起伏。
 *
 * 条数按实际宽度自适应铺满，不再固定九根：播放页那一排是横向铺开的
 * "整条声波"，宽屏/平板也能一直延伸到容器两边。播放中每 33ms 推进一次
 * 相位（约 30fps，足够顺滑又不在低端机上吃帧）；暂停时振幅在 320ms 里
 * 收回到一条安静的细线。相位与振幅只在 Canvas 的绘制阶段读取，不驱动重组。
 */
@Composable
fun PlayingWaveform(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val phase = remember { mutableFloatStateOf(0f) }
    val amplitude by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        // 振幅是效果类变化：官方弹簧，临界阻尼不过冲。
        animationSpec = ms.fastEffectsSpec(),
        label = "waveform-amplitude",
    )
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            delay(33)
            phase.floatValue = (phase.floatValue + 0.07f) % 1f
        }
    }
    Canvas(modifier) {
        val barWidth = 3.dp.toPx()
        val gap = 5.dp.toPx()
        // 按容器宽度决定能放多少根，封顶 64 根，避免宽屏平板上画上百根。
        val bars = ((size.width + gap) / (barWidth + gap)).toInt().coerceIn(1, 64)
        val total = bars * barWidth + (bars - 1) * gap
        val startX = (size.width - total) / 2f
        val cy = size.height / 2f
        val p = phase.floatValue
        val amp = amplitude
        val brush = Brush.horizontalGradient(
            colors = listOf(cs.primary, cs.tertiary),
            startX = startX,
            endX = startX + total,
        )
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
        for (i in 0 until bars) {
            // 相位按 0..1 的横向位置展开：一条条竖起来的高度连成前后起伏的波，
            // 而不是各自乱跳。条数改变时波形密度不变。
            val u = if (bars <= 1) 0.5f else (i + 0.5f) / bars
            val a = sin((p * 2.0 * PI * 2.0 + u * 2.0 * PI * 1.3).toFloat())
            val b = sin((p * 2.0 * PI * 3.7 + u * 2.0 * PI * 2.1 + 1.2).toFloat())
            val level = (0.55f + 0.30f * a + 0.15f * b).coerceIn(0f, 1f)
            val barHeight = size.height * (0.14f + 0.86f * amp * level)
            val x = startX + i * (barWidth + gap)
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, cy - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = corner,
            )
        }
    }
}
