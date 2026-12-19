package top.yg.monetplayer.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 系统壁纸做成的应用背景。
 *
 * 读壁纸本身（Android 13 起不需要额外权限；Android 10–12 复用曲库已经申请的
 * 存储权限），等比裁切后缩到很低的尺寸，再做三趟盒式模糊，最后交给 Canvas
 * 双线性放大铺满整屏。和播放页的 [Backdrops] 是同一套思路：
 * 不做全屏 RenderEffect，低端机也不会在 nSyncAndDrawFrame 上卡住。
 *
 * 同时读一份系统给的壁纸主色，图片读不到时（动态壁纸 / 权限被拒）用它画柔光，
 * 这样"颜色跟随壁纸"这件事在这台机器上仍成立。
 */
data class WallpaperArt(
    val image: ImageBitmap?,
    val primary: Color?,
    val secondary: Color?,
    val tertiary: Color?,
) {
    companion object {
        val NONE = WallpaperArt(null, null, null, null)
    }
}

object Wallpapers {

    private const val OUT_W = 96
    private const val OUT_H = 192

    private val cache = LruCache<Int, WallpaperArt>(2)

    @Volatile
    private var currentId: Int = -1

    fun peek(): WallpaperArt? = if (currentId >= 0) cache.get(currentId) else null

    suspend fun load(context: Context): WallpaperArt? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val wm = runCatching { WallpaperManager.getInstance(app) }.getOrNull() ?: return@withContext null
        val id = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(0)
        cache.get(id)?.let {
            currentId = id
            return@withContext it
        }
        // WallpaperColors 的取色方法在 API 37 改成了返回 android.graphics.Color，
        // 老设备仍是 ARGB int。这里走反射读，两种返回形态都能接住，
        // 也不会把某个平台的字节码签名写死在 APK 里。
        val colors: Any? = runCatching {
            wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull()
        val primary = wallpaperColor(colors, "getPrimaryColor")
        val secondary = wallpaperColor(colors, "getSecondaryColor")
        val tertiary = wallpaperColor(colors, "getTertiaryColor")
        val bitmap = runCatching {
            wm.drawable?.let { d ->
                val b = if (d is BitmapDrawable) d.bitmap else d.toBitmap(360, 720)
                b
            }
        }.getOrNull()
        val art = WallpaperArt(
            image = bitmap?.let { runCatching { render(it) }.getOrNull() },
            primary = primary,
            secondary = secondary,
            tertiary = tertiary,
        )
        // render() 已经复制出独立的 96×192 位图，原图可以安全回收。
        if (bitmap != null) runCatching { bitmap.recycle() }
        if (art.image == null && art.primary == null) return@withContext null
        cache.put(id, art)
        currentId = id
        art
    }

    private fun render(src: Bitmap): ImageBitmap {
        val targetAspect = OUT_W.toFloat() / OUT_H
        val srcAspect = src.width.toFloat() / max(1, src.height)
        val cw: Int
        val ch: Int
        if (srcAspect > targetAspect) {
            ch = src.height
            cw = (src.height * targetAspect).toInt().coerceIn(1, src.width)
        } else {
            cw = src.width
            ch = (src.width / targetAspect).toInt().coerceIn(1, src.height)
        }
        val crop = Bitmap.createBitmap(src, (src.width - cw) / 2, (src.height - ch) / 2, cw, ch)
        val small = Bitmap.createScaledBitmap(crop, OUT_W, OUT_H, true)
        if (crop !== src && crop !== small) crop.recycle()
        val px = IntArray(OUT_W * OUT_H)
        small.getPixels(px, 0, OUT_W, 0, 0, OUT_W, OUT_H)
        repeat(3) { boxBlur(px, OUT_W, OUT_H, max(3, OUT_W / 10)) }
        // 壁纸柔化后饱和度会摊平，轻拉一点回来，背景才不是一块灰。
        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24 and 0xFF
            val r = p shr 16 and 0xFF
            val g = p shr 8 and 0xFF
            val b = p and 0xFF
            val l = (r * 77 + g * 151 + b * 28) shr 8
            fun sat(v: Int): Int {
                val o = l + ((v - l) * 122) / 100
                return if (o < 0) 0 else if (o > 255) 255 else o
            }
            px[i] = (a shl 24) or (sat(r) shl 16) or (sat(g) shl 8) or sat(b)
        }
        if (small !== src) small.recycle()
        val out = Bitmap.createBitmap(OUT_W, OUT_H, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, OUT_W, 0, 0, OUT_W, OUT_H)
        return out.asImageBitmap()
    }

    private fun wallpaperColor(colors: Any?, getter: String): Color? {
        val raw = runCatching {
            colors?.javaClass?.getMethod(getter)?.invoke(colors)
        }.getOrNull() ?: return null
        val argb = when (raw) {
            is Int -> raw
            else -> runCatching {
                raw.javaClass.getMethod("toArgb").invoke(raw) as? Int
            }.getOrNull() ?: return null
        }
        return Color(argb)
    }

    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        if (r <= 0) return
        val div = r * 2 + 1
        val tmp = IntArray(px.size)
        for (y in 0 until h) {
            val row = y * w
            var a = 0
            var rr = 0
            var gg = 0
            var bb = 0
            for (i in -r..r) {
                val p = px[row + i.coerceIn(0, w - 1)]
                a += p ushr 24 and 0xFF
                rr += p shr 16 and 0xFF
                gg += p shr 8 and 0xFF
                bb += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = ((a / div) shl 24) or ((rr / div) shl 16) or
                    ((gg / div) shl 8) or (bb / div)
                val po = px[row + (x - r).coerceIn(0, w - 1)]
                val pi = px[row + (x + r + 1).coerceIn(0, w - 1)]
                a += (pi ushr 24 and 0xFF) - (po ushr 24 and 0xFF)
                rr += (pi shr 16 and 0xFF) - (po shr 16 and 0xFF)
                gg += (pi shr 8 and 0xFF) - (po shr 8 and 0xFF)
                bb += (pi and 0xFF) - (po and 0xFF)
            }
        }
        for (x in 0 until w) {
            var a = 0
            var rr = 0
            var gg = 0
            var bb = 0
            for (i in -r..r) {
                val p = tmp[i.coerceIn(0, h - 1) * w + x]
                a += p ushr 24 and 0xFF
                rr += p shr 16 and 0xFF
                gg += p shr 8 and 0xFF
                bb += p and 0xFF
            }
            for (y in 0 until h) {
                px[y * w + x] = ((a / div) shl 24) or ((rr / div) shl 16) or
                    ((gg / div) shl 8) or (bb / div)
                val po = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                val pi = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                a += (pi ushr 24 and 0xFF) - (po ushr 24 and 0xFF)
                rr += (pi shr 16 and 0xFF) - (po shr 16 and 0xFF)
                gg += (pi shr 8 and 0xFF) - (po shr 8 and 0xFF)
                bb += (pi and 0xFF) - (po and 0xFF)
            }
        }
    }
}

/**
 * 跟随系统壁纸。回到前台（例如用户刚换了壁纸）时重新读一次，
 * 用壁纸 id 做缓存键，没换就命中缓存、不重复解码。
 */
@Composable
fun rememberWallpaperArt(): WallpaperArt? {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var art by remember { mutableStateOf(Wallpapers.peek()) }
    var resumeKey by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeKey++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumeKey) {
        val loaded = Wallpapers.load(context)
        if (loaded != null) art = loaded
    }
    return art
}
