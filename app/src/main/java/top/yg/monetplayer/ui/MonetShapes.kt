package top.yg.monetplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.rectangle
import com.kyant.capsule.ContinuousCapsule
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.RoundedRectangle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 莫奈式几何基元。
 *
 * 之所以自己从 Cubic 造 Path 而不是 Modifier.clip：歌词活跃容器需要**随进度连续形变**，
 * clip 只能吃静态 Shape。cubics → Path 这条路同时支持 morph（两个多边形间插值）。
 */

/**
 * G2 连续曲率圆角。
 *
 * 普通 RoundedCornerShape 在直线与圆弧的接点是 G1（切线连续、曲率突变），
 * 大圆角在深色表面上能看出一圈"折光"。Shapes 用贝塞尔把曲率从 0 平滑推到 1/半径，
 * 角部没有硬接点。全应用卡片、封面、面板统一走这一支。
 */
fun smoothShape(radius: Dp): Shape = RoundedRectangle(radius)

/**
 * 主题用的连续曲率圆角。Material 的 [Shapes] 槽位要求 CornerBasedShape，
 * 这里用 Capsule 库的同款 G2 连续曲率实现填槽，所有官方组件自动继承。
 */
fun continuousShape(radius: Dp): CornerBasedShape = ContinuousRoundedRectangle(radius)

/**
 * G2 连续胶囊。Capsule 库的连续曲率胶囊专用于胶囊形控件
 * （导航指示器、筛选 chip、播放态小胶囊），和 [smoothShape] 的角部语言一致。
 */
fun capsuleShape(): Shape = ContinuousCapsule

/** 顶点数按 hash 取 5..8：每首歌占位图不同，但都不杂乱。 */
fun polygonFor(hash: Int): RoundedPolygon {
    val n = 5 + (hash and 7) % 4
    return RoundedPolygon.Companion.circle(radius = 0.5f, numVertices = n)
}

/** 播放中 = 接近圆；暂停 = 收成带圆角的多边形。给活跃容器做形变用。 */
fun morphPair(seed: Int): Pair<RoundedPolygon, RoundedPolygon> {
    val a = polygonFor(seed)
    val b = RoundedPolygon.Companion.rectangle(
        width = 1f,
        height = 1f,
        rounding = CornerRounding(smoothing = 0.85f),
    )
    return a to b
}

/**
 * RoundedPolygon 的 cubics → Path。
 * 多边形坐标在 [-0.5, 0.5]，这里缩放到 size 像素并居中。
 */
fun RoundedPolygon.toPath(size: Float, scale: Float = 1f): Path {
    val p = Path()
    val r = size / 2f * scale
    val c = cubics
    if (c.isEmpty()) return p
    val first = c.first()
    p.moveTo(first.anchor0X * r + size / 2f, first.anchor0Y * r + size / 2f)
    c.forEach {
        p.cubicTo(
            it.control0X * r + size / 2f, it.control0Y * r + size / 2f,
            it.control1X * r + size / 2f, it.control1Y * r + size / 2f,
            it.anchor1X * r + size / 2f, it.anchor1Y * r + size / 2f,
        )
    }
    p.close()
    return p
}

/** 两个多边形在 t 处的插值轮廓（顶点数不同时按较少的一侧取，避免错位）。 */
fun morphPath(from: RoundedPolygon, to: RoundedPolygon, t: Float, size: Float): Path {
    val a = from.cubics
    val b = to.cubics
    val n = min(a.size, b.size)
    val p = Path()
    if (n == 0) return p
    fun mix(x1: Float, x2: Float) = x1 + (x2 - x1) * t
    val fa = a.first(); val fb = b.first()
    p.moveTo(mix(fa.anchor0X, fb.anchor0X) * size / 2f + size / 2f,
             mix(fa.anchor0Y, fb.anchor0Y) * size / 2f + size / 2f)
    for (i in 0 until n) {
        val ca = a[i]; val cb = b[i]
        p.cubicTo(
            mix(ca.control0X, cb.control0X) * size / 2f + size / 2f,
            mix(ca.control0Y, cb.control0Y) * size / 2f + size / 2f,
            mix(ca.control1X, cb.control1X) * size / 2f + size / 2f,
            mix(ca.control1Y, cb.control1Y) * size / 2f + size / 2f,
            mix(ca.anchor1X, cb.anchor1X) * size / 2f + size / 2f,
            mix(ca.anchor1Y, cb.anchor1Y) * size / 2f + size / 2f,
        )
    }
    p.close()
    return p
}

/**
 * 无封面占位：外层实心多边形 + 内层描边，像莫奈把光一圈圈收进去。
 * 绝对不放灰方块。
 */
@Composable
fun MonetPlaceholder(
    seed: Int,
    modifier: Modifier = Modifier,
    fillColor: Color,
    lineColor: Color,
) {
    val poly = remember(seed) { polygonFor(seed) }
    Canvas(modifier) {
        val s = min(size.width, size.height)
        drawPath(poly.toPath(s, 0.94f), fillColor)
        drawPath(poly.toPath(s, 0.60f), lineColor, style = Stroke(width = 1.5.dp.toPx()))
    }
}

/**
 * 波形基线：当前行歌词坐在这条线上。
 *
 * 主正弦叠一个低频包络，两端收口——避免看起来像示波器的标准正弦。
 * ampPx <= 0 时退化为直线（CALM 档或暂停时）。
 */
fun DrawScope.drawWave(
    ampPx: Float,
    color: Color,
    strokeWidthPx: Float,
    phase: Float = 0f,
    progress: Float = 0f,
    cycles: Float = 2.4f,
) {
    val mid = size.height / 2f
    if (ampPx <= 0.01f) {
        drawLine(color, androidx.compose.ui.geometry.Offset(0f, mid),
            androidx.compose.ui.geometry.Offset(size.width, mid), strokeWidthPx)
        return
    }
    val path = Path()
    val steps = 72
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        val x = t * size.width
        val envelope = sin(PI.toFloat() * t)
        val w = sin(2f * PI.toFloat() * cycles * t + phase + progress * 1.6f) *
            (0.55f + 0.45f * cos(PI.toFloat() * t * 1.7f))
        val y = mid + w * ampPx * envelope
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width = strokeWidthPx))
}
