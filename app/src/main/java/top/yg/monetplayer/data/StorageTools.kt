package top.yg.monetplayer.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yg.monetplayer.playback.MusicCache
import java.io.File

/**
 * 设置页的缓存清理。
 *
 * 分类和真实目录一一对应：cacheDir 里除 music_cache 之外是图片/歌词/临时缓存；
 * music_cache 是在线播放缓存。
 */
object StorageTools {
    /** 清掉图片、歌词、临时文件和外部缓存，保留音乐缓存。返回释放的字节数。 */
    suspend fun clearAppCache(context: Context): Long = withContext(Dispatchers.IO) {
        val musicDir = MusicCache.dir(context)
        val before = appCacheSize(context)
        context.cacheDir.listFiles()?.forEach { f ->
            if (f.absolutePath != musicDir.absolutePath) {
                runCatching { f.deleteRecursively() }
            }
        }
        context.externalCacheDir?.listFiles()?.forEach { f ->
            runCatching { f.deleteRecursively() }
        }
        val after = appCacheSize(context)
        (before - after).coerceAtLeast(0L)
    }

    suspend fun clearMusicCache(context: Context): Long = withContext(Dispatchers.IO) {
        val before = MusicCache.sizeBytes(context)
        MusicCache.clear(context)
        val after = MusicCache.sizeBytes(context)
        (before - after).coerceAtLeast(0L)
    }

    /** 设置页展示用：应用缓存（含外部缓存）与在线音乐缓存的总占用。 */
    suspend fun totalCacheSize(context: Context): Long = withContext(Dispatchers.IO) {
        appCacheSize(context) + MusicCache.sizeBytes(context)
    }

    /** cacheDir 中除音乐缓存外的占用，加上 externalCacheDir。 */
    private fun appCacheSize(context: Context): Long =
        cacheSize(context) + (context.externalCacheDir?.let(::sizeOf) ?: 0L)

    /** cacheDir 中除音乐缓存外的占用。 */
    private fun cacheSize(context: Context): Long {
        val musicDir = MusicCache.dir(context)
        return context.cacheDir.listFiles()
            ?.filter { it.absolutePath != musicDir.absolutePath }
            ?.sumOf { sizeOf(it) } ?: 0L
    }

    private fun sizeOf(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}
