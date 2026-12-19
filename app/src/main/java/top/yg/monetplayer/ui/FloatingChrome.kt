package top.yg.monetplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
internal fun Modifier.floatingPanel(
    shape: Shape,
    elevation: Dp,
    container: Color,
    grain: Float = 0.7f,
): Modifier {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val grainBrush = remember { MonetMaterial.grainBrush(1f) }
    // 颗粒 + 顶部一道柔光 + 底部一点内阴影：让面板有"受光的材料"感，
    // 而不是一块贴在墙上的纯色。画在 border 之前，细高光仍压在最后一层。
    val highlight = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.16f else 0.26f),
        0.36f to Color.Transparent,
    )
    val innerShade = Brush.verticalGradient(
        0.68f to Color.Transparent,
        1f to Color.Black.copy(alpha = if (dark) 0.20f else 0.10f),
    )
    return floatingShadow(shape, elevation)
        .clip(shape)
        .background(floatingSurfaceBrush(container), shape)
        .drawWithContent {
            drawRect(grainBrush, alpha = grain)
            drawRect(highlight)
            drawRect(innerShade)
            drawContent()
        }
        .border(1.dp, floatingEdgeBrush(), shape)
}

/**
 * 悬浮圆形图标按钮：和迷你条、导航条同一套"抬起"语言。
 *
 * 阴影、渐变底、细高光、颗粒、按压缩放都集中在这里，歌单页的搜索 / 新建
 * 这类需要"浮起来但不抢主内容"的入口统一用它，不再散落各写一遍。
 */
@Composable
internal fun FloatingIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    container: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    elevation: Dp = 12.dp,
    icon: @Composable (Color) -> Unit,
) {
    val ms = LocalM3Motion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = ms.fastSpatialSpec(),
        label = "floating-button-press",
    )
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics { this.contentDescription = contentDescription }
            .floatingPanel(
                shape = CircleShape,
                elevation = elevation,
                container = container,
            )
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = false),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        icon(contentColor)
    }
}
