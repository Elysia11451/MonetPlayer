package top.yg.monetplayer.source

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import top.yg.monetplayer.model.Track
import java.io.File

/**
 * 曲库快照。
 *
 * 冷启动不去碰 MediaStore：上次扫出来的结果直接读回来，几十毫秒就能出列表。
 * 用户想更新时自己按曲库页右上角的扫描键——200 首的库扫一遍要几秒，
 * 不该绑在每次开机上。
 *
 * 存的是一份 JSON，放 App 私有目录。字段和 [Track] 对齐，
 * 读失败就当没有缓存（返回空表，界面进入"还没扫描"的空态），不抛异常。
 */
object LibraryCache {

    private const val FILE = "library.json"

    fun load(context: Context): List<Track> {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Track(
                    id = o.getLong("id"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = o.optString("album"),
                    durationMs = o.optLong("duration"),
                    sourceId = o.optString("source").ifBlank { "local" },
                    filePath = o.optString("path").takeIf { it.isNotBlank() },
                    contentUri = o.optString("uri").takeIf { it.isNotBlank() }?.let(Uri::parse),
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun save(context: Context, tracks: List<Track>): Unit = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            tracks.forEach { t ->
                arr.put(
                    JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("album", t.album)
                        put("duration", t.durationMs)
                        put("source", t.sourceId)
                        t.filePath?.let { put("path", it) }
                        t.contentUri?.let { put("uri", it.toString()) }
                    }
                )
            }
            File(context.filesDir, FILE).writeText(arr.toString())
        }
    }
}
