package top.yg.monetplayer.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yg.monetplayer.model.Track
import top.yg.monetplayer.netease.NeteaseClient

/**
 * 曲库封面。
 *
 * 优先读音频文件里的内嵌图（ID3 / FLAC picture），没有再问系统要缩略图。
 * 结果进 LruCache，滚回来不再重新解码；读不到也记下来，别每帧都去试。
 * 全部在 IO 线程，列表滚动不掉帧。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
object TrackCovers {

    // 在线歌词曲目一屏会同时冒出来十来张封面：并发 4 路足够把网络延迟盖住，
    // 又不会像不限并发那样把低端机的 IO / CPU 顶满。
    private val io = Dispatchers.IO.limitedParallelism(4)

    private val cache = LruCache<Long, ImageBitmap>(80)
    private val missing = ConcurrentHashMap<Long, Long>()

    // 播放页的大封面单独一档：列表只要 160px，播放页铺到 240dp（≈480px），
    // 用列表那张会被放大成塑料感的糊图。只留几张，不占内存。
    private val large = LruCache<Long, ImageBitmap>(6)
    private val largeMissing = ConcurrentHashMap<Long, Long>()

    // 失败只记一小段时间：网络抖动 / 图片服务器 503 不应该让某首歌整个进程都变成灰块。
    private const val MISS_TTL = 20_000L

    private fun isMissing(map: ConcurrentHashMap<Long, Long>, id: Long): Boolean {
        val at = map[id] ?: return false
        if (System.currentTimeMillis() - at < MISS_TTL) return true
        map.remove(id)
        return false
    }

    /** 手动刷新 / 换账号后清掉失败记录，让封面重新尝试。 */
    fun clearFailures() {
        missing.clear()
        largeMissing.clear()
    }

    /** 设置页清理缓存后，内存里的封面也一起丢掉，避免旧占位继续显示。 */
    fun clearAll() {
        cache.evictAll()
        large.evictAll()
        missing.clear()
        largeMissing.clear()
    }

    fun forget(id: Long) {
        missing.remove(id)
        largeMissing.remove(id)
    }

    fun peek(id: Long): ImageBitmap? = cache.get(id)

    fun peekLarge(id: Long): ImageBitmap? = large.get(id)

    /** 播放页用：优先大图，退而求其次用列表图，保证不空窗。 */
    fun peekAny(id: Long): ImageBitmap? = large.get(id) ?: cache.get(id)

    /** 已知结果（有图或确定没有），列表就不用再转圈。 */
    fun resolved(id: Long): Boolean = cache.get(id) != null || isMissing(missing, id)

    suspend fun loadLarge(context: Context, track: Track): ImageBitmap? {
        large.get(track.id)?.let { return it }
        if (isMissing(largeMissing, track.id)) return peekAny(track.id)
        // 顺手借列表的加载结果：一句 query 都不用多发，只是分辨率的差别
        val bmp = withContext(io) { readCover(context, track, targetPx = 560) }
        if (bmp != null) {
            large.put(track.id, bmp)
            largeMissing.remove(track.id)
        } else {
            // 没有内嵌图 / 缩略图也拿不到：退到列表那一档，再没有就记下来
            cache.get(track.id)?.let { return it }
            largeMissing[track.id] = System.currentTimeMillis()
        }
        return bmp ?: cache.get(track.id)
    }

    suspend fun load(context: Context, track: Track): ImageBitmap? {
        cache.get(track.id)?.let { return it }
        if (isMissing(missing, track.id)) return null
        val bmp = withContext(io) { readCover(context, track, targetPx = 160) }
        if (bmp != null) {
            if (cache.get(track.id) != null) {
                cache.remove(track.id)
            }
            cache.put(track.id, bmp)
            missing.remove(track.id)
        } else {
            missing[track.id] = System.currentTimeMillis()
        }
        return bmp
    }

    private fun readCover(context: Context, track: Track, targetPx: Int): ImageBitmap? {
        track.filePath?.let { path ->
            embedded(path, targetPx)?.let { return it.asImageBitmap() }
        }
        val uri = track.contentUri
        if (uri != null) {
            val loaded = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(targetPx, targetPx), null).asImageBitmap()
            }.getOrNull()
            if (loaded != null) return loaded
        }
        val remote = track.artworkUrl
            ?: track.onlineId?.takeIf { track.sourceId == NeteaseClient.SOURCE_ID }
                ?.let { runCatching { NeteaseClient.coverUrl(it) }.getOrNull() }
            ?: return null
        return remoteCover(context, track, remote, targetPx)
    }

    /** 在线封面：先看缓存文件，再下载；下载失败不反复重试（外层会记进 missing）。 */
    private fun remoteCover(context: Context, track: Track, url: String, targetPx: Int): ImageBitmap? {
        val file = File(context.cacheDir, "cover_${track.id}.img")
        val bytes = if (file.isFile && file.length() > 0L) {
            runCatching { file.readBytes() }.getOrNull()
        } else {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 12_000
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                try {
                    conn.inputStream.use { it.readBytes() }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()?.also { data ->
                runCatching { file.writeBytes(data) }
            }
        } ?: return null
        val decoded = decode(bytes, targetPx)?.asImageBitmap()
        if (decoded == null) runCatching { file.delete() }
        return decoded
    }

    private fun embedded(path: String, targetPx: Int): Bitmap? {
        var r: MediaMetadataRetriever? = null
        return runCatching {
            r = MediaMetadataRetriever()
            r.setDataSource(path)
            r.embeddedPicture?.let { decode(it, targetPx) }
        }.getOrNull().also { runCatching { r?.close() } }
    }

    private fun decode(bytes: ByteArray, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}

/**
 * 列表行里的小封面。读不到就退回几何占位——不留空框，也不闪。
 */
@Composable
fun TrackCover(
    track: Track,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(
        initialValue = TrackCovers.peek(track.id),
        track.id,
    ) {
        // produceState 的 state 会跨 key 复用；换歌时必须先把旧图清掉再加载新图，
        // 否则旧封面会一直留在那里（歌词页左上角尤其明显）。
        value = TrackCovers.peek(track.id)
        if (value == null) value = TrackCovers.load(context, track)
        if (value == null) {
            kotlinx.coroutines.delay(1200)
            TrackCovers.forget(track.id)
            value = TrackCovers.load(context, track)
        }
    }

    // 圆角跟随设置里的全局「形状」，小图不超过自身半边长。
    val radius = currentCoverRadius(size)
    val shape = remember(radius) {
        smoothShape(radius)
    }

    Box(
        modifier
            .size(size)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        val image = bmp
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            MonetPlaceholder(
                seed = track.title.hashCode(),
                fillColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                lineColor = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
