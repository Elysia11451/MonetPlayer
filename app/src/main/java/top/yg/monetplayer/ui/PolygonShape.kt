package top.yg.monetplayer.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import kotlin.math.max
import kotlin.math.min

/**
 * 把 Material 3 Expressive 外形库（MaterialShapes：cookie、sunny、clover…）
 * 变成可用的 [Shape]，给按钮做背景裁剪。
 *
 * 这里不用 RoundedPolygon 自带的 toPath 语义，而是自己按轮廓包围盒归一化：
 * MaterialShapes 的多边形半径是 1，本工程的 [polygonFor] 是 0.5，
 * 直接按某个固定系数缩放，总有一边对不上，会被裁掉半截——按钮上的图标就是这么消失的。
 *
 * 现在流程是：量出全部 cubic 的包围盒 → 等比缩进按钮边长 → 居中。
 * 任何来源的多边形都落在按钮正中间，形状不会偏、不会缺角。
 */
class PolygonShape(
    private val polygon: RoundedPolygon,
    /** 相对边长的内缩，留一点点边，避免形状贴死在裁剪边缘上发毛刺。 */
    private val inset: Float = 0.015f,
) : Shape {

    private val cubics = polygon.cubics

    /**
     * 包围盒只算一次（多边形是不变的），路径按"边长"缓存。
     *
     * 之前每次 createOutline 都重算一遍包围盒再 new 一个 Path：
     * 拖一下瀑布就是几十张卡 × 每秒 60 帧，全是白扔的分配——这就是"滚动略卡"。
     */
    private val bounds: FloatArray? = run {
        if (cubics.isEmpty()) return@run null
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (c in cubics) {
            minX = min(minX, min(c.anchor0X, min(c.control0X, min(c.control1X, c.anchor1X))))
            maxX = max(maxX, max(c.anchor0X, max(c.control0X, max(c.control1X, c.anchor1X))))
            minY = min(minY, min(c.anchor0Y, min(c.control0Y, min(c.control1Y, c.anchor1Y))))
            maxY = max(maxY, max(c.anchor0Y, max(c.control0Y, max(c.control1Y, c.anchor1Y))))
        }
        floatArrayOf(minX, minY, maxX, maxY)
    }

    private var cachedPath: Path? = null
    private var cachedKey: Long = -1L

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (bounds == null) return Outline.Generic(Path())
        val key = (size.width.toInt().toLong() shl 32) or (size.height.toInt().toLong() and 0xffffffffL)
        cachedPath?.let { if (cachedKey == key) return Outline.Generic(it) }

        val minX = bounds[0]
        val minY = bounds[1]
        val maxX = bounds[2]
        val maxY = bounds[3]
        val w = maxX - minX
        val h = maxY - minY
        if (w <= 0f || h <= 0f) return Outline.Generic(Path())

        val side = min(size.width, size.height) * (1f - inset * 2f)
        val s = side / max(w, h)
        val ox = (size.width - w * s) / 2f - minX * s
        val oy = (size.height - h * s) / 2f - minY * s

        val path = Path()
        val first = cubics[0]
        path.moveTo(first.anchor0X * s + ox, first.anchor0Y * s + oy)
        for (c in cubics) {
            path.cubicTo(
                c.control0X * s + ox, c.control0Y * s + oy,
                c.control1X * s + ox, c.control1Y * s + oy,
                c.anchor1X * s + ox, c.anchor1Y * s + oy,
            )
        }
        path.close()
        cachedPath = path
        cachedKey = key
        return Outline.Generic(path)
    }
}

/**
 * MD3E 的形变形：把一个外形**渐变**成另一个，不是换图也不是换组件的"啪"一下。
 *
 * 规范里管这个叫 shape morphing——M3 Expressive 要求形状变化走 Morph，
 * 让"一块几何图形变成一张卡片"这种转场本身就是连续的。
 * [progress] 从绘制阶段读，所以每帧只重算 path，不重组。
 */
class MorphShape(
    from: RoundedPolygon,
    to: RoundedPolygon,
    private val progress: () -> Float,
    /** 相对边长的内缩，留一点边，免得贴在裁剪边缘上发毛刺。 */
    private val inset: Float = 0.015f,
) : Shape {

    // 两个多边形顶点数差太多时 Morph 会自己细分；万一它抛，就退化成纯目标形状，
    // 宁可少一段形变，也不能点一下歌就崩。
    private val morph: Morph? = runCatching { Morph(from, to) }.getOrNull()
    private val fallback = PolygonShape(to, inset)

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val m = morph ?: return fallback.createOutline(size, layoutDirection, density)
        val cubics = runCatching { m.asCubics(progress().coerceIn(0f, 1f)) }.getOrNull()
        if (cubics.isNullOrEmpty()) return fallback.createOutline(size, layoutDirection, density)
        return Outline.Generic(pathOf(cubics, size, inset))
    }
}

/** 把一组 cubic 按包围盒等比放进 [size]，居中。PolygonShape 和 MorphShape 共用。 */
internal fun pathOf(cubics: List<Cubic>, size: Size, inset: Float): Path {
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (c in cubics) {
        minX = min(minX, min(c.anchor0X, min(c.control0X, min(c.control1X, c.anchor1X))))
        maxX = max(maxX, max(c.anchor0X, max(c.control0X, max(c.control1X, c.anchor1X))))
        minY = min(minY, min(c.anchor0Y, min(c.control0Y, min(c.control1Y, c.anchor1Y))))
        maxY = max(maxY, max(c.anchor0Y, max(c.control0Y, max(c.control1Y, c.anchor1Y))))
    }
    val w = maxX - minX
    val h = maxY - minY
    if (w <= 0f || h <= 0f) return Path()

    val side = min(size.width, size.height) * (1f - inset * 2f)
    val s = side / max(w, h)
    val ox = (size.width - w * s) / 2f - minX * s
    val oy = (size.height - h * s) / 2f - minY * s

    val path = Path()
    val first = cubics[0]
    path.moveTo(first.anchor0X * s + ox, first.anchor0Y * s + oy)
    for (c in cubics) {
        path.cubicTo(
            c.control0X * s + ox, c.control0Y * s + oy,
            c.control1X * s + ox, c.control1Y * s + oy,
            c.anchor1X * s + ox, c.anchor1Y * s + oy,
        )
    }
    path.close()
    return path
}
