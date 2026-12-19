package top.yg.monetplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 曲库上"用户自己动过手"的两件事：藏起来的歌、自己建的歌单。
 *
 * 为什么"删除"只是藏起来而不是删文件：这是用户手机里的音乐，
 * 播放器没有资格替他删。藏起来的效果一样——曲库、搜索里都不出现，
 * 重扫也不会回来（除非在设置里恢复，后面再加）。
 */
object ShelfStore {

    private const val PREFS = "shelf"
    private const val K_HIDDEN = "hidden"
    private const val K_PLAYLISTS = "playlists"

    /**
     * [id] 是歌单的稳定身份。名字可以改、可以重名，但界面和排序永远认 id；
     * 旧版只存 name/ids，读取时会给它补一个可复现的 legacy id，下一次写入就落盘。
     */
    data class Playlist(val id: String, val name: String, val ids: List<Long>)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hidden(context: Context): Set<Long> =
        prefs(context).getString(K_HIDDEN, "")
            .orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .toHashSet()

    fun hide(context: Context, ids: Collection<Long>) {
        val all = hidden(context).toMutableSet()
        all.addAll(ids)
        prefs(context).edit().putString(K_HIDDEN, all.joinToString(",")).apply()
    }

    fun restore(context: Context) {
        prefs(context).edit().remove(K_HIDDEN).apply()
    }

    fun playlists(context: Context): List<Playlist> {
        val raw = prefs(context).getString(K_PLAYLISTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: legacyId(i, name)
                val idsArr = o.optJSONArray("ids") ?: JSONArray()
                val ids = (0 until idsArr.length())
                    .map { idsArr.optLong(it) }
                    .distinct()
                Playlist(id, name, ids)
            }
        }.getOrDefault(emptyList())
    }

    private fun legacyId(index: Int, name: String): String =
        "legacy-${name.hashCode()}-$index"

    fun createPlaylist(context: Context, name: String): Playlist? {
        val clean = name.trim()
        if (clean.isBlank()) return null
        val playlist = Playlist(UUID.randomUUID().toString(), clean, emptyList())
        val list = playlists(context).toMutableList()
        list.add(playlist)
        save(context, list)
        return playlist
    }

    fun renamePlaylist(context: Context, id: String, name: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        val list = playlists(context).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return false
        list[idx] = list[idx].copy(name = clean)
        save(context, list)
        return true
    }

    fun deletePlaylist(context: Context, id: String): Boolean {
        val list = playlists(context).toMutableList()
        if (!list.removeAll { it.id == id }) return false
        save(context, list)
        return true
    }

    /** 按 id 往歌单追加；重复歌曲不再写入，返回本次新增数。 */
    fun addToPlaylist(context: Context, id: String, ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        val list = playlists(context).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return 0
        val before = list[idx].ids.size
        val merged = (list[idx].ids + ids).distinct()
        if (merged.size == before) return 0
        list[idx] = list[idx].copy(ids = merged)
        save(context, list)
        return merged.size - before
    }

    fun removeFromPlaylist(context: Context, id: String, ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        val list = playlists(context).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return 0
        val before = list[idx].ids.size
        val drop = ids.toSet()
        val remain = list[idx].ids.filter { it !in drop }
        list[idx] = list[idx].copy(ids = remain)
        save(context, list)
        return before - remain.size
    }

    /**
     * 拖拽排序的落点：只接受当前歌单里存在的 id；如果界面传漏了什么，
     * 没提到的歌按原顺序接到末尾，绝不因为一次重排丢掉歌曲。
     */
    fun reorderPlaylist(context: Context, id: String, orderedIds: List<Long>) {
        val list = playlists(context).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val old = list[idx].ids
        val cleaned = orderedIds.filter { it in old }.distinct()
        val remain = old.filter { it !in cleaned }
        list[idx] = list[idx].copy(ids = cleaned + remain)
        save(context, list)
    }

    private fun save(context: Context, list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("ids", JSONArray(p.ids))
                }
            )
        }
        prefs(context).edit().putString(K_PLAYLISTS, arr.toString()).apply()
    }
}
