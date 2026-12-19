package top.yg.monetplayer.source

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import top.yg.monetplayer.data.ShelfStore
import top.yg.monetplayer.model.Playable
import top.yg.monetplayer.model.Track
import java.io.File

/**
 * 曲目来源。本期只有 [LocalFileSource]；网易云/酷狗等以后各写一个实现，
 * UI、播放服务、歌词封面模块一律不改。
 */
interface TrackSource {
    val id: String
    fun tracks(): Flow<List<Track>>

    /** 拿不到可播地址就返回 null（未登录、会员限制、链接过期都算 null）。 */
    suspend fun resolve(track: Track): Playable?
}

/**
 * 本地曲库来源。全项目唯一知道 MediaStore 存在的地方。
 *
 * 两条路：MediaStore 查询为主；查不到（或 ColorOS 没索引完）时
 * 直接走文件系统 + MediaMetadataRetriever 兜底，保证曲库不会平空白。
 *
 * 红线：只认音乐目录，SQL 与目录白名单双重排除通话录音、回收站。
 */
class LocalFileSource(private val context: Context) : TrackSource {

    override val id: String get() = ID

    override fun tracks(): Flow<List<Track>> = flow { emit(load()) }.flowOn(Dispatchers.IO)

    override suspend fun resolve(track: Track): Playable? {
        val uri = track.contentUri ?: track.filePath?.let { Uri.fromFile(File(it)) } ?: return null
        return Playable(uri = uri, title = track.title)
    }

    private suspend fun load(): List<Track> = withContext(Dispatchers.IO) {
        // 手动导入的那几首永远要带上：不管 MediaStore 索引得怎么样
        val imported = ImportStore.tracks(context)
        val fromStore = queryMediaStore()
        // 不管 MediaStore 索引到多少，都要再走一遍文件系统：
        // 刚拷进去的歌（或 ColorOS 还没扫完的）只有文件系统能看见。
        // 目录是白名单的、条数有上限，代价是一次几十毫秒的遍历。
        val merged = LinkedHashMap<String, Track>()
        fromStore.forEach { merged[it.filePath ?: it.contentUri.toString()] = it }
        scanFiles().forEach { t -> merged.putIfAbsent(t.filePath ?: t.contentUri.toString(), t) }
        val base = merged.values.toList()
        (imported + base)
            .distinctBy { it.contentUri ?: it.filePath ?: it.id }
            .sortedBy { it.title }
    }

