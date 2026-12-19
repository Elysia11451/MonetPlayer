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
 * 播放中每 33ms 推进一次相位（约 30fps，足够顺滑又不在低端机上吃帧）；
 * 暂停时振幅在 320ms 里收回到一条安静的细线。相位与振幅只在 Canvas
 * 的绘制阶段读取，不驱动所在页面重组。
 */
@Composable
fun PlayingWaveform(
    active: Boolean,
    modifier: Modifier = Modifier,
    bars: Int = 9,
) {
    val cs = MaterialTheme.colorScheme
    val phase = remember { mutableFloatStateOf(0f) }
    val amplitude by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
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
        val gap = 4.dp.toPx()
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
            val a = sin((p * 2.0 * PI * 2.0).toFloat() + i * 0.9f)
            val b = sin((p * 2.0 * PI * 3.7).toFloat() + i * 1.7f + 1.2f)
            val level = (0.55f + 0.30f * a + 0.15f * b).coerceIn(0f, 1f)
            val barHeight = size.height * (0.16f + 0.84f * amp * level)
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
