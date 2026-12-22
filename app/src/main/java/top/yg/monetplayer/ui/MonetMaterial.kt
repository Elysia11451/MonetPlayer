package top.yg.monetplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.data.BackdropMode
import kotlin.random.Random

/**
 * 「材质」：让面板不再是贴上去的一块纯色。
 *
 * 纯色块看起来像贴在墙上，是因为它同时缺少三样东西：
 * 1) **竖直的明暗差**——真实的板面受光不均匀，上边总比下边亮一点点；
 * 2) **颗粒**——屏幕上的纯色是死的，加一点极淡的噪点立刻有"材料感"；
 * 3) **和底色的关联**——面板的颜色应该是背景色的"上一层音调"，不是另一个色。
 *
 * 这三条都不是 M3 的彩色令牌能给的，但 M3 的 tonal surface 思路就是这个：
 * 高度用"音调"表达，而不是投影。参考椒盐音乐的材质做法（采样背景 → 模糊 → 染色 → 噪点）
 * 的第一层：[Salt UI · 材质](https://moriafly.com/program/salt-ui/foundations/material.html)。
 *
 * 噪点用一张 32×32 的位图平铺成着色器，一次绘制调用，不做逐像素计算。
 */
object MonetMaterial {
    /** 32×32 的透明噪点贴图，全局只生成一次。 */
    val grainBitmap: ImageBitmap by lazy {
        val size = 32
        val pixels = IntArray(size * size)
        val rnd = Random(7)
        for (i in pixels.indices) {
            // 黑白两侧都撒一点：只往亮里撒会发灰，只往暗里撒会发脏
            val v = rnd.nextInt(0, 256)
            val a = (rnd.nextFloat() * 26f).toInt()          // 0..25
            pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        android.graphics.Bitmap
            .createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    }

    fun grainBrush(alpha: Float): Brush = ShaderBrush(
        ImageShader(grainBitmap, TileMode.Repeated, TileMode.Repeated)
    ).let { brush ->
        // ShaderBrush 的 alpha 由绘制时的 ColorFilter 决定；这里包一层便于统一调用
        brush
    }

    /** 面板底色：上亮下暗的一条极缓的竖直渐变。 */
    fun panelBrush(container: Color, lifted: Float = 0.06f): Brush {
        val top = lerp(container, Color.White, lifted)
        val bottom = lerp(container, Color.Black, lifted * 0.5f)
        return Brush.verticalGradient(0f to top, 1f to bottom)
    }
}

/**
 * 律动模式的悬浮层：阴影比普通 M3 抬升略重，再叠一条上亮下暗的渐变。
 * 经典模式不使用这些旧版润色，保持仓库 9.4 的平面表面。
 */
@Composable
private fun Modifier.livelyShadow(shape: Shape, elevation: Dp): Modifier {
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
private fun livelySurfaceBrush(base: Color): Brush {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    return Brush.verticalGradient(
        0f to lerp(base, cs.surfaceBright, if (dark) 0.24f else 0.16f),
        0.55f to base,
        1f to lerp(base, cs.surfaceDim, if (dark) 0.24f else 0.18f),
    )
}

@Composable
private fun livelyEdgeBrush(): Brush {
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
 * 律动模式的玻璃/颗粒面板。阴影 + 渐变 + 顶部柔光 + 底部内阴影 + 细边，
 * 和仓库 9.4 经典的纯色 Surface 分开。
 */
@Composable
fun Modifier.livelyPanel(
    shape: Shape,
    elevation: Dp,
    container: Color,
    grain: Float = 0.7f,
): Modifier {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val grainBrush = remember { MonetMaterial.grainBrush(1f) }
    val highlight = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.16f else 0.26f),
        0.36f to Color.Transparent,
    )
    val innerShade = Brush.verticalGradient(
        0.68f to Color.Transparent,
        1f to Color.Black.copy(alpha = if (dark) 0.20f else 0.10f),
    )
    return livelyShadow(shape, elevation)
        .clip(shape)
        .background(livelySurfaceBrush(container), shape)
        .drawWithContent {
            drawRect(grainBrush, alpha = grain)
            drawRect(highlight)
            drawRect(innerShade)
            drawContent()
        }
        .border(1.dp, livelyEdgeBrush(), shape)
}

/**
 * 一块 MD3E 面板。
 *
 * M3 的层级来自表面色调（surface container 阶梯），不是给每块面板再叠一层
 * 自造的渐变/噪点；这里保持角色原色，靠页面背景、容器和内容色的对比分层。
 */
fun Modifier.md3ePanel(
    container: Color,
    shape: Shape,
    grain: Float = 0.05f,
): Modifier = this
    .clip(shape)
    .background(container)

/**
 * 悬浮控件（搜索胶囊、悬浮按钮等）的统一质感：
 * 一层轻阴影表示浮起，再补一条 outlineVariant 细边，深色/浅色和自选背景上都能看清轮廓。
 * 阴影只给 2dp，不抢 M3E 的色调层级，也不至于把控件画成厚重卡片。
 */
@Composable
fun Modifier.floatingSurface(
    shape: Shape,
    container: Color,
    elevation: Dp = 2.dp,
): Modifier {
    val cs = MaterialTheme.colorScheme
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = cs.scrim.copy(alpha = 0.18f),
            spotColor = cs.scrim.copy(alpha = 0.24f),
        )
        .clip(shape)
        .background(container)
        .border(1.dp, cs.outlineVariant.copy(alpha = 0.24f), shape)
}

/** 噪点覆盖层：单独一层，方便叠在图片或渐变上面。 */
@Composable
fun GrainOverlay(alpha: Float = 0.05f, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(MonetMaterial.grainBrush(alpha))
    )
}

/**
 * 页面底：M3 Expressive 官方形状构成的柔和背景，默认缓慢轮换；
 * 用户也可以在设置里换成自己图库里的图片（[BackdropMode.CUSTOM]）。
 * 颜色全部来自 M3 color roles，并用 surface 色收边，保证文字对比度。
 */
@Composable
fun AmbientBackdrop(
    motionTier: MotionTier = MotionTier.FULL,
    backdropMode: BackdropMode = BackdropMode.ROTATION,
    customKey: Any? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        AppBackdropLayer(
            mode = backdropMode,
            tier = motionTier,
            customKey = customKey,
            modifier = Modifier.fillMaxSize(),
        )
        content()
    }
}
