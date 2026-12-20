package top.yg.monetplayer.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yg.monetplayer.data.BackdropMode
import java.io.File
import java.io.FileOutputStream

/**
 * 首页背景：默认在几张 M3 Expressive 官方形状背景之间缓慢轮换，
 * 也可以从图库选一张自己的图片（复制到 App 私有目录，不依赖临时 Uri 权限）。
 */
object AppBackdrop {
    private const val DIR = "backdrop"
    private const val FILE = "custom.jpg"

    fun file(context: Context): File = File(File(context.filesDir, DIR), FILE)
    fun exists(context: Context): Boolean = file(context).let { it.isFile && it.length() > 0L }
    fun modified(context: Context): Long = file(context).lastModified()

    fun load(context: Context): ImageBitmap? = runCatching {
        val f = file(context)
        if (!f.isFile) return@runCatching null
        BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
    }.getOrNull()

    /** 把图库选中的图片等比缩到约 1600px 并保存为 JPEG（自动处理 EXIF 方向）。 */
    suspend fun import(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                var sample = 1
                while (longest / (sample * 2) >= 1600) sample *= 2
                decoder.setTargetSampleSize(sample)
            }
            val out = file(context)
            out.parentFile?.mkdirs()
            val tmp = File(out.parentFile, "custom.tmp")
            FileOutputStream(tmp).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            bitmap.recycle()
            if (out.exists()) out.delete()
            val ok = tmp.renameTo(out)
            ok && out.isFile && out.length() > 0L
        }.getOrDefault(false)
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        runCatching { File(file(context).parentFile, "custom.tmp").delete() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppBackdropLayer(
    mode: BackdropMode,
    tier: MotionTier,
    customKey: Any?,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    if (mode == BackdropMode.CUSTOM) {
        val context = LocalContext.current
        val stamp = remember(customKey) { AppBackdrop.modified(context) }
        val bitmap by produceState<ImageBitmap?>(null, customKey, stamp) {
            value = withContext(Dispatchers.IO) { AppBackdrop.load(context) }
        }
        val image = bitmap
        if (image != null) {
            Box(modifier) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                // 图片上盖一层主题表面色，保证深/浅色主题下的文字与胶囊都有足够对比。
                val dark = cs.surface.luminance() < 0.5f
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to cs.surface.copy(alpha = if (dark) 0.54f else 0.62f),
                                0.42f to cs.surface.copy(alpha = if (dark) 0.36f else 0.48f),
                                1f to cs.surface.copy(alpha = if (dark) 0.64f else 0.66f),
                            )
                        )
                )
            }
            return
        }
    }
    M3eBackground(tier = tier, modifier = modifier)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun M3eBackground(tier: MotionTier, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val burst = remember { PolygonShape(MaterialShapes.SoftBurst) }
    val cookie = remember { PolygonShape(MaterialShapes.Cookie9Sided) }
    val clover = remember { PolygonShape(MaterialShapes.Clover4Leaf) }
    Box(modifier.fillMaxSize().clipToBounds()) {
        // 页面底：M3 的 surface 阶梯本身就有明暗，不是一块死平色。
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    if (tier == MotionTier.IMMERSIVE) {
                        Brush.verticalGradient(listOf(cs.surface, cs.surface))
                    } else {
                        Brush.verticalGradient(listOf(cs.surfaceContainerLowest, cs.surfaceContainerLow))
                    }
                )
        )
        // 三档动效在背景上也有区别：灵动档保留完整的几何造型场，
        // 标准档只留主光，沉静档退回一张干净的渐变底。
        if (tier != MotionTier.IMMERSIVE) {
            AmbientShape(
                shape = burst,
                color = if (tier == MotionTier.FULL) cs.primaryContainer else cs.secondaryContainer,
                base = cs.surfaceContainerLowest,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(
                        x = if (tier == MotionTier.FULL) 140.dp else 96.dp,
                        y = if (tier == MotionTier.FULL) (-170).dp else (-128).dp,
                    )
                    .size(if (tier == MotionTier.FULL) 520.dp else 420.dp),
                center = Offset(0.30f, 0.34f),
            )
        }
        if (tier != MotionTier.IMMERSIVE) {
            AmbientShape(
                shape = cookie,
                color = if (tier == MotionTier.FULL) cs.secondaryContainer else cs.surfaceContainerHigh,
                base = cs.surfaceContainerLowest,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-140).dp, y = 110.dp)
                    .size(420.dp),
                center = Offset(0.72f, 0.32f),
            )
        }
        if (tier == MotionTier.FULL) {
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
    }
}

/**
 * 形状不是实心色块，而是一块从中心向边缘融回页面底色的柔光：
 * 轮廓记着几何，颜色从 M3 角色出发，边缘 = 底色。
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
