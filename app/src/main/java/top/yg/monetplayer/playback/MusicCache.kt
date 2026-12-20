package top.yg.monetplayer.playback

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * 在线音乐播放缓存（Media3 SimpleCache）。
 *
 * 上限 512MB，按 LRU 自动淘汰；设置页的「音乐缓存」显示和清理的就是这里。
 */
object MusicCache {
    private const val DIR_NAME = "music_cache"
    private const val MAX_BYTES = 512L * 1024L * 1024L

    @Volatile
    private var cache: SimpleCache? = null
    @Volatile
    private var database: StandaloneDatabaseProvider? = null
    private val lock = Any()

    fun dir(context: Context): File = File(context.cacheDir, DIR_NAME)

    fun open(context: Context): SimpleCache {
        cache?.let { return it }
        synchronized(lock) {
            cache?.let { return it }
            val folder = dir(context)
            folder.mkdirs()
            val db = database ?: StandaloneDatabaseProvider(context.applicationContext)
                .also { database = it }
            val created = SimpleCache(folder, LeastRecentlyUsedCacheEvictor(MAX_BYTES), db)
            cache = created
            return created
        }
    }

    fun sizeBytes(context: Context): Long = dirSize(dir(context))

    /**
     * 清空缓存。正在播放时也先按 key 移除，再删掉残留文件；
     * SimpleCache 下次访问会自动重建索引，不会影响后续播放。
     */
    fun clear(context: Context) {
        val current = cache
        if (current != null) {
            runCatching {
                current.keys.toList().forEach { key ->
                    runCatching { current.removeResource(key) }
                }
            }
        } else {
            val folder = dir(context)
            folder.deleteRecursively()
        }
    }

    /** PlayerService 销毁时释放；下次需要会重新打开。 */
    fun close() {
        synchronized(lock) {
            runCatching { cache?.release() }
            cache = null
            runCatching { database?.close() }
            database = null
        }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}
