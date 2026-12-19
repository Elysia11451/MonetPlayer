package top.yg.monetplayer.fill

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import top.yg.monetplayer.model.Lyric
import top.yg.monetplayer.model.LyricLine
import top.yg.monetplayer.model.LyricWord
import top.yg.monetplayer.model.Track
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * 只读补全：歌词 + 封面。
 *
 * 三条硬规矩：
 * 1. 只在开始播放时触发一次，miss 静默放弃，不重试、不弹窗；
 * 2. 产物只进 context.cacheDir，绝不写 /sdcard；
 * 3. 任何异常都吞掉返回 null——补全失败不能影响播放。
 */
class MetadataFiller(private val context: Context) {

    private val cache = File(context.cacheDir, "fill").apply { mkdirs() }

    fun lyricCached(track: Track): Lyric? {
        val f = File(cache, "lrc_${key(track)}.txt")
        return if (f.isFile && f.length() > 0) parseLrc(f.readText()) else null
    }

    fun coverCached(track: Track): Bitmap? {
        val f = File(cache, "cov_${key(track)}.img")
        return if (f.isFile && f.length() > 0)
            runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() else null
    }

    /**
     * 歌词查询阶梯。
     *
     * 为什么要阶梯：lrclib 的 search 多参数是 AND 语义，而本地标签的艺人名
     * 经常和库里不一致（实测：NCM 标签「孙燕姿」 vs lrclib「Stefanie Sun」，
     * 带艺人名的查询直接 miss，中文歌尤其普遍）。所以逐步放宽，
     * 再用时长做客户端校验，避免拿到同名不同曲。
     */
    suspend fun fetchLyric(track: Track, onlineAllowed: Boolean): Lyric? = withContext(Dispatchers.IO) {
        lyricCached(track)?.let { return@withContext it }
        if (!onlineAllowed) return@withContext null
        if (!hasNetwork()) return@withContext null
        val wantSec = track.durationMs / 1000
        val attempts = buildList {
            if (track.artist.isNotBlank() && track.artist != "未知艺人") {
                add(params("track_name" to track.title, "artist_name" to track.artist, "duration" to wantSec))
            }
            add(params("track_name" to track.title, "duration" to wantSec))
            add(params("track_name" to track.title))
        }
        for (q in attempts) {
            val hit = runCatching { search(q, wantSec) }.getOrNull() ?: continue
            // 实测 search 已直接返回 syncedLyrics/plainLyrics，省一次往返
            val text = hit.optString("syncedLyrics").takeIf { it.isNotBlank() }
                ?: hit.optString("plainLyrics").takeIf { it.isNotBlank() }
                ?: continue
            val lyric = parseLrc(text)
            if (lyric.lines.isEmpty()) continue
            runCatching { File(cache, "lrc_${key(track)}.txt").writeText(text) }
            return@withContext lyric
        }
        null
    }

