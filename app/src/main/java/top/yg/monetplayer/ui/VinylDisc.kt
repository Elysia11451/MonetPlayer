package top.yg.monetplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.model.Track

/**
 * 黑胶唱片。
 *
 * 盖在封面后、播放页的封面舞台里：进入时从封面后滑出，播放时匀速转，
 * 标签直接用当前专辑封面。沟槽、受光、标签和轴孔都在 Canvas / 静态图层上，
 * 旋转只改 graphicsLayer 的 rotationZ，不驱动整页重组。
 *
 * 滑出的位移由 [reveal] 和 [slidePx] 控制，读取发生在图层阶段；
 * [rotation] 是角度（度）。
 */
@Composable
fun VinylDisc(
    track: Track?,
    diameter: Dp,
    reveal: () -> Float,
    slidePx: Float,
    rotation: () -> Float,
    /** 随 Pager 拖动产生的页偏移（0 = 停稳，±1 = 相邻页）。只在绘制阶段读取。 */
    dragFraction: () -> Float = { 0f },
    /** 一页封面宽度，用来把 dragFraction 换成跟手位移。 */
    pagePx: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = track?.let { TrackCovers.peek(it.id) },
        track?.id,
    ) {
        val tr = track ?: return@produceState
        value = TrackCovers.peek(tr.id)
        if (value == null) value = TrackCovers.load(context, tr)
    }
    Box(
        modifier
            .size(diameter)
            .graphicsLayer {
                // 唱片和封面共用一页的位移：拖动时跟着手指走，松开后跟 Pager
                // 同一个临界阻尼弹簧回位。读取在图层阶段，不触发整页重组。
                translationX = reveal() * slidePx + dragFraction() * pagePx
                rotationZ = rotation()
                shadowElevation = 18.dp.toPx()
                shape = CircleShape
                clip = true
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val c = center
            drawCircle(color = Color(0xFF101013), radius = r, center = c)
            // 唱片沟槽：多圈极淡的圆环，越靠外越密。
            val grooves = 22
            for (i in 0 until grooves) {
                val rr = r * (0.52f + 0.45f * i / (grooves - 1))
                drawCircle(
                    color = Color.White.copy(alpha = 0.035f + 0.015f * ((i % 3) / 2f)),
                    radius = rr,
                    center = c,
                    style = Stroke(width = 1f),
                )
            }
            // 受光：左上角一块柔光 + 一条斜向反光带。
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(c.x - r * 0.42f, c.y - r * 0.42f),
                    radius = r * 1.1f,
                ),
                radius = r,
                center = c,
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    start = Offset(c.x - r * 0.9f, c.y - r * 0.9f),
                    end = Offset(c.x + r * 0.9f, c.y + r * 0.9f),
                ),
                radius = r,
                center = c,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.14f),
                radius = r,
                center = c,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
        // 中心标签：专辑封面裁成圆。
        Box(
            Modifier
                .size(diameter * 0.34f)
                .clip(CircleShape)
                .background(Color(0xFF2A2A2E)),
            contentAlignment = Alignment.Center,
        ) {
            val img = bitmap
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = track?.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        // 中心轴孔。
        Box(
            Modifier
                .size(diameter * 0.055f)
                .clip(CircleShape)
                .background(Color(0xFF101013)),
        )
    }
}
