package top.yg.monetplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 悬浮层的统一"抬起"语言：迷你播放条、导航条、搜索条、播放控制区共用。
 *
 * 阴影比 Material 默认的 tonal surface 更有重量；上亮下暗的渐变和一圈细高光
 * 负责在深色主题下也把面从背景里托起来，而不是只靠黑色阴影。
 */
@Composable
internal fun Modifier.floatingShadow(shape: Shape, elevation: Dp): Modifier {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val factor = when (LocalMotionTier.current) {
        MotionTier.FULL -> 1f
        MotionTier.STANDARD -> if (dark) 0.72f else 0.62f
        MotionTier.IMMERSIVE -> if (dark) 0.46f else 0.36f
    }
    return shadow(
        elevation = elevation * factor * (if (dark) 1.18f else 1f),
        shape = shape,
        clip = false,
        ambientColor = cs.scrim.copy(alpha = if (dark) 0.50f else 0.30f),
        spotColor = cs.scrim.copy(alpha = if (dark) 0.68f else 0.45f),
    )
}

@Composable
internal fun floatingSurfaceBrush(base: Color): Brush {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    return Brush.verticalGradient(
        0f to lerp(base, cs.surfaceBright, if (dark) 0.24f else 0.16f),
        0.55f to base,
        1f to lerp(base, cs.surfaceDim, if (dark) 0.24f else 0.18f),
    )
}

@Composable
internal fun floatingEdgeBrush(): Brush {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    return Brush.verticalGradient(
        listOf(
            cs.surfaceBright.copy(alpha = if (dark) 1f else 0.85f),
            cs.surfaceBright.copy(alpha = if (dark) 0.30f else 0.12f),
            cs.outlineVariant.copy(alpha = if (dark) 0.55f else 0.35f),
        )
    )
}

/**
 * 阴影 + 渐变 + 边缘高光的完整组合。按钮/搜索条/控制托盘都只用这一套，
 * 暗色模式由 [floatingShadow] 和 [floatingSurfaceBrush] 自动加强。
 */
@Composable
internal fun Modifier.floatingPanel(shape: Shape, elevation: Dp, container: Color): Modifier =
    floatingShadow(shape, elevation)
        .clip(shape)
        .background(floatingSurfaceBrush(container), shape)
        .border(1.dp, floatingEdgeBrush(), shape)
