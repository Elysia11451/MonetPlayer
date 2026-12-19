package top.yg.monetplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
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
 * 页面底：Material 3 Expressive 的「造型场」。
 *
 * 背景是"造型场"，但不是把几块硬色板贴在墙上：
 * 用官方 Material Shapes 的 SoftBurst / Cookie9Sided / Clover4Leaf 做轮廓，
 * 颜色从 M3 角色在形状中心起亮，向边缘连续化回页面底色——
 * 形状的边界因此慢慢消失，只留下光的方向和一点形状记忆。
 *
 * 所有颜色都是 color roles，没有屏幕里手写的 hex 或 alpha；
 * 底层是一条 surfaceContainerLowest → surfaceContainerLow 的极缓竖直渐变，
 * 让页面本身先有明暗，再叠形状。几何是静态的，不跟滚动、不抢操作。
 *
 * 设计决定（非 M3 token）：形状位置、尺寸、渐变中心与半径是构图数值；
 * 轮廓本身、颜色角色与"用表面音调而不是投影表达层级"来自 M3 / M3E。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AmbientBackdrop(
    motionTier: MotionTier = MotionTier.FULL,
    modifier: Modifier = Modifier,
    wallpaper: WallpaperArt? = null,
    content: @Composable () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val burst = remember { PolygonShape(MaterialShapes.SoftBurst) }
    val cookie = remember { PolygonShape(MaterialShapes.Cookie9Sided) }
    val clover = remember { PolygonShape(MaterialShapes.Clover4Leaf) }
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        // 页面底：沉静档用干净的 surface；其余两档保留极缓的音调过渡。
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    if (motionTier == MotionTier.IMMERSIVE) {
                        Brush.verticalGradient(listOf(cs.surface, cs.surface))
                    } else {
                        Brush.verticalGradient(
                            listOf(cs.surfaceContainerLowest, cs.surfaceContainerLow)
                        )
                    }
                )
        )
        // 壁纸：低分辨率模糊图铺满，再压一层页面底色的竖向渐变，保证文字和浮层可读。
        // 读不到壁纸图时退回壁纸主色做柔光；两者都没有，就还是原来的造型场。
        val wallImage = wallpaper?.image
        if (wallImage != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawBlurFill(wallImage, 0.94f)
                drawRect(
                    Brush.verticalGradient(
                        0f to cs.surfaceContainerLowest.copy(alpha = 0.22f),
                        0.45f to cs.surfaceContainerLowest.copy(alpha = 0.38f),
                        1f to cs.surfaceContainerLowest.copy(alpha = 0.84f),
                    )
                )
            }
        } else {
            val primary = wallpaper?.primary
            if (primary != null) {
                Canvas(Modifier.fillMaxSize()) {
                    drawWallpaperGlow(
                        color = primary,
                        center = Offset(size.width * 0.16f, size.height * 0.12f),
                        radius = size.width * 0.95f,
                        alpha = 0.42f,
                    )
                    drawWallpaperGlow(
                        color = wallpaper.tertiary ?: wallpaper.secondary ?: primary,
                        center = Offset(size.width * 0.88f, size.height * 0.70f),
                        radius = size.width * 0.85f,
                        alpha = 0.30f,
                    )
                }
            }
        }
        // 三档动效在背景上也有区别：灵动档保留完整的形状场，标准档只留主光，
        // 沉静档退回一张干净的渐变底——不是同一张画换弹簧参数。
        if (wallImage == null && motionTier != MotionTier.IMMERSIVE) {
            AmbientShape(
                shape = burst,
                color = if (motionTier == MotionTier.FULL) cs.primaryContainer else cs.secondaryContainer,
                base = cs.surfaceContainerLowest,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(
                        x = if (motionTier == MotionTier.FULL) 140.dp else 96.dp,
                        y = if (motionTier == MotionTier.FULL) (-170).dp else (-128).dp,
                    )
                    .size(if (motionTier == MotionTier.FULL) 520.dp else 420.dp),
                center = Offset(0.30f, 0.34f),
            )
        }
        if (wallImage == null && motionTier != MotionTier.IMMERSIVE) {
            AmbientShape(
                shape = cookie,
                color = if (motionTier == MotionTier.FULL) cs.secondaryContainer else cs.surfaceContainerHigh,
                base = cs.surfaceContainerLowest,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-140).dp, y = 110.dp)
                    .size(420.dp),
                center = Offset(0.72f, 0.32f),
            )
        }
        if (wallImage == null && motionTier == MotionTier.FULL) {
            AmbientShape(
                shape = clover,
                color = cs.tertiaryContainer,
                base = cs.surfaceContainerLowest,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-36).dp, y = 164.dp)
                    .size(148.dp),
                center = Offset(0.58f, 0.50f),
            )
        }
        content()
    }
}

/** 壁纸主色做成的柔光：没有壁纸图时仍让"颜色跟着壁纸走"。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWallpaperGlow(
    color: Color,
    center: Offset,
    radius: Float,
    alpha: Float,
) {
    if (radius <= 0f) return
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to color.copy(alpha = alpha),
                0.42f to color.copy(alpha = alpha * 0.55f),
                0.78f to color.copy(alpha = alpha * 0.16f),
                1f to Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/**
 * 形状不是作为实心色块出现，而是作为一块从中心向边缘融回底色的柔光。
 * [center] 和半径倍率是构图设计决定；颜色来自角色，边缘 = 页面底色。
 */
@Composable
private fun AmbientShape(
    shape: Shape,
    color: Color,
    base: Color,
    modifier: Modifier,
    center: Offset = Offset(0.5f, 0.5f),
    radiusFactor: Float = 1.02f,
) {
    Box(
        modifier
            .clip(shape)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(color, base),
                        center = Offset(size.width * center.x, size.height * center.y),
                        radius = size.minDimension * radiusFactor,
                    )
                )
            }
    )
}
