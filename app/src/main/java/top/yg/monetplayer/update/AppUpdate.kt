package top.yg.monetplayer.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yg.monetplayer.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 应用内更新。
 *
 * 实现思路和几个开源项目一致：
 * - jenly1314/AppUpdater 的"检查 → 下载 → 唤起系统安装"三段式；
 * - FileProvider 只暴露私有目录里的 APK，不申请存储权限；
 * - 安装前由用户确认，这是 Android 对未知来源应用的要求。
 *
 * 没有额外依赖：GitHub Release API 很小，直接用 HttpURLConnection + org.json，
 * 避免引入体积较大的下载框架。
 */
data class UpdateInfo(
    val version: String,
    val tag: String,
    val title: String,
    val notes: String,
    val assetName: String,
    val assetUrl: String,
    val assetSize: Long,
    val assetDigest: String?,
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Available(val info: UpdateInfo, val manual: Boolean) : UpdateUiState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateUiState
    data class Ready(val info: UpdateInfo, val file: File) : UpdateUiState
}

sealed interface InstallResult {
    data object Started : InstallResult
    data object NeedsPermission : InstallResult
    data class Failed(val message: String) : InstallResult
}

object AppUpdate {

    private const val REPO = "Elysia11451/MonetPlayer"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    private const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val PREFS = "app_update"
    private const val CHECK_INTERVAL_MS = 12 * 60 * 60 * 1000L

    fun currentVersion(): String = BuildConfig.VERSION_NAME

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun autoCheckEnabled(context: Context): Boolean =
        prefs(context).getBoolean("auto_check", true)

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("auto_check", enabled).apply()
    }

    fun shouldAutoCheck(context: Context): Boolean {
        if (!autoCheckEnabled(context)) return false
        val last = prefs(context).getLong("last_check", 0L)
        return System.currentTimeMillis() - last >= CHECK_INTERVAL_MS
    }

    fun markChecked(context: Context) {
        prefs(context).edit().putLong("last_check", System.currentTimeMillis()).apply()
    }

    /** 同一个版本只自动弹一次；手动检查不受这个限制。 */
    fun shouldPrompt(context: Context, version: String): Boolean =
        prefs(context).getString("prompted_version", "") != version

    fun markPrompted(context: Context, version: String) {
        prefs(context).edit().putString("prompted_version", version).apply()
    }

    suspend fun fetchLatest(): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(API_LATEST).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MonetPlayer-Updater/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    error(
                        when (code) {
                            403, 429 -> "GitHub API 请求过于频繁，请稍后再试"
                            404 -> "还没有发布可用的版本"
                            else -> "检查更新失败（HTTP $code）"
                        }
                    )
                }
                parseRelease(body) ?: error("发布信息里没有 APK 资源")
            } finally {
                conn.disconnect()
            }
        }
    }

    internal fun parseRelease(json: String): UpdateInfo? {
        val release = JSONObject(json)
        val tag = release.optString("tag_name").trim().ifEmpty { return null }
        val assets = release.optJSONArray("assets") ?: return null
        var chosen: JSONObject? = null
        var fallback: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val isDebugAsset = name.contains("debug", ignoreCase = true)
            if (isDebugAsset == BuildConfig.DEBUG) {
                chosen = asset
                break
            }
            if (fallback == null) fallback = asset
        }
        val asset = chosen ?: fallback ?: return null
        val name = asset.optString("name")
        val url = asset.optString("browser_download_url")
        if (name.isBlank() || !url.startsWith("https://")) return null
        val body = release.optString("body").trim()
        val digest = asset.optString("digest").trim().takeIf {
            it.startsWith("sha256:", ignoreCase = true)
        }
        return UpdateInfo(
            version = normalizeVersion(tag),
            tag = tag,
            title = release.optString("name").trim().ifEmpty { "MonetPlayer $tag" },
            notes = body,
            assetName = File(name).name,
            assetUrl = url,
            assetSize = asset.optLong("size", 0L),
            assetDigest = digest,
        )
    }

    /**
     * 版本比较只认数字段，`v0.10.0` 高于 `v0.9.2`；预发布后缀不参与比较。
     * 解析失败时宁可认为"没有更新"，避免反复弹同一个包。
     */
    fun isNewerVersion(latest: String, current: String): Boolean {
        val a = versionParts(latest) ?: return false
        val b = versionParts(current) ?: return false
        val count = maxOf(a.size, b.size)
        for (i in 0 until count) {
            val l = a.getOrElse(i) { 0 }
            val r = b.getOrElse(i) { 0 }
            if (l != r) return l > r
        }
        return false
    }

    private fun normalizeVersion(raw: String): String =
        Regex("""\d+(?:\.\d+)*""").find(raw)?.value ?: raw.removePrefix("v")

    private fun versionParts(raw: String): List<Int>? =
        Regex("""\d+(?:\.\d+)*""").find(raw)?.value
            ?.split('.')
            ?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.isNotEmpty() }

    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "updates").apply { mkdirs() }
            val target = File(dir, info.assetName)
            if (target.isFile && target.length() > 0L &&
                (info.assetSize <= 0L || target.length() == info.assetSize) &&
                digestMatches(target, info.assetDigest)
            ) {
                onProgress(1f)
                return@runCatching target
            }
            val part = File(dir, info.assetName + ".part")
            part.delete()
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(info.assetUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "MonetPlayer-Updater/${BuildConfig.VERSION_NAME}")
                    setRequestProperty("Accept", "application/octet-stream")
                }
                val code = conn.responseCode
                if (code !in 200..299) error("下载失败（HTTP $code）")
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: info.assetSize
                var copied = 0L
                var lastReport = 0L
                var lastPercent = -1f
                conn.inputStream.use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 120L) {
                                lastReport = now
                                val fraction = if (total > 0L) {
                                    (copied.toFloat() / total).coerceIn(0f, 1f)
                                } else 0f
                                if (fraction >= lastPercent + 0.01f || fraction >= 1f) {
                                    lastPercent = fraction
                                    onProgress(fraction)
                                }
                            }
                        }
                    }
                }
                if (info.assetSize > 0L && part.length() != info.assetSize) {
                    error("APK 下载不完整，请重试")
                }
                if (!digestMatches(part, info.assetDigest)) error("APK 校验失败，请重试")
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                onProgress(1f)
                // 只保留最新下载的安装包，旧的版本不再占空间。
                dir.listFiles()?.filter {
                    it != target && (it.name.endsWith(".apk") || it.name.endsWith(".part"))
                }?.forEach { runCatching { it.delete() } }
                target
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun digestMatches(file: File, expected: String?): Boolean {
        if (expected.isNullOrBlank()) return true
        val wanted = expected.substringAfter(':', expected).trim().lowercase()
        if (wanted.isEmpty()) return true
        val actual = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    md.update(buffer, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
        return actual == wanted
    }

    /**
     * 调起系统安装器。Android 8+ 需要用户允许"安装未知应用"；
     * 这里只打开对应设置页，不替用户偷偷打开权限。
     */
    fun install(context: Context, file: File): InstallResult {
        if (!file.isFile || file.length() <= 0L) {
            return InstallResult.Failed("安装包不存在")
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            openInstallPermission(context)
            return InstallResult.NeedsPermission
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.updates",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallResult.Started
        }.getOrElse { InstallResult.Failed(it.message ?: "无法打开安装器") }
    }

    fun openInstallPermission(context: Context) {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
