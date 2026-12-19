package top.yg.monetplayer.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yg.monetplayer.model.Track
import kotlin.math.max

/**
 * 播放页那张全屏背景。
 *
 * 规矩只有一条，但它是这一版最重要的修复：**背景永远带自己的 mediaId**。
 * 之前背景只存了一个 Bitmap，取不到新图时又"退而求其次"用上一张，
 * 于是快速切歌时旧任务晚到一步，就把新歌的背景盖成了上一首——用户看到的就是
 * "切歌了，背景还是上一首的"。现在没有"退而求其次"这条路：
 * 图不属于当前曲目，就当作没有，画面退回这首歌自己的底色。
 *
 * 模糊不是 RenderEffect（这台机器 mediaPerformanceClass=0，全屏图层高斯模糊会
 * 直接卡死在 nSyncAndDrawFrame）。做法是：等比裁切到屏幕比例 → 缩到 96×214
 * → 三次盒式模糊（半径按宽度算）→ 交给 Canvas 双线性拉满整屏。
 * 96 像素宽再叠三次盒模糊，出来是干净的色域过渡，不是"糊成一坨的方块"。
 * 一张 96×214 = 82KB，缓存 4 张不到 0.4MB。
 */
object Backdrops {

    private const val OUT_W = 96
    private const val OUT_H = 214

    private val cache = LruCache<Long, ImageBitmap>(4)

    fun peek(id: Long): ImageBitmap? = cache.get(id)

    /** 当前曲目的背景；缓存命中立刻返回，不阻塞组合。 */
    suspend fun get(context: Context, track: Track): ImageBitmap? {
        cache.get(track.id)?.let { return it }
        // 大封面已经是缓存好的（Home 在换曲时预热），这里只做缩放+模糊
        val src = TrackCovers.loadLarge(context, track) ?: return null
        val img = withContext(Dispatchers.Default) {
            runCatching { render(src.asAndroidBitmap()) }.getOrNull()
        } ?: return null
        cache.put(track.id, img)
        return img
    }

    /** 相邻曲目先烘好：翻过去那一刻直接命中缓存，不会有"先纯色再出图"。 */
    suspend fun prefetch(context: Context, track: Track) {
        if (cache.get(track.id) != null) return
        get(context, track)
    }

    fun clear() = cache.evictAll()

    private fun render(src: Bitmap): ImageBitmap {
        val targetAspect = OUT_W.toFloat() / OUT_H
        val srcAspect = src.width.toFloat() / max(1, src.height)
        // 中心裁切成屏幕比例：铺满整屏又要不变形，只能裁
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
        if (small !== src) {
            val px = IntArray(OUT_W * OUT_H)
            small.getPixels(px, 0, OUT_W, 0, 0, OUT_W, OUT_H)
            // 三趟盒模糊：每趟近似一次高斯，比一遍"缩到 24 再放大"干净得多
            repeat(3) { boxBlur(px, OUT_W, OUT_H, max(2, OUT_W / 14)) }
            // 去灰：封面糊开之后饱和度会摊平，整屏看着"脏"。
            // 绕开灰点把色度拉回来（1.45 倍），再轻提一点对比——这才是椒盐那种
            // "封面颜色炸满一屏"的观感，而不是蒙了一层雾。
            for (i in px.indices) {
                val p = px[i]
                val a = p ushr 24 and 0xFF
                val r = p shr 16 and 0xFF
                val g = p shr 8 and 0xFF
                val b = p and 0xFF
                val l = (r * 77 + g * 151 + b * 28) shr 8
                fun sat(v: Int): Int {
                    val o = l + ((v - l) * 145) / 100 - 24
                    return if (o < 0) 0 else if (o > 255) 255 else o
                }
                px[i] = (a shl 24) or (sat(r) shl 16) or (sat(g) shl 8) or sat(b)
            }
            small.setPixels(px, 0, OUT_W, 0, 0, OUT_W, OUT_H)
            small.recycle()
            val out = Bitmap.createBitmap(OUT_W, OUT_H, Bitmap.Config.ARGB_8888)
            out.setPixels(px, 0, OUT_W, 0, 0, OUT_W, OUT_H)
            return out.asImageBitmap()
        }
        return small.asImageBitmap()
    }

    /** 可分离盒式模糊：先横后竖，滑窗累加，O(w·h)。 */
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
                val outIdx = row + (x - r).coerceIn(0, w - 1)
                val inIdx = row + (x + r + 1).coerceIn(0, w - 1)
                val po = px[outIdx]
                val pi = px[inIdx]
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

/** 一句"这张背景属于谁"。渲染时只认 id 相等的那一张。 */
data class Backdrop(val trackId: Long, val image: ImageBitmap?) {
    companion object {
        val NONE = Backdrop(-1L, null)
    }
}
