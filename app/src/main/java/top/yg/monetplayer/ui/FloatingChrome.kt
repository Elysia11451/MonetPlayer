package top.yg.monetplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp

/**
 * 底部浮层的统一"抬起"语言：迷你播放条与导航条共用。
 *
 * 阴影比 Material 默认的 tonal surface 更有重量；上亮下暗的渐变和一圈细高光
 * 负责在深色主题下也把面从背景里托起来，而不是只靠黑色阴影。
 */
@Composable
internal fun Modifier.floatingShadow(shape: Shape, elevation: Dp): Modifier {
    val cs = MaterialTheme.colorScheme
    val factor = when (LocalMotionTier.current) {
        MotionTier.FULL -> 1f
        MotionTier.STANDARD -> 0.62f
        MotionTier.IMMERSIVE -> 0.36f
    }
    return shadow(
        elevation = elevation * factor,
        shape = shape,
        clip = false,
        ambientColor = cs.scrim.copy(alpha = 0.30f),
        spotColor = cs.scrim.copy(alpha = 0.45f),
    )
}

@Composable
internal fun floatingSurfaceBrush(base: Color): Brush {
    val cs = MaterialTheme.colorScheme
    return Brush.verticalGradient(
        0f to lerp(base, cs.surfaceBright, 0.16f),
        0.55f to base,
        1f to lerp(base, cs.surfaceDim, 0.18f),
    )
}

@Composable
internal fun floatingEdgeBrush(): Brush {
    val cs = MaterialTheme.colorScheme
    return Brush.verticalGradient(
        listOf(
            cs.surfaceBright.copy(alpha = 0.90f),
            cs.outlineVariant.copy(alpha = 0.35f),
        )
    )
}
