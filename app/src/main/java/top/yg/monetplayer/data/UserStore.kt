package top.yg.monetplayer.data

import android.content.Context

/**
 * 用户和曲库之间的轻量关系：收藏。
 *
 * 只存曲目 id，不复制歌曲本体；曲库扫描后 id 依然稳定（MediaStore _id / 本地负 id）。
 * 读在主线程也只是一次 SharedPreferences 读取，写入用 apply，不阻塞播放。
 */
object UserStore {

    private const val PREFS = "user_library"
    private const val K_FAVORITES = "favorites"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readIds(context: Context, key: String): List<Long> =
        prefs(context).getString(key, "")
            .orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .distinct()

    private fun writeIds(context: Context, key: String, ids: List<Long>) {
        prefs(context).edit().putString(key, ids.joinToString(",")).apply()
    }

    /** 收藏歌曲，最近收藏的在最前；用列表保留用户看到的顺序。 */
    fun favorites(context: Context): List<Long> =
        readIds(context, K_FAVORITES)

    /** 返回切换后的状态：true = 已收藏。 */
    fun toggleFavorite(context: Context, id: Long): Boolean {
        val ids = readIds(context, K_FAVORITES).toMutableList()
        val nowFavorite = if (id in ids) {
            ids.remove(id)
            false
        } else {
            ids.add(0, id)
            true
        }
        writeIds(context, K_FAVORITES, ids)
        return nowFavorite
    }

    fun setFavorite(context: Context, ids: Collection<Long>, favorite: Boolean) {
        val current = readIds(context, K_FAVORITES).toMutableList()
        if (favorite) {
            ids.forEach { id ->
                if (id !in current) current.add(0, id)
            }
        } else {
            val drop = ids.toSet()
            current.removeAll { it in drop }
        }
        writeIds(context, K_FAVORITES, current)
    }

}