    /** 命中多条时按时长接近度挑一条。 */
    private fun search(query: Map<String, String>, wantSec: Long): JSONObject? {
        val body = get(LRCLIB + "/api/search?" + query.encode()) ?: return null
        // 实测：search 返回顶层数组；get 返回对象。别按 Deezer 的 {data:[..]} 解
        val arr = JSONArray(body.trim())
        var best: JSONObject? = null
        var bestGap = Long.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dur = o.optDouble("duration", -1.0)
            val gap = if (dur < 0) 3 else Math.abs(dur - wantSec).toLong()
            // 容差 3 秒：不同压制版本时长会差零点几到一两秒
            if (gap <= 3 && gap < bestGap) { bestGap = gap; best = o }
        }
        return best
    }

    /** Deezer 优先（本机实测可达且封面齐全），iTunes 兜底。 */
    suspend fun fetchCover(track: Track, onlineAllowed: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        coverCached(track)?.let { return@withContext it }
        if (!onlineAllowed) return@withContext null
        if (!hasNetwork()) return@withContext null
        runCatching {
            val bytes = deezerCover(track) ?: itunesCover(track) ?: return@runCatching null
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
            runCatching { File(cache, "cov_${key(track)}.img").writeBytes(bytes) }
            scale(bmp, 512)
        }.getOrNull()
    }

    private suspend fun deezerCover(track: Track): ByteArray? {
        val json = get("https://api.deezer.com/search?" +
            params("q" to "${track.artist} ${track.title}", "limit" to "1").encode()) ?: return null
        // 用 API 返回的绝对地址，不自己拼 CDN 路径
        val album = JSONObject(json).optJSONArray("data")?.optJSONObject(0)?.optJSONObject("album")
            ?: return null
        val url = album.optString("cover_xl").takeIf { it.isNotBlank() }
            ?: album.optString("cover_big").takeIf { it.isNotBlank() } ?: return null
        return getBytes(url)
    }

    private suspend fun itunesCover(track: Track): ByteArray? {
        val json = get("https://itunes.apple.com/search?" +
            params("term" to "${track.artist} ${track.title}", "media" to "music", "limit" to "1").encode())
            ?: return null
        val url = JSONObject(json).optJSONArray("results")?.optJSONObject(0)
            ?.optString("artworkUrl100")?.takeIf { it.isNotBlank() }
            ?.replace("100x100bb", "600x600bb") ?: return null
        return getBytes(url)
    }

    private fun hasNetwork(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
                as android.net.ConnectivityManager?
        cm?.activeNetworkInfo?.isConnectedOrConnecting != false
    }.getOrDefault(true)

    private fun get(url: String): String? =
        getBytes(url)?.toString(Charsets.UTF_8)

    private fun getBytes(url: String): ByteArray? = runCatching {
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 9000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
        }.inputStream.use { it.readBytes() }
    }.getOrNull()

    private fun params(vararg kv: Pair<String, Any?>): Map<String, String> =
        kv.filter { it.second != null }.associate { it.first to it.second.toString() }

    private fun Map<String, String>.encode(): String =
        entries.joinToString("&") {
            "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
        }

    private fun key(track: Track): String =
        MessageDigest.getInstance("MD5").digest(track.lyricKey.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(16)

    private fun scale(bmp: Bitmap, max: Int): Bitmap =
        if (bmp.width <= max && bmp.height <= max) bmp
        else Bitmap.createScaledBitmap(bmp, max, max, true).also {
            if (it !== bmp) bmp.recycle()
        }

    companion object {
        private const val LRCLIB = "https://lrclib.net"
        private const val UA = "MonetPlayer/0.1 (local music player)"

        /**
         * 解析 LRC。
         *
         * 三件事一起做：
         * 1) 行级时间轴：`[mm:ss]` / `[mm:ss.xx]` / `[mm:ss.xxx]`，一行多个标签算重复句；
         * 2) 逐字时间轴：增强 LRC 的 `<mm:ss.xx>` 前缀，写进 [LyricWord]；
         * 3) 译文合并：同一时间戳出现第二行时，后一行当译文挂在 [LyricLine.translation] 上。
         *    这是网易/QQ 导出 LRC 的通行写法，主歌词与译文时间戳完全对齐。
         *
         * 正文两端的中括号元信息（`[ar:]` `[offset:]` 之类）没有时间标签，直接丢。
         */
        /**
         * 统一入口：按内容判断格式，再走对应的解析器。
         *
         * 参考了 Neiro / Halcyon 的思路（它们把七八种格式收进一个 Lyrics 模型），
         * 我们只收最常用的四种，渲染仍然完全是我们自己的：
         * 标准 LRC / 增强 LRC（<mm:ss.xx>）/ KRC·LX（[ms,ms] + (ms,ms)）/ SRT·VTT。
         * 之后要加 QRC、TTML，只要再补一个 parse* 分支，模型和渲染都不用动。
         */
        fun parseLrc(text: String): Lyric {
            val t = text.trimStart('\uFEFF')
            return when {
                TIME_TEXT.containsMatchIn(t) -> parseTimedText(t)
                KRC_LINE.containsMatchIn(t) -> parseKrc(t)
                else -> parseStandardLrc(t)
            }
        }

        private val TIME_TEXT = Regex("\\d{1,2}:\\d{2}:\\d{2}[,.]\\d{1,3}\\s*-->")
        private val KRC_LINE = Regex("(?m)^\\[\\d{1,8},\\d{1,8}]")
        private val KRC_WORD = Regex("\\((\\d{1,8}),(\\d{1,8})\\)")
        private val OFFSET = Regex("\\[offset:\\s*([+-]?\\d+)\\]", RegexOption.IGNORE_CASE)

        /** 标准 LRC 与增强 LRC。 */
        private fun parseStandardLrc(text: String): Lyric {
            val tag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]")
            val wordTag = Regex("<(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?>")

            fun stamp(mm: String, ss: String, frac: String): Long {
                val f = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100L
                    2 -> frac.toLong() * 10L
                    else -> frac.take(3).toLong()
                }
                return mm.toLong() * 60_000L + ss.toLong() * 1000L + f
            }

            val out = ArrayList<LyricLine>()
            text.lineSequence().forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty()) return@forEach
                val marks = tag.findAll(line).toList()
                if (marks.isEmpty()) {
                    if (!line.startsWith("[")) out += LyricLine(null, Hanzi.simplified(line))
                    return@forEach
                }
                // 正文取最后一个 ']' 之后，兼容 [00:10][02:30]重复句
                var body = line.substringAfterLast(']').trim()
                if (body.isEmpty()) return@forEach

                // 逐字：标签在词**前面**，所以一个标签管它自己到下一个标签之间的那一段
                val words = ArrayList<LyricWord>()
                val stamps = wordTag.findAll(body).toList()
                if (stamps.isNotEmpty()) {
                    stamps.forEachIndexed { i, m ->
                        val from = m.range.last + 1
                        val to = if (i + 1 < stamps.size) stamps[i + 1].range.first else body.length
                        val seg = body.substring(from, to)
                        if (seg.isNotEmpty()) {
                            words += LyricWord(
                                stamp(m.groupValues[1], m.groupValues[2], m.groupValues[3]),
                                Hanzi.simplified(seg),
                            )
                        }
                    }
                    // 第一个标签之前还有字（不规范导出）：算进第一个词
                    val lead = body.substring(0, stamps.first().range.first).trim()
                    if (lead.isNotEmpty()) {
                        if (words.isEmpty()) words += LyricWord(0L, Hanzi.simplified(lead))
                        else words[0] = words[0].copy(text = Hanzi.simplified(lead) + words[0].text)
                    }
                    body = wordTag.replace(body, "").trim()
                }
                if (body.isEmpty()) return@forEach

                val plain = Hanzi.simplified(body)
                marks.forEach { m ->
                    out += LyricLine(
                        stamp(m.groupValues[1], m.groupValues[2], m.groupValues[3]),
                        plain,
                        words = words,
                    )
                }
            }

            val shift = OFFSET.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            if (shift != 0L) {
                for (i in out.indices) {
                    val t0 = out[i].timeMs ?: continue
                    out[i] = out[i].copy(
                        timeMs = (t0 - shift).coerceAtLeast(0L),
                        words = out[i].words.map { w -> w.copy(timeMs = (w.timeMs - shift).coerceAtLeast(0L)) },
                    )
                }
            }

            // 同一时间戳的第二行 = 译文。相同文字的那种重复直接丢掉。
            // 无时间轴的纯文本歌词不能按 null 时间戳合并，否则所有行会被并成一行。
            val merged = LinkedHashMap<Long, LyricLine>()
            val untimed = ArrayList<LyricLine>()
            out.forEach { l ->
                val t = l.timeMs ?: run {
                    untimed += l
                    return@forEach
                }
                val old = merged[t]
                merged[t] = when {
                    old == null -> l
                    old.text == l.text -> old
                    old.translation == null -> old.copy(translation = l.text)
                    else -> old
                }
            }
            return Lyric(merged.values.sortedBy { it.timeMs } + untimed)
        }

        /**
         * KRC（酷狗）/ LX 音源脚本：行是 `[起始ms,时长ms]`，词是 `(起始ms,时长ms)`。
         * 词标签在词**前后成对**出现，所以取"标签对之间的那一段"当这个词。
         */
        private fun parseKrc(text: String): Lyric {
            val out = ArrayList<LyricLine>()
            text.lineSequence().forEach { raw ->
                val line = raw.trim()
                val m = KRC_LINE.find(line) ?: return@forEach
                val open = line.substring(m.range.first, m.range.last + 1)
                val parts = open.removePrefix("[").removeSuffix("]").split(',')
                val start = parts.getOrNull(0)?.toLongOrNull() ?: return@forEach
                var body = line.substring(m.range.last + 1)
                // 有的导出会再带一层 [起始,时长] 元信息，去掉
                body = body.replace(Regex("\\[\\d{1,8},\\d{1,8}]"), "")

                val words = ArrayList<LyricWord>()
                val spans = KRC_WORD.findAll(body).toList()
                if (spans.isEmpty()) {
                    val plain = body.trim()
                    if (plain.isNotEmpty()) out += LyricLine(start, Hanzi.simplified(plain))
                } else {
                    spans.forEachIndexed { i, wm ->
                        val from = wm.range.last + 1
                        val to = if (i + 1 < spans.size) spans[i + 1].range.first else body.length
                        val seg = body.substring(from, to)
                        if (seg.isNotEmpty()) {
                            words += LyricWord(
                                wm.groupValues[1].toLongOrNull() ?: start,
                                Hanzi.simplified(seg),
                            )
                        }
                    }
                    val plain = body.replace(KRC_WORD, "").trim()
                    if (plain.isNotEmpty()) out += LyricLine(start, Hanzi.simplified(plain), words = words)
                }
            }
            return Lyric(out.sortedBy { it.timeMs ?: Long.MAX_VALUE })
        }

        /**
         * SRT / VTT：字幕式。一条字幕就是一行词，第二行按"双语字幕"当译文。
         * 只有开始时间有用，结束时间丢掉——我们的渲染只看"这一行唱到下一行开始"。
         */
        private fun parseTimedText(text: String): Lyric {
            val out = ArrayList<LyricLine>()
            var pendingStart: Long? = null
            val body = ArrayList<String>()

            fun flush() {
                val start = pendingStart
                if (start != null && body.isNotEmpty()) {
                    val main = body.firstOrNull()?.trim().orEmpty()
                    val second = body.drop(1).firstOrNull { it.isNotBlank() }?.trim()
                    if (main.isNotEmpty()) {
                        out += LyricLine(
                            start,
                            Hanzi.simplified(main),
                            translation = second?.takeIf { it != main }?.let { Hanzi.simplified(it) },
                        )
                    }
                }
                pendingStart = null
                body.clear()
            }

            text.lineSequence().forEach { raw ->
                val line = raw.trim()
                val m = TIME_TEXT.find(line)
                if (m != null) {
                    flush()
                    // TIME_TEXT 从时间戳本身开始匹配；从 match 里取时间，不能取它前面的空串。
                    val head = m.value.substringBefore("-->").trim()
                    val bits = head.split(':')
                    val hh = bits.getOrNull(0)?.toLongOrNull() ?: 0L
                    val mm = bits.getOrNull(1)?.toLongOrNull() ?: 0L
                    val secPart = bits.getOrNull(2) ?: "0"
                    val sec = secPart.replace(',', '.').toDoubleOrNull() ?: 0.0
                    pendingStart = hh * 3_600_000L + mm * 60_000L + (sec * 1000).toLong()
                    return@forEach
                }
                if (line.isEmpty()) { flush(); return@forEach }
                if (line.startsWith("WEBVTT") || line.all { it.isDigit() }) return@forEach
                if (pendingStart != null) body += line
            }
            flush()
            return Lyric(out.sortedBy { it.timeMs ?: Long.MAX_VALUE })
        }
    }
}
