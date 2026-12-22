package top.yg.monetplayer.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * 在线图片（头像、歌单封面）。
 *
 * 内存 + 磁盘两级缓存，全部在 IO 线程；拿不到就退回几何占位，不闪空框。
 */
@OptIn(ExperimentalCoroutinesApi::class)
object RemoteImages {

    private val cache = LruCache<String, ImageBitmap>(80)
    // 记录失败时间而不是永久失败：网络抖动不应该让一张封面直到进程结束都是灰块。
    private val failed = ConcurrentHashMap<String, Long>()
    private const val MISS_TTL = 20_000L
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    // 最多 4 路同时下载：12 张歌单封面一起冒出来时别把手机的小水管顶满。
    private val io = Dispatchers.IO.limitedParallelism(4)

    fun peek(url: String): ImageBitmap? = cache.get(url)

    fun clearFailures() {
        failed.clear()
    }

    fun clearAll() {
        cache.evictAll()
        failed.clear()
        inFlight.clear()
    }

    private fun recentlyFailed(url: String): Boolean {
        val at = failed[url] ?: return false
        if (System.currentTimeMillis() - at < MISS_TTL) return true
        failed.remove(url)
        return false
    }

    suspend fun load(context: Context, url: String, retry: Boolean = false): ImageBitmap? {
        cache.get(url)?.let { return it }
        if (!retry && recentlyFailed(url)) return null
        inFlight[url]?.let { return it.await() }
        val gate = CompletableDeferred<ImageBitmap?>()
        val prior = inFlight.putIfAbsent(url, gate)
        if (prior != null) return prior.await()
        return try {
            val bmp = withContext(io) { read(context, url) }
            if (bmp != null) {
                cache.put(url, bmp)
                failed.remove(url)
            } else {
                failed[url] = System.currentTimeMillis()
            }
            gate.complete(bmp)
            bmp
        } catch (t: Throwable) {
            gate.complete(null)
            null
        } finally {
            inFlight.remove(url, gate)
        }
    }

    /** 拿到推荐数据后立刻并行预热封面，列表滚到那里时直接命中内存。 */
    suspend fun prefetch(context: Context, urls: List<String?>) = coroutineScope {
        urls.filterNotNull().filter { it.isNotBlank() }.distinct()
            .filter { cache.get(it) == null && !recentlyFailed(it) }
            .forEach { u -> launch { load(context, u) } }
    }

    private fun read(context: Context, url: String): ImageBitmap? {
        val file = File(context.cacheDir, "remote_${url.hashCode()}.img")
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
        // 限制到 400px 左右：2 列歌单封面在 720p 屏上足够清晰，解码快一半。
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 400) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        if (decoded == null) runCatching { file.delete() }
        return decoded
    }
}

@Composable
fun RemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = url?.let { RemoteImages.peek(it) }, url) {
        value = if (url.isNullOrBlank()) null else RemoteImages.load(context, url)
        if (value == null && !url.isNullOrBlank()) {
            kotlinx.coroutines.delay(1200)
            value = RemoteImages.load(context, url, retry = true)
        }
    }
    Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            MonetPlaceholder(
                seed = url?.hashCode() ?: 0,
                fillColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                lineColor = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
