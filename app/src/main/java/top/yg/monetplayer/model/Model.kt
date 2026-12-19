package top.yg.monetplayer.model

import android.net.Uri
import androidx.compose.runtime.Immutable

/** 一首歌的元数据快照。不含任何“怎么拿到声音”的信息。 */
@Immutable
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** 由哪个来源产出，用于把 resolve 路由回去。 */
    val sourceId: String = "local",
    /** 本地专用：文件路径，用于计算 Embedded 封面与 .lrc 同目录探测。 */
    val filePath: String? = null,
    /** 本地专用：MediaStore URI。属于来源内部细节，UI 不得构造它。 */
    val contentUri: Uri? = null,
    /** 在线源专用：网易云歌曲 id。本地曲目为 null。 */
    val onlineId: Long? = null,
    /** 在线源专用：封面地址。本地曲目为 null。 */
    val artworkUrl: String? = null,
) {
    /** 匹配歌词用的稳定键：标题 + 艺人 + 时长（取整秒，容差 ±2s 在查询侧处理）。 */
    val lyricKey: String
        get() = "${normalize(title)}|${normalize(artist)}|${durationMs / 1000}"

    companion object {
        // 以前每次 normalize() 都新建两条 Regex；搜索/补歌词时对整库调用会不断分配。
        private val BRACKET_RE = Regex(
            "\\s*[-–—（(\\[].*?(feat|ft|remix|live|instrumental|伴奏|现场|版).*?[)）\\]]"
        )
        private val SEPARATOR_RE = Regex("[\\s\\-_·、,，.。!?？!]+")

        fun normalize(s: String): String = s.lowercase()
            .trim()
            .replace(BRACKET_RE, "")
            .replace(SEPARATOR_RE, " ")
            .trim()
    }
}

/** 已经拿到、可以直接交给播放器的东西。 */
data class Playable(
    val uri: Uri,
    /** 该 URI 何时失效；本地为 Long.MAX_VALUE。 */
    val expiresAt: Long = Long.MAX_VALUE,
    val title: String? = null,
)

sealed interface ArtworkKind {
    data object Embedded : ArtworkKind
    data object Local : ArtworkKind
    data object Remote : ArtworkKind
    data object Generated : ArtworkKind
}

/** 逐字歌词里的一个词（一个汉字或一段字母）：从 [timeMs] 开始唱，唱到下一个词。 */
@Immutable
data class LyricWord(val timeMs: Long, val text: String)

/**
 * 一行歌词。
 *
 * [translation] 是次级信息（译文 / 罗马音）：同一时间戳的第二行会被合并到这里，
 * 显示时比正文小一号、更淡，绝不和正文抢视觉权重。
 * [words] 是逐字时间轴，普通 LRC 为空——两条路走同一个渲染器。
 */
@Immutable
data class LyricLine(
    val timeMs: Long?,
    val text: String,
    val translation: String? = null,
    val words: List<LyricWord> = emptyList(),
)

@Immutable
data class Lyric(val lines: List<LyricLine>) {
    val synced: Boolean get() = lines.any { it.timeMs != null }
    val hasTranslation: Boolean get() = lines.any { !it.translation.isNullOrBlank() }
    val hasWords: Boolean get() = lines.any { it.words.size > 1 }

    companion object {
        val EMPTY = Lyric(emptyList())
    }
}
