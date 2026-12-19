package top.yg.monetplayer.data

import android.content.Context
import org.json.JSONArray

/** 搜索历史：本地保存最近 12 条，去重，最新的在最前。 */
object SearchHistoryStore {
    private const val NAME = "search_history"
    private const val KEY = "items"
    private const val MAX = 12

    fun load(context: Context): List<String> {
        val raw = context.applicationContext
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).trim().takeIf { it.isNotEmpty() }
            }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val next = (listOf(q) + load(context).filter { it != q }).take(MAX)
        save(context, next)
    }

    fun remove(context: Context, query: String) {
        save(context, load(context).filter { it != query })
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY)
            .apply()
    }

    private fun save(context: Context, items: List<String>) {
        context.applicationContext
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, JSONArray(items).toString())
            .apply()
    }
}
