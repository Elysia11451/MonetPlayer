package top.yg.monetplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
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
 * 页面底：一张干净的 M3 surface。
 *
 * 去掉早期版本的多边形「造型场」和装饰柔光：音乐就是这个应用的视觉主体，
 * 背景只需要用 surface 角色提供安静的底，不再和封面、标题抢注意力。
 * 参数 [motionTier] 保留是为了不影响调用方，背景不再随动效档位变化。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun AmbientBackdrop(
    motionTier: MotionTier = MotionTier.FULL,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        content()
    }
}
