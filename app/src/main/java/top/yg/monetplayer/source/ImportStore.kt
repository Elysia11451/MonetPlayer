package top.yg.monetplayer.source

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import top.yg.monetplayer.model.Track

/**
 * 手动导入的曲目清单。
 *
 * 用 SAF（文件选择器）挑音频，只拿一个持久化的读权限，**不复制文件**：
 * 文件还在用户自己放的位置，删掉原文件这里就自然失效（下次扫描时被跳过）。
 *
 * 存在 SharedPreferences 里的是一段小 JSON。数据量就是"用户手动导入过几首"，
 * 没必要为它开一张数据库表。
 *
 * id 取负数：MediaStore 的 id 都是正数，这样两边的曲目永远不会撞号。
 */
object ImportStore {

    private const val PREFS = "imported_tracks"
    private const val KEY = "items"

    data class Item(
        val uri: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
    ) {
        fun toTrack(): Track {
            val raw = uri.hashCode().toLong() * 31 + 7
            return Track(
                id = -(if (raw >= 0) raw else -raw) - 1,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                contentUri = Uri.parse(uri),
            )
        }
    }

    fun items(context: Context): List<Item> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val uri = o.optString("uri")
                if (uri.isBlank()) null
                else Item(
                    uri = uri,
                    title = o.optString("title").ifBlank { "未命名" },
                    artist = o.optString("artist").ifBlank { "未知艺人" },
                    album = o.optString("album").ifBlank { "" },
                    durationMs = o.optLong("duration"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun tracks(context: Context): List<Track> = items(context).map { it.toTrack() }

    /** 挑中的音频合并进清单。返回真正新增的条数。 */
    suspend fun import(context: Context, uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = runCatching {
            JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        val known = (0 until arr.length())
            .mapNotNull { arr.optJSONObject(it)?.optString("uri") }
            .toHashSet()

        var added = 0
        uris.forEach { uri ->
            val key = uri.toString()
            if (key in known) return@forEach
            // 拿到跨重启有效的读权限，否则下次开机就读不到这个文件了
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val meta = readMeta(context, uri) ?: return@forEach
            arr.put(
                JSONObject().apply {
                    put("uri", key)
                    put("title", meta.title)
                    put("artist", meta.artist)
                    put("album", meta.album)
                    put("duration", meta.durationMs)
                }
            )
            known.add(key)
            added++
        }
        if (added > 0) prefs.edit().putString(KEY, arr.toString()).apply()
        added
    }

    /** title / artist / album / duration。读不出来就不收（避免曲库里出现一首空壳）。 */
    private data class Meta(val title: String, val artist: String, val album: String, val durationMs: Long)

    private fun readMeta(context: Context, uri: Uri): Meta? {
        var made: MediaMetadataRetriever? = null
        return runCatching {
            val r = MediaMetadataRetriever()
            made = r
            r.setDataSource(context, uri)
            val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: fallbackName(uri)
            val artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?: "未知艺人"
            val album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            Meta(title, artist, album, dur)
        }.getOrNull().also { runCatching { made?.release() } }
    }

    private fun fallbackName(uri: Uri): String =
        (uri.lastPathSegment ?: "未命名")
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .ifBlank { "未命名" }
}
