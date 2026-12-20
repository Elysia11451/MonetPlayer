package top.yg.monetplayer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val version: String,
    val title: String,
    val notes: String,
    val url: String,
)

sealed interface UpdateResult {
    data class Available(val info: UpdateInfo) : UpdateResult
    data class UpToDate(val latest: String) : UpdateResult
    data class Failed(val message: String) : UpdateResult
}

/**
 * 从 GitHub Releases 检查 MonetPlayer 的最新版本。
 *
 * 只读公开接口，不需要 token；比较 tag 中的数字版本号，
 * 用户确认后打开 Release 页面下载 APK。
 */
object UpdateChecker {
    private const val API =
        "https://api.github.com/repos/Elysia11451/MonetPlayer/releases/latest"

    suspend fun check(currentVersion: String): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MonetPlayer/$currentVersion")
            }
            try {
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    return@withContext UpdateResult.Failed("GitHub 返回 $code")
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(text)
                val tag = obj.optString("tag_name").trim().removePrefix("v").removePrefix("V")
                if (tag.isBlank()) return@withContext UpdateResult.Failed("没有找到版本号")
                val url = obj.optString("html_url")
                if (url.isBlank()) return@withContext UpdateResult.Failed("没有找到下载页面")
                val title = obj.optString("name").ifBlank { "v$tag" }
                val notes = obj.optString("body").trim().take(800)
                if (compareVersions(tag, currentVersion) > 0) {
                    UpdateResult.Available(UpdateInfo(tag, title, notes, url))
                } else {
                    UpdateResult.UpToDate(tag)
                }
            } finally {
                conn.disconnect()
            }
        } catch (t: Throwable) {
            UpdateResult.Failed(t.message?.takeIf { it.isNotBlank() } ?: "网络请求失败")
        }
    }

    /** 0.9.10 > 0.9.9；忽略 v 前缀与非数字后缀。 */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String): List<Int> = v.trim().removePrefix("v").removePrefix("V")
            .split('.')
            .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }
}