    private fun queryMediaStore(): List<Track> {
        val proj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
        )
        // 空壳的来源：库里登记过、但文件已经不在了（换机/搬目录/清理过）。
        // 这类条目 IS_MUSIC 仍然是 1、时长也还在，索引进不了播放器 → 点下去就是"一直缓冲"。
        // 所以除了元数据，再要求 SIZE 有值、MIME 是音频。
        val sel = StringBuilder("${MediaStore.Audio.Media.IS_MUSIC} != 0")
            .append(" AND ${MediaStore.Audio.Media.DURATION} > 30000")
            .append(" AND ${MediaStore.Audio.Media.SIZE} > 65536")
            .append(" AND (${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%'")
            .append(" OR ${MediaStore.Audio.Media.MIME_TYPE} IS NULL)")
            .append(" AND ${MediaStore.Audio.Media.DATA} NOT LIKE '%sound_recorder/call_rec%'")
            .append(" AND ${MediaStore.Audio.Media.DATA} NOT LIKE '%/.recycle/%'")
            .toString()
        val out = ArrayList<Track>(64)
        // ColorOS 的 MediaProvider 不认 COLLATE LOCALIZED（实测抛 Invalid token）
        val cursor = runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )
        }.getOrNull() ?: return out

        cursor.use { c ->
            val iId = c.getColumnIndexOrThrow(proj[0])
            val iTitle = c.getColumnIndexOrThrow(proj[1])
            val iArtist = c.getColumnIndexOrThrow(proj[2])
            val iAlbum = c.getColumnIndexOrThrow(proj[3])
            val iDur = c.getColumnIndexOrThrow(proj[4])
            val iData = c.getColumnIndexOrThrow(proj[5])
            val iSize = c.getColumnIndexOrThrow(proj[6])
            while (c.moveToNext()) {
                val path = c.getString(iData)
                val id = c.getLong(iId)
                val dur = c.getLong(iDur)
                val title = c.getString(iTitle)?.takeIf { it.isNotBlank() } ?: fallbackName(path)
                if (looksLikeRecording(path, title, dur)) continue
                val size = c.getLong(iSize)
                if (size > 0L) {
                    // 索引说有 3MB，实际位置只剩 0 字节：这就是"空文件"，直接不收
                    val real = runCatching { java.io.File(path).length() }.getOrDefault(-1L)
                    if (real == 0L) continue
                }
                out += Track(
                    id = id,
                    title = title,
                    artist = c.getString(iArtist)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: "未知艺人",
                    album = c.getString(iAlbum).orEmpty(),
                    durationMs = dur,
                    sourceId = ID,
                    filePath = path,
                    contentUri = Uri.withAppendedPath(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString()
                    ),
                )
            }
        }
        return out
    }

    /**
     * 文件系统兜底。只走固定几个目录，不遍历整块存储——
     * 既快，也天然避开创录录音等隐私目录。
     */
    private fun scanFiles(): List<Track> {
        val roots = buildList {
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC))
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
            Environment.getExternalStorageDirectory()?.let { sd ->
                add(File(sd, "NeteaseCloudMusic"))
                add(File(sd, "music"))
            }
        }.filter { it.isDirectory }

        val out = ArrayList<Track>(32)
        var idSeed = -1L  // 文件系统条目用负 id，和 MediaStore 的 _id 不冲突
        val seen = HashSet<String>()
        var probed = 0
        for (root in roots) {
            if (probed >= MAX_PROBE) break
            walk(root, 4) { f ->
                val ext = f.extension.lowercase()
                if (ext !in AUDIO_EXT) return@walk
                if (!f.canRead()) return@walk
                // 空文件 / 只下了几十 KB 的残片：收进来只会变成"点了放不出"
                if (f.length() < 64L * 1024L) return@walk
                val p = f.absolutePath
                if (p.contains("/call_rec/") || p.contains("/.recycle/")) return@walk
                if (!seen.add(p)) return@walk
                if (++probed > MAX_PROBE) return@walk
                val meta = readMeta(p) ?: return@walk
                if (looksLikeRecording(p, meta.title, meta.durationMs)) return@walk
                out += Track(
                    id = idSeed--,
                    title = meta.title?.takeIf { it.isNotBlank() } ?: fallbackName(p),
                    artist = meta.artist?.takeIf { it.isNotBlank() } ?: "未知艺人",
                    album = meta.album.orEmpty(),
                    durationMs = meta.durationMs,
                    sourceId = ID,
                    filePath = p,
                    contentUri = Uri.fromFile(f),
                )
            }
        }
        return out
    }


    /**
     * 录音、铃声、提示音都不算音乐。
     *
     * ColorOS 会把"标准录音"这类便签式录音标成 IS_MUSIC=1，只靠 MediaStore 的
     * 字段筛不掉，所以这里再按目录名、标题、时长过一遍：短于 30 秒的一律不要。
     */
    private fun looksLikeRecording(path: String?, title: String?, durationMs: Long): Boolean {
        if (durationMs in 1L..29_999L) return true
        val p = (path ?: "").lowercase()
        val t = (title ?: "").lowercase()
        val badDir = listOf(
            "/record", "/call_rec", "/recorder", "/voicenote", "/voice_note",
            "/录音", "/ringtones", "/alarms", "/notifications", "/sounds/",
            "/.recycle/",
        )
        if (badDir.any { p.contains(it) }) return true
        val badTitle = listOf("录音", "通话", "record", "voice memo", "voicememo", "new recording")
        return badTitle.any { t.contains(it) }
    }

    /** 深度受限的遍历，避免在 /sdcard/Download 这种大目录里失控。 */
    private fun walk(dir: File, depth: Int, on: (File) -> Unit) {
        if (depth < 0) return
        val kids = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (k in kids) {
            if (k.name.startsWith(".")) continue
            if (k.isDirectory) walk(k, depth - 1, on) else on(k)
        }
    }

    private data class Meta(
        val durationMs: Long, val title: String?, val artist: String?, val album: String?
    )

    private fun readMeta(path: String): Meta? {
        var r: MediaMetadataRetriever? = null
        return runCatching {
            r = MediaMetadataRetriever()
            r.setDataSource(path)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            Meta(
                dur,
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
            )
        }.getOrNull().also { runCatching { r?.close() } }
    }

    private fun fallbackName(path: String?) =
        path?.substringAfterLast('/')?.substringBeforeLast('.') ?: "未知"

    companion object {
        const val ID = "local"

        /** 少于这个数就认为索引不完整，触发文件兜底。 */
        private const val MIN_TRUSTED = 3

        /** 兜底最多读这么多个文件的元数据，避免大目录里长时间空白。 */
        private const val MAX_PROBE = 200
        private val AUDIO_EXT = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma")
    }
}

/**
 * 把多个来源合成一个曲库。本期只注册 local，但保留列表结构。
 */
class LibraryRepository(private val context: Context) {

    private val sources: List<TrackSource> = listOf(LocalFileSource(context))

    fun sourceOf(track: Track): TrackSource =
        sources.firstOrNull { it.id == track.sourceId } ?: sources.first()

    suspend fun resolve(track: Track): Playable? = sourceOf(track).resolve(track)

    /** 一次性汇总所有来源的曲目（本期即本地全量），并去掉用户藏起来的。 */
    suspend fun allTracks(): List<Track> {
        val acc = ArrayList<Track>()
        sources.forEach { s -> s.tracks().collect { acc.addAll(it) } }
        val hidden = ShelfStore.hidden(context)
        return acc.filter { it.id !in hidden }.sortedBy { it.title }
    }
}
