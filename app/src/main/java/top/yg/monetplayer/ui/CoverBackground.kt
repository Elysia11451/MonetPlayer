package top.yg.monetplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.math.max

private data class BackdropSnapshot(
    val image: ImageBitmap?,
    val base: Color,
    val tintA: Color,
    val tintB: Color,
    val dark: Boolean,
)

/**
 * 播放页背景：取色柔光 + 封面底纹 → 压深渐变；流动的光带由 PlayerFlowAura 叠在上面。
 *
 * 切歌后颜色与背景不再交叉淡化，而是以封面中心为圆心、由内向外柔和铺开。
 * 旧画面垫底，新画面用带羽化的径向遮罩揭开：中心实、边缘透明，没有硬圆圈边；
 * 扩散用 spatial slow 弹簧，让边缘自然减速停下，而不是像计时器一样戛然而止。
 */
@Composable
fun SongBackdrop(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    revealKey: Any? = backdrop?.trackId,
    coverCenter: () -> Offset = { Offset.Zero },
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val ms = LocalM3Motion.current
    val tier = LocalMotionTier.current
    val snapshot = BackdropSnapshot(
        image = backdrop?.image,
        base = if (dark) scheme.surfaceContainerLowest else scheme.surfaceContainerLow,
        tintA = scheme.primary,
        tintB = scheme.tertiary,
        dark = dark,
    )
    val latest by rememberUpdatedState(snapshot)
    var last by remember { mutableStateOf(snapshot) }
    var previous by remember { mutableStateOf<BackdropSnapshot?>(null) }
    val reveal = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(revealKey) }

    LaunchedEffect(revealKey) {
        if (seen == revealKey) {
            if (!reveal.isRunning) last = latest
            return@LaunchedEffect
        }
        previous = last
        seen = revealKey
        reveal.snapTo(0f)
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = when (tier) {
                MotionTier.IMMERSIVE -> ms.fastEffectsSpec()
                // 临界阻尼的慢弹簧：边缘柔和铺开，到达时不过冲、不顿。
                MotionTier.STANDARD, MotionTier.FULL -> ms.softRevealSpec()
            },
        )
        previous = null
        last = latest
    }
    LaunchedEffect(snapshot) {
        if (!reveal.isRunning && seen == revealKey) last = snapshot
    }

    Box(modifier.fillMaxSize().background(snapshot.base)) {
        Canvas(Modifier.fillMaxSize()) {
            val old = previous
            if (old != null) drawBackdrop(old)
            val new = latest
            val r = reveal.value
            if (old == null || r >= 1f) {
                drawBackdrop(new)
            } else {
                val origin = coverCenter()
                val far = maxOf(
                    hypot(origin.x, origin.y),
                    hypot(size.width - origin.x, origin.y),
                    hypot(origin.x, size.height - origin.y),
                    hypot(size.width - origin.x, size.height - origin.y),
                )
                val radius = (far * r.coerceIn(0f, 1f)).coerceAtLeast(0.5f)
                val bounds = Rect(0f, 0f, size.width, size.height)
                drawContext.canvas.saveLayer(bounds, Paint())
                drawBackdrop(new)
                // 中心保持不透明，外侧三分之一渐隐到透明：扩散边缘是软的。
                val mask = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to Color.Black,
                        0.58f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    center = origin,
                    radius = radius,
                )
                drawRect(brush = mask, blendMode = BlendMode.DstIn)
                drawContext.canvas.restore()
            }
        }
    }
}

private fun DrawScope.drawBackdrop(s: BackdropSnapshot) {
    drawRect(s.base)
    // 封面只留一层低透明度底纹，让上面流动的取色光带成为背景的主角。
    s.image?.let { drawBlurFill(it, 0.32f) }
    bloom(s.tintA, size.width * 0.20f, size.height * 0.10f, size.height * 0.62f, if (s.dark) 0.30f else 0.16f)
    bloom(s.tintB, size.width * 0.92f, size.height * 0.86f, size.height * 0.55f, if (s.dark) 0.22f else 0.12f)
    drawRect(
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = if (s.dark) 0.12f else 0.00f),
            0.30f to Color.Black.copy(alpha = if (s.dark) 0.14f else 0.04f),
            0.56f to Color.Black.copy(alpha = if (s.dark) 0.30f else 0.16f),
            0.80f to Color.Black.copy(alpha = if (s.dark) 0.50f else 0.34f),
            1f to Color.Black.copy(alpha = if (s.dark) 0.62f else 0.46f),
        )
    )
}

private fun DrawScope.drawBlurFill(img: ImageBitmap, alpha: Float) {
    val scale = max(size.width / img.width, size.height / img.height)
    val w = (img.width * scale).toInt().coerceAtLeast(1)
    val h = (img.height * scale).toInt().coerceAtLeast(1)
    drawImage(
        image = img,
        dstOffset = IntOffset(((size.width - w) / 2f).toInt(), ((size.height - h) / 2f).toInt()),
        dstSize = IntSize(w, h),
        alpha = alpha.coerceIn(0f, 1f),
        filterQuality = FilterQuality.Low,
    )
}

private fun DrawScope.bloom(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to color.copy(alpha = alpha),
                0.45f to color.copy(alpha = alpha * 0.55f),
                0.78f to color.copy(alpha = alpha * 0.16f),
                1f to Color.Transparent,
            ),
            center = Offset(cx, cy),
            radius = r,
        ),
        radius = r,
        center = Offset(cx, cy),
        blendMode = BlendMode.Screen,
    )
}
