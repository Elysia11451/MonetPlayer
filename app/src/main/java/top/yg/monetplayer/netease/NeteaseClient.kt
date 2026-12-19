package top.yg.monetplayer.netease

import org.json.JSONArray
import org.json.JSONObject
import top.yg.monetplayer.fill.MetadataFiller
import top.yg.monetplayer.model.Lyric
import top.yg.monetplayer.model.LyricLine
import top.yg.monetplayer.model.Track
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class NeteasePlaylist(
    val id: Long,
    val name: String,
    val coverUrl: String?,
    val trackCount: Int,
    val playCount: Long,
    /** 网易云歌单类型；5 = 「我喜欢的音乐」红心歌单。 */
    val specialType: Int = 0,
)

/**
 * 网易云非官方接口客户端（个人自用）。
 *
 * 所有方法都是阻塞的，调用方自己放到 IO 线程；播放地址由 Media3 的
 * ResolvingDataSource 在加载线程里同步解析，所以这里不做协程。
 */
object NeteaseClient {

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val HOST = "https://music.163.com"
    private const val INTERFACE_HOST = "https://interface.music.163.com"
    const val SOURCE_ID = "netease"
    const val ID_BASE = 1_000_000_000_000L
    private const val CONNECT_TIMEOUT = 10_000
    private const val READ_TIMEOUT = 15_000

    private data class CachedUrl(val url: String, val expiresAt: Long)
    private val urlCache = ConcurrentHashMap<String, CachedUrl>()

    private data class Cached<T>(val value: T, val at: Long)
    private val songsCache = ConcurrentHashMap<Int, Cached<List<Track>>>()
    private val recPlaylistCache = ConcurrentHashMap<Int, Cached<List<NeteasePlaylist>>>()
    private val playlistTracksCache = ConcurrentHashMap<String, Cached<List<Track>>>()
    private val myPlaylistCache = ConcurrentHashMap<Long, Cached<List<NeteasePlaylist>>>()
    private val lyricCache = ConcurrentHashMap<Long, Lyric>()
    private val coverCache = ConcurrentHashMap<Long, String>()
    private val coverMisses = ConcurrentHashMap<Long, Long>()
    private const val HOME_TTL = 10 * 60 * 1000L
    private const val DETAIL_TTL = 5 * 60 * 1000L
    private const val MINE_TTL = 60 * 1000L

    /** 首页下拉/点刷新时强制拿新推荐，不动播放地址和已下载的歌词。 */
    fun clearHomeCache() {
        songsCache.clear()
        recPlaylistCache.clear()
        myPlaylistCache.clear()
    }

    /** 音质或账号切换后清掉播放地址，下一首按新档位重新解析。 */
    fun clearUrlCache() {
        urlCache.clear()
    }

    /* ------------------------------ 业务接口 ------------------------------ */

    /** 搜索歌曲。经典网页接口匿名可用；失败时退回 PC 客户端搜索协议。 */
    fun search(keyword: String, limit: Int = 30, offset: Int = 0): List<Track> {
        val q = keyword.trim()
        if (q.isEmpty()) return emptyList()
        // cloudsearch 的 al.picUrl 才带封面；weapi/search/get 只给 picId，
        // 直接拿到的歌单列表会变成一排灰色占位。所以优先走 cloudsearch。
        val cloud = runCatching {
            post(
                "$HOST/api/cloudsearch/pc",
                mapOf(
                    "s" to q,
                    "type" to "1",
                    "offset" to offset.toString(),
                    "limit" to limit.toString(),
                ),
                cookie = null,
            )
        }.getOrNull()
        val cloudSongs = cloud?.let {
            runCatching { parseSongs(JSONObject(it)).mapNotNull { o -> parseTrack(o) } }
                .getOrDefault(emptyList())
        }.orEmpty()
        if (cloudSongs.isNotEmpty()) return cloudSongs

        val raw = weapi(
            "/weapi/search/get",
            mapOf(
                "s" to q,
                "type" to "1",
                "offset" to offset.toString(),
                "limit" to limit.toString(),
                "total" to "true",
            ),
        )
        val songs = parseSongs(JSONObject(raw))
        if (songs.isNotEmpty()) return songs.mapNotNull { parseTrack(it) }

        // 备用：Linux 客户端入口的 cloudsearch，返回 ar/al/dt 结构
        val fallback = runCatching {
            val inner = JSONObject()
                .put("method", "POST")
                .put("url", "http://music.163.com/api/cloudsearch/pc")
                .put(
                    "params",
                    JSONObject()
                        .put("s", q)
                        .put("type", 1)
                        .put("offset", offset)
                        .put("limit", limit),
                )
            val form = NeteaseCrypto.linuxApi(inner.toString())
            val body = post("$HOST/api/linux/forward", form, cookie = null)
            parseSongs(JSONObject(body)).mapNotNull { parseTrack(it) }
        }.getOrDefault(emptyList())
        return fallback
    }

    /**
     * 播放地址。按设置里的音质档位请求；接口没有这一档时逐级往下回落，
     * 直到「标准」。登录后先走新版 v1（支持无损及以上），失败再用 weapi 的码率接口。
     */
    fun resolveUrl(songId: Long): String {
        val wanted = PlaybackQualityPrefs.current
        val loggedIn = NeteaseSession.cookie() != null
        var lastError: String? = null

        var quality: NeteaseQuality? = wanted
        while (quality != null) {
            val key = "$songId:${quality.key}"
            urlCache[key]?.let {
                if (it.expiresAt > System.currentTimeMillis()) return it.url
            }
            if (loggedIn) {
                val raw = runCatching {
                    val params = mutableMapOf<String, Any?>(
                        "ids" to "[$songId]",
                        "level" to quality.level,
                        "encodeType" to if (quality.br > 320_000) "flac" else "aac",
                    )
                    if (quality == NeteaseQuality.IMMERSIVE) {
                        params["immerseType"] = "ste"
                    }
                    eapi(
                        "/eapi/song/enhance/player/url/v1",
                        params,
                    )
                }.getOrNull()
                if (raw != null) {
                    val (url, exp) = parsePlayUrl(raw) ?: (null to 0L)
                    if (url != null) return cacheAndReturn(key, url, exp)
                    lastError = playError(raw)
                }
            }

            val raw = runCatching {
                weapi(
                    "/weapi/song/enhance/player/url",
                    mapOf("ids" to "[$songId]", "br" to quality.br),
                )
            }.getOrNull()
            if (raw != null) {
                val (url, exp) = parsePlayUrl(raw) ?: (null to 0L)
                if (url != null) return cacheAndReturn(key, url, exp)
                lastError = playError(raw)
            }
            quality = quality.nextLower
        }
        throw IOException(lastError ?: "无法获取播放地址")
    }

    fun account(): NeteaseProfile? {
        return account(NeteaseSession.cookie())
    }

    /** [cookie] 用于登录页保存前先校验一份还没落盘的 Cookie。 */
    fun account(cookie: String?): NeteaseProfile? {
        val raw = weapi("/weapi/w/nuser/account/get", emptyMap(), cookie)
        val root = JSONObject(raw)
        if (root.optInt("code", -1) != 200) return null
        val p = root.optJSONObject("profile") ?: return null
        val id = p.optLong("userId")
        if (id <= 0L) return null
        return NeteaseProfile(
            userId = id,
            nickname = p.optString("nickname").ifBlank { "已登录" },
            vipType = p.optInt("vipType"),
            avatarUrl = p.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
        )
    }

    /** 首页推荐歌单（匿名可用）。 */
    fun recommendedPlaylists(limit: Int = 12, force: Boolean = false): List<NeteasePlaylist> {
        val now = System.currentTimeMillis()
        if (!force) {
            recPlaylistCache[limit]?.takeIf { now - it.at < HOME_TTL }?.let { return it.value }
        }
        val raw = weapi(
            "/weapi/personalized/playlist",
            mapOf("limit" to limit.toString(), "n" to "1000"),
        )
        val root = JSONObject(raw)
        if (root.optInt("code", -1) != 200) throw IOException("推荐加载失败")
        val arr = root.optJSONArray("result") ?: return emptyList()
        val result = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optLong("id")
            if (id <= 0L) return@mapNotNull null
            NeteasePlaylist(
                id = id,
                name = o.optString("name").ifBlank { "歌单" },
                coverUrl = o.optString("picUrl").takeIf { it.startsWith("http") }?.let { https(it) },
                trackCount = o.optInt("trackCount"),
                playCount = o.optLong("playCount"),
            )
        }
        recPlaylistCache[limit] = Cached(result, now)
        return result
    }

    fun playlistTracks(playlistId: Long, limit: Int = 100, force: Boolean = false): List<Track> {
        val key = "$playlistId:$limit"
        val now = System.currentTimeMillis()
        if (!force) {
            playlistTracksCache[key]?.takeIf { now - it.at < DETAIL_TTL }?.let { return it.value }
        }
        val raw = weapi(
            "/weapi/v3/playlist/detail",
            mapOf("id" to playlistId.toString(), "n" to limit.toString(), "s" to "8"),
        )
        val root = JSONObject(raw)
        if (root.optInt("code", -1) != 200) throw IOException("歌单加载失败")
        val playlist = root.optJSONObject("playlist") ?: return emptyList()
        val arr = playlist.optJSONArray("tracks") ?: return emptyList()
        val result = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { parseTrack(it) }
        }
        playlistTracksCache[key] = Cached(result, now)
        return result
    }

    /**
     * 首页的推荐单曲。登录后是账号的每日推荐；未登录或接口失败时
     * 退回匿名的新歌推荐，至少保证首页有歌可听。
     */
    fun recommendationSongs(limit: Int = 20, force: Boolean = false): List<Track> {
        val now = System.currentTimeMillis()
        if (!force) {
            songsCache[limit]?.takeIf { now - it.at < HOME_TTL }?.let { return it.value }
        }
        val daily = runCatching {
            val raw = weapi(
                "/weapi/v3/discovery/recommend/songs",
                mapOf("afresh" to "false"),
            )
            val root = JSONObject(raw)
            if (root.optInt("code", -1) != 200) throw IOException("每日推荐加载失败")
            val arr = root.optJSONObject("data")?.optJSONArray("dailySongs")
                ?: return@runCatching emptyList()
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { parseTrack(it) }
            }.take(limit)
        }.getOrDefault(emptyList())
        if (daily.isNotEmpty()) {
            songsCache[limit] = Cached(daily, now)
            return daily
        }

        val raw = weapi(
            "/weapi/personalized/newsong",
            mapOf(
                "type" to "recommend",
                "limit" to limit.toString(),
                "areaId" to "0",
            ),
        )
        val root = JSONObject(raw)
        val arr = root.optJSONArray("result") ?: return emptyList()
        val fallback = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            parseTrack(o.optJSONObject("song") ?: o)
        }.take(limit)
        songsCache[limit] = Cached(fallback, now)
        return fallback
    }

    /** 当前登录账号的歌单（含「我喜欢的音乐」）。 */
    fun myPlaylists(force: Boolean = false): List<NeteasePlaylist> {
        val profile = account() ?: throw IOException("未登录")
        val now = System.currentTimeMillis()
        if (!force) {
            myPlaylistCache[profile.userId]?.takeIf { now - it.at < MINE_TTL }?.let { return it.value }
        }
        val raw = weapi(
            "/weapi/user/playlist",
            mapOf(
                "uid" to profile.userId.toString(),
                "limit" to "100",
                "offset" to "0",
                "includeVideo" to "true",
            ),
        )
        val root = JSONObject(raw)
        if (root.optInt("code", -1) != 200) throw IOException("歌单同步失败")
        val arr = root.optJSONArray("playlist") ?: return emptyList()
        val result = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optLong("id")
            if (id <= 0L) return@mapNotNull null
            NeteasePlaylist(
                id = id,
                name = o.optString("name").ifBlank { "歌单" },
                coverUrl = o.optString("coverImgUrl").takeIf { it.startsWith("http") }?.let { https(it) },
                trackCount = o.optInt("trackCount"),
                playCount = o.optLong("playCount"),
                specialType = o.optInt("specialType"),
            )
        }.let { list ->
            // 红心歌单永远排第一；其余保持接口返回顺序。
            list.sortedByDescending { it.specialType == 5 || it.name.contains("我喜欢的音乐") }
        }
        myPlaylistCache[profile.userId] = Cached(result, now)
        return result
    }

    /**
     * 单曲封面兜底：有些入口只给 picId 不给 picUrl，用歌曲详情补齐。
     * 失败不永久记死，下次界面重试还有机会拿到。
     */
    fun coverUrl(songId: Long): String? {
        coverCache[songId]?.let { return it }
        val missedAt = coverMisses[songId] ?: 0L
        if (missedAt > 0L && System.currentTimeMillis() - missedAt < 20_000L) return null
        val raw = runCatching {
            get("$HOST/api/song/detail?ids=%5B$songId%5D")
        }.getOrNull()
        val pic = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?.optJSONArray("songs")
            ?.optJSONObject(0)
            ?.optJSONObject("album")
            ?.optString("picUrl")
            ?.takeIf { it.startsWith("http") }
        return if (pic != null) {
            val url = https(pic) + "?param=600y600"
            coverCache[songId] = url
            coverMisses.remove(songId)
            url
        } else {
            coverMisses[songId] = System.currentTimeMillis()
            null
        }
    }

    /** 歌词：LRC + 译文，按时间戳重合。 */
    fun lyric(songId: Long): Lyric? {
        lyricCache[songId]?.let { return if (it === Lyric.EMPTY) null else it }
        val raw = get("$HOST/api/song/lyric?id=$songId&lv=-1&tv=-1&rv=-1")
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val lrc = root.optJSONObject("lrc")?.optString("lyric").orEmpty()
        if (lrc.isBlank()) {
            lyricCache[songId] = Lyric.EMPTY
            return null
        }
        val main = MetadataFiller.parseLrc(lrc)
        if (main.lines.isEmpty()) {
            lyricCache[songId] = Lyric.EMPTY
            return null
        }
        val transText = root.optJSONObject("tlyric")?.optString("lyric").orEmpty()
        if (transText.isBlank()) {
            lyricCache[songId] = main
            return main
        }
        val trans = MetadataFiller.parseLrc(transText).lines
        val byTime = trans.mapNotNull { l ->
            val t = l.timeMs ?: return@mapNotNull null
            if (l.text.isBlank()) null else t to l.text
        }.toMap()
        if (byTime.isEmpty()) {
            lyricCache[songId] = main
            return main
        }
        val merged = Lyric(
            main.lines.map { line ->
                if (!line.translation.isNullOrBlank()) line
                else {
                    val t = byTime[line.timeMs ?: -1L]?.takeIf { it != line.text }
                    if (t != null) line.copy(translation = t) else line
                }
            }
        )
        lyricCache[songId] = merged
        return merged
    }

    /* ------------------------------ 解析 ------------------------------ */

    private fun parseSongs(root: JSONObject): List<JSONObject> {
        val result = root.optJSONObject("result") ?: return emptyList()
        val arr = result.optJSONArray("songs") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    private fun parseTrack(o: JSONObject): Track? {
        val songId = o.optLong("id")
        if (songId <= 0L) return null
        val title = o.optString("name").ifBlank { o.optString("title") }.ifBlank { "未知歌曲" }
        val artistArr = o.optJSONArray("artists") ?: o.optJSONArray("ar")
        val artist = buildString {
            if (artistArr != null) {
                for (i in 0 until artistArr.length()) {
                    val a = artistArr.optJSONObject(i) ?: continue
                    val n = a.optString("name")
                    if (n.isNotBlank()) {
                        if (isNotEmpty()) append(" / ")
                        append(n)
                    }
                }
            }
        }.ifBlank { "未知艺人" }
        val albumObj = o.optJSONObject("album") ?: o.optJSONObject("al")
        val album = albumObj?.optString("name").orEmpty()
        val duration = o.optLong("duration").takeIf { it > 0L }
            ?: o.optLong("dt").takeIf { it > 0L } ?: 0L
        val pic = listOf(
            albumObj?.optString("picUrl"),
            o.optString("picUrl"),
            o.optString("coverUrl"),
        ).firstOrNull { it != null && it.startsWith("http") }
        return Track(
            id = ID_BASE + songId,
            title = title,
            artist = artist,
            album = album,
            durationMs = duration,
            sourceId = SOURCE_ID,
            onlineId = songId,
            artworkUrl = pic?.let { https(it) + "?param=600y600" },
        )
    }

    private fun parsePlayUrl(raw: String): Pair<String, Long>? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val data = when (val d = root.opt("data")) {
            is JSONArray -> d.optJSONObject(0)
            is JSONObject -> d
            else -> null
        } ?: return null
        val url = data.optString("url").takeIf { it.startsWith("http") } ?: return null
        val expi = data.optLong("expi", 0L).let { if (it > 0L) (it - 60L) * 1000L else 600_000L }
        return https(url) to (System.currentTimeMillis() + expi.coerceAtLeast(60_000L))
    }

    private fun playError(raw: String): String {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return "无法获取播放地址"
        if (root.optInt("code", -1) == 301) return "登录状态已失效，请重新登录"
        val data = when (val d = root.opt("data")) {
            is JSONArray -> d.optJSONObject(0)
            is JSONObject -> d
            else -> null
        }
        val dataCode = data?.optInt("code", -1) ?: -1
        val fee = data?.optInt("fee", 0) ?: 0
        return when {
            dataCode == 404 -> "版权受限，暂不可播"
            fee > 0 -> "需要会员，或暂不可播"
            else -> "无法获取播放地址"
        }
    }

    private fun cacheAndReturn(key: String, url: String, expiresAt: Long): String {
        urlCache[key] = CachedUrl(url, expiresAt)
        return url
    }

    private fun https(url: String): String =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

    /* ------------------------------ HTTP ------------------------------ */

    private fun weapi(
        path: String,
        params: Map<String, Any?>,
        cookie: String? = NeteaseSession.cookie(),
    ): String {
        val json = JSONObject(params).toString()
        val form = NeteaseCrypto.weapi(json)
        val csrf = csrf(cookie)
        val url = if (csrf.isBlank()) "$HOST$path"
        else "$HOST$path?csrf_token=${URLEncoder.encode(csrf, "UTF-8")}"
        return post(url, form, cookie = cookie)
    }

    private fun eapi(path: String, params: Map<String, Any?>): String {
        val json = JSONObject(params).toString()
        val form = NeteaseCrypto.eapi(path, json)
        return post("$INTERFACE_HOST$path", form, cookie = NeteaseSession.cookie())
    }

    private fun csrf(cookie: String? = NeteaseSession.cookie()): String {
        val raw = cookie ?: return ""
        return raw.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("__csrf=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotBlank() }
            ?: ""
    }

    private fun post(url: String, form: Map<String, String>, cookie: String?): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = READ_TIMEOUT
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Accept-Language", "zh-CN,zh-Hans;q=0.9")
            setRequestProperty("Referer", "https://music.163.com/")
            setRequestProperty("Origin", "https://music.163.com")
            setRequestProperty("User-Agent", UA)
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
        }
        val body = form.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            read(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun get(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = READ_TIMEOUT
            requestMethod = "GET"
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Referer", "https://music.163.com/")
            setRequestProperty("User-Agent", UA)
            NeteaseSession.cookie()?.let { setRequestProperty("Cookie", it) }
        }
        return try {
            read(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun read(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IOException("HTTP $code")
        return text
    }
}
